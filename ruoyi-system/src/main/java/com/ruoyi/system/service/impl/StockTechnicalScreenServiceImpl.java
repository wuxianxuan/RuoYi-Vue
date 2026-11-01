package com.ruoyi.system.service.impl;

import com.ruoyi.system.domain.stock.Stock;
import com.ruoyi.system.domain.stock.StockGroup;
import com.ruoyi.system.domain.stock.StockKline;
import com.ruoyi.system.domain.stock.StockLimitUpRecord;
import com.ruoyi.system.domain.stock.StockRisingState;
import com.ruoyi.system.mapper.StockKlineMapper;
import com.ruoyi.system.mapper.StockLimitUpRecordMapper;
import com.ruoyi.system.mapper.StockMapper;
import com.ruoyi.system.mapper.StockRisingStateMapper;
import com.ruoyi.system.service.IStockGroupService;
import com.ruoyi.system.service.IStockTechnicalScreenService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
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
 * 口径（与同花顺“数据中心 → 技术选股”的常见口径对齐，参数可配）：
 *   - 连续上涨：最近 N 个交易日，每天“收阳线 或 收盘价高于昨收”；
 *   - 量价齐升：最近 M 个交易日，每天“收阳线 或 收盘价高于昨收”，且成交量高于前一日；
 *   - 默认 N=5、M=3；只扫沪深主板，排除 ST 和 300/301/688/689。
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
    private StockRisingStateMapper stockRisingStateMapper;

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

    @Value("${stock.technical-screen.volume-price-days:3}")
    private int volumePriceDays;

    @Value("${stock.technical-screen.consecutive-group:连续上涨}")
    private String consecutiveGroup;

    @Value("${stock.technical-screen.volume-price-group:量价齐升}")
    private String volumePriceGroup;

    @Value("${stock.technical-screen.watch-group:观察池}")
    private String watchGroup;

    @Value("${stock.technical-screen.watch-consecutive-days:7}")
    private int watchConsecutiveDays;

    @Value("${stock.technical-screen.watch-volume-price-days:5}")
    private int watchVolumePriceDays;

    @Value("${stock.technical-screen.small-pullback-group:连续上涨带小幅回调}")
    private String smallPullbackGroup;

    @Value("${stock.technical-screen.small-pullback-min-days:5}")
    private int smallPullbackMinDays;

    @Value("${stock.technical-screen.small-pullback-max-drop:2.0}")
    private double smallPullbackMaxDrop;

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
        int maxDays = Math.max(Math.max(consecutiveDays, volumePriceDays),
                Math.max(watchConsecutiveDays, watchVolumePriceDays));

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

        String startDate = dataDate.minusDays(45).toString();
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

        Set<String> consecutiveCodes = new LinkedHashSet<>();
        Set<String> volumePriceCodes = new LinkedHashSet<>();
        Set<String> watchCodes = new LinkedHashSet<>();
        Set<String> smallPullbackCodes = new LinkedHashSet<>();
        Set<String> firstSecondCodes = new LinkedHashSet<>();
        List<StockRisingState> smallPullbackStates = new ArrayList<>();        for (Map.Entry<String, List<StockKline>> entry : byCode.entrySet())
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
            if (hasConsecutiveRise(bars, consecutiveDays))
            {
                consecutiveCodes.add(entry.getKey());
            }
            if (hasVolumePriceRise(bars, volumePriceDays))
            {
                volumePriceCodes.add(entry.getKey());
            }
            if (hasConsecutiveRise(bars, watchConsecutiveDays)
                    || hasVolumePriceRise(bars, watchVolumePriceDays))
            {
                watchCodes.add(entry.getKey());
            }
            SmallPullbackRun run = findSmallPullbackRun(bars);
            if (run != null)
            {
                smallPullbackCodes.add(entry.getKey());
                smallPullbackStates.add(toRisingState(entry.getKey(), run));
            }
        }

        overwriteGroup(consecutiveGroup,
                String.format("连续%d日上涨（收阳或收盘高于昨收），每日收盘后更新", consecutiveDays),
                new ArrayList<>(consecutiveCodes));
        overwriteGroup(volumePriceGroup,
                String.format("连续%d日量价齐升（收阳或收盘高于昨收，且成交量放大），每日收盘后更新", volumePriceDays),
                new ArrayList<>(volumePriceCodes));
        overwriteGroup(watchGroup,
                String.format("连续上涨≥%d日 或 量价齐升≥%d日，每日收盘后更新",
                        watchConsecutiveDays, watchVolumePriceDays),
                new ArrayList<>(watchCodes));
        overwriteGroup(smallPullbackGroup,
                String.format("至少%d日，上涨日或回调≤%.1f%%，回调次数按每4日1次控制，每日收盘后更新",
                        smallPullbackMinDays, smallPullbackMaxDrop),
                new ArrayList<>(smallPullbackCodes));

        stockRisingStateMapper.deleteAll();
        if (!smallPullbackStates.isEmpty())
        {
            stockRisingStateMapper.insertBatch(smallPullbackStates);
        }

        // 当日首板/二板：直接读财联社涨停记录，只保留 1 板/2 板
        List<StockLimitUpRecord> limitUpRecords = stockLimitUpRecordMapper.selectByTradeDate(dataDate.toString());
        if (limitUpRecords != null)
        {
            for (StockLimitUpRecord record : limitUpRecords)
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
        }
        overwriteGroup(firstSecondGroup,
                "当日首板/二板（剔除 ST、创业板、科创板），每日收盘后更新",
                new ArrayList<>(firstSecondCodes));

        log.info("技术选股分组完成：数据日={}，连续上涨 {} 只，量价齐升 {} 只，观察池 {} 只，连续上涨带小幅回调 {} 只，首板二板 {} 只（候选 {} 只）",
                dataDate, consecutiveCodes.size(), volumePriceCodes.size(), watchCodes.size(),
                smallPullbackCodes.size(), firstSecondCodes.size(), codes.size());
    }

    /**
     * 找出最近一段“连续上涨 + 小幅回调”的走势。
     *
     * 回调预算：每 4 个交易日最多 1 次；前 4 天最多 1 次，前 8 天最多 2 次，以此类推。
     */
    private SmallPullbackRun findSmallPullbackRun(List<StockKline> bars)
    {
        int n = bars.size();
        if (n < smallPullbackMinDays + 1)
        {
            return null;
        }
        int start = n;
        for (int i = n - 1; i >= 1; i--)
        {
            double chg = pctChange(bars.get(i), bars.get(i - 1));
            if (chg > 0 || -chg <= smallPullbackMaxDrop)
            {
                start = i - 1;
            }
            else
            {
                break;
            }
        }
        int maxLen = n - start;
        if (maxLen < smallPullbackMinDays)
        {
            return null;
        }

        for (int len = maxLen; len >= smallPullbackMinDays; len--)
        {
            int from = n - len;
            int pullbacks = 0;
            int first4Pullbacks = 0;
            for (int i = from + 1; i < n; i++)
            {
                double chg = pctChange(bars.get(i), bars.get(i - 1));
                if (chg <= 0)
                {
                    pullbacks++;
                    if (i - from <= 4)
                    {
                        first4Pullbacks++;
                    }
                }
            }
            if (pullbacks > len / 4)
            {
                continue;
            }
            if (len >= 4 && first4Pullbacks > 1)
            {
                continue;
            }

            double high = -Double.MAX_VALUE;
            double low = Double.MAX_VALUE;
            int highIdx = from;
            int lowIdx = from;
            for (int i = from; i < n; i++)
            {
                double close = bars.get(i).getClosePrice().doubleValue();
                if (close > high)
                {
                    high = close;
                    highIdx = i;
                }
                if (close < low)
                {
                    low = close;
                    lowIdx = i;
                }
            }
            SmallPullbackRun run = new SmallPullbackRun();
            run.length = len;
            run.high = high;
            run.low = low;
            run.highDate = toDateString(bars.get(highIdx));
            run.lowDate = toDateString(bars.get(lowIdx));
            run.enterDate = toDateString(bars.get(from));
            run.stop = low * 0.98;
            return run;
        }
        return null;
    }

    private StockRisingState toRisingState(String code, SmallPullbackRun run)
    {
        StockRisingState state = new StockRisingState();
        state.setStockCode(code);
        state.setStatus("上升");
        state.setHighPrice(run.high);
        state.setHighDate(run.highDate);
        state.setLowPrice(run.low);
        state.setLowDate(run.lowDate);
        state.setEnterDate(run.enterDate);
        state.setStopPrice(run.stop);
        return state;
    }

    private double pctChange(StockKline current, StockKline prev)
    {
        double prevClose = prev.getClosePrice().doubleValue();
        if (prevClose <= 0)
        {
            return 0;
        }
        return (current.getClosePrice().doubleValue() / prevClose - 1) * 100;
    }

    private String toDateString(StockKline bar)
    {
        return new java.sql.Date(bar.getTradeTime().getTime()).toLocalDate().toString();
    }

    private static class SmallPullbackRun
    {
        private int length;
        private double high;
        private double low;
        private String highDate;
        private String lowDate;
        private String enterDate;
        private double stop;
    }

    /**
     * 最近 n 个交易日，每天“收阳线 或 收盘价高于昨收”。
     */
    private boolean hasConsecutiveRise(List<StockKline> bars, int n)
    {
        if (n <= 0 || bars.size() < n + 1)
        {
            return false;
        }
        int start = bars.size() - n;
        for (int i = start; i < bars.size(); i++)
        {
            if (!isRise(bars.get(i), bars.get(i - 1)))
            {
                return false;
            }
        }
        return true;
    }

    /**
     * 最近 n 个交易日，每天都满足“上涨 + 成交量高于前一日”。
     */
    private boolean hasVolumePriceRise(List<StockKline> bars, int n)
    {
        if (n <= 0 || bars.size() < n + 1)
        {
            return false;
        }
        int start = bars.size() - n;
        for (int i = start; i < bars.size(); i++)
        {
            StockKline bar = bars.get(i);
            StockKline prev = bars.get(i - 1);
            if (!isRise(bar, prev) || !isVolumeUp(bar, prev))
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

    private boolean isVolumeUp(StockKline bar, StockKline prev)
    {
        return bar.getVolume() != null && prev.getVolume() != null
                && bar.getVolume() > prev.getVolume();
    }

    private LocalDate toLocalDate(StockKline kline)
    {
        return new java.sql.Date(kline.getTradeTime().getTime()).toLocalDate();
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

    private void overwriteGroup(String name, String remark, List<String> codes)
    {
        StockGroup query = new StockGroup();
        query.setGroupName(name);
        List<StockGroup> groups = stockGroupService.selectGroupList(query);
        StockGroup target = null;
        if (groups != null)
        {
            for (StockGroup group : groups)
            {
                if (name.equals(group.getGroupName()))
                {
                    target = group;
                    break;
                }
            }
        }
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
}
