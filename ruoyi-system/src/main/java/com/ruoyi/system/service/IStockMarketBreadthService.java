package com.ruoyi.system.service;

import com.ruoyi.system.domain.stock.StockMarketBreadth;

import java.time.LocalDate;
import java.util.List;

/**
 * 每日市场涨跌宽度统计。
 */
public interface IStockMarketBreadthService
{
    /**
     * 按指定交易日统计并写入（重跑覆盖）。
     */
    StockMarketBreadth calculateAndSave(LocalDate tradeDate);

    /**
     * 取最近一个有行情快照的交易日统计并写入。
     */
    StockMarketBreadth calculateAndSaveLatest();

    /**
     * 查询指定交易日的宽度统计。
     */
    StockMarketBreadth getByTradeDate(LocalDate tradeDate);

    /**
     * 查询日期区间内的每日宽度（含首尾）。
     */
    List<StockMarketBreadth> selectByDateRange(LocalDate startDate, LocalDate endDate);
}
