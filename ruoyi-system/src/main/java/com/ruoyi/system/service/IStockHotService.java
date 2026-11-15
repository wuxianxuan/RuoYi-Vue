package com.ruoyi.system.service;

import com.ruoyi.system.domain.stock.StockHotDay;
import com.ruoyi.system.domain.stock.StockHotStock;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 涨停热门 Service
 *
 * @author ruoyi
 */
public interface IStockHotService
{
    /**
     * 板块 + 时间范围内的涨停股
     */
    List<StockHotStock> selectHotStocks(String plateName, LocalDate start, LocalDate end);

    /**
     * 板块候选
     */
    List<Map<String, Object>> selectPlateOptions(String keyword, LocalDate start, LocalDate end);

    /**
     * 近 N 天涨停家数 top 板块的每日涨停家数（甘特图）
     */
    List<StockHotDay> selectPlateDaily(LocalDate start, LocalDate end, int limit);
}
