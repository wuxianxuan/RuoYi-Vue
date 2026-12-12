package com.ruoyi.system.service.impl;

import com.ruoyi.system.domain.stock.StockKline;
import com.ruoyi.system.domain.stock.StockSimilarMatch;
import com.ruoyi.system.service.IStockKlineService;
import com.ruoyi.system.service.IStockSimilarityService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 相似形态匹配（P5）。
 *
 * 用皮尔逊相关系数量化「形状相似」（天然对幅度/平移不敏感），
 * 在当前股票历史日K中找与最近 windowDays 走势最相似的窗口，返回其前向 1/3/5/10 日收益，
 * 作为「预期路径」的参考。实时计算，不做预计算缓存。
 */
@Service
public class StockSimilarityServiceImpl implements IStockSimilarityService
{
    private static final Logger log = LoggerFactory.getLogger(StockSimilarityServiceImpl.class);

    /** 加载的历史自然日（约 1 年 + 前向缓冲） */
    private static final int LOAD_DAYS = 400;

    @Autowired
    private IStockKlineService stockKlineService;

    @Override
    public List<StockSimilarMatch> findSimilar(String stockCode, Integer windowDays, Integer topK)
    {
        int w = windowDays == null || windowDays <= 0 ? 20 : windowDays;
        int k = topK == null || topK <= 0 ? 5 : topK;

        LocalDate end = LocalDate.now();
        LocalDate start = end.minusDays(LOAD_DAYS);
        List<StockKline> raw = stockKlineService.getKline(stockCode, "D", start.toString(), end.toString());
        if (raw == null || raw.isEmpty())
        {
            return new ArrayList<>();
        }
        List<StockKline> bars = new ArrayList<>();
        for (StockKline kline : raw)
        {
            if (kline.getClosePrice() != null && kline.getTradeTime() != null)
            {
                bars.add(kline);
            }
        }
        bars.sort(Comparator.comparing(StockKline::getTradeTime));

        int n = bars.size();
        if (n < w + 10 + 1)
        {
            log.info("相似形态：{} 历史K线不足（{} 根），跳过", stockCode, n);
            return new ArrayList<>();
        }

        double[] closes = new double[n];
        for (int i = 0; i < n; i++)
        {
            closes[i] = bars.get(i).getClosePrice().doubleValue();
        }

        // 目标窗口 = 最近 w 个交易日收盘价（不含今天未收盘，取最近 w 个已收盘）
        double[] target = new double[w];
        for (int i = 0; i < w; i++)
        {
            target[i] = closes[n - w + i];
        }

        List<StockSimilarMatch> matches = new ArrayList<>();
        // 候选窗口结束于 i，需保证 i 之后还有 10 根做前向收益
        for (int i = w - 1; i <= n - 1 - 10; i++)
        {
            double[] cand = new double[w];
            for (int j = 0; j < w; j++)
            {
                cand[j] = closes[i - w + 1 + j];
            }
            double corr = pearson(target, cand);
            double similarity = (1 + corr) / 2.0;

            StockSimilarMatch m = new StockSimilarMatch();
            m.setMatchDate(toLocalDate(bars.get(i).getTradeTime()));
            m.setSimilarity(round4(similarity));
            m.setForward1(round4((closes[i + 1] / closes[i] - 1) * 100));
            m.setForward3(round4((closes[i + 3] / closes[i] - 1) * 100));
            m.setForward5(round4((closes[i + 5] / closes[i] - 1) * 100));
            m.setForward10(round4((closes[i + 10] / closes[i] - 1) * 100));
            matches.add(m);
        }

        matches.sort((a, b) -> Double.compare(b.getSimilarity(), a.getSimilarity()));
        if (matches.size() > k)
        {
            return new ArrayList<>(matches.subList(0, k));
        }
        return matches;
    }

    private double pearson(double[] a, double[] b)
    {
        int n = a.length;
        double ma = mean(a);
        double mb = mean(b);
        double cov = 0, va = 0, vb = 0;
        for (int i = 0; i < n; i++)
        {
            cov += (a[i] - ma) * (b[i] - mb);
            va += (a[i] - ma) * (a[i] - ma);
            vb += (b[i] - mb) * (b[i] - mb);
        }
        if (va <= 0 || vb <= 0)
        {
            return 0;
        }
        return cov / Math.sqrt(va * vb);
    }

    private double mean(double[] a)
    {
        double s = 0;
        for (double v : a) s += v;
        return s / a.length;
    }

    private LocalDate toLocalDate(java.util.Date date)
    {
        return new java.sql.Date(date.getTime()).toLocalDate();
    }

    private double round4(double v)
    {
        return Math.round(v * 10000.0) / 10000.0;
    }
}
