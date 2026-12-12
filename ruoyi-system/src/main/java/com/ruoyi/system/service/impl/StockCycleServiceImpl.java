package com.ruoyi.system.service.impl;

import com.ruoyi.system.domain.stock.Stock;
import com.ruoyi.system.domain.stock.StockDailyQuote;
import com.ruoyi.system.domain.stock.StockIndustryStrength;
import com.ruoyi.system.domain.stock.StockStyleRotation;
import com.ruoyi.system.mapper.StockCycleMapper;
import com.ruoyi.system.mapper.StockDailyQuoteMapper;
import com.ruoyi.system.mapper.StockMapper;
import com.ruoyi.system.service.IStockCycleService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 周期层：风格轮动（大小盘/价值成长）+ 行业景气。
 *
 * 风格轮动：按流通市值分大盘(≥阈值)/小盘(<阈值)，按 PE 分价值(0<PE<阈值)/成长(PE>阈值)，
 *   统计近 N 日「小盘-大盘」「成长-价值」累计相对强弱。
 * 行业景气：按申万一级行业归集，行业景气度 = 成分股近 N 日累计涨跌幅均值，排序并标注周期行业。
 */
@Service
public class StockCycleServiceImpl implements IStockCycleService
{
    private static final Logger log = LoggerFactory.getLogger(StockCycleServiceImpl.class);

    private static final String[] CYCLICAL_KEYWORDS = {
            "煤炭", "石油石化", "有色金属", "钢铁", "基础化工", "建筑材料",
            "机械设备", "公用事业", "交通运输", "银行", "非银金融", "房地产", "农林牧渔"
    };

    @Autowired
    private StockDailyQuoteMapper stockDailyQuoteMapper;

    @Autowired
    private StockMapper stockMapper;

    @Autowired
    private StockCycleMapper stockCycleMapper;

    /** 观察窗口交易日数 */
    @Value("${stock.cycle.window-days:20}")
    private int windowDays;

    /** 大盘：流通市值排名前 N（≈沪深300） */
    @Value("${stock.cycle.large-rank:300}")
    private int largeRank;

    /** 小盘：流通市值排名 N 名之后（≈中证1000/2000） */
    @Value("${stock.cycle.small-rank:1000}")
    private int smallRank;

    /** 价值：PE 最低的前 N%（低估值） */
    @Value("${stock.cycle.value-percentile:30}")
    private int valuePercentile;

    /** 成长：PE 最高的后 (100-N)%（高估值），即 PE 排名 > N% */
    @Value("${stock.cycle.growth-percentile:70}")
    private int growthPercentile;

    @Override
    public void analyze()
    {
        List<Date> dates = stockDailyQuoteMapper.selectRecentTradeDates(windowDays);
        if (dates == null || dates.size() < 5)
        {
            log.warn("周期分析：可用行情快照交易日不足，跳过");
            return;
        }
        LocalDate dataDate = new java.sql.Date(dates.get(0).getTime()).toLocalDate();
        List<StockDailyQuote> quotes = stockDailyQuoteMapper.selectByTradeDates(dates);
        if (quotes == null || quotes.isEmpty())
        {
            log.warn("周期分析：{} 无行情快照，跳过", dataDate);
            return;
        }

        StockStyleRotation style = computeStyle(dataDate, quotes);
        stockCycleMapper.upsertStyle(style);
        log.info("周期分析：{} 风格 {} + {}", dataDate, style.getSizeStyle(), style.getValueStyle());

        Map<String, String> industryOf = loadIndustryMap();
        List<StockIndustryStrength> industries = computeIndustries(dataDate, quotes, industryOf);
        stockCycleMapper.deleteIndustriesByDate(java.sql.Date.valueOf(dataDate));
        for (StockIndustryStrength ind : industries)
        {
            stockCycleMapper.upsertIndustry(ind);
        }
        log.info("周期分析：{} 行业 {} 个（周期行业 {} 个）", dataDate, industries.size(),
                industries.stream().filter(i -> i.getIsCyclical() != null && i.getIsCyclical() == 1).count());
    }

    @Override
    public StockStyleRotation getLatestStyle()
    {
        return stockCycleMapper.selectLatestStyle();
    }

    @Override
    public List<StockIndustryStrength> getLatestIndustries()
    {
        StockStyleRotation style = stockCycleMapper.selectLatestStyle();
        if (style == null || style.getTradeDate() == null)
        {
            return Collections.emptyList();
        }
        return stockCycleMapper.selectIndustriesByDate(style.getTradeDate());
    }

    @Override
    public List<Map<String, Object>> getIndustryTrend(String industry, int days)
    {
        List<Date> dates = stockDailyQuoteMapper.selectRecentTradeDates(days);
        if (dates == null || dates.isEmpty())
        {
            return Collections.emptyList();
        }
        List<StockDailyQuote> quotes = stockDailyQuoteMapper.selectByTradeDates(dates);
        Map<String, String> industryOf = loadIndustryMap();

        Map<String, List<Double>> byDate = new HashMap<>();
        for (StockDailyQuote q : quotes)
        {
            if (q.getStockCode() == null || q.getTradeDate() == null)
            {
                continue;
            }
            String ind = industryOf.get(q.getStockCode());
            if (ind == null || !ind.equals(industry))
            {
                continue;
            }
            String d = new java.sql.Date(q.getTradeDate().getTime()).toLocalDate().toString();
            byDate.computeIfAbsent(d, k -> new ArrayList<>()).add(
                    q.getChangeRate() == null ? 0 : q.getChangeRate().doubleValue());
        }

        List<Map<String, Object>> result = new ArrayList<>();
        double cumulative = 0;
        for (Date date : dates)
        {
            String d = new java.sql.Date(date.getTime()).toLocalDate().toString();
            List<Double> values = byDate.get(d);
            if (values == null || values.isEmpty())
            {
                continue;
            }
            double sum = 0;
            for (Double v : values)
            {
                sum += v;
            }
            double avg = sum / values.size();
            cumulative += avg;
            Map<String, Object> row = new HashMap<>();
            row.put("date", d);
            row.put("avgChange", BigDecimal.valueOf(avg).setScale(4, RoundingMode.HALF_UP));
            row.put("cumulative", BigDecimal.valueOf(cumulative).setScale(4, RoundingMode.HALF_UP));
            result.add(row);
        }
        return result;
    }

    /** 风格：当天「小盘-大盘」「成长-价值」相对强弱（按流通市值排名分档，感知当天市场偏好） */
    private StockStyleRotation computeStyle(LocalDate dataDate, List<StockDailyQuote> quotes)
    {
        String dataDateStr = dataDate.toString();
        // 1) 当天行情，按流通市值降序排名分档
        List<StockDailyQuote> dayQuotes = new ArrayList<>();
        for (StockDailyQuote q : quotes)
        {
            if (q.getTradeDate() == null)
            {
                continue;
            }
            String d = new java.sql.Date(q.getTradeDate().getTime()).toLocalDate().toString();
            if (d.equals(dataDateStr))
            {
                dayQuotes.add(q);
            }
        }
        List<StockDailyQuote> sorted = new ArrayList<>(dayQuotes);
        sorted.sort((a, b) -> Double.compare(
                b.getCircMarketCap() == null ? 0 : b.getCircMarketCap().doubleValue(),
                a.getCircMarketCap() == null ? 0 : a.getCircMarketCap().doubleValue()));

        Set<String> largeCodes = new HashSet<>();
        Set<String> smallCodes = new HashSet<>();
        for (int i = 0; i < sorted.size(); i++)
        {
            String code = sorted.get(i).getStockCode();
            if (code == null)
            {
                continue;
            }
            if (i < largeRank)
            {
                largeCodes.add(code);
            }
            if (i >= smallRank)
            {
                smallCodes.add(code);
            }
        }

        // 2) 价值/成长：按 PE 升序排名分位（只取 PE>0 的股票）
        List<StockDailyQuote> peSorted = new ArrayList<>();
        for (StockDailyQuote q : dayQuotes)
        {
            double pe = q.getPeRatio() == null ? 0 : q.getPeRatio().doubleValue();
            if (pe > 0)
            {
                peSorted.add(q);
            }
        }
        peSorted.sort((a, b) -> Double.compare(
                a.getPeRatio() == null ? 0 : a.getPeRatio().doubleValue(),
                b.getPeRatio() == null ? 0 : b.getPeRatio().doubleValue()));
        Set<String> valueCodes = new HashSet<>();
        Set<String> growthCodes = new HashSet<>();
        int valueCut = (int) Math.round(peSorted.size() * valuePercentile / 100.0);
        int growthCut = (int) Math.round(peSorted.size() * growthPercentile / 100.0);
        for (int i = 0; i < peSorted.size(); i++)
        {
            String code = peSorted.get(i).getStockCode();
            if (code == null)
            {
                continue;
            }
            if (i < valueCut)
            {
                valueCodes.add(code);
            }
            if (i >= growthCut)
            {
                growthCodes.add(code);
            }
        }

        double largeSum = 0, largeN = 0, smallSum = 0, smallN = 0;
        double valueSum = 0, valueN = 0, growthSum = 0, growthN = 0;
        for (StockDailyQuote q : dayQuotes)
        {
            double chg = q.getChangeRate() == null ? 0 : q.getChangeRate().doubleValue();
            String code = q.getStockCode();
            if (largeCodes.contains(code))
            {
                largeSum += chg;
                largeN++;
            }
            else if (smallCodes.contains(code))
            {
                smallSum += chg;
                smallN++;
            }
            if (valueCodes.contains(code))
            {
                valueSum += chg;
                valueN++;
            }
            else if (growthCodes.contains(code))
            {
                growthSum += chg;
                growthN++;
            }
        }
        double sizeRS = (smallN > 0 ? smallSum / smallN : 0) - (largeN > 0 ? largeSum / largeN : 0);
        double valueRS = (growthN > 0 ? growthSum / growthN : 0) - (valueN > 0 ? valueSum / valueN : 0);

        StockStyleRotation s = new StockStyleRotation();
        s.setTradeDate(java.sql.Date.valueOf(dataDate));
        s.setSizeStyle(sizeRS >= 0 ? "小盘" : "大盘");
        s.setSizeRs(BigDecimal.valueOf(sizeRS).setScale(4, RoundingMode.HALF_UP));
        s.setValueStyle(valueRS >= 0 ? "成长" : "价值");
        s.setValueRs(BigDecimal.valueOf(valueRS).setScale(4, RoundingMode.HALF_UP));
        s.setReason(String.format("当天 小盘-大盘 %.2f%%；成长-价值 %.2f%%", sizeRS, valueRS));
        return s;
    }

    /** 行业景气：当天成分股平均涨跌幅，排序并标注周期行业 */
    private List<StockIndustryStrength> computeIndustries(LocalDate dataDate, List<StockDailyQuote> quotes,
                                                          Map<String, String> industryOf)
    {
        String dataDateStr = dataDate.toString();
        Map<String, Double> cum = new HashMap<>();
        for (StockDailyQuote q : quotes)
        {
            if (q.getStockCode() == null || q.getTradeDate() == null)
            {
                continue;
            }
            String d = new java.sql.Date(q.getTradeDate().getTime()).toLocalDate().toString();
            if (!d.equals(dataDateStr))
            {
                continue;
            }
            double chg = q.getChangeRate() == null ? 0 : q.getChangeRate().doubleValue();
            cum.merge(q.getStockCode(), chg, Double::sum);
        }

        Map<String, Double> indSum = new HashMap<>();
        Map<String, Integer> indN = new HashMap<>();
        for (Map.Entry<String, Double> e : cum.entrySet())
        {
            String ind = industryOf.get(e.getKey());
            if (ind == null || ind.isEmpty())
            {
                continue;
            }
            indSum.merge(ind, e.getValue(), Double::sum);
            indN.merge(ind, 1, Integer::sum);
        }

        List<StockIndustryStrength> list = new ArrayList<>();
        for (Map.Entry<String, Double> e : indSum.entrySet())
        {
            String ind = e.getKey();
            int n = indN.get(ind);
            double avg = n > 0 ? e.getValue() / n : 0;
            StockIndustryStrength s = new StockIndustryStrength();
            s.setTradeDate(java.sql.Date.valueOf(dataDate));
            s.setIndustry(ind);
            s.setStrength(BigDecimal.valueOf(avg).setScale(4, RoundingMode.HALF_UP));
            s.setStockCount(n);
            s.setIsCyclical(isCyclical(ind) ? 1 : 0);
            list.add(s);
        }

        list.sort((a, b) -> b.getStrength().compareTo(a.getStrength()));
        for (int i = 0; i < list.size(); i++)
        {
            list.get(i).setRankNo(i + 1);
        }
        return list;
    }

    private Map<String, String> loadIndustryMap()
    {
        Map<String, String> map = new HashMap<>();
        List<Stock> stocks = stockMapper.selectStocksByMarkets(Arrays.asList("SH", "SZ"));
        if (stocks != null)
        {
            for (Stock s : stocks)
            {
                if (s.getStockCode() != null && s.getIndustry() != null && !s.getIndustry().isEmpty())
                {
                    map.put(s.getStockCode(), s.getIndustry());
                }
            }
        }
        return map;
    }

    private boolean isCyclical(String industry)
    {
        if (industry == null)
        {
            return false;
        }
        for (String kw : CYCLICAL_KEYWORDS)
        {
            if (industry.contains(kw))
            {
                return true;
            }
        }
        return false;
    }
}
