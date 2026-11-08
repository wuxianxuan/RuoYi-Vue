package com.ruoyi.system.service.impl;

import com.ruoyi.system.domain.stock.StockDailyQuote;
import com.ruoyi.system.domain.stock.StockMarketBreadth;
import com.ruoyi.system.mapper.StockDailyQuoteMapper;
import com.ruoyi.system.mapper.StockMarketBreadthMapper;
import com.ruoyi.system.service.IStockMarketBreadthService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/**
 * 每日市场涨跌宽度统计：从 stock_daily_quote 统计上涨/下跌家数与比值。
 */
@Service
public class StockMarketBreadthServiceImpl implements IStockMarketBreadthService
{
    private static final Logger log = LoggerFactory.getLogger(StockMarketBreadthServiceImpl.class);

    @Autowired
    private StockDailyQuoteMapper stockDailyQuoteMapper;

    @Autowired
    private StockMarketBreadthMapper stockMarketBreadthMapper;

    @Override
    public StockMarketBreadth calculateAndSave(LocalDate tradeDate)
    {
        if (tradeDate == null)
        {
            return null;
        }
        Date sqlDate = java.sql.Date.valueOf(tradeDate);
        List<StockDailyQuote> quotes = stockDailyQuoteMapper.selectByTradeDates(Collections.singletonList(sqlDate));
        if (quotes == null || quotes.isEmpty())
        {
            log.warn("市场宽度统计：{} 没有行情快照，跳过", tradeDate);
            return null;
        }

        int total = 0;
        int up = 0;
        int down = 0;
        int flat = 0;
        double sum = 0;
        List<Double> changes = new ArrayList<>(quotes.size());
        for (StockDailyQuote quote : quotes)
        {
            if (quote.getChangeRate() == null)
            {
                continue;
            }
            double change = quote.getChangeRate().doubleValue();
            total++;
            changes.add(change);
            sum += change;
            if (change > 0)
            {
                up++;
            }
            else if (change < 0)
            {
                down++;
            }
            else
            {
                flat++;
            }
        }
        if (total == 0)
        {
            log.warn("市场宽度统计：{} 行情快照没有有效涨跌幅，跳过", tradeDate);
            return null;
        }

        StockMarketBreadth breadth = new StockMarketBreadth();
        breadth.setTradeDate(sqlDate);
        breadth.setTotalCount(total);
        breadth.setUpCount(up);
        breadth.setDownCount(down);
        breadth.setFlatCount(flat);
        breadth.setUpDownRatio(down == 0 ? null : ratio(up, down));
        breadth.setUpRatio(ratio(up, total));
        breadth.setDownRatio(ratio(down, total));
        breadth.setAvgChange(BigDecimal.valueOf(sum / total).setScale(4, RoundingMode.HALF_UP));
        Collections.sort(changes);
        breadth.setMedianChange(BigDecimal.valueOf(median(changes)).setScale(4, RoundingMode.HALF_UP));

        stockMarketBreadthMapper.upsert(breadth);
        log.info("市场宽度统计完成：{} 总数={} 上涨={} 下跌={} 平盘={} 上涨/下跌={} 上涨占比={} 中位涨跌幅={}%",
                tradeDate, total, up, down, flat,
                breadth.getUpDownRatio() == null ? "-" : breadth.getUpDownRatio(),
                breadth.getUpRatio(), breadth.getMedianChange());
        return breadth;
    }

    @Override
    public StockMarketBreadth calculateAndSaveLatest()
    {
        List<Date> dates = stockDailyQuoteMapper.selectRecentTradeDates(1);
        if (dates == null || dates.isEmpty())
        {
            log.warn("市场宽度统计：stock_daily_quote 没有可用交易日，跳过");
            return null;
        }
        LocalDate tradeDate = new java.sql.Date(dates.get(0).getTime()).toLocalDate();
        return calculateAndSave(tradeDate);
    }

    @Override
    public StockMarketBreadth getByTradeDate(LocalDate tradeDate)
    {
        if (tradeDate == null)
        {
            return null;
        }
        return stockMarketBreadthMapper.selectByTradeDate(java.sql.Date.valueOf(tradeDate));
    }

    @Override
    public List<StockMarketBreadth> selectByDateRange(LocalDate startDate, LocalDate endDate)
    {
        if (startDate == null || endDate == null)
        {
            return Collections.emptyList();
        }
        return stockMarketBreadthMapper.selectByDateRange(
                java.sql.Date.valueOf(startDate), java.sql.Date.valueOf(endDate));
    }

    private BigDecimal ratio(int numerator, int denominator)
    {
        if (denominator <= 0)
        {
            return null;
        }
        return BigDecimal.valueOf((double) numerator / denominator).setScale(4, RoundingMode.HALF_UP);
    }

    private double median(List<Double> sorted)
    {
        int size = sorted.size();
        if (size == 0)
        {
            return 0;
        }
        int mid = size / 2;
        if (size % 2 == 1)
        {
            return sorted.get(mid);
        }
        return (sorted.get(mid - 1) + sorted.get(mid)) / 2.0;
    }
}
