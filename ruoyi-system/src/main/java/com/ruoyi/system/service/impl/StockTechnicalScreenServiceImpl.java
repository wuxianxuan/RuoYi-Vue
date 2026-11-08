package com.ruoyi.system.service.impl;

import com.ruoyi.system.domain.stock.Stock;
import com.ruoyi.system.domain.stock.StockGroup;
import com.ruoyi.system.domain.stock.StockGroupMember;
import com.ruoyi.system.domain.stock.StockKline;
import com.ruoyi.system.domain.stock.StockLimitUpRecord;
import com.ruoyi.system.mapper.StockKlineMapper;
import com.ruoyi.system.mapper.StockLimitUpRecordMapper;
import com.ruoyi.system.mapper.StockMapper;
import com.ruoyi.system.service.IStockGroupService;
import com.ruoyi.system.service.IStockTechnicalScreenService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 技术选股固定分组。
 *
 * 新流程：
 *   连续上涨5日（每日覆盖）
 *     → 每天复制进连续上涨10日（候选池，累积）
 *     → 入池后先观察5个交易日，5日内回调>1次或单次跌幅>5%提前删除
 *     → 满5个交易日后，最近10个交易日≤1次回调且回调幅度≤5%，才从10日池移入连续上涨观察池
 *   连续上涨观察池（合格池，累积，后续手动维护）
 *   跌停反转（最近5个交易日内 T-2涨停、T-1跌停、T跌停；入组5个交易日后删除）
 *
 * 默认 5 日、10 日窗口、回调阈值 5%，只扫沪深主板并排除 ST 和 300/301/688/689。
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

    @Value("${stock.technical-screen.markets:SH,SZ}")
    private String markets;

    @Value("${stock.technical-screen.exclude-st:true}")
    private boolean excludeSt;

    @Value("${stock.technical-screen.exclude-code-prefixes:300,301,688,689}")
    private String excludeCodePrefixes;

    @Value("${stock.technical-screen.consecutive-days:5}")
    private int consecutiveDays;

    @Value("${stock.technical-screen.consecutive5-group:连续上涨5日}")
    private String consecutive5Group;

    @Value("${stock.technical-screen.consecutive10-group:连续上涨10日}")
    private String consecutive10Group;

    @Value("${stock.technical-screen.observation-group:连续上涨观察池}")
    private String observationGroup;

    @Value("${stock.technical-screen.observation-lookback-days:90}")
    private int observationLookbackDays;

    /** 日常运行加载的交易日数（另加 1 根前收，用于 10 日涨跌幅） */
    @Value("${stock.technical-screen.daily-lookback-trade-days:10}")
    private int dailyLookbackTradeDays;

    @Value("${stock.technical-screen.ten-day-window:10}")
    private int tenDayWindow;

    /** 10 日窗口内允许的回调次数 */
    @Value("${stock.technical-screen.max-pullback-count:1}")
    private int maxPullbackCount;

    /** 单次回调幅度上限（%） */
    @Value("${stock.technical-screen.max-pullback-pct:5.0}")
    private double maxPullbackPct;

    /** 入池后多少交易日内执行提前删除检查 */
    @Value("${stock.technical-screen.early-check-days:5}")
    private int earlyCheckDays;

    @Value("${stock.technical-screen.limit-down-reversal-group:跌停反转}")
    private String limitDownReversalGroup;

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
     * @param asOf null=日常增量（最近10个交易日）；非null=回测/补数据（90个日历日全量重放）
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
        }
        if (codes.isEmpty())
        {
            log.warn("技术选股分组：过滤后没有候选股票");
            return;
        }
        // 日常只加载最近10个交易日+1根前收；回测才回放90个日历日
        String startDate = backtest
                ? dataDate.minusDays(observationLookbackDays).toString()
                : dailyStartDate(dataDate);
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
        Set<String> todayLimitUpCodes = limitUpByDate.getOrDefault(dataDate, Collections.emptySet());

        // 已在最终观察池中的股票：不再进入10日候选池
        Set<String> observationCodes = loadObservationCodes();
        Set<String> fiveDayCodes = new LinkedHashSet<>();
        List<StockGroupMember> tenDayCandidates = new ArrayList<>();
        List<StockGroupMember> newQualified = new ArrayList<>();

        for (Map.Entry<String, List<StockKline>> entry : byCode.entrySet())
        {
            List<StockKline> bars = entry.getValue();
            bars.sort(Comparator.comparing(StockKline::getTradeTime));
            if (bars.size() <= consecutiveDays)
            {
                continue;
            }
            StockKline last = bars.get(bars.size() - 1);
            if (last.getTradeTime() == null || !toLocalDate(last).equals(dataDate))
            {
                // 停牌/无当日K线的股票不纳入
                continue;
            }
            String code = entry.getKey();
            int lastIdx = bars.size() - 1;

            // 连续上涨5日：最近5个交易日每天收盘 > 前收，且近5日无涨停记录
            if (hasFiveDayRise(bars, lastIdx)
                    && !hasLimitUpInWindow(code, bars, lastIdx, consecutiveDays, limitUpByDate))
            {
                fiveDayCodes.add(code);
            }

            if (observationCodes.contains(code))
            {
                continue;
            }

            PoolResult result = runWaitingPool(code, bars, limitUpByDate);
            if (result.qualified)
            {
                newQualified.add(member(code, result.qualifyDate));
                observationCodes.add(code);
            }
            else if (result.candidate)
            {
                tenDayCandidates.add(member(code, result.entryDate));
            }
        }

        overwriteGroup(consecutive5Group,
                String.format("最近%d个交易日每天收盘>前收，近%d日有涨停记录剔除；每日覆盖", consecutiveDays, consecutiveDays),
                new ArrayList<>(fiveDayCodes));

        overwriteGroupWithTime(consecutive10Group,
                String.format("5日组入池的候选池；入池%d日内回调>%.1f%%或回调次数>%d提前删除；最近%d日≤%d次回调且幅度≤%.1f%%则移入观察池",
                        earlyCheckDays, maxPullbackPct, maxPullbackCount,
                        tenDayWindow, maxPullbackCount, maxPullbackPct),
                tenDayCandidates);

        appendObservationGroup(newQualified);

        // 跌停反转：最近5个交易日内，任一天 T 满足 T-2 涨停、T-1 跌停、T 跌停
        List<StockGroupMember> reversalMembers = computeLimitDownReversal(dataDate, byCode, limitUpByDate);
        overwriteGroupWithTime(limitDownReversalGroup,
                "最近5个完整交易日内出现过“T-2涨停、T-1跌停、T跌停”；入组5个交易日后删除（第6个交易日起移出）",
                reversalMembers);

        log.info("技术选股分组完成：数据日={}，连续上涨5日 {} 只，连续上涨10日候选 {} 只，观察池新增 {} 只，跌停反转 {} 只，剔除当日涨停 {} 只（候选 {} 只）",
                dataDate, fiveDayCodes.size(), tenDayCandidates.size(), newQualified.size(),
                reversalMembers.size(), todayLimitUpCodes.size(), codes.size());
    }

    /**
     * 跌停反转：在最近 6 个交易日（入组日 + 5 个完整交易日）内找 T，满足 T-2 涨停、T-1 跌停、T 跌停；
     * 同一股票取最近一次 T 作为入组日。入组满 5 个交易日后，T 落到窗口外，自动移出。
     */
    private List<StockGroupMember> computeLimitDownReversal(LocalDate dataDate,
                                                           Map<String, List<StockKline>> byCode,
                                                           Map<LocalDate, Set<String>> limitUpByDate)
    {
        List<StockGroupMember> members = new ArrayList<>();
        List<String> dateStrings = stockKlineMapper.selectDistinctTradeDates(
                dataDate.minusDays(30).toString(), dataDate.toString());
        if (dateStrings == null || dateStrings.size() < 5)
        {
            return members;
        }
        List<LocalDate> tradeDates = new ArrayList<>();
        for (String value : dateStrings)
        {
            tradeDates.add(LocalDate.parse(value));
        }
        Map<LocalDate, Integer> tradeDateIndex = new HashMap<>();
        for (int i = 0; i < tradeDates.size(); i++)
        {
            tradeDateIndex.put(tradeDates.get(i), i);
        }
        int from = Math.max(0, tradeDates.size() - 6);

        for (Map.Entry<String, List<StockKline>> entry : byCode.entrySet())
        {
            String code = entry.getKey();
            List<StockKline> bars = entry.getValue();
            Map<LocalDate, Integer> barIndex = new HashMap<>();
            for (int i = 0; i < bars.size(); i++)
            {
                barIndex.put(toLocalDate(bars.get(i)), i);
            }
            // 停牌/当天无日K的股票不纳入
            if (!barIndex.containsKey(dataDate))
            {
                continue;
            }
            LocalDate matchedDate = null;
            for (int pos = tradeDates.size() - 1; pos >= from; pos--)
            {
                LocalDate date = tradeDates.get(pos);
                int ti = tradeDateIndex.get(date);
                if (ti < 2)
                {
                    continue;
                }
                LocalDate upDate = tradeDates.get(ti - 2);
                LocalDate down1Date = tradeDates.get(ti - 1);
                Integer upIdx = barIndex.get(upDate);
                Integer down1Idx = barIndex.get(down1Date);
                Integer down2Idx = barIndex.get(date);
                if (upIdx == null || down1Idx == null || down2Idx == null)
                {
                    continue;
                }
                if (!limitUpByDate.getOrDefault(upDate, Collections.emptySet()).contains(code))
                {
                    continue;
                }
                if (!isLimitDown(bars, down1Idx) || !isLimitDown(bars, down2Idx))
                {
                    continue;
                }
                matchedDate = date;
                break;
            }
            if (matchedDate != null)
            {
                members.add(member(code, matchedDate));
            }
        }
        return members;
    }

    /**
     * 主板 10% 跌停判断：收盘价 <= 昨收 * 0.9 四舍五入到分。
     */
    private boolean isLimitDown(List<StockKline> bars, int idx)
    {
        if (idx < 1)
        {
            return false;
        }
        double prev = doubleOf(bars.get(idx - 1).getClosePrice());
        double close = doubleOf(bars.get(idx).getClosePrice());
        if (prev <= 0 || close <= 0)
        {
            return false;
        }
        double limitPrice = BigDecimal.valueOf(prev * 0.9)
                .setScale(2, RoundingMode.HALF_UP).doubleValue();
        return close <= limitPrice + 0.001;
    }

    /**
     * 等待池状态机：5日组入池，入池后先观察5个交易日；
     * 5日内回调次数>1或单次跌幅>5%提前删除；满5个交易日后才检查10日条件，满足则转入观察池。
     */
    private PoolResult runWaitingPool(String code, List<StockKline> bars,
                                      Map<LocalDate, Set<String>> limitUpByDate)
    {
        PoolResult result = new PoolResult();
        int n = bars.size();
        if (n <= consecutiveDays)
        {
            return result;
        }
        boolean waiting = false;
        int entryIdx = -1;
        int earlyPullbacks = 0;
        for (int i = 0; i < n; i++)
        {
            if (!waiting)
            {
                if (i < consecutiveDays)
                {
                    continue;
                }
                if (!hasFiveDayRise(bars, i))
                {
                    continue;
                }
                if (hasLimitUpInWindow(code, bars, i, consecutiveDays, limitUpByDate))
                {
                    continue;
                }
                waiting = true;
                entryIdx = i;
                earlyPullbacks = 0;
                continue;
            }

            int age = i - entryIdx;
            if (age >= 1 && age <= earlyCheckDays)
            {
                double change = dailyChange(bars, i);
                if (change < 0)
                {
                    earlyPullbacks++;
                    if (earlyPullbacks > maxPullbackCount || change < -maxPullbackPct / 100.0)
                    {
                        waiting = false;
                        entryIdx = -1;
                        continue;
                    }
                }
            }

            if (age >= earlyCheckDays && matchesTenDay(bars, i))
            {
                result.qualified = true;
                result.qualifyDate = toLocalDate(bars.get(i));
                return result;
            }
        }
        if (waiting && entryIdx >= 0)
        {
            result.candidate = true;
            result.entryDate = toLocalDate(bars.get(entryIdx));
        }
        return result;
    }

    /**
     * 最近 N 个交易日，每天收盘价严格高于前一日收盘价。
     */
    private boolean hasFiveDayRise(List<StockKline> bars, int endIdx)
    {
        if (endIdx < consecutiveDays)
        {
            return false;
        }
        for (int i = endIdx - consecutiveDays + 1; i <= endIdx; i++)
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
     * 最近 N 个交易日是否有涨停记录。
     */
    private boolean hasLimitUpInWindow(String code, List<StockKline> bars, int endIdx,
                                       int days, Map<LocalDate, Set<String>> limitUpByDate)
    {
        for (int i = endIdx - days + 1; i <= endIdx; i++)
        {
            LocalDate date = toLocalDate(bars.get(i));
            if (limitUpByDate.getOrDefault(date, Collections.emptySet()).contains(code))
            {
                return true;
            }
        }
        return false;
    }

    /**
     * 最近 tenDayWindow 个交易日：回调次数≤maxPullbackCount，且单次跌幅≤maxPullbackPct。
     */
    private boolean matchesTenDay(List<StockKline> bars, int endIdx)
    {
        if (endIdx < tenDayWindow)
        {
            return false;
        }
        int pullbacks = 0;
        double worst = 0;
        for (int i = endIdx - tenDayWindow + 1; i <= endIdx; i++)
        {
            double change = dailyChange(bars, i);
            if (change < 0)
            {
                pullbacks++;
                worst = Math.min(worst, change);
            }
        }
        if (pullbacks > maxPullbackCount)
        {
            return false;
        }
        return pullbacks == 0 || worst >= -maxPullbackPct / 100.0;
    }

    private double dailyChange(List<StockKline> bars, int idx)
    {
        double close = doubleOf(bars.get(idx).getClosePrice());
        double prev = doubleOf(bars.get(idx - 1).getClosePrice());
        return prev > 0 ? close / prev - 1 : 0;
    }

    /**
     * 日常运行的 K 线起点：最近 dailyLookbackTradeDays 个交易日，再往前取 1 根前收。
     */
    private String dailyStartDate(LocalDate dataDate)
    {
        List<String> dates = stockKlineMapper.selectDistinctTradeDates(
                dataDate.minusDays(30).toString(), dataDate.toString());
        if (dates == null || dates.isEmpty())
        {
            return dataDate.minusDays(30).toString();
        }
        int need = dailyLookbackTradeDays + 1;
        int index = Math.max(0, dates.size() - need);
        return dates.get(index);
    }

    private Set<String> loadObservationCodes()
    {
        Set<String> codes = new LinkedHashSet<>();
        StockGroup group = findGroup(observationGroup);
        if (group == null)
        {
            return codes;
        }
        List<Stock> stocks = stockGroupService.selectStocksByGroupId(group.getId());
        if (stocks != null)
        {
            for (Stock stock : stocks)
            {
                if (stock.getStockCode() != null)
                {
                    codes.add(stock.getStockCode());
                }
            }
        }
        return codes;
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
     * 10日候选池：全量替换规则成员，保留手工成员。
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
        stockGroupService.replaceRuleGroupStocksWithTime(target.getId(), members);
    }

    /**
     * 观察池：累积，只追加新合格成员，不删除已有规则/手工成员。
     */
    private void appendObservationGroup(List<StockGroupMember> members)
    {
        String remark = String.format("从连续上涨10日转入；最近%d日≤%d次回调且单次幅度≤%.1f%%；累积池，手动维护",
                tenDayWindow, maxPullbackCount, maxPullbackPct);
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
        if (!members.isEmpty())
        {
            stockGroupService.appendGroupStocksWithTime(target.getId(), members);
        }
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

    /**
     * 全量覆盖分组：先清空成员，再写入当日结果。
     */
    private void overwriteGroup(String name, String remark, List<String> codes)
    {
        StockGroup target = findGroup(name);
        String[] stockCodes = codes.toArray(new String[0]);
        if (target == null)
        {
            StockGroup group = new StockGroup();
            group.setGroupName(name);
            group.setRemark(remark);
            group.setStockCodes(stockCodes);
            group.setCreateBy("system");
            stockGroupService.insertGroup(group);
        }
        else
        {
            target.setRemark(remark);
            target.setStockCodes(stockCodes);
            target.setUpdateBy("system");
            stockGroupService.updateGroup(target);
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

    private static class PoolResult
    {
        private boolean candidate;
        private boolean qualified;
        private LocalDate entryDate;
        private LocalDate qualifyDate;
    }
}
