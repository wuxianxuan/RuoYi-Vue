package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;

/**
 * 板块涨幅监控历史（开盘期间每半小时一条）
 */
@Data
public class StockPlateGain
{
    private Long id;

    private String plateName;

    /** 平均涨幅(%) */
    private BigDecimal gain;

    /** 成分股数量 */
    private Integer stockCount;

    private Date calcTime;
}
