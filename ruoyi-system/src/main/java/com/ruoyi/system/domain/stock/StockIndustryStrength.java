package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;

/**
 * 每日行业景气（周期层）。
 */
@Data
public class StockIndustryStrength
{
    private Long id;

    /** 交易日 */
    private Date tradeDate;

    /** 东财行业 */
    private String industry;

    /** 近20日平均累计涨跌幅(%) */
    private BigDecimal strength;

    /** 成分股数量 */
    private Integer stockCount;

    /** 是否周期行业 0/1 */
    private Integer isCyclical;

    /** 景气排名 */
    private Integer rankNo;

    private Date createTime;

    private Date updateTime;
}
