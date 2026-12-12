package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.time.LocalDate;
import java.util.List;

/**
 * 回测绩效摘要。
 */
@Data
public class StockBacktestSummary
{
    /** 信号名 */
    private String signal;
    private LocalDate start;
    private LocalDate end;

    /** 信号数 */
    private int signalCount;
    /** 实际开仓数（T+1 能买、非涨停、止损价有效） */
    private int tradeCount;
    private int winCount;
    private int lossCount;

    /** 胜率 */
    private double winRate;
    /** 平均盈利 R */
    private double avgWinR;
    /** 平均亏损 R */
    private double avgLossR;
    /** 盈亏比 */
    private double profitLossRatio;
    /** 期望值（R） */
    private double expectancy;
    /** 最大单笔亏损 R */
    private double maxSingleLossR;

    /** 明细（按信号日升序，最多返回 200 条） */
    private List<StockBacktestTrade> trades;
}
