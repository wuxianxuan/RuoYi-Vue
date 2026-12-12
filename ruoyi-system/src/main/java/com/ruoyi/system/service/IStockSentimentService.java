package com.ruoyi.system.service;

import com.ruoyi.system.domain.stock.StockLimitUpRecord;
import com.ruoyi.system.domain.stock.StockMarketSentiment;
import com.ruoyi.system.domain.stock.StockThemeLine;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 每日情绪分析（情绪层）：主线题材榜单 + 情绪周期阶段。
 */
public interface IStockSentimentService
{
    /**
     * 取最近一个有行情快照的交易日分析并落库。
     */
    void analyze();

    /**
     * 按指定交易日分析（供回测/补数据）。
     */
    void analyze(LocalDate dataDate);

    /**
     * 盘中临时分析（不落库）：用「历史落表涨停 + 当日临时涨停」算情绪阶段 + 主线题材。
     *
     * @param dataDate     当日
     * @param todayRecords 当日盘中涨停（临时，不落库）
     * @return {"sentiment": StockMarketSentiment, "themes": List<StockThemeLine>}
     */
    Map<String, Object> analyzeIntraday(LocalDate dataDate, List<StockLimitUpRecord> todayRecords);

    /**
     * 最近一个交易日的情绪阶段。
     */
    StockMarketSentiment getLatestSentiment();

    /**
     * 指定交易日的情绪阶段。
     */
    StockMarketSentiment getSentimentByDate(LocalDate tradeDate);

    /**
     * 指定交易日的主线题材榜单（按排名升序）。
     */
    List<StockThemeLine> getThemeLinesByDate(LocalDate tradeDate);
}
