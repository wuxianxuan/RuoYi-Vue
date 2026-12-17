package com.ruoyi.system.service;

import com.ruoyi.system.domain.stock.StockPlateTimeline;

import java.time.LocalDate;

/**
 * 主线题材 Service（题材热度）。
 */
public interface IStockHotService
{
    /**
     * 窗口内各题材的每日涨停家数时间线（热力图数据）
     */
    StockPlateTimeline selectPlateTimeline(LocalDate start, LocalDate end);
}
