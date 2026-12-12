package com.ruoyi.system.service;

import com.ruoyi.system.domain.stock.StockIntradayRecommend;
import com.ruoyi.system.domain.stock.StockThemeLine;

import java.time.LocalDate;
import java.util.List;

/**
 * 盘中定时推荐：主线情绪榜 Top 题材 → 匹配用户维护的「热门板块概念」分组 → 成分股按 6 日趋势四条件筛选。
 */
public interface IStockIntradayRecommendService
{
    /**
     * 对主线题材榜单 Top N 生成盘中推荐。
     *
     * @param dataDate 交易日（当天，盘中）
     * @param themes   主线题材榜单（已排序）
     */
    List<StockIntradayRecommend> recommend(LocalDate dataDate, List<StockThemeLine> themes);
}
