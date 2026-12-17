package com.ruoyi.system.service.impl;

import com.ruoyi.system.domain.stock.Stock;
import com.ruoyi.system.domain.stock.StockKline;
import com.ruoyi.system.domain.stock.StockTrendHit;
import com.ruoyi.system.mapper.StockKlineMapper;
import com.ruoyi.system.mapper.StockMapper;
import com.ruoyi.system.service.IStockTrendService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 趋势选股 Service 实现。
 */
@Service
public class StockTrendServiceImpl implements IStockTrendService
{
    @Autowired
    private StockMapper stockMapper;

    @Autowired
    private StockKlineMapper stockKlineMapper;

    @Override
    public List<StockTrendHit> listContinuousUp(int days)
    {
        int d = days <= 0 ? 9 : days;
        List<String> dates = recentDates(d + 1);
        if (dates == null || dates.size() < d + 1)
        {
            return Collections.emptyList();
        }
        List<Stock> stocks = universe();
        Map<String, Map<String, Double>> closes = loadCloses(stocks, dates);
        List<StockTrendHit> hits = new ArrayList<>();
        for (Stock s : stocks)
        {
            Map<String, Double> m = closes.get(s.getStockCode());
            if (m == null)
            {
                continue;
            }
            boolean ok = true;
            for (int i = 1; i <= d; i++)
            {
                Double prev = m.get(dates.get(i - 1));
                Double cur = m.get(dates.get(i));
                if (prev == null || cur == null || prev <= 0 || cur <= prev)
                {
                    ok = false;
                    break;
                }
            }
            if (!ok)
            {
                continue;
            }
            double first = m.get(dates.get(0));
            double last = m.get(dates.get(d));
            BigDecimal gain = first > 0
                    ? BigDecimal.valueOf((last / first - 1) * 100).setScale(4, RoundingMode.HALF_UP)
                    : null;
            StockTrendHit h = base(s);
            h.setDays(d);
            h.setTotalGain(gain);
            hits.add(h);
        }
        hits.sort((a, b) -> {
            BigDecimal ga = a.getTotalGain() == null ? BigDecimal.ZERO : a.getTotalGain();
            BigDecimal gb = b.getTotalGain() == null ? BigDecimal.ZERO : b.getTotalGain();
            return gb.compareTo(ga);
        });
        return hits;
    }

    @Override
    public List<StockTrendHit> listRisingNodes(int days, int group, int deviation)
    {
        int x = days <= 0 ? 30 : days;
        int y = group <= 0 ? 3 : group;
        int z = Math.max(deviation, 0);
        if (x < y * 2)
        {
            return Collections.emptyList();
        }
        List<String> dates = recentDates(x);
        if (dates == null || dates.size() < y * 2)
        {
            return Collections.emptyList();
        }
        List<Stock> stocks = universe();
        Map<String, Map<String, Double>> closes = loadCloses(stocks, dates);
        List<StockTrendHit> hits = new ArrayList<>();
        for (Stock s : stocks)
        {
            Map<String, Double> m = closes.get(s.getStockCode());
            if (m == null)
            {
                continue;
            }
            // 需要窗口内每个交易日都有K线，停牌/缺数据的跳过
            boolean complete = true;
            for (String date : dates)
            {
                if (!m.containsKey(date))
                {
                    complete = false;
                    break;
                }
            }
            if (!complete)
            {
                continue;
            }
            int n = dates.size();
            int useBars = (n / y) * y;
            if (useBars < y * 2)
            {
                continue;
            }
            int offset = n - useBars; // 丢弃最旧的零头，保证最近的数据成组
            List<BigDecimal> nodes = new ArrayList<>();
            for (int gi = 0; gi < useBars; gi += y)
            {
                double sum = 0;
                for (int k = 0; k < y; k++)
                {
                    sum += m.get(dates.get(offset + gi + k));
                }
                nodes.add(BigDecimal.valueOf(sum / y).setScale(4, RoundingMode.HALF_UP));
            }
            int dev = 0;
            for (int i = 1; i < nodes.size(); i++)
            {
                if (nodes.get(i).compareTo(nodes.get(i - 1)) <= 0)
                {
                    dev++;
                }
            }
            if (dev > z)
            {
                continue;
            }
            StockTrendHit h = base(s);
            h.setNodeCount(nodes.size());
            h.setDeviations(dev);
            h.setNodes(nodes);
            hits.add(h);
        }
        hits.sort((a, b) -> Integer.compare(a.getDeviations(), b.getDeviations()));
        return hits;
    }

    private StockTrendHit base(Stock s)
    {
        StockTrendHit h = new StockTrendHit();
        h.setStockCode(s.getStockCode());
        h.setStockName(s.getStockName());
        h.setCurrentPrice(s.getCurrentPrice());
        h.setChangeRate(s.getChangeRate());
        return h;
    }

    /** 最近 need 个交易日（升序，最多返回 need 个） */
    private List<String> recentDates(int need)
    {
        String latest = stockKlineMapper.selectMaxTradeDateBefore(LocalDate.now().plusDays(1).toString());
        if (latest == null)
        {
            return null;
        }
        LocalDate end = LocalDate.parse(latest);
        LocalDate start = end.minusDays(need * 2L + 20);
        List<String> all = stockKlineMapper.selectDistinctTradeDates(start.toString(), end.toString());
        if (all == null || all.isEmpty())
        {
            return null;
        }
        if (all.size() > need)
        {
            all = new ArrayList<>(all.subList(all.size() - need, all.size()));
        }
        return all;
    }

    /** 股票池：沪深，剔除 ST */
    private List<Stock> universe()
    {
        List<Stock> list = stockMapper.selectStocksByMarkets(Arrays.asList("SH", "SZ"));
        List<Stock> out = new ArrayList<>();
        if (list != null)
        {
            for (Stock s : list)
            {
                if (s.getStockCode() == null || s.getStockCode().isEmpty())
                {
                    continue;
                }
                if (s.getStockName() != null && s.getStockName().toUpperCase().contains("ST"))
                {
                    continue;
                }
                out.add(s);
            }
        }
        return out;
    }

    /** 批量加载收盘价：code -> (date -> close) */
    private Map<String, Map<String, Double>> loadCloses(List<Stock> stocks, List<String> dates)
    {
        Map<String, Map<String, Double>> result = new HashMap<>();
        if (stocks.isEmpty() || dates.isEmpty())
        {
            return result;
        }
        List<String> codes = new ArrayList<>();
        for (Stock s : stocks)
        {
            codes.add(s.getStockCode());
        }
        List<StockKline> list = stockKlineMapper.selectKlineByCodesAndDays(
                codes, "D", dates.get(0), dates.get(dates.size() - 1));
        if (list == null)
        {
            return result;
        }
        for (StockKline k : list)
        {
            if (k.getStockCode() == null || k.getClosePrice() == null || k.getTradeTime() == null)
            {
                continue;
            }
            double close = k.getClosePrice().doubleValue();
            if (close <= 0)
            {
                continue;
            }
            String ds = new java.sql.Date(k.getTradeTime().getTime()).toLocalDate().toString();
            result.computeIfAbsent(k.getStockCode(), x -> new HashMap<>()).put(ds, close);
        }
        return result;
    }
}
