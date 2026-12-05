package com.ruoyi.system.service.impl;

import com.ruoyi.system.datasource.TencentQuoteDataSource;
import com.ruoyi.system.domain.stock.Stock;
import com.ruoyi.system.domain.stock.StockGroup;
import com.ruoyi.system.domain.stock.StockGroupMember;
import com.ruoyi.system.domain.stock.StockKline;
import com.ruoyi.system.domain.stock.StockLimitUpRecord;
import com.ruoyi.system.domain.stock.StockQuoteSnapshot;
import com.ruoyi.system.domain.stock.StockReentryRecord;
import com.ruoyi.system.mapper.StockKlineMapper;
import com.ruoyi.system.mapper.StockLimitUpRecordMapper;
import com.ruoyi.system.mapper.StockMapper;
import com.ruoyi.system.mapper.StockReentryRecordMapper;
import com.ruoyi.system.service.IStockGroupService;
import com.ruoyi.system.service.IMailNotifyService;
import com.ruoyi.system.service.IStockLimitUpRecordService;
import com.ruoyi.system.service.IStockTechnicalScreenService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 技术选股固定分组（任务5）。
 *
 * 每日覆盖生成两个分组：
 *   1. 连涨9天突破：连续9个交易日收盘>前收，且第9天收盘价创20日新高，且第9天非涨停。
 *   2. 9天趋势上涨：9日涨多跌少 + 累计涨幅≥阈值 + 单日跌幅≤阈值 + 3节点(3+3+3)递增。
 *
 * 只扫沪深主板，排除 ST 和 300/301/688/689。
 */
@Service
public class StockTechnicalScreenServiceImpl implements IStockTechnicalScreenService
{
    private static final Logger log = LoggerFactory.getLogger(StockTechnicalScreenServiceImpl.class);

    @Autowired
    private StockMapper stockMapper;

    @Autowired
    private StockKlineMapper stockKlineMapper;

    @Autowired
    private IStockGroupService stockGroupService;

    @Autowired
    private StockLimitUpRecordMapper stockLimitUpRecordMapper;

    @Autowired
    private IMailNotifyService mailNotifyService;

    @Autowired
    private TencentQuoteDataSource quoteDataSource;

    @Autowired
    private IStockLimitUpRecordService stockLimitUpRecordService;

    @Autowired
    private StockReentryRecordMapper stockReentryRecordMapper;

    /** 重复突破最小间隔交易日数 */
    @Value("${stock.technical-screen.reentry-min-interval-days:10}")
    private int reentryMinIntervalDays;

    /** 观察池只保留最近 N 个交易日入池的股票 */
    @Value("${stock.technical-screen.observation-keep-days:10}")
    private int observationKeepDays;

    /** 14:30 预测：当天实时涨幅上限（%），达到视为涨停不推送 */
    @Value("${stock.nine-trend-predict.day-change-upper-threshold:9.8}")
    private double predictDayChangeUpperThreshold;

    /** 14:30 预测：邮件主题 */
    @Value("${stock.nine-trend-predict.subject:9天趋势上涨候选}")
    private String predictSubject;

    @Value("${stock.technical-screen.markets:SH,SZ}")
    private String markets;

    @Value("${stock.technical-screen.exclude-st:true}")
    private boolean excludeSt;

    @Value("${stock.technical-screen.exclude-code-prefixes:300,301,688,689}")
    private String excludeCodePrefixes;

    /** 连涨8天突破：连续上涨天数（购入推荐） */
    @Value("${stock.technical-screen.eight-consecutive-days:8}")
    private int eightConsecutiveDays;

    @Value("${stock.technical-screen.eight-breakout-group:连涨8天突破}")
    private String eightBreakoutGroup;

    /** 连涨9天突破：连续上涨天数 */
    @Value("${stock.technical-screen.nine-consecutive-days:9}")
    private int nineConsecutiveDays;

    /** 连涨9天突破：突破前 N 日最高价 */
    @Value("${stock.technical-screen.breakout-lookback-days:20}")
    private int breakoutLookbackDays;

    @Value("${stock.technical-screen.nine-breakout-group:连涨9天突破}")
    private String nineBreakoutGroup;

    /** 9天趋势上涨：观察窗口交易日数 */
    @Value("${stock.technical-screen.trend-window-days:9}")
    private int trendWindowDays;

    /** 9天趋势上涨：累计涨幅阈值（%） */
    @Value("${stock.technical-screen.trend-gain-threshold:15.0}")
    private double trendGainThreshold;

    /** 9天趋势上涨：单日最大跌幅阈值（%） */
    @Value("${stock.technical-screen.trend-drop-threshold:5.0}")
    private double trendDropThreshold;

    @Value("${stock.technical-screen.nine-trend-group:9天趋势上涨}")
    private String nineTrendGroup;

    @Value("${stock.technical-screen.observation-group:观察池}")
    private String observationGroup;

    @Value("${stock.technical-screen.eight-trend-group:9天趋势上涨前置}")
    private String eightTrendGroup;

    /** 前置组：8天内允许的下跌天数上限 */
    @Value("${stock.technical-screen.precursor-drop-days:4}")
    private int precursorDropDays;

    /** 前置组：8日累计涨幅阈值（%） */
    @Value("${stock.technical-screen.precursor-gain-threshold:10.0}")
    private double precursorGainThreshold;

    /** 前置组：单日最大跌幅阈值（%） */
    @Value("${stock.technical-screen.precursor-drop-threshold:5.0}")
    private double precursorDropThreshold;

    /** 回测/补数据才用的全量回看日历天数 */
    @Value("${stock.technical-screen.observation-lookback-days:90}")
    private int observationLookbackDays;

    @Override
    public void screen()
    {
        screenInternal(null);
    }

    @Override
    public void screen(LocalDate asOf)
    {
        screenInternal(asOf);
    }

    /**
     * 14:30 实时预测：取前置组股票，用实时价算9日累计≥阈值，排序取前N，发邮件。
     */
    @Override
    public void predictNineTrendCandidates()
    {
        StockGroup precursor = findGroup(eightTrendGroup);
        if (precursor == null)
        {
            log.warn("14:30预测：前置组「{}」不存在，跳过", eightTrendGroup);
            return;
        }
        List<Stock> members = stockGroupService.selectStocksByGroupId(precursor.getId());
        if (members == null || members.isEmpty())
        {
            log.info("14:30预测：前置组为空，跳过");
            return;
        }

        // 观察池现有成员：已首次满足过9天趋势上涨的，不再推荐（只推荐首次信号）
        Set<String> observationCodes = new LinkedHashSet<>();
        StockGroup obsGroup = findGroup(observationGroup);
        if (obsGroup != null)
        {
            List<Stock> obsStocks = stockGroupService.selectStocksByGroupId(obsGroup.getId());
            if (obsStocks != null)
            {
                for (Stock s : obsStocks)
                {
                    if (s.getStockCode() != null)
                    {
                        observationCodes.add(s.getStockCode());
                    }
                }
            }
        }

        // 载入日K（今天盘中，最新日K是昨天），取最近9个已收盘的收盘价 [d0..d8]
        String maxTradeDate = stockKlineMapper.selectMaxTradeDateBefore(LocalDate.now().plusDays(1).toString());
        if (maxTradeDate == null || maxTradeDate.isEmpty())
        {
            log.warn("14:30预测：没有可用日K，跳过");
            return;
        }
        LocalDate lastClosed = LocalDate.parse(maxTradeDate);
        List<String> codes = new ArrayList<>();
        Map<String, String> nameMap = new HashMap<>();
        for (Stock s : members)
        {
            if (s.getStockCode() != null && !s.getStockCode().isEmpty())
            {
                codes.add(s.getStockCode());
                nameMap.put(s.getStockCode(), s.getStockName() == null ? "" : s.getStockName());
            }
        }
        List<StockKline> klines = stockKlineMapper.selectKlineByCodesAndDays(
                codes, "D", lastClosed.minusDays(40).toString(), lastClosed.toString());
        Map<String, double[]> closesMap = new HashMap<>();
        if (klines != null)
        {
            Map<String, List<StockKline>> byCode = new HashMap<>();
            for (StockKline kline : klines)
            {
                if (kline.getStockCode() != null && kline.getClosePrice() != null)
                {
                    byCode.computeIfAbsent(kline.getStockCode(), k -> new ArrayList<>()).add(kline);
                }
            }
            for (Map.Entry<String, List<StockKline>> entry : byCode.entrySet())
            {
                List<StockKline> bars = entry.getValue();
                bars.sort(Comparator.comparing(StockKline::getTradeTime));
                int n = bars.size();
                if (n >= 9)
                {
                    double[] closes = new double[9];
                    for (int i = 0; i < 9; i++)
                    {
                        closes[i] = doubleOf(bars.get(n - 9 + i).getClosePrice());
                    }
                    closesMap.put(entry.getKey(), closes);
                }
            }
        }

        // 实时行情
        Map<String, BigDecimal> currentPrice = new HashMap<>();
        Map<String, BigDecimal> changeRateMap = new HashMap<>();
        try
        {
            List<StockQuoteSnapshot> quotes = quoteDataSource.fetchQuotes(members);
            for (StockQuoteSnapshot q : quotes)
            {
                if (q.getStockCode() != null && q.getCurrentPrice() != null
                        && q.getCurrentPrice().compareTo(BigDecimal.ZERO) > 0)
                {
                    currentPrice.put(q.getStockCode(), q.getCurrentPrice());
                    if (q.getChangeRate() != null)
                    {
                        changeRateMap.put(q.getStockCode(), q.getChangeRate());
                    }
                }
            }
        }
        catch (Exception e)
        {
            log.error("14:30预测：实时行情获取失败", e);
        }

        // 板块今日环比：盘中涨停家数 vs 昨日涨停家数；发酵(今日>昨日)的板块次日冲高概率低，剔除
        Map<String, Integer> yesterdayPlateCnt = new HashMap<>();
        Map<String, Integer> todayPlateCnt = new HashMap<>();
        Map<String, Set<String>> platesOf = new HashMap<>();
        try
        {
            List<StockLimitUpRecord> yRecords = stockLimitUpRecordMapper.selectByTradeDate(lastClosed.toString());
            for (StockLimitUpRecord r : yRecords)
            {
                if (r.getPlateSecuName() != null && !r.getPlateSecuName().isEmpty())
                {
                    yesterdayPlateCnt.merge(r.getPlateSecuName(), 1, Integer::sum);
                }
            }
            String todayStr = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
            List<StockLimitUpRecord> tRecords = stockLimitUpRecordService.fetchLimitUpRecords(todayStr);
            for (StockLimitUpRecord r : tRecords)
            {
                if (r.getPlateSecuName() != null && !r.getPlateSecuName().isEmpty())
                {
                    todayPlateCnt.merge(r.getPlateSecuName(), 1, Integer::sum);
                }
            }
            List<Map<String, Object>> plateRows = stockLimitUpRecordMapper.selectPlatesByCodes(codes);
            for (Map<String, Object> row : plateRows)
            {
                Object code = row.get("secuCode");
                Object plate = row.get("plateName");
                if (code != null && plate != null)
                {
                    platesOf.computeIfAbsent(code.toString(), k -> new LinkedHashSet<>()).add(plate.toString());
                }
            }
        }
        catch (Exception e)
        {
            log.error("14:30预测：板块环比获取失败", e);
        }

        // 用实时价当第9天收盘满足9天四条件 + 非涨停 + 板块今日不发酵，按当天涨幅降序
        double dayChangeUpperThreshold = predictDayChangeUpperThreshold / 100.0;
        List<Object[]> ranked = new ArrayList<>();
        for (Stock s : members)
        {
            String code = s.getStockCode();
            double[] closes = closesMap.get(code);
            BigDecimal cur = currentPrice.get(code);
            BigDecimal chg = changeRateMap.get(code);
            if (closes == null || cur == null || chg == null)
            {
                continue;
            }
            double curPrice = cur.doubleValue();
            double dayChange = chg.doubleValue() / 100.0;
            if (dayChange >= dayChangeUpperThreshold)
            {
                continue;  // 排除涨停
            }
            if (observationCodes.contains(code))
            {
                continue;  // 已在观察池，非首次信号
            }
            // 板块今日发酵（今日涨停家数 > 昨日）剔除
            boolean plateHeating = false;
            for (String plate : platesOf.getOrDefault(code, Collections.emptySet()))
            {
                if (todayPlateCnt.getOrDefault(plate, 0) > yesterdayPlateCnt.getOrDefault(plate, 0))
                {
                    plateHeating = true;
                    break;
                }
            }
            if (plateHeating)
            {
                continue;
            }
            if (matchesNineTrendWithPrice(closes, curPrice))
            {
                double gain = curPrice / closes[0] - 1;
                ranked.add(new Object[]{code, nameMap.getOrDefault(code, ""), dayChange, gain});
            }
        }
        if (ranked.isEmpty())
        {
            log.info("14:30预测：前置组 {} 只中无符合条件的股票", members.size());
            return;
        }
        // 按9日累计涨幅降序（仅展示顺序，非过滤）
        ranked.sort((a, b) -> Double.compare((Double) b[3], (Double) a[3]));

        StringBuilder sb = new StringBuilder();
        sb.append("9天趋势上涨首次信号（14:30 实时预测，数据截至 ").append(lastClosed).append("），共 ")
                .append(ranked.size()).append(" 只：\n\n");
        for (Object[] row : ranked)
        {
            double dayChange = (Double) row[2];
            double gain = (Double) row[3];
            sb.append(row[0]).append(" ").append(row[1])
                    .append("  当天 ").append(String.format("%.2f%%", dayChange * 100))
                    .append("  9日累计 ").append(String.format("%.2f%%", gain * 100)).append("\n");
        }
        sb.append("\n条件：前置组 + 9天趋势上涨四条件(实时价当第9天收盘) + 非涨停 + 板块今日不发酵 + 首次信号(不在观察池)");
        mailNotifyService.send(predictSubject + " " + lastClosed, sb.toString());
        log.info("14:30预测：前置组 {} 只，首次信号候选 {} 只", members.size(), ranked.size());
    }

    /**
     * @param asOf null=日常（最近数据日）；非null=回测/补数据（指定截止日）
     */
    private void screenInternal(LocalDate asOf)
    {
        boolean backtest = asOf != null;
        LocalDate requestDate = backtest ? asOf : LocalDate.now();
        String maxTradeDate = stockKlineMapper.selectMaxTradeDateBefore(requestDate.plusDays(1).toString());
        if (maxTradeDate == null || maxTradeDate.isEmpty())
        {
            log.warn("技术选股分组：没有可用的日K数据，跳过");
            return;
        }
        LocalDate dataDate = LocalDate.parse(maxTradeDate);

        List<String> marketList = parseList(markets);
        List<Stock> stocks = stockMapper.selectStocksByMarkets(marketList);
        if (stocks == null || stocks.isEmpty())
        {
            log.warn("技术选股分组：市场 {} 没有股票数据", marketList);
            return;
        }

        List<String> prefixes = parseList(excludeCodePrefixes);
        List<String> codes = new ArrayList<>();
        Map<String, String> codeToName = new HashMap<>();
        for (Stock stock : stocks)
        {
            if (stock.getStockCode() == null || stock.getStockCode().isEmpty())
            {
                continue;
            }
            if (excludeSt && stock.getStockName() != null
                    && stock.getStockName().toUpperCase().contains("ST"))
            {
                continue;
            }
            if (hasPrefix(stock.getStockCode(), prefixes))
            {
                continue;
            }
            codes.add(stock.getStockCode());
            codeToName.put(stock.getStockCode(), stock.getStockName() == null ? "" : stock.getStockName());
        }
        if (codes.isEmpty())
        {
            log.warn("技术选股分组：过滤后没有候选股票");
            return;
        }

        // 需要足够历史：连涨9天+20日突破，以及9日趋势，加载 60 个日历日
        String startDate = backtest
                ? dataDate.minusDays(observationLookbackDays).toString()
                : dataDate.minusDays(60).toString();
        log.info("技术选股分组：模式={}，数据日={}，K线起点={}", backtest ? "回测" : "日常", dataDate, startDate);
        List<StockKline> klines = stockKlineMapper.selectKlineByCodesAndDays(
                codes, "D", startDate, dataDate.toString());
        Map<String, List<StockKline>> byCode = new HashMap<>();
        if (klines != null)
        {
            for (StockKline kline : klines)
            {
                if (kline.getStockCode() != null && kline.getClosePrice() != null)
                {
                    byCode.computeIfAbsent(kline.getStockCode(), k -> new ArrayList<>()).add(kline);
                }
            }
        }

        List<StockLimitUpRecord> limitUpRecords = stockLimitUpRecordMapper.selectByTradeDateRange(
                startDate, dataDate.toString());
        Map<LocalDate, Set<String>> limitUpByDate = new HashMap<>();
        if (limitUpRecords != null)
        {
            for (StockLimitUpRecord record : limitUpRecords)
            {
                if (record.getTradeDate() == null || record.getSecuCode() == null)
                {
                    continue;
                }
                LocalDate recordDate = toLocalDate(record.getTradeDate());
                limitUpByDate.computeIfAbsent(recordDate, k -> new LinkedHashSet<>())
                        .add(record.getSecuCode());
            }
        }
        Set<String> dataDateLimitUp = limitUpByDate.getOrDefault(dataDate, Collections.emptySet());

        List<StockGroupMember> eightBreakoutMembers = new ArrayList<>();
        List<StockGroupMember> breakoutMembers = new ArrayList<>();
        List<StockGroupMember> trendMembers = new ArrayList<>();
        List<StockGroupMember> eightTrendMembers = new ArrayList<>();

        for (Map.Entry<String, List<StockKline>> entry : byCode.entrySet())
        {
            List<StockKline> bars = entry.getValue();
            bars.sort(Comparator.comparing(StockKline::getTradeTime));
            int lastIdx = bars.size() - 1;
            StockKline last = bars.get(lastIdx);
            if (last.getTradeTime() == null || !toLocalDate(last).equals(dataDate))
            {
                continue; // 停牌/无当日K线
            }
            String code = entry.getKey();

            // ① 连涨8天突破（购入推荐）
            if (hasConsecutiveRise(bars, lastIdx, eightConsecutiveDays)
                    && breakoutHigh(bars, lastIdx, breakoutLookbackDays)
                    && !dataDateLimitUp.contains(code))
            {
                eightBreakoutMembers.add(member(code, dataDate));
            }

            // ② 连涨9天突破
            if (hasConsecutiveRise(bars, lastIdx, nineConsecutiveDays)
                    && breakoutHigh(bars, lastIdx, breakoutLookbackDays)
                    && !dataDateLimitUp.contains(code))
            {
                breakoutMembers.add(member(code, dataDate));
            }

            // ③ 9天趋势上涨
            if (matchesNineTrend(bars, lastIdx))
            {
                trendMembers.add(member(code, dataDate));
            }

            // ④ 9天趋势上涨前置（8天窗口，14:30 实时预测用）
            if (matchesEightTrend(bars, lastIdx))
            {
                eightTrendMembers.add(member(code, dataDate));
            }
        }

        overwriteGroupWithTime(eightBreakoutGroup,
                String.format("连续%d个交易日收盘>前收，且收盘创%d日新高，且信号日非涨停；购入推荐，每日覆盖",
                        eightConsecutiveDays, breakoutLookbackDays),
                eightBreakoutMembers);

        overwriteGroupWithTime(nineBreakoutGroup,
                String.format("连续%d个交易日收盘>前收，且第%d天收盘创%d日新高，且信号日非涨停；每日覆盖",
                        nineConsecutiveDays, nineConsecutiveDays, breakoutLookbackDays),
                breakoutMembers);

        overwriteGroupWithTime(nineTrendGroup,
                String.format("%d日涨多跌少+累计涨幅≥%.1f%%+单日跌幅≤%.1f%%+3节点(3+3+3)递增；每日覆盖",
                        trendWindowDays, trendGainThreshold, trendDropThreshold),
                trendMembers);

        overwriteGroupWithTime(eightTrendGroup,
                String.format("8天内跌的天数≤%d+8日累计涨幅>%.1f%%+单日跌幅≤%.1f%%；前置候选，每日覆盖",
                        precursorDropDays, precursorGainThreshold, precursorDropThreshold),
                eightTrendMembers);

        sendEightBreakoutEmail(eightBreakoutMembers, codeToName, dataDate);

        // 观察池：累积「连涨9天突破 + 9天趋势上涨」的合格股票（手动维护增删）
        List<StockGroupMember> qualified = new ArrayList<>(breakoutMembers);
        qualified.addAll(trendMembers);
        // 重复突破记录：用「清理前」的观察池判断（已在观察池、且距上次入池/上次突破 ≥ N 交易日）
        recordReentries(qualified, dataDate);

        // 观察池只保留最近 N 个交易日入池的股票（超过删除，使其回调后能再次入池）
        cleanupObservationPool(dataDate);

        // 追加合格股票（首次入池，或回调后再次入池）
        appendObservationGroup(qualified);

        log.info("技术选股分组完成：数据日={}，连涨8天突破 {} 只，连涨9天突破 {} 只，9天趋势上涨 {} 只，观察池累积 {} 只",
                dataDate, eightBreakoutMembers.size(), breakoutMembers.size(), trendMembers.size(), qualified.size());
    }

    /**
     * 记录重复突破：已在观察池的合格股票，距「首次入池日或最近一次重复突破日」≥ N 个交易日，插入一条记录。
     */
    private void recordReentries(List<StockGroupMember> qualified, LocalDate dataDate)
    {
        if (qualified == null || qualified.isEmpty())
        {
            return;
        }
        Set<String> qualifiedCodes = new LinkedHashSet<>();
        for (StockGroupMember m : qualified)
        {
            if (m.getStockCode() != null)
            {
                qualifiedCodes.add(m.getStockCode());
            }
        }

        // 观察池成员 code -> 首次入池日
        Map<String, LocalDate> obsEntryDate = new HashMap<>();
        StockGroup obs = findGroup(observationGroup);
        if (obs != null)
        {
            List<Stock> obsStocks = stockGroupService.selectStocksByGroupId(obs.getId());
            if (obsStocks != null)
            {
                for (Stock s : obsStocks)
                {
                    if (s.getStockCode() != null && s.getGroupCreateTime() != null)
                    {
                        obsEntryDate.put(s.getStockCode(), toLocalDate(s.getGroupCreateTime()));
                    }
                }
            }
        }

        // 重复突破记录 code -> 最近一次突破日
        Map<String, LocalDate> lastReentry = new HashMap<>();
        List<String> obsCodes = new ArrayList<>(obsEntryDate.keySet());
        if (!obsCodes.isEmpty())
        {
            List<StockReentryRecord> records = stockReentryRecordMapper.selectLatestByCodes(obsCodes);
            if (records != null)
            {
                for (StockReentryRecord r : records)
                {
                    if (r.getStockCode() != null && r.getEntryDate() != null)
                    {
                        lastReentry.put(r.getStockCode(), r.getEntryDate());
                    }
                }
            }
        }

        // 交易日序列，用于算间隔
        List<String> td = stockKlineMapper.selectDistinctTradeDates(
                dataDate.minusDays(reentryMinIntervalDays * 3L).toString(), dataDate.toString());
        Map<LocalDate, Integer> tradeIdx = new HashMap<>();
        if (td != null)
        {
            for (int i = 0; i < td.size(); i++)
            {
                tradeIdx.put(LocalDate.parse(td.get(i)), i);
            }
        }
        int dataIdx = tradeIdx.getOrDefault(dataDate, Integer.MAX_VALUE);

        int saved = 0;
        for (String code : qualifiedCodes)
        {
            if (!obsEntryDate.containsKey(code))
            {
                continue; // 首次入池，不是重复突破
            }
            LocalDate first = obsEntryDate.get(code);
            LocalDate last = lastReentry.get(code);
            LocalDate lastDate = (last != null && last.isAfter(first)) ? last : first;
            int lastIdx = tradeIdx.getOrDefault(lastDate, -1);
            boolean intervalOk = lastIdx < 0 || (dataIdx - lastIdx) >= reentryMinIntervalDays;
            if (intervalOk)
            {
                StockReentryRecord record = new StockReentryRecord();
                record.setStockCode(code);
                record.setEntryDate(dataDate);
                stockReentryRecordMapper.insertStockReentryRecord(record);
                saved++;
            }
        }
        if (saved > 0)
        {
            log.info("重复突破记录：新增 {} 条", saved);
        }
    }

    /**
     * 观察池只保留最近 N 个交易日入池的股票，删除更早的成员（使其回调后能再次入池）。
     */
    private void cleanupObservationPool(LocalDate dataDate)
    {
        StockGroup obs = findGroup(observationGroup);
        if (obs == null)
        {
            return;
        }
        int keep = observationKeepDays > 0 ? observationKeepDays : 10;
        List<String> td = stockKlineMapper.selectDistinctTradeDates(
                dataDate.minusDays(keep * 3L).toString(), dataDate.toString());
        if (td == null || td.isEmpty())
        {
            return;
        }
        LocalDate cutoff = LocalDate.parse(td.get(Math.max(0, td.size() - keep)));
        List<Stock> members = stockGroupService.selectStocksByGroupId(obs.getId());
        if (members == null || members.isEmpty())
        {
            return;
        }
        List<String> toDelete = new ArrayList<>();
        for (Stock s : members)
        {
            if (s.getStockCode() != null && s.getGroupCreateTime() != null)
            {
                LocalDate entry = toLocalDate(s.getGroupCreateTime());
                if (entry.isBefore(cutoff))
                {
                    toDelete.add(s.getStockCode());
                }
            }
        }
        if (!toDelete.isEmpty())
        {
            stockGroupService.deleteGroupStocks(obs.getId(), toDelete.toArray(new String[0]));
            log.info("观察池清理：删除 {} 只（入池早于 {}）", toDelete.size(), cutoff);
        }
    }

    /**
     * 发送连涨8天突破购入推荐邮件。
     */
    private void sendEightBreakoutEmail(List<StockGroupMember> members, Map<String, String> codeToName, LocalDate dataDate)
    {
        if (members == null || members.isEmpty())
        {
            log.info("连涨8天突破：今日无推荐，不发送邮件");
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("今日连涨8天突破推荐（数据日 ").append(dataDate).append("），共 ")
                .append(members.size()).append(" 只：\n\n");
        for (StockGroupMember m : members)
        {
            sb.append(m.getStockCode()).append(" ")
                    .append(codeToName.getOrDefault(m.getStockCode(), "")).append("\n");
        }
        sb.append("\n建议次日盘中冲高用条件单获利（次日冲高概率约 86%~90%）。");
        mailNotifyService.send("连涨8天突破推荐 " + dataDate, sb.toString());
    }

    /**
     * 最近 N 个交易日，每天收盘价严格高于前一日收盘价（连涨 N 天）。
     */
    private boolean hasConsecutiveRise(List<StockKline> bars, int endIdx, int days)
    {
        if (endIdx < days)
        {
            return false;
        }
        for (int i = endIdx - days + 1; i <= endIdx; i++)
        {
            double close = doubleOf(bars.get(i).getClosePrice());
            double prev = doubleOf(bars.get(i - 1).getClosePrice());
            if (close <= prev)
            {
                return false;
            }
        }
        return true;
    }

    /**
     * 第 endIdx 天收盘价 > 前 N 日最高价（收盘创 N 日新高）。
     */
    private boolean breakoutHigh(List<StockKline> bars, int endIdx, int days)
    {
        double close = doubleOf(bars.get(endIdx).getClosePrice());
        if (close <= 0)
        {
            return false;
        }
        int from = Math.max(0, endIdx - days);
        double highest = 0;
        boolean hasPrev = false;
        for (int i = from; i < endIdx; i++)
        {
            double high = doubleOf(bars.get(i).getHighPrice());
            if (high > 0)
            {
                highest = Math.max(highest, high);
                hasPrev = true;
            }
        }
        return hasPrev && close > highest;
    }

    /**
     * 9天趋势上涨：涨多跌少 + 累计涨幅达标 + 单日跌幅不超阈值 + 3节点(3+3+3)递增。
     */
    private boolean matchesNineTrend(List<StockKline> bars, int endIdx)
    {
        int days = trendWindowDays > 0 ? trendWindowDays : 9;
        if (endIdx < days)
        {
            return false;
        }
        int startIdx = endIdx - days;
        double gainThreshold = trendGainThreshold / 100.0;
        double dropThreshold = trendDropThreshold / 100.0;

        int up = 0;
        int down = 0;
        double worst = 0;
        for (int i = startIdx + 1; i <= endIdx; i++)
        {
            double prevClose = doubleOf(bars.get(i - 1).getClosePrice());
            double curClose = doubleOf(bars.get(i).getClosePrice());
            if (prevClose <= 0)
            {
                continue;
            }
            double change = curClose / prevClose - 1;
            if (change > 0)
            {
                up++;
            }
            else if (change < 0)
            {
                down++;
                worst = Math.min(worst, change);
            }
        }
        if (up <= down)
        {
            return false;
        }

        double firstClose = doubleOf(bars.get(startIdx).getClosePrice());
        double lastClose = doubleOf(bars.get(endIdx).getClosePrice());
        if (firstClose <= 0)
        {
            return false;
        }
        double gain = lastClose / firstClose - 1;
        if (gain < gainThreshold)
        {
            return false;
        }
        if (worst < -dropThreshold)
        {
            return false;
        }

        // 3+3+3 节点均值严格递增
        int third = days / 3; // 3
        double node1 = avgClose(bars, startIdx + 1, third);
        double node2 = avgClose(bars, startIdx + 1 + third, third);
        double node3 = avgClose(bars, startIdx + 1 + third * 2, third);
        return node1 < node2 && node2 < node3;
    }

    /**
     * 9天趋势上涨前置（8天窗口）：8天内跌的天数≤阈值，8日累计涨幅>阈值，单日跌幅≤阈值。
     */
    private boolean matchesEightTrend(List<StockKline> bars, int endIdx)
    {
        int days = 8;
        if (endIdx < days)
        {
            return false;
        }
        int startIdx = endIdx - days;
        double gainThreshold = precursorGainThreshold / 100.0;
        double dropThreshold = precursorDropThreshold / 100.0;

        int down = 0;
        double worst = 0;
        for (int i = startIdx + 1; i <= endIdx; i++)
        {
            double prevClose = doubleOf(bars.get(i - 1).getClosePrice());
            double curClose = doubleOf(bars.get(i).getClosePrice());
            if (prevClose <= 0)
            {
                continue;
            }
            double change = curClose / prevClose - 1;
            if (change < 0)
            {
                down++;
                worst = Math.min(worst, change);
            }
        }
        if (down > precursorDropDays)
        {
            return false;
        }

        double firstClose = doubleOf(bars.get(startIdx).getClosePrice());
        double lastClose = doubleOf(bars.get(endIdx).getClosePrice());
        if (firstClose <= 0)
        {
            return false;
        }
        double gain = lastClose / firstClose - 1;
        if (gain <= gainThreshold)
        {
            return false;
        }
        return worst >= -dropThreshold;
    }

    /**
     * 以实时价作为第9天收盘，套用「9天趋势上涨」四条件。
     *
     * @param closes      [d0, d1, ..., d8]，共9个已收盘的收盘价（d0=9个交易日前，d8=昨天）
     * @param currentPrice 第9天（今天）的实时价，作为预设收盘价
     */
    private boolean matchesNineTrendWithPrice(double[] closes, double currentPrice)
    {
        if (closes == null || closes.length < 9 || currentPrice <= 0)
        {
            return false;
        }
        double gainThreshold = trendGainThreshold / 100.0;
        double dropThreshold = trendDropThreshold / 100.0;

        int up = 0;
        int down = 0;
        double worst = 0;
        // d1..d8 的8个日涨跌
        for (int i = 1; i <= 8; i++)
        {
            double prev = closes[i - 1];
            double cur = closes[i];
            if (prev <= 0)
            {
                continue;
            }
            double change = cur / prev - 1;
            if (change > 0)
            {
                up++;
            }
            else if (change < 0)
            {
                down++;
                worst = Math.min(worst, change);
            }
        }
        // d9 的日涨跌（今天实时价 vs 昨天收盘）
        double d8 = closes[8];
        if (d8 <= 0)
        {
            return false;
        }
        double change9 = currentPrice / d8 - 1;
        if (change9 > 0)
        {
            up++;
        }
        else if (change9 < 0)
        {
            down++;
            worst = Math.min(worst, change9);
        }
        if (up <= down)
        {
            return false;
        }

        // 累计涨幅 ≥ 阈值
        double d0 = closes[0];
        if (d0 <= 0)
        {
            return false;
        }
        if (currentPrice / d0 - 1 < gainThreshold)
        {
            return false;
        }
        // 单日跌幅 ≤ 阈值
        if (worst < -dropThreshold)
        {
            return false;
        }
        // 节点递增 3+3+3
        double node1 = (closes[1] + closes[2] + closes[3]) / 3;
        double node2 = (closes[4] + closes[5] + closes[6]) / 3;
        double node3 = (closes[7] + closes[8] + currentPrice) / 3;
        return node1 < node2 && node2 < node3;
    }

    private double avgClose(List<StockKline> bars, int from, int count)
    {
        double sum = 0;
        int n = 0;
        for (int i = from; i < from + count && i < bars.size(); i++)
        {
            double close = doubleOf(bars.get(i).getClosePrice());
            if (close > 0)
            {
                sum += close;
                n++;
            }
        }
        return n > 0 ? sum / n : 0;
    }

    private StockGroupMember member(String code, LocalDate date)
    {
        StockGroupMember member = new StockGroupMember();
        member.setStockCode(code);
        member.setCreateTime(java.sql.Date.valueOf(date));
        member.setIsManual(0);
        return member;
    }

    /**
     * 分组：每日全量覆盖所有成员（含手工成员）。
     */
    private void overwriteGroupWithTime(String name, String remark, List<StockGroupMember> members)
    {
        StockGroup target = findGroup(name);
        if (target == null)
        {
            target = new StockGroup();
            target.setGroupName(name);
            target.setRemark(remark);
            target.setCreateBy("system");
            stockGroupService.insertGroup(target);
        }
        else
        {
            target.setRemark(remark);
            target.setUpdateBy("system");
            stockGroupService.updateGroup(target);
        }
        stockGroupService.replaceAllGroupStocksWithTime(target.getId(), members);
    }

    /**
     * 观察池：累积追加合格成员（INSERT IGNORE，保留已有与手工成员），手动维护增删。
     */
    private void appendObservationGroup(List<StockGroupMember> members)
    {
        String remark = "连涨9天突破 + 9天趋势上涨 的合格股票累积池；手动维护增删";
        StockGroup target = findGroup(observationGroup);
        if (target == null)
        {
            target = new StockGroup();
            target.setGroupName(observationGroup);
            target.setRemark(remark);
            target.setCreateBy("system");
            stockGroupService.insertGroup(target);
        }
        else
        {
            target.setRemark(remark);
            target.setUpdateBy("system");
            stockGroupService.updateGroup(target);
        }
        if (members != null && !members.isEmpty())
        {
            stockGroupService.appendGroupStocksWithTime(target.getId(), members);
        }
    }

    private StockGroup findGroup(String name)
    {
        StockGroup query = new StockGroup();
        query.setGroupName(name);
        List<StockGroup> groups = stockGroupService.selectGroupList(query);
        if (groups == null)
        {
            return null;
        }
        for (StockGroup group : groups)
        {
            if (name.equals(group.getGroupName()))
            {
                return group;
            }
        }
        return null;
    }

    private List<String> parseList(String raw)
    {
        List<String> result = new ArrayList<>();
        if (raw == null || raw.isEmpty())
        {
            return result;
        }
        for (String part : raw.split(","))
        {
            String value = part.trim();
            if (!value.isEmpty())
            {
                result.add(value);
            }
        }
        return result;
    }

    private boolean hasPrefix(String code, List<String> prefixes)
    {
        for (String prefix : prefixes)
        {
            if (code.startsWith(prefix))
            {
                return true;
            }
        }
        return false;
    }

    private LocalDate toLocalDate(StockKline kline)
    {
        return new java.sql.Date(kline.getTradeTime().getTime()).toLocalDate();
    }

    private LocalDate toLocalDate(java.util.Date date)
    {
        return new java.sql.Date(date.getTime()).toLocalDate();
    }

    private double doubleOf(BigDecimal value)
    {
        return value == null ? 0 : value.doubleValue();
    }
}
