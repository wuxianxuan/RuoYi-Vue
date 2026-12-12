package com.ruoyi.system.service;

import com.ruoyi.system.domain.stock.StockHotStock;

import java.time.LocalDate;
import java.util.List;

/**
 * 涨停热门 Service（仅供主线情绪页「涨停股」下钻）。
 */
public interface IStockHotService
{
    /**
     * 板块 + 时间范围内的涨停股
     */
    List<StockHotStock> selectHotStocks(String plateName, LocalDate start, LocalDate end);
}
