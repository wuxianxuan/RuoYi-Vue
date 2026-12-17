package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 题材选股结果：题材内「上一次涨停 → 当天」累计涨幅在 -10% ~ +10% 的股票。
 */
@Data
public class StockThemePick
{
    /** 代码 */
    private String secuCode;

    /** 名称 */
    private String secuName;

    /** 上一次涨停日期 */
    private String lastLimitUpDate;

    /** 上一次涨停日收盘价 */
    private BigDecimal baseClose;

    /** 当天收盘价（最新日K） */
    private BigDecimal todayClose;

    /** 上一次涨停日到当天的累计涨幅(%) */
    private BigDecimal gainPct;

    /** 当天涨跌幅(%) */
    private BigDecimal todayChangeRate;

    /** 题材内涨停天数 */
    private Integer limitUpCount;

    /** 流通市值 */
    private BigDecimal cmc;

    /** 细分方向（up_tags 去重汇总） */
    private String upTags;
}
