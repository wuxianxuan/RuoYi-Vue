package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.time.LocalDate;

/**
 * 回测单笔交易明细。
 */
@Data
public class StockBacktestTrade
{
    private String stockCode;
    private String stockName;
    private LocalDate signalDate;
    private LocalDate entryDate;
    private double entryPrice;
    private LocalDate exitDate;
    private double exitPrice;
    /** 盈亏（R 口径，= 净盈亏 / 1R） */
    private double r;
    /** 离场规则：STOP止损 / TREND趋势破坏 / TIME时间 / MAXDAYS超期 */
    private String exitRule;
}
