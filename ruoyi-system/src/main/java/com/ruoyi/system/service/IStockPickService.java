package com.ruoyi.system.service;

import com.ruoyi.system.domain.stock.StockPick;

import java.util.List;

/**
 * 盘后选股（预期层）。
 */
public interface IStockPickService
{
    /**
     * 主线内选股（首板/趋势回踩/突破），写 stock_pick + 预购股。
     *
     * @return 推荐数量
     */
    int pick();

    /**
     * 最近一次选股结果。
     */
    List<StockPick> getLatest();
}
