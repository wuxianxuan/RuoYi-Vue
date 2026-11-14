package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;

/**
 * 涨停热门：某板块在时间范围内的涨停股聚合
 *
 * @author ruoyi
 */
@Data
public class StockHotStock
{
    private String stockCode;

    private String stockName;

    /** 区间内涨停次数 */
    private Integer upCount;

    /** 最近一次涨停时间（yyyy-MM-dd HH:mm:ss） */
    private String lastUpTime;

    /** 最近一次涨停日 */
    private Date lastUpDate;

    /** 区间内涉及板块（顿号分隔） */
    private String plates;

    /** 现价 */
    private BigDecimal currentPrice;

    /** 涨跌幅（%） */
    private BigDecimal changeRate;
}
