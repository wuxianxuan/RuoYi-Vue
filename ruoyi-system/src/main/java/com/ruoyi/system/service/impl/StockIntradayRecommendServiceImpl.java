package com.ruoyi.system.service.impl;

import com.ruoyi.system.domain.stock.Stock;
import com.ruoyi.system.domain.stock.StockDailyQuote;
import com.ruoyi.system.domain.stock.StockGroup;
import com.ruoyi.system.domain.stock.StockIntradayRecommend;
import com.ruoyi.system.domain.stock.StockKline;
import com.ruoyi.system.domain.stock.StockThemeLine;
import com.ruoyi.system.mapper.StockDailyQuoteMapper;
import com.ruoyi.system.mapper.StockGroupMapper;
import com.ruoyi.system.mapper.StockKlineMapper;
import com.ruoyi.system.service.IStockGroupService;
import com.ruoyi.system.service.IStockIntradayRecommendService;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 盘中定时推荐实现。
 *
 * 流程：主线情绪榜 Top N → 按板块名精确匹配用户维护的「热门板块概念」分组 → 取分组成分股
 *      → 6 日趋势四条件筛选（全部满足才推荐）→ 输出（当天涨幅 + 6 日累计涨幅）。
 *
 * 6 日窗口定义（含当天）：P[0]..P[6]，P[0..5]=最近 6 个交易日收盘（P[5]=昨日），P[6]=当天实时现价：
 *   - 涨多跌少：6 个日涨跌（P[i] vs P[i-1], i=1..6）上涨天数 > 下跌天数
 *   - 累计涨幅：P[6]/P[0]-1 ≥ 10%
 *   - 单日跌幅：6 个日涨跌中最差 ≥ -3%
 *   - 节点递增：3 个「2 日节点」收盘均价严格递增 (P1+P2)/2 < (P3+P4)/2 < (P5+P6)/2
 */
@Service
public class StockIntradayRecommendServiceImpl implements IStockIntradayRecommendService
{
    private static final Logger log = LoggerFactory.getLogger(StockIntradayRecommendServiceImpl.class);

    @Autowired
    private IStockGroupService stockGroupService;

    @Autowired
    private StockGroupMapper stockGroupMapper;

    @Autowired
    private StockKlineMapper klineMapper;

    @Autowired
    private StockDailyQuoteMapper stockDailyQuoteMapper;

    /** 取主线题材榜前 N */
    @Value("${stock.recommend.theme-top-n:5}")
    private int themeTopN;

    @Override
    public List<StockIntradayRecommend> recommend(LocalDate dataDate, List<StockThemeLine> themes)
    {
        if (themes == null || themes.isEmpty())
        {
            return Collections.emptyList();
        }
        List<StockIntradayRecommend> result = new ArrayList<>();
        int n = Math.min(themeTopN, themes.size());
        for (int i = 0; i < n; i++)
        {
            StockIntradayRecommend rec = recommendForTheme(dataDate, themes.get(i));
            if (rec != null)
            {
                result.add(rec);
            }
        }
        return result;
    }

    private StockIntradayRecommend recommendForTheme(LocalDate dataDate, StockThemeLine theme)
    {
        if (theme == null || theme.getPlateName() == null)
        {
            return null;
        }
        // 1) 精确匹配用户维护的分组（按板块名）
        StockGroup group = stockGroupMapper.selectGroupByName(theme.getPlateName());
        if (group == null)
        {
            return null;
        }
        List<Stock> stocks = stockGroupService.selectStocksByGroupId(group.getId());
        if (stocks == null || stocks.isEmpty())
        {
            return null;
        }

        // 2) 当天实时行情（现价 + 涨跌幅）
        Map<String, StockDailyQuote> todayMap = new HashMap<>();
        List<StockDailyQuote> todayQuotes = stockDailyQuoteMapper.selectByTradeDates(
                Collections.singletonList(java.sql.Date.valueOf(dataDate)));
        if (todayQuotes != null)
        {
            for (StockDailyQuote q : todayQuotes)
            {
                if (q.getStockCode() != null)
                {
                    todayMap.put(q.getStockCode(), q);
                }
            }
        }

        // 3) 批量 6 个历史交易日日K
        List<String> codes = stocks.stream().map(Stock::getStockCode)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<String, List<StockKline>> klineByCode = new HashMap<>();
        if (!codes.isEmpty())
        {
            String start = dataDate.minusDays(20L).toString();
            List<StockKline> klines = klineMapper.selectKlineByCodesAndDays(codes, "D", start, dataDate.toString());
            if (klines != null)
            {
                for (StockKline k : klines)
                {
                    klineByCode.computeIfAbsent(k.getStockCode(), x -> new ArrayList<>()).add(k);
                }
            }
        }

        // 4) 逐股判断四条件
        List<StockIntradayRecommend.RecStock> recStocks = new ArrayList<>();
        for (Stock s : stocks)
        {
            String code = s.getStockCode();
            if (code == null)
            {
                continue;
            }
            StockDailyQuote tq = todayMap.get(code);
            if (tq == null || tq.getCurrentPrice() == null || tq.getCurrentPrice().doubleValue() <= 0)
            {
                continue;
            }
            double todayPrice = tq.getCurrentPrice().doubleValue();

            List<StockKline> kl = klineByCode.get(code);
            if (kl == null || kl.size() < 6)
            {
                continue;
            }
            kl.sort((a, b) -> a.getTradeTime().compareTo(b.getTradeTime()));

            int size = kl.size();
            double[] c = new double[7];
            for (int j = 0; j < 6; j++)
            {
                StockKline k = kl.get(size - 6 + j);
                c[j] = k.getClosePrice() == null ? 0 : k.getClosePrice().doubleValue();
            }
            c[6] = todayPrice;
            if (c[0] <= 0)
            {
                continue;
            }

            // 涨多跌少 + 单日跌幅
            int up = 0;
            int down = 0;
            double minDaily = Double.MAX_VALUE;
            for (int j = 1; j <= 6; j++)
            {
                double daily = (c[j] - c[j - 1]) / c[j - 1];
                if (daily > 0)
                {
                    up++;
                }
                else if (daily < 0)
                {
                    down++;
                }
                minDaily = Math.min(minDaily, daily);
            }
            if (up <= down || minDaily < -0.03)
            {
                continue;
            }

            double cum6 = c[6] / c[0] - 1;
            if (cum6 < 0.10)
            {
                continue;
            }

            double n1 = (c[1] + c[2]) / 2;
            double n2 = (c[3] + c[4]) / 2;
            double n3 = (c[5] + c[6]) / 2;
            if (!(n1 < n2 && n2 < n3))
            {
                continue;
            }

            StockIntradayRecommend.RecStock rs = new StockIntradayRecommend.RecStock();
            rs.setStockCode(code);
            rs.setStockName(s.getStockName());
            rs.setTodayChange(tq.getChangeRate());
            rs.setCum6Change(BigDecimal.valueOf(cum6 * 100).setScale(2, RoundingMode.HALF_UP));
            recStocks.add(rs);
        }

        if (recStocks.isEmpty())
        {
            return null;
        }

        StockIntradayRecommend rec = new StockIntradayRecommend();
        rec.setThemeName(theme.getPlateName());
        rec.setMaxBoard(theme.getMaxBoard());
        rec.setLimitUpCount(theme.getLimitUpCount());
        rec.setStocks(recStocks);
        return rec;
    }
}
