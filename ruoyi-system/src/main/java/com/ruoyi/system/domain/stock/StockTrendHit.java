package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 趋势选股结果（连续收红 / 节点趋势上升）。
 */
@Data
public class StockTrendHit
{
    private String stockCode;

    private String stockName;

    /** 最新价 */
    private BigDecimal currentPrice;

    /** 最新涨跌幅(%) */
    private BigDecimal changeRate;

    /** 连续收红天数（Tab1） */
    private Integer days;

    /** 区间累计涨幅(%)（Tab1） */
    private BigDecimal totalGain;

    /** 聚合节点数（Tab2） */
    private Integer nodeCount;

    /** 偏离节点数（Tab2：不高于前一节点的节点个数） */
    private Integer deviations;

    /** 各节点聚合值（Tab2，按时间升序） */
    private List<BigDecimal> nodes;
}
