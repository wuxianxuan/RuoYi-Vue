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
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 技术选股固定分组。
 *
 * 口径：
 *   - 连续上涨：最近 N 个交易日，每天“收阳线 或 收盘价高于昨收”，每日全量覆盖；
 *   - 观察池：以「连续上涨」为入池信号，每日从 lookback 个日历日前开始重放：
 *       阶段高点 = 入池以来最高收盘价；
 *       ATR20 回撤 = (阶段高点 - 当日收盘) / ATR20；
 *       回撤 > 2 或连续 20 个交易日不创新高 → 出池；
 *       不设冷却期，出池后再次满足连续上涨即可重新入池；
 *   - 首板二板：当日涨停记录中只留 1 板/2 板；
 *   - 默认 N=5；只扫沪深主板，排除 ST 和 300/301/688/689。
 */
@Service
public class StockTechnicalScreenServiceImpl implements IStockTechnicalScreenService
{
    private static final Logger log = LoggerFactory.getLogger(StockTechnicalScreenServiceImpl.class);

    private static final Pattern BOARD_PATTERN = Pattern.compile("(\\d+)板$");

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

    @Value("${stock.technical-screen.consecutive-group:连续上涨}")
    private String consecutiveGroup;

    /** 观察池分组名 */
    @Value("${stock.technical-screen.observation-group:观察池}")
    private String observationGroup;

    /** 观察池重放回看日历天数（需覆盖 ATR20 预热与波段历史） */
    @Value("${stock.technical-screen.observation-lookback-days:120}")
    private int observationLookbackDays;

    /** 观察池 ATR 周期 */
    @Value("${stock.technical-screen.observation-atr-period:20}")
    private int observationAtrPeriod;

    /** 观察池回撤出池阈值（ATR 倍数） */
    @Value("${stock.technical-screen.observation-delete-atr:2.0}")
    private double observationDeleteAtr;

    /** 观察池时间止损：连续多少个交易日不创新高移出（<=0 关闭） */
    @Value("${stock.technical-screen.observation-max-days-without-high:20}")
    private int observationMaxDaysWithoutHigh;

    @Value("${stock.technical-screen.first-second-group:首板二板}")
    private String firstSecondGroup;

    @Override
    public void screen()
    {
        screen(LocalDate.now());
    }

    @Override
    public void screen(LocalDate asOf)
    {
        // 以最近一个有日K的交易日为数据日；周末/节假日手动执行也不会取空
        LocalDate requestDate = asOf == null ? LocalDate.now() : asOf;
        String maxTradeDate = stockKlineMapper.selectMaxTradeDateBefore(requestDate.plusDays(1).toString());
        if (maxTradeDate == null || maxTradeDate.isEmpty())
        {
            log.warn("技术选股分组：没有可用的日K数据，跳过");
            return;
        }
        LocalDate dataDate = LocalDate.parse(maxTradeDate);
        int maxDays = consecutiveDays;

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
        Set<String> candidateCodes = new LinkedHashSet<>(codes);

        // 观察池要重放 lookback 天，连涨本身只需要最近 6 根
        String startDate = dataDate.minusDays(observationLookbackDays).toString();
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

        // 一次性取回看窗口的涨停记录：既用于当日连涨剔除，也用于观察池历史重放
        List<StockLimitUpRecord> limitUpRecords = stockLimitUpRecordMapper.selectByTradeDateRange(
                startDate, dataDate.toString());
        Map<LocalDate, Set<String>> limitUpByDate = new HashMap<>();
        List<StockLimitUpRecord> todayLimitUpRecords = new ArrayList<>();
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
                if (dataDate.equals(recordDate))
                {
                    todayLimitUpRecords.add(record);
                }
            }
        }
        Set<String> todayLimitUpCodes = limitUpByDate.getOrDefault(dataDate, Collections.emptySet());

        Set<String> consecutiveCodes = new LinkedHashSet<>();
        List<StockGroupMember> observationMembers = new ArrayList<>();
        for (Map.Entry<String, List<StockKline>> entry : byCode.entrySet())
        {
            List<StockKline> bars = entry.getValue();
            bars.sort(Comparator.comparing(StockKline::getTradeTime));
            if (bars.size() <= maxDays)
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

            // 连续上涨：当日结果
            if (!todayLimitUpCodes.contains(code)
                    && hasConsecutiveRise(bars, bars.size() - 1, consecutiveDays))
            {
                consecutiveCodes.add(code);
            }

            // 观察池：从回看起点逐日重放，判断当日是否仍在池
            ObservationState state = runObservationState(code, bars, limitUpByDate);
            if (state.inPool)
            {
                StockGroupMember member = new StockGroupMember();
                member.setStockCode(code);
                member.setCreateTime(java.sql.Date.valueOf(state.enterDate));
                observationMembers.add(member);
            }
        }

        // 连续上涨：每日全量覆盖（清空后写入当日结果）
        overwriteGroup(consecutiveGroup,
                String.format("连续%d日上涨（收阳或收盘高于昨收），每日收盘后更新", consecutiveDays),
                new ArrayList<>(consecutiveCodes));

        // 观察池：连涨入池 + ATR 回撤/时间止损出池；入池时间 = 首次连涨入池日
        overwriteObservationGroup(observationMembers);

        // 当日首板/二板：只保留 1 板/2 板
        Set<String> firstSecondCodes = new LinkedHashSet<>();
        for (StockLimitUpRecord record : todayLimitUpRecords)
        {
            String code = record.getSecuCode();
            if (code == null || !candidateCodes.contains(code))
            {
                continue;
            }
            if (excludeSt && record.getSecuName() != null
                    && record.getSecuName().toUpperCase().contains("ST"))
            {
                continue;
            }
            if (hasPrefix(code, prefixes))
            {
                continue;
            }
            int board = boardOf(record.getUpNum());
            if (board == 1 || board == 2)
            {
                firstSecondCodes.add(code);
            }
        }
        overwriteGroup(firstSecondGroup,
                "当日首板/二板（剔除 ST、创业板、科创板），每日收盘后更新",
                new ArrayList<>(firstSecondCodes));

        log.info("技术选股分组完成：数据日={}，连续上涨 {} 只，观察池 {} 只（ATR{}回撤>{} 或 {}日不创新高出池），首板二板 {} 只，剔除当日涨停 {} 只（候选 {} 只）",
                dataDate, consecutiveCodes.size(), observationMembers.size(),
                observationAtrPeriod, observationDeleteAtr, observationMaxDaysWithoutHigh,
                firstSecondCodes.size(), todayLimitUpCodes.size(), codes.size());
    }

    /**
     * 观察池全量覆盖：成员与入池时间一起写，入池时间取状态机算出的首次连涨入池日。
     */
    private void overwriteObservationGroup(List<StockGroupMember> members)
    {
        String remark = String.format("连续上涨入池；ATR%d回撤>%.1f或%d个交易日不创新高出池（每日全量重算）",
                observationAtrPeriod, observationDeleteAtr, observationMaxDaysWithoutHigh);
        StockGroup target = findGroup(observationGroup);
        if (target == null)
        {
            target = new StockGroup();
            target.setGroupName(observationGroup);
            target.setRemark(remark);
            target.setCreateBy("system");
            // 先建空分组，再按成员各自的入池时间写入
            stockGroupService.insertGroup(target);
        }
        else
        {
            target.setRemark(remark);
            target.setUpdateBy("system");
            // stockCodes=null：只更新分组元数据，成员由下面按时间重建
            stockGroupService.updateGroup(target);
        }
        stockGroupService.replaceRuleGroupStocksWithTime(target.getId(), members);
        log.info("观察池覆盖 {} 只（入池时间=首次连涨入池日）", members.size());
    }

    /**
     * 观察池状态机：连涨入池，ATR20 回撤 > 2 或 20 个交易日不创新高出池。
     * 无冷却期，出池后再次满足连涨即可重新入池。
     */
    private ObservationState runObservationState(String code, List<StockKline> bars,
                                                 Map<LocalDate, Set<String>> limitUpByDate)
    {
        ObservationState st = new ObservationState();
        int n = bars.size();
        if (n < observationAtrPeriod)
        {
            // ATR20 预热都不够，无法判断
            return st;
        }
        for (int i = 0; i < n; i++)
        {
            LocalDate barDate = toLocalDate(bars.get(i));
            double close = doubleOf(bars.get(i).getClosePrice());
            if (close <= 0)
            {
                continue;
            }
            if (!st.inPool)
            {
                // 需要 5 根连涨 + 前收，且 ATR20 预热完成
                if (i < consecutiveDays || i + 1 < observationAtrPeriod)
                {
                    continue;
                }
                if (limitUpByDate.getOrDefault(barDate, Collections.emptySet()).contains(code))
                {
                    continue;
                }
                if (!hasConsecutiveRise(bars, i, consecutiveDays))
                {
                    continue;
                }
                st.inPool = true;
                // 入池当天收盘作为阶段高点起点；之后只有收盘更高才抬高
                st.highPrice = close;
                st.highIdx = i;
                st.enterDate = barDate;
            }
            else
            {
                if (close > st.highPrice)
                {
                    // 创新高：抬高阶段高点，时间止损重新计时
                    st.highPrice = close;
                    st.highIdx = i;
                    continue;
                }
                // 时间止损先判：连续 N 日不创新高
                if (observationMaxDaysWithoutHigh > 0
                        && i - st.highIdx >= observationMaxDaysWithoutHigh)
                {
                    st.inPool = false;
                    continue;
                }
                double atr = atr(bars, i, observationAtrPeriod);
                double pullback = atr > 0 ? (st.highPrice - close) / atr : 0;
                if (pullback > observationDeleteAtr)
                {
                    st.inPool = false;
                }
            }
        }
        return st;
    }

    /**
     * 最近 n 个交易日，每天“收阳线 或 收盘价高于昨收”。
     */
    private boolean hasConsecutiveRise(List<StockKline> bars, int endIdx, int n)
    {
        if (n <= 0 || endIdx < n)
        {
            return false;
        }
        for (int i = endIdx - n + 1; i <= endIdx; i++)
        {
            if (!isRise(bars.get(i), bars.get(i - 1)))
            {
                return false;
            }
        }
        return true;
    }

    private boolean isRise(StockKline bar, StockKline prev)
    {
        if (bar.getClosePrice() == null || prev.getClosePrice() == null)
        {
            return false;
        }
        boolean yang = bar.getOpenPrice() != null
                && bar.getClosePrice().compareTo(bar.getOpenPrice()) > 0;
        boolean abovePrev = bar.getClosePrice().compareTo(prev.getClosePrice()) > 0;
        return yang || abovePrev;
    }

    /**
     * ATR（平均真实波幅），简单平均最近 period 根 TR，含当前 bar。
     */
    private double atr(List<StockKline> bars, int idx, int period)
    {
        int from = Math.max(1, idx - period + 1);
        double sum = 0;
        int count = 0;
        for (int i = from; i <= idx; i++)
        {
            double high = doubleOf(bars.get(i).getHighPrice());
            double low = doubleOf(bars.get(i).getLowPrice());
            double prevClose = doubleOf(bars.get(i - 1).getClosePrice());
            if (high <= 0 || low <= 0 || prevClose <= 0)
            {
                continue;
            }
            double tr = Math.max(high - low,
                    Math.max(Math.abs(high - prevClose), Math.abs(low - prevClose)));
            sum += tr;
            count++;
        }
        return count > 0 ? sum / count : 0;
    }

    private double doubleOf(BigDecimal value)
    {
        return value == null ? 0 : value.doubleValue();
    }

    private LocalDate toLocalDate(StockKline kline)
    {
        return new java.sql.Date(kline.getTradeTime().getTime()).toLocalDate();
    }

    private LocalDate toLocalDate(java.util.Date date)
    {
        return new java.sql.Date(date.getTime()).toLocalDate();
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
     * 解析连板数：空=首板，2天2板=2，6天3板=3。
     */
    private int boardOf(String upNum)
    {
        if (upNum == null || upNum.trim().isEmpty())
        {
            return 1;
        }
        Matcher matcher = BOARD_PATTERN.matcher(upNum.trim());
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : 0;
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

    private static class ObservationState
    {
        private boolean inPool;
        private double highPrice;
        private int highIdx;
        /** 本次入池日（出池后重新入池会更新） */
        private LocalDate enterDate;
    }
}
