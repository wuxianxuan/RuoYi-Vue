package com.ruoyi.system.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.system.datasource.EastmoneyRiskDataSource;
import com.ruoyi.system.datasource.TencentQuoteDataSource;
import com.ruoyi.system.domain.stock.*;
import com.ruoyi.system.mapper.StockLockupScheduleMapper;
import com.ruoyi.system.mapper.StockMapper;
import com.ruoyi.system.mapper.StockRiskCheckMapper;
import com.ruoyi.system.service.IStockGroupService;
import com.ruoyi.system.service.IStockRiskCheckService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 3-5 天持仓排雷：把同花顺手机版教程的 5 个排雷项做成可批量执行的检查。
 *
 * ① 财报/预告：未来 5 个交易日披露，且预亏/首亏/续亏/下修(A)、预减(B)，无预告记「待确认」
 * ② 并购重组：终止/中止/被否/未通过(A)；问询/摊薄/停牌/上会(B)
 * ③ 解禁/减持：解禁按「供应冲击」分级；30 日内大股东减持(B)
 * ④ 监管/诉讼：立案/处罚/审计非标(A)；问询函/诉讼/冻结(B)
 * ⑤ 其他利空：重大事故(A)；商誉减值/停产/召回/定增摊薄(B)
 *
 * 处置：任一 A → 放弃/清仓；B 涉及 ≥2 项 → 放弃；1 项 → 减半；全过 → 通过。
 *
 * @author ruoyi
 */
@Service
public class StockRiskCheckServiceImpl implements IStockRiskCheckService
{
    private static final Logger log = LoggerFactory.getLogger(StockRiskCheckServiceImpl.class);

    @Autowired
    private IStockGroupService stockGroupService;

    @Autowired
    private StockLockupScheduleMapper lockupScheduleMapper;

    @Autowired
    private StockRiskCheckMapper riskCheckMapper;

    @Autowired
    private StockMapper stockMapper;

    @Autowired
    private EastmoneyRiskDataSource riskDataSource;

    @Autowired
    private TencentQuoteDataSource quoteDataSource;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${stock.risk.group:预购股}")
    private String defaultGroup;

    /** 排雷进度（供前端轮询展示进度条） */
    private volatile boolean progressRunning = false;
    private volatile int progressTotal = 0;
    private volatile int progressChecked = 0;
    private volatile String progressCurrentStock = "";

    @Value("${stock.risk.window-days:5}")
    private int windowDays;

    @Value("${stock.risk.ann-lookback-days:90}")
    private int annLookbackDays;

    @Value("${stock.risk.lift-forward-days:30}")
    private int liftForwardDays;

    @Value("${stock.risk.reduce-lookback-days:90}")
    private int reduceLookbackDays;

    @Value("${stock.risk.reduce-rate-b:1.0}")
    private double reduceRateB;

    @Value("${stock.risk.reduce-rate-big-b:0.5}")
    private double reduceRateBigB;

    @Value("${stock.risk.lift-float-a:100}")
    private double liftFloatA;

    @Value("${stock.risk.lift-total-a:30}")
    private double liftTotalA;

    @Value("${stock.risk.lift-ratio-a:20}")
    private double liftRatioA;

    @Value("${stock.risk.lift-ratio-b:10}")
    private double liftRatioB;

    @Value("${stock.risk.lift-total-b:10}")
    private double liftTotalB;

    @Value("${stock.risk.lift-cap-b-yi:20}")
    private double liftCapBYi;

    @Value("${stock.risk.lift-near-float:20}")
    private double liftNearFloat;

    @Value("${stock.risk.lift-near-cap-yi:50}")
    private double liftNearCapYi;

    // ---------------------------------------------------------------- 规则表

    /** 关键词规则：检查项、级别、关键词、上下文词（可空）、事件最长有效天数 */
    private static final class Rule
    {
        final String check;
        final String level;
        final List<String> keywords;
        final List<String> contexts;
        final int maxAge;

        Rule(String check, String level, List<String> keywords, List<String> contexts, int maxAge)
        {
            this.check = check;
            this.level = level;
            this.keywords = keywords;
            this.contexts = contexts;
            this.maxAge = maxAge;
        }
    }

    private static final List<Rule> RULES = Arrays.asList(
            new Rule("1", "A", Arrays.asList("预亏", "首亏", "续亏", "下修", "业绩变脸"),
                    Arrays.asList("业绩", "预告", "快报", "财报"), 10),
            new Rule("1", "B", Arrays.asList("预减", "略减"),
                    Arrays.asList("业绩", "预告", "快报"), 10),
            new Rule("2", "A", Arrays.asList("终止重组", "终止本次重组", "终止重大资产重组", "重组终止",
                    "未获通过", "未通过", "被否", "不予核准", "终止审查", "中止审查", "终止收购"),
                    Arrays.asList("重组", "收购", "资产", "发行股份", "合并", "控制权", "股权"), 45),
            new Rule("2", "B", Arrays.asList("问询", "摊薄", "调整方案", "停牌", "延期回复", "中止", "暂缓", "上会"),
                    Arrays.asList("重组", "收购", "资产", "发行股份", "合并", "控制权", "股权"), 30),
            new Rule("3", "A", Arrays.asList("清仓式减持"), null, 90),
            new Rule("3", "B", Arrays.asList("减持计划", "拟减持", "减持股份", "集中竞价减持",
                    "大宗交易减持", "减持进展", "股份减持"), null, 60),
            new Rule("4", "A", Arrays.asList("立案", "调查通知书", "行政处罚", "市场禁入", "刑事", "逮捕", "留置",
                    "保留意见", "无法表示意见", "否定意见", "非标", "退市风险"), null, 240),
            new Rule("4", "B", Arrays.asList("问询函", "关注函", "监管函", "警示函", "通报批评", "纪律处分",
                    "诉讼", "仲裁", "被执行", "失信", "冻结"), null, 90),
            new Rule("5", "A", Arrays.asList("重大事故", "爆炸", "火灾", "停产整顿"), null, 60),
            new Rule("5", "B", Arrays.asList("商誉减值", "大额减值", "事故", "停产", "召回", "下修",
                    "定增", "向特定对象发行", "摊薄"), null, 30)
    );

    /** 命中关键词但不是新雷的标题 */
    private static final List<String> SKIP_TITLE = Arrays.asList(
            "上市流通", "业绩说明会", "投资者关系", "网上说明会", "路演", "股东大会通知",
            "章程", "制度", "独立董事", "监事会决议", "董事会决议",
            "可转债", "转债", "转股价", "回售", "付息",
            "募集说明书", "保荐书", "受托管理", "法律意见书", "可行性分析报告",
            "尽职调查报告", "核查意见");

    /** 雷已解除的表述 */
    private static final List<String> SOFT_NEG = Arrays.asList(
            "届满", "实施完毕", "已完成", "撤回", "和解", "结案", "不减持", "终止减持",
            "增持", "回购", "中标", "不向下修正");

    private static final List<String> LIFT_STATE = Arrays.asList("冻结", "被执行", "失信", "轮候");
    private static final List<String> LIFT_CASE = Arrays.asList("诉讼", "仲裁", "判决", "裁决");
    private static final List<String> BIG_HOLDER = Arrays.asList("控股", "实际控制", "5%以上", "大股东");

    /** 近失复核用的强词：出现这些词但最终没算雷的，值得每周看一眼 */
    private static final List<String> STRONG_WORDS = Arrays.asList(
            "立案", "终止", "被否", "未通过", "不予核准", "预亏", "首亏", "续亏", "下修",
            "处罚", "非标", "退市", "爆炸", "火灾", "停产", "事故", "冻结", "清仓");

    /** 明确属于「已解除/流程推进」的降级原因，不进近失名单 */
    private static final List<String> NEAR_MISS_SKIP = Arrays.asList(
            "回复", "和解", "届满", "已完成", "解除", "终止减持", "不减持", "撤回");

    // ---------------------------------------------------------------- 入口

    @Override
    public int check()
    {
        return check(defaultGroup, LocalDate.now());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int check(String groupName, LocalDate checkDate)
    {
        StockGroup group = findGroup(groupName);
        if (group == null)
        {
            log.warn("排雷跳过：找不到分组「{}」", groupName);
            return 0;
        }

        List<Stock> stocks = stockGroupService.selectStocksByGroupId(group.getId());
        if (stocks == null || stocks.isEmpty())
        {
            log.warn("排雷跳过：分组「{}」没有股票", groupName);
            return 0;
        }

        Map<String, StockQuoteSnapshot> quoteMap = loadQuotes(stocks);
        Map<String, List<StockLockupSchedule>> liftMap = loadLifts(stocks, checkDate);

        progressRunning = true;
        progressTotal = stocks.size();
        progressChecked = 0;
        progressCurrentStock = "";

        try
        {
            List<StockRiskCheck> rows = new ArrayList<>(stocks.size());
            int done = 0;
            for (Stock stock : stocks)
            {
                progressCurrentStock = stock.getStockCode() + " " + stock.getStockName();
                try
                {
                    rows.add(evaluate(groupName, stock, checkDate, quoteMap.get(stock.getStockCode()),
                            liftMap.getOrDefault(stock.getStockCode(), Collections.emptyList())));
                }
                catch (Exception e)
                {
                    log.error("排雷失败: {} {}, err={}", stock.getStockCode(), stock.getStockName(), e.getMessage(), e);
                }
                done++;
                progressChecked = done;
                if (done % 10 == 0)
                {
                    log.info("排雷进度 {}/{}", done, stocks.size());
                }
            }

            Date sqlDate = toDate(checkDate);
            riskCheckMapper.deleteByGroupAndDate(groupName, sqlDate);
            if (!rows.isEmpty())
            {
                riskCheckMapper.batchInsert(rows);
            }
            log.info("排雷完成：分组「{}」{} 只，写入 {} 条（A={}, B={}）",
                    groupName, stocks.size(), rows.size(),
                    rows.stream().filter(r -> "A".equals(r.getRiskLevel())).count(),
                    rows.stream().filter(r -> "B".equals(r.getRiskLevel())).count());
            return rows.size();
        }
        finally
        {
            progressRunning = false;
        }
    }

    @Override
    public Map<String, Object> checkTxt(List<String> rawCodes, LocalDate checkDate)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        List<String> codes = normalizeCodes(rawCodes);
        result.put("total", codes.size());
        List<StockRiskCheck> rows = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        result.put("rows", rows);
        result.put("unknown", unknown);
        if (codes.isEmpty())
        {
            return result;
        }

        Map<String, Stock> stockMap = new HashMap<>();
        List<Stock> found = stockMapper.selectStocksByCodes(codes);
        if (found != null)
        {
            for (Stock s : found)
            {
                stockMap.put(s.getStockCode(), s);
            }
        }

        List<Stock> stocks = new ArrayList<>();
        for (String code : codes)
        {
            Stock s = stockMap.get(code);
            if (s == null)
            {
                unknown.add(code);
            }
            else
            {
                stocks.add(s);
            }
        }
        if (stocks.isEmpty())
        {
            return result;
        }

        Map<String, StockQuoteSnapshot> quoteMap = loadQuotes(stocks);
        Map<String, List<StockLockupSchedule>> liftMap = loadLifts(stocks, checkDate);

        progressRunning = true;
        progressTotal = stocks.size();
        progressChecked = 0;
        progressCurrentStock = "";
        try
        {
            int done = 0;
            for (Stock stock : stocks)
            {
                progressCurrentStock = stock.getStockCode() + " " + stock.getStockName();
                try
                {
                    rows.add(evaluate("TXT导入", stock, checkDate, quoteMap.get(stock.getStockCode()),
                            liftMap.getOrDefault(stock.getStockCode(), Collections.emptyList())));
                }
                catch (Exception e)
                {
                    log.error("TXT排雷失败: {} {}, err={}", stock.getStockCode(), stock.getStockName(),
                            e.getMessage(), e);
                    StockRiskCheck err = new StockRiskCheck();
                    err.setCheckDate(toDate(checkDate));
                    err.setGroupName("TXT导入");
                    err.setStockCode(stock.getStockCode());
                    err.setStockName(stock.getStockName());
                    err.setRiskLevel("?");
                    err.setAction("检查失败");
                    err.setSummary("排雷异常：" + e.getMessage());
                    err.setHitJson("[]");
                    err.setIgnoredJson("[]");
                    rows.add(err);
                }
                done++;
                progressChecked = done;
            }
            log.info("TXT排雷完成：导入 {} 只，检查 {} 只，未找到 {} 只", codes.size(), rows.size(), unknown.size());
            return result;
        }
        finally
        {
            progressRunning = false;
        }
    }

    /**
     * 代码规范化：去空格、去 SH/SZ/BJ 前后缀，去重保序
     */
    private List<String> normalizeCodes(List<String> rawCodes)
    {
        Set<String> seen = new LinkedHashSet<>();
        if (rawCodes != null)
        {
            for (String raw : rawCodes)
            {
                if (raw == null)
                {
                    continue;
                }
                String s = raw.trim().toUpperCase();
                if (s.isEmpty())
                {
                    continue;
                }
                s = s.replaceAll("^(SH|SZ|BJ)", "").replaceAll("\\.(SH|SZ|BJ)$", "");
                if (s.matches("\\d{6}"))
                {
                    seen.add(s);
                }
            }
        }
        return new ArrayList<>(seen);
    }

    @Override
    public Map<String, Object> getProgress()
    {
        Map<String, Object> p = new HashMap<>();
        p.put("running", progressRunning);
        p.put("total", progressTotal);
        p.put("checked", progressChecked);
        p.put("currentStock", progressCurrentStock);
        return p;
    }

    @Override
    public List<StockRiskCheck> selectLatest(String groupName)
    {
        Date latest = riskCheckMapper.selectLatestDate(groupName);
        if (latest == null)
        {
            return Collections.emptyList();
        }
        List<StockRiskCheck> rows = riskCheckMapper.selectByGroup(groupName, latest);
        for (StockRiskCheck row : rows)
        {
            row.setHits(parseHits(row.getHitJson()));
            row.setIgnored(parseHits(row.getIgnoredJson()));
        }
        return rows;
    }

    // ---------------------------------------------------------------- 单票

    private StockRiskCheck evaluate(String groupName, Stock stock, LocalDate asof,
                                    StockQuoteSnapshot quote, List<StockLockupSchedule> lifts)
    {
        List<StockRiskHit> hits = new ArrayList<>();
        List<StockRiskHit> ignored = new ArrayList<>();

        evaluateName(stock, hits);
        evaluateAnnouncements(stock, asof, hits, ignored);
        evaluateAppoint(stock, asof, hits);
        evaluateLift(stock, asof, quote, lifts, hits);
        evaluateReduce(stock, asof, hits);

        StockRiskCheck row = new StockRiskCheck();
        row.setCheckDate(toDate(asof));
        row.setGroupName(groupName);
        row.setStockCode(stock.getStockCode());
        row.setStockName(stock.getStockName());
        row.setRiskLevel(levelOf(hits));
        row.setAction(actionOf(hits));
        row.setSummary(summaryOf(hits));
        row.setHitJson(writeJson(hits));
        row.setIgnoredJson(writeJson(ignored));
        row.setHits(hits);
        row.setIgnored(ignored);
        return row;
    }

    private void evaluateName(Stock stock, List<StockRiskHit> hits)
    {
        String name = stock.getStockName() == null ? "" : stock.getStockName();
        if (name.toUpperCase().contains("ST"))
        {
            hits.add(new StockRiskHit("4", "B", "", "风险警示股（" + name + "），退市与流动性风险高于普通股", ""));
        }
        if (name.endsWith("退") || name.contains("退市"))
        {
            hits.add(new StockRiskHit("4", "A", "", name + " 处于退市整理期", ""));
        }
    }

    private void evaluateAnnouncements(Stock stock, LocalDate asof, List<StockRiskHit> hits,
                                       List<StockRiskHit> ignored)
    {
        String code = stock.getStockCode();
        List<StockAnnouncement> anns = riskDataSource.fetchAnnouncements(code);
        Set<String> seen = new HashSet<>();
        Map<String, Integer> perCheck = new HashMap<>();

        for (StockAnnouncement ann : anns)
        {
            if (ann.getDate() == null || ann.getDate().isBefore(asof.minusDays(annLookbackDays)))
            {
                continue;
            }
            String title = ann.getTitle() == null ? "" : ann.getTitle();
            if (containsAny(title, SKIP_TITLE))
            {
                continue;
            }
            Rule rule = classify(title);
            if (rule == null)
            {
                continue;
            }
            long age = ChronoUnit.DAYS.between(ann.getDate(), asof);
            if (age > rule.maxAge)
            {
                // 超时效：强词公告仍记一笔，供每周复核看是否漏判
                if ("A".equals(rule.level) && age <= 180 && ignored.size() < 8)
                {
                    ignored.add(new StockRiskHit(rule.check, "无", ann.getDate().toString(),
                            "已超时效：" + stripPrefix(title), ""));
                }
                continue;
            }

            String level = rule.level;
            if (!("2".equals(rule.check) && "A".equals(level)) && containsAny(title, SOFT_NEG))
            {
                level = "无";
            }
            if (containsAny(title, Arrays.asList("解除冻结", "解冻", "解除质押", "解除限售")))
            {
                level = "无";
            }
            if ("3".equals(rule.check) && (title.contains("结果") || title.contains("完成")) && age > 30)
            {
                level = "无";
            }
            if ("4".equals(rule.check) && "B".equals(level))
            {
                if (containsAny(title, LIFT_STATE))
                {
                    // 冻结/失信是持续状态，保留
                }
                else if (containsAny(title, LIFT_CASE))
                {
                    if (age > 45)
                    {
                        level = "无";
                    }
                }
                else if (age > 60)
                {
                    level = "无";
                }
            }
            if (title.contains("回复") && !title.contains("延期") && !title.contains("逾期"))
            {
                level = "无";
            }
            if ("3".equals(rule.check) && !"A".equals(level) && !containsAny(title, BIG_HOLDER))
            {
                level = "无";
            }
            if ("无".equals(level))
            {
                if (!"无".equals(rule.level) && ignored.size() < 8)
                {
                    ignored.add(new StockRiskHit(rule.check, "无", ann.getDate().toString(),
                            "命中但被降级/解除：" + stripPrefix(title), ""));
                }
                continue;
            }

            String key = rule.check + "|" + normalize(title);
            if (!seen.add(key))
            {
                continue;
            }
            int count = perCheck.getOrDefault(rule.check, 0);
            if (count >= 3)
            {
                continue;
            }
            perCheck.put(rule.check, count + 1);

            String url = ann.getArtCode() == null ? ""
                    : "https://data.eastmoney.com/notices/detail/" + code + "/" + ann.getArtCode() + ".html";
            hits.add(new StockRiskHit(rule.check, level, ann.getDate().toString(), stripPrefix(title), url));
        }
    }

    private void evaluateAppoint(Stock stock, LocalDate asof, List<StockRiskHit> hits)
    {
        List<StockAppoint> appoints = riskDataSource.fetchAppoint(stock.getStockCode());
        List<StockForecast> forecasts = riskDataSource.fetchForecast(stock.getStockCode());

        LocalDate winEnd = nextTradingDays(asof, windowDays).get(windowDays - 1);
        StockAppoint upcoming = null;
        for (StockAppoint a : appoints)
        {
            if (a.getDate() == null || a.getActual() != null)
            {
                continue;
            }
            if (!a.getDate().isBefore(asof) && !a.getDate().isAfter(winEnd))
            {
                upcoming = a;
                break;
            }
        }

        if (upcoming != null)
        {
            String report = upcoming.getReport() == null ? "" : upcoming.getReport().replace(" ", "");
            StockForecast matched = null;
            if (upcoming.getReportDate() != null)
            {
                for (StockForecast f : forecasts)
                {
                    if (upcoming.getReportDate().equals(f.getReport()))
                    {
                        matched = f;
                        break;
                    }
                }
            }
            if (matched != null && matched.getType() != null)
            {
                String level = forecastLevel(matched.getType());
                hits.add(new StockRiskHit("1", level, upcoming.getDate().toString(),
                        "披露 " + report + "，预告类型「" + matched.getType() + "」", ""));
            }
            else
            {
                hits.add(new StockRiskHit("1", "待确认", upcoming.getDate().toString(),
                        "披露 " + report + "，未查到业绩预告，盈亏未知", ""));
            }
        }

        // 近 10 天刚出的预告（披露日可能不在窗口内）
        for (StockForecast f : forecasts)
        {
            if (f.getNotice() == null || f.getType() == null)
            {
                continue;
            }
            long age = ChronoUnit.DAYS.between(f.getNotice(), asof);
            if (age < 0 || age > 10)
            {
                continue;
            }
            String level = forecastLevel(f.getType());
            if ("无".equals(level) || "待确认".equals(level))
            {
                continue;
            }
            hits.add(new StockRiskHit("1", level, f.getNotice().toString(),
                    "业绩预告「" + f.getType() + "」", ""));
            break;
        }
    }

    private void evaluateLift(Stock stock, LocalDate asof, StockQuoteSnapshot quote,
                              List<StockLockupSchedule> lifts, List<StockRiskHit> hits)
    {
        LocalDate winEnd = nextTradingDays(asof, windowDays).get(windowDays - 1);
        double floatCap = quote == null || quote.getCircMarketCap() == null
                ? 0 : quote.getCircMarketCap().doubleValue();

        for (StockLockupSchedule lift : lifts)
        {
            LocalDate freeDate = toLocalDate(lift.getFreeDate());
            if (freeDate == null)
            {
                continue;
            }
            double cap = lift.getLiftMarketCap() == null ? 0 : lift.getLiftMarketCap().doubleValue();
            double ratio = floatCap > 0 ? cap / floatCap * 100 : 0;
            double totalPct = lift.getTotalRatio() == null ? 0 : lift.getTotalRatio().doubleValue() * 100;
            boolean inWindow = !freeDate.isAfter(winEnd);

            String level = liftLevel(ratio, totalPct, cap, inWindow);
            if ("无".equals(level))
            {
                continue;
            }

            String body = "解禁 " + Math.round(lift.getFreeShares() == null ? 0 : lift.getFreeShares().doubleValue() / 1e4)
                    + " 万股 / 约 " + String.format("%.1f", cap / 1e8) + " 亿元"
                    + "，占流通 " + String.format("%.1f", ratio) + "%"
                    + "，占总股本 " + String.format("%.1f", totalPct) + "%";
            if (!inWindow)
            {
                body = "临近解禁：" + freeDate + "（" + ChronoUnit.DAYS.between(asof, freeDate) + " 天后）" + body;
            }
            hits.add(new StockRiskHit("3", level, freeDate.toString(), body, ""));
        }
    }

    private void evaluateReduce(Stock stock, LocalDate asof, List<StockRiskHit> hits)
    {
        List<StockReduce> reduces = riskDataSource.fetchReduce(stock.getStockCode(), asof.minusDays(reduceLookbackDays));
        reduces.sort(Comparator.comparing(StockReduce::getRate,
                Comparator.nullsLast(Comparator.reverseOrder())));

        int count = 0;
        for (StockReduce r : reduces)
        {
            if (count >= 3)
            {
                break;
            }
            if (!"减持".equals(r.getDirection()) || r.getNotice() == null)
            {
                continue;
            }
            double rate = r.getRate() == null ? 0 : r.getRate().doubleValue();
            long age = ChronoUnit.DAYS.between(r.getNotice(), asof);
            String holder = r.getHolder() == null ? "" : r.getHolder();
            boolean big = containsAny(holder, Arrays.asList("控股", "实际控制", "集团", "投资"));

            boolean risk = rate >= reduceRateB || (big && rate >= reduceRateBigB);
            if (!risk || age > 30)
            {
                continue;
            }
            count++;
            hits.add(new StockRiskHit("3", "B", r.getNotice().toString(),
                    holder + " 减持 " + Math.round(r.getNumWan() == null ? 0 : r.getNumWan().doubleValue())
                            + " 万股（" + String.format("%.2f", rate) + "%），减持后持股 "
                            + String.format("%.2f", r.getAfter() == null ? 0 : r.getAfter().doubleValue()) + "%", ""));
        }
    }

    @Override
    public Map<String, Object> review(String groupName)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("groupName", groupName);
        List<Date> dates = riskCheckMapper.selectDates(groupName, 15);
        if (dates == null || dates.isEmpty())
        {
            result.put("empty", true);
            return result;
        }

        Date latest = dates.get(0);
        LocalDate latestDate = toLocalDate(latest);
        Date base = null;
        for (Date d : dates)
        {
            if (ChronoUnit.DAYS.between(toLocalDate(d), latestDate) >= 6)
            {
                base = d;
                break;
            }
        }
        // 数据不足一周时，退化成与上一个有数据的交易日比
        if (base == null && dates.size() >= 2)
        {
            base = dates.get(1);
        }

        List<StockRiskCheck> current = riskCheckMapper.selectByGroup(groupName, latest);
        List<StockRiskCheck> previous = base == null
                ? Collections.emptyList() : riskCheckMapper.selectByGroup(groupName, base);
        Map<String, StockRiskCheck> prevMap = new HashMap<>();
        for (StockRiskCheck p : previous)
        {
            prevMap.put(p.getStockCode(), p);
        }

        List<Map<String, Object>> newRisks = new ArrayList<>();
        List<Map<String, Object>> cleared = new ArrayList<>();
        List<Map<String, Object>> nearMiss = new ArrayList<>();
        int countA = 0, countB = 0, countPass = 0;

        for (StockRiskCheck row : current)
        {
            boolean risk = "A".equals(row.getRiskLevel()) || "B".equals(row.getRiskLevel());
            if ("A".equals(row.getRiskLevel()))
            {
                countA++;
            }
            else if ("B".equals(row.getRiskLevel()))
            {
                countB++;
            }
            else
            {
                countPass++;
            }

            StockRiskCheck prev = prevMap.get(row.getStockCode());
            boolean prevRisk = prev != null
                    && ("A".equals(prev.getRiskLevel()) || "B".equals(prev.getRiskLevel()));
            if (risk && (base == null || !prevRisk))
            {
                newRisks.add(brief(row));
            }
            if (!risk && prevRisk)
            {
                cleared.add(brief(prev));
            }

            if (nearMiss.size() < 12)
            {
                for (StockRiskHit h : parseHits(row.getIgnoredJson()))
                {
                    if (containsAny(h.getText(), NEAR_MISS_SKIP))
                    {
                        continue;
                    }
                    if (containsAny(h.getText(), STRONG_WORDS))
                    {
                        Map<String, Object> m = new LinkedHashMap<>();
                        m.put("code", row.getStockCode());
                        m.put("name", row.getStockName());
                        m.put("text", h.getText());
                        m.put("date", h.getDate());
                        nearMiss.add(m);
                        if (nearMiss.size() >= 12)
                        {
                            break;
                        }
                    }
                }
            }
        }

        result.put("checkDate", latestDate.toString());
        result.put("baseDate", base == null ? null : toLocalDate(base).toString());
        result.put("firstRun", base == null);
        result.put("total", current.size());
        result.put("countA", countA);
        result.put("countB", countB);
        result.put("countPass", countPass);
        result.put("newRisks", newRisks);
        result.put("cleared", cleared);
        result.put("nearMiss", nearMiss);
        return result;
    }

    private Map<String, Object> brief(StockRiskCheck row)
    {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", row.getStockCode());
        m.put("name", row.getStockName());
        m.put("level", row.getRiskLevel());
        m.put("action", row.getAction());
        m.put("summary", row.getSummary());
        return m;
    }

    // ---------------------------------------------------------------- 判定

    private String liftLevel(double ratio, double totalPct, double cap, boolean inWindow)
    {
        if (ratio >= liftFloatA || totalPct >= liftTotalA)
        {
            return "A";
        }
        if (inWindow)
        {
            if (ratio >= liftRatioA)
            {
                return "A";
            }
            if (ratio >= liftRatioB || totalPct >= liftTotalB)
            {
                return "B";
            }
            if (cap / 1e8 >= liftCapBYi && ratio >= 5)
            {
                return "B";
            }
            return "无";
        }
        if (ratio >= liftNearFloat || cap / 1e8 >= liftNearCapYi)
        {
            return "B";
        }
        return "无";
    }

    private String forecastLevel(String type)
    {
        for (String k : Arrays.asList("预亏", "首亏", "续亏", "下修", "业绩变脸"))
        {
            if (type.contains(k))
            {
                return "A";
            }
        }
        for (String k : Arrays.asList("预减", "略减"))
        {
            if (type.contains(k))
            {
                return "B";
            }
        }
        return "无";
    }

    private Rule classify(String title)
    {
        if (title.contains("未获") && containsAny(title, Arrays.asList("通过", "核准", "注册"))
                && containsAny(title, Arrays.asList("重组", "收购", "资产", "发行股份", "合并", "控制权")))
        {
            return new Rule("2", "A", Collections.emptyList(), null, 45);
        }
        for (Rule rule : RULES)
        {
            if (!containsAny(title, rule.keywords))
            {
                continue;
            }
            if (rule.contexts != null && !containsAny(title, rule.contexts))
            {
                continue;
            }
            return rule;
        }
        return null;
    }

    private String levelOf(List<StockRiskHit> hits)
    {
        if (hits.stream().anyMatch(h -> "A".equals(h.getLevel())))
        {
            return "A";
        }
        if (hits.stream().anyMatch(h -> "B".equals(h.getLevel())))
        {
            return "B";
        }
        return "N";
    }

    private String actionOf(List<StockRiskHit> hits)
    {
        Set<String> riskChecks = hits.stream()
                .filter(h -> "A".equals(h.getLevel()) || "B".equals(h.getLevel()))
                .map(StockRiskHit::getCheck)
                .collect(Collectors.toSet());
        if (hits.stream().anyMatch(h -> "A".equals(h.getLevel())))
        {
            return "放弃/清仓";
        }
        if (riskChecks.size() >= 2)
        {
            return "放弃";
        }
        if (riskChecks.size() == 1)
        {
            return "减半";
        }
        if (hits.stream().anyMatch(h -> "待确认".equals(h.getLevel())))
        {
            return "待确认";
        }
        return "通过";
    }

    private String summaryOf(List<StockRiskHit> hits)
    {
        List<String> parts = hits.stream()
                .filter(h -> "A".equals(h.getLevel()) || "B".equals(h.getLevel()) || "待确认".equals(h.getLevel()))
                .limit(3)
                .map(h -> h.getCheck() + ":" + h.getText())
                .collect(Collectors.toList());
        return parts.isEmpty() ? "5 项均未触发" : String.join("；", parts);
    }

    // ---------------------------------------------------------------- 工具

    private StockGroup findGroup(String groupName)
    {
        List<StockGroup> groups = stockGroupService.selectGroupList(new StockGroup());
        for (StockGroup g : groups)
        {
            if (groupName.equals(g.getGroupName()))
            {
                return g;
            }
        }
        return null;
    }

    private Map<String, StockQuoteSnapshot> loadQuotes(List<Stock> stocks)
    {
        Map<String, StockQuoteSnapshot> map = new HashMap<>();
        try
        {
            for (StockQuoteSnapshot q : quoteDataSource.fetchQuotes(stocks))
            {
                map.put(q.getStockCode(), q);
            }
        }
        catch (Exception e)
        {
            log.warn("排雷行情获取失败: {}", e.getMessage());
        }
        return map;
    }

    private Map<String, List<StockLockupSchedule>> loadLifts(List<Stock> stocks, LocalDate asof)
    {
        Map<String, List<StockLockupSchedule>> map = new HashMap<>();
        List<String> codes = stocks.stream().map(Stock::getStockCode).collect(Collectors.toList());
        try
        {
            List<StockLockupSchedule> rows = lockupScheduleMapper.selectByFreeDateRangeAndCodes(
                    toDate(asof), toDate(asof.plusDays(liftForwardDays)), codes);
            for (StockLockupSchedule row : rows)
            {
                map.computeIfAbsent(row.getStockCode(), k -> new ArrayList<>()).add(row);
            }
        }
        catch (Exception e)
        {
            log.warn("排雷解禁数据获取失败: {}", e.getMessage());
        }
        return map;
    }

    private List<LocalDate> nextTradingDays(LocalDate asof, int n)
    {
        List<LocalDate> days = new ArrayList<>(n);
        LocalDate d = asof;
        while (days.size() < n)
        {
            d = d.plusDays(1);
            if (d.getDayOfWeek().getValue() <= 5)
            {
                days.add(d);
            }
        }
        return days;
    }

    private boolean containsAny(String text, List<String> keys)
    {
        if (text == null || keys == null)
        {
            return false;
        }
        for (String k : keys)
        {
            if (text.contains(k))
            {
                return true;
            }
        }
        return false;
    }

    private String normalize(String title)
    {
        String s = title.replaceAll("[0-9]+", "");
        return s.length() > 30 ? s.substring(s.length() - 30) : s;
    }

    private String stripPrefix(String title)
    {
        int i = title.indexOf(':');
        int j = title.indexOf('：');
        int idx = i >= 0 ? i : j;
        return idx >= 0 ? title.substring(idx + 1).trim() : title;
    }

    private String writeJson(List<StockRiskHit> hits)
    {
        try
        {
            return objectMapper.writeValueAsString(hits);
        }
        catch (Exception e)
        {
            return "[]";
        }
    }

    private List<StockRiskHit> parseHits(String json)
    {
        if (json == null || json.isEmpty())
        {
            return Collections.emptyList();
        }
        try
        {
            return objectMapper.readValue(json, new TypeReference<List<StockRiskHit>>() { });
        }
        catch (Exception e)
        {
            return Collections.emptyList();
        }
    }

    private Date toDate(LocalDate date)
    {
        return Date.from(date.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    private LocalDate toLocalDate(Date date)
    {
        if (date == null)
        {
            return null;
        }
        return new java.sql.Date(date.getTime()).toLocalDate();
    }
}
