package com.ruoyi.system.service;

import com.ruoyi.system.domain.stock.StockBacktestSummary;

import java.time.LocalDate;

/**
 * 回测引擎（P4）：按 A 股约束模拟信号→建仓→离场，输出 R 口径绩效。
 */
public interface IStockBacktestService
{
    /**
     * 回测指定区间（含首尾）。信号 = 9天趋势上涨（沿用技术选股口径）。
     */
    StockBacktestSummary run(LocalDate start, LocalDate end);
}
