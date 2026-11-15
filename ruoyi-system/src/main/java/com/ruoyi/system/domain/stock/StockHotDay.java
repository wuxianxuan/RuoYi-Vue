package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.util.Date;

/**
 * 板块每日涨停家数（甘特图用）
 *
 * @author ruoyi
 */
@Data
public class StockHotDay
{
    /** 板块名称 */
    private String plateName;

    /** 交易日 */
    private Date tradeDate;

    /** 当日该板块涨停家数 */
    private Integer cnt;
}
