package com.ruoyi.system.service;

import com.ruoyi.system.domain.stock.StockMarketBreadth;
import com.ruoyi.system.domain.stock.StockMarketRegime;

import java.time.LocalDate;

/**
 * 每日市场环境档位（周期层）。
 */
public interface IStockMarketRegimeService
{
    /**
     * 按给定的市场宽度统计计算并写入环境档位。
     */
    StockMarketRegime calculateAndSave(StockMarketBreadth breadth);

    /**
     * 取最近一个有市场宽度的交易日计算并写入。
     */
    StockMarketRegime calculateAndSaveLatest();

    /**
     * 查询指定交易日的环境档位。
     */
    StockMarketRegime getByTradeDate(LocalDate tradeDate);

    /**
     * 查询最近一个交易日的环境档位（盘中 14:30 等场景用）。
     */
    StockMarketRegime getLatest();
}
