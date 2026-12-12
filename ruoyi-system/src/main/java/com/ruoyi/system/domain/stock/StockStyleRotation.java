package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;

/**
 * 每日风格轮动（周期层）：大小盘 + 价值成长。
 */
@Data
public class StockStyleRotation
{
    private Long id;

    /** 交易日 */
    private Date tradeDate;

    /** 大小盘风格：大盘/小盘 */
    private String sizeStyle;

    /** 近20日小盘-大盘累计相对强弱(%) */
    private BigDecimal sizeRs;

    /** 价值成长风格：价值/成长 */
    private String valueStyle;

    /** 近20日成长-价值累计相对强弱(%) */
    private BigDecimal valueRs;

    private String reason;

    private Date createTime;

    private Date updateTime;
}
