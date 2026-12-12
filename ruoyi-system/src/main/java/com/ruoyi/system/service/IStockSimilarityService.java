package com.ruoyi.system.service;

import com.ruoyi.system.domain.stock.StockSimilarMatch;

import java.util.List;

/**
 * 相似形态匹配（P5）：用历史相似走势的前向收益作为「预期路径」参考。
 */
public interface IStockSimilarityService
{
    /**
     * 找与当前走势最相似的历史窗口。
     *
     * @param stockCode 股票代码
     * @param windowDays 观察窗口交易日数（默认 20）
     * @param topK 返回前 K 个相似窗口（默认 5）
     */
    List<StockSimilarMatch> findSimilar(String stockCode, Integer windowDays, Integer topK);
}
