package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 股东减持记录（东财 RPT_SHARE_HOLDER_INCREASE，排雷用）
 *
 * @author ruoyi
 */
@Data
public class StockReduce
{
    /** 公告日 */
    private LocalDate notice;

    /** 股东名称 */
    private String holder;

    /** 增持/减持 */
    private String direction;

    /** 变动数量（万股） */
    private BigDecimal numWan;

    /** 变动比例（%） */
    private BigDecimal rate;

    /** 变动后持股比例（%） */
    private BigDecimal after;
}
