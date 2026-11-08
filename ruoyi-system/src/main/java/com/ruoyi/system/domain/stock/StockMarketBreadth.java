package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;

/**
 * 每日市场涨跌宽度统计。
 */
@Data
public class StockMarketBreadth
{
    /** 交易日 */
    private Date tradeDate;

    /** 有行情的股票数 */
    private Integer totalCount;

    /** 上涨家数 */
    private Integer upCount;

    /** 下跌家数 */
    private Integer downCount;

    /** 平盘家数 */
    private Integer flatCount;

    /** 上涨/下跌，down=0 时为 null */
    private BigDecimal upDownRatio;

    /** 上涨/总数 */
    private BigDecimal upRatio;

    /** 下跌/总数 */
    private BigDecimal downRatio;

    /** 平均涨跌幅(%) */
    private BigDecimal avgChange;

    /** 中位涨跌幅(%) */
    private BigDecimal medianChange;

    private Date createTime;

    private Date updateTime;
}
