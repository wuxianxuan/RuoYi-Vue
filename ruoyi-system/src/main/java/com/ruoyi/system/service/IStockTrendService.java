package com.ruoyi.system.service;

import com.ruoyi.system.domain.stock.StockTrendHit;

import java.util.List;

/**
 * 趋势选股：连续收红 / 节点趋势上升。
 */
public interface IStockTrendService
{
    /**
     * 最近 days 个交易日每天收盘价都高于前一日收盘的股票（按区间累计涨幅降序）。
     */
    List<StockTrendHit> listContinuousUp(int days);

    /**
     * 最近 days 个交易日，每 group 条日K聚合成 1 个节点（节点值=区间平均收盘价），
     * 节点整体按时间上升，允许最多 deviation 个节点偏离（不高过前一节点）。
     */
    List<StockTrendHit> listRisingNodes(int days, int group, int deviation);
}
