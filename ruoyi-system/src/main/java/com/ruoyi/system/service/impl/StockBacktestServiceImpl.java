package com.ruoyi.system.service.impl;

import com.ruoyi.system.domain.stock.Stock;
import com.ruoyi.system.domain.stock.StockBacktestSummary;
import com.ruoyi.system.domain.stock.StockBacktestTrade;
import com.ruoyi.system.domain.stock.StockKline;
import com.ruoyi.system.mapper.StockKlineMapper;
import com.ruoyi.system.mapper.StockMapper;
import com.ruoyi.system.service.IStockBacktestService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 回测引擎（P4）。
 *
 * 信号：9天趋势上涨（与任务5同口径：9日涨多跌少 + 累计涨幅≥阈值 + 单日跌幅≤阈值 + 3节点递增）。
 * 撮合：信号日 T 收盘确认 → T+1 开盘买入（涨停放弃）→ 持有期按收盘判定离场 → 次日开盘卖出。
 * 约束：T+1（买入次日才能卖）、买入侧涨停封板、佣金/印花税/滑点。
 * 简化：卖出侧未建模跌停封板（假定次日开盘可成交）。
 */
@Service
public class StockBacktestServiceImpl implements IStockBacktestService
{
    private static final Logger log = LoggerFactory.getLogger(StockBacktestServiceImpl.class);

    @Autowired
    private StockMapper stockMapper;

    @Autowired
    private StockKlineMapper stockKlineMapper;

    @Value("${stock.technical-screen.markets:SH,SZ}")
    private String markets;

    @Value("${stock.technical-screen.exclude-code-prefixes:300,301,688,689}")
    private String excludeCodePrefixes;

    @Value("${stock.technical-screen.trend-window-days:9}")
    private int trendWindowDays;

    @Value("${stock.technical-screen.trend-gain-threshold:15.0}")
    private double trendGainThreshold;

    @Value("${stock.technical-screen.trend-drop-threshold:5.0}")
    private double trendDropThreshold;

    @Value("${stock.backtest.commission-rate:0.0003}")
    private double commissionRate;

    @Value("${stock.backtest.stamp-tax-rate:0.0005}")
    private double stampTaxRate;

    @Value("${stock.backtest.slippage-rate:0.001}")
    private double slippageRate;

    @Value("${stock.backtest.time-stop-days:10}")
    private int timeStopDays;

    @Value("${stock.backtest.max-holding-days:20}")
    private int maxHoldingDays;

    @Override
    public StockBacktestSummary run(LocalDate start, LocalDate end)
    {
        List<String> dayStrs = stockKlineMapper.selectDistinctTradeDates(start.toString(), end.toString());
        List<LocalDate> days = new ArrayList<>();
        for (String s : dayStrs)
        {
            days.add(LocalDate.parse(s));
        }
        if (days.size() < trendWindowDays + 2)
        {
            log.warn("回测：区间 {} ~ {} 交易日不足，跳过", start, end);
            return null;
        }

        // 加载候选股票 + K线（往前多取 40 天以算 MA/信号）
        List<Stock> stocks = stockMapper.selectStocksByMarkets(parseList(markets));
        List<String> prefixes = parseList(excludeCodePrefixes);
        List<String> codes = new ArrayList<>();
        Map<String, String> codeToName = new HashMap<>();
        for (Stock s : stocks)
        {
            if (s.getStockCode() == null || s.getStockCode().isEmpty()) continue;
            if (s.getStockName() != null && s.getStockName().toUpperCase().contains("ST")) continue;
            if (hasPrefix(s.getStockCode(), prefixes)) continue;
            codes.add(s.getStockCode());
            codeToName.put(s.getStockCode(), s.getStockName() == null ? "" : s.getStockName());
        }

        List<StockKline> klines = stockKlineMapper.selectKlineByCodesAndDays(
                codes, "D", start.minusDays(40).toString(), end.toString());
        Map<String, List<StockKline>> byCode = new HashMap<>();
        if (klines != null)
        {
            for (StockKline k : klines)
            {
                if (k.getStockCode() != null && k.getClosePrice() != null && k.getTradeTime() != null)
                {
                    byCode.computeIfAbsent(k.getStockCode(), x -> new ArrayList<>()).add(k);
                }
            }
        }
        for (List<StockKline> bars : byCode.values())
        {
            bars.sort(Comparator.comparing(StockKline::getTradeTime));
        }

        int signalCount = 0;
        List<StockBacktestTrade> trades = new ArrayList<>();

        for (int i = trendWindowDays; i < days.size() - 1; i++)
        {
            LocalDate signalDate = days.get(i);
            for (Map.Entry<String, List<StockKline>> e : byCode.entrySet())
            {
                String code = e.getKey();
                List<StockKline> bars = e.getValue();
                int si = indexOf(bars, signalDate);
                if (si < trendWindowDays) continue;
                if (!matchesNineTrend(bars, si)) continue;
                signalCount++;

                StockBacktestTrade t = simulateTrade(code, codeToName.getOrDefault(code, ""),
                        bars, si, days, i);
                if (t != null)
                {
                    trades.add(t);
                }
            }
        }

        return summarize(start, end, signalCount, trades);
    }

    /** 单笔模拟：T+1 开盘买入 → 持有期按收盘判定离场 → 次日开盘卖出 */
    private StockBacktestTrade simulateTrade(String code, String name, List<StockKline> bars,
                                             int si, List<LocalDate> days, int signalIdx)
    {
        if (signalIdx + 1 >= days.size())
        {
            return null;
        }
        LocalDate entryDate = days.get(signalIdx + 1);
        int ei = indexOf(bars, entryDate);
        if (ei < 0)
        {
            return null; // T+1 停牌
        }
        StockKline entryBar = bars.get(ei);
        double entryOpen = nvl(entryBar.getOpenPrice());
        if (entryOpen <= 0 || ei == 0)
        {
            return null;
        }
        double prevClose = nvl(bars.get(ei - 1).getClosePrice());
        if (prevClose <= 0)
        {
            return null;
        }
        // 买入侧涨停封板：T+1 开盘涨停则放弃
        if (entryOpen / prevClose - 1 >= 0.098)
        {
            return null;
        }

        // 初始止损 = min(信号日最低×0.99, 信号日MA10×0.98)
        StockKline sigBar = bars.get(si);
        double stopLoss = Math.min(nvl(sigBar.getLowPrice()) * 0.99, ma(bars, si, 10) * 0.98);
        double entryPrice = entryOpen * (1 + commissionRate + slippageRate);
        double r1 = entryPrice - stopLoss;
        if (r1 <= 0)
        {
            return null; // 止损价无效
        }

        double cost = entryPrice;
        double highestClose = entryPrice;
        int daysSinceHigh = 0;

        for (int j = ei; j < bars.size(); j++)
        {
            StockKline b = bars.get(j);
            double close = nvl(b.getClosePrice());
            if (close <= 0)
            {
                continue;
            }
            int holdDays = j - ei;

            // 未创新高计数
            if (close > highestClose)
            {
                highestClose = close;
                daysSinceHigh = 0;
            }
            else
            {
                daysSinceHigh++;
            }

            double floatR = (close - cost) / r1;
            // 止损只上移：浮盈≥1R 抬到成本，≥2R 抬到 max(成本, MA10)
            if (floatR >= 1.0)
            {
                stopLoss = Math.max(stopLoss, cost);
            }
            if (floatR >= 2.0)
            {
                stopLoss = Math.max(stopLoss, ma(bars, j, 10));
            }

            String rule = null;
            if (close < stopLoss)
            {
                rule = "STOP";
            }
            else if (close < ma(bars, j, 10) && ma(bars, j, 5) < ma(bars, j, 10))
            {
                rule = "TREND";
            }
            else if (holdDays >= timeStopDays && daysSinceHigh >= timeStopDays)
            {
                rule = "TIME";
            }
            else if (holdDays >= maxHoldingDays)
            {
                rule = "MAXDAYS";
            }

            if (rule != null)
            {
                double exitPrice;
                LocalDate exitDate;
                if (j + 1 < bars.size())
                {
                    exitDate = toLocalDate(bars.get(j + 1).getTradeTime());
                    exitPrice = nvl(bars.get(j + 1).getOpenPrice());
                }
                else
                {
                    exitDate = toLocalDate(b.getTradeTime());
                    exitPrice = close;
                }
                exitPrice = exitPrice * (1 - commissionRate - stampTaxRate - slippageRate);

                StockBacktestTrade t = new StockBacktestTrade();
                t.setStockCode(code);
                t.setStockName(name);
                t.setSignalDate(toLocalDate(sigBar.getTradeTime()));
                t.setEntryDate(entryDate);
                t.setEntryPrice(round2(entryPrice));
                t.setExitDate(exitDate);
                t.setExitPrice(round2(exitPrice));
                t.setR(round4((exitPrice - entryPrice) / r1));
                t.setExitRule(rule);
                return t;
            }
        }
        // 数据末尾仍未离场：按最后一根收盘价平仓
        StockKline last = bars.get(bars.size() - 1);
        double exitPrice = nvl(last.getClosePrice()) * (1 - commissionRate - stampTaxRate - slippageRate);
        StockBacktestTrade t = new StockBacktestTrade();
        t.setStockCode(code);
        t.setStockName(name);
        t.setSignalDate(toLocalDate(sigBar.getTradeTime()));
        t.setEntryDate(entryDate);
        t.setEntryPrice(round2(entryPrice));
        t.setExitDate(toLocalDate(last.getTradeTime()));
        t.setExitPrice(round2(exitPrice));
        t.setR(round4((exitPrice - entryPrice) / r1));
        t.setExitRule("MAXDAYS");
        return t;
    }

    private StockBacktestSummary summarize(LocalDate start, LocalDate end, int signalCount,
                                           List<StockBacktestTrade> trades)
    {
        StockBacktestSummary s = new StockBacktestSummary();
        s.setSignal("9天趋势上涨");
        s.setStart(start);
        s.setEnd(end);
        s.setSignalCount(signalCount);
        s.setTradeCount(trades.size());

        int win = 0;
        double sumWin = 0, sumLoss = 0;
        double maxLoss = 0;
        for (StockBacktestTrade t : trades)
        {
            if (t.getR() >= 0)
            {
                win++;
                sumWin += t.getR();
            }
            else
            {
                sumLoss += t.getR();
                maxLoss = Math.min(maxLoss, t.getR());
            }
        }
        int loss = trades.size() - win;
        s.setWinCount(win);
        s.setLossCount(loss);
        s.setWinRate(trades.isEmpty() ? 0 : round4((double) win / trades.size()));
        s.setAvgWinR(win == 0 ? 0 : round4(sumWin / win));
        s.setAvgLossR(loss == 0 ? 0 : round4(sumLoss / loss));
        s.setProfitLossRatio(s.getAvgLossR() == 0 ? 0 : round4(s.getAvgWinR() / Math.abs(s.getAvgLossR())));
        s.setExpectancy(round4(s.getWinRate() * s.getAvgWinR() - (1 - s.getWinRate()) * Math.abs(s.getAvgLossR())));
        s.setMaxSingleLossR(round4(maxLoss));

        // 明细最多 200 条
        if (trades.size() > 200)
        {
            s.setTrades(new ArrayList<>(trades.subList(0, 200)));
        }
        else
        {
            s.setTrades(trades);
        }
        log.info("回测完成：{} ~ {}，信号 {} 笔，成交 {} 笔，胜率 {}%，盈亏比 {}，期望值 {}R",
                start, end, signalCount, trades.size(), s.getWinRate() * 100, s.getProfitLossRatio(), s.getExpectancy());
        return s;
    }

    /** 9天趋势上涨（与任务5同口径） */
    private boolean matchesNineTrend(List<StockKline> bars, int endIdx)
    {
        int days = trendWindowDays > 0 ? trendWindowDays : 9;
        if (endIdx < days) return false;
        int startIdx = endIdx - days;
        double gainThreshold = trendGainThreshold / 100.0;
        double dropThreshold = trendDropThreshold / 100.0;

        int up = 0, down = 0;
        double worst = 0;
        for (int i = startIdx + 1; i <= endIdx; i++)
        {
            double prevClose = nvl(bars.get(i - 1).getClosePrice());
            double curClose = nvl(bars.get(i).getClosePrice());
            if (prevClose <= 0) continue;
            double change = curClose / prevClose - 1;
            if (change > 0) up++;
            else if (change < 0)
            {
                down++;
                worst = Math.min(worst, change);
            }
        }
        if (up <= down) return false;

        double firstClose = nvl(bars.get(startIdx).getClosePrice());
        double lastClose = nvl(bars.get(endIdx).getClosePrice());
        if (firstClose <= 0) return false;
        if (lastClose / firstClose - 1 < gainThreshold) return false;
        if (worst < -dropThreshold) return false;

        int third = days / 3;
        double node1 = avgClose(bars, startIdx + 1, third);
        double node2 = avgClose(bars, startIdx + 1 + third, third);
        double node3 = avgClose(bars, startIdx + 1 + third * 2, third);
        return node1 < node2 && node2 < node3;
    }

    private double ma(List<StockKline> bars, int endIdx, int n)
    {
        int from = endIdx - n + 1;
        if (from < 0) from = 0;
        double sum = 0;
        int cnt = 0;
        for (int i = from; i <= endIdx; i++)
        {
            double c = nvl(bars.get(i).getClosePrice());
            if (c > 0)
            {
                sum += c;
                cnt++;
            }
        }
        return cnt > 0 ? sum / cnt : 0;
    }

    private double avgClose(List<StockKline> bars, int from, int count)
    {
        double sum = 0;
        int n = 0;
        for (int i = from; i < from + count && i < bars.size(); i++)
        {
            double c = nvl(bars.get(i).getClosePrice());
            if (c > 0)
            {
                sum += c;
                n++;
            }
        }
        return n > 0 ? sum / n : 0;
    }

    private int indexOf(List<StockKline> bars, LocalDate date)
    {
        for (int i = bars.size() - 1; i >= 0; i--)
        {
            if (toLocalDate(bars.get(i).getTradeTime()).equals(date))
            {
                return i;
            }
        }
        return -1;
    }

    private LocalDate toLocalDate(java.util.Date date)
    {
        return new java.sql.Date(date.getTime()).toLocalDate();
    }

    private double nvl(java.math.BigDecimal v)
    {
        return v == null ? 0 : v.doubleValue();
    }

    private double round2(double v)
    {
        return Math.round(v * 100.0) / 100.0;
    }

    private double round4(double v)
    {
        return Math.round(v * 10000.0) / 10000.0;
    }

    private List<String> parseList(String raw)
    {
        List<String> result = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return result;
        for (String part : raw.split(","))
        {
            String v = part.trim();
            if (!v.isEmpty()) result.add(v);
        }
        return result;
    }

    private boolean hasPrefix(String code, List<String> prefixes)
    {
        for (String p : prefixes)
        {
            if (code.startsWith(p)) return true;
        }
        return false;
    }
}
