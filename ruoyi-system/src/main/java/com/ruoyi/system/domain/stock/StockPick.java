package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;

/**
 * 盘后选股推荐（预期层）。
 *
 * @author ruoyi
 */
@Data
public class StockPick
{
    private Long id;

    /** 交易日 */
    private Date tradeDate;

    /** 股票代码 */
    private String stockCode;

    /** 股票名称 */
    private String stockName;

    /** 所属主线题材 */
    private String plateName;

    /** 信号类型：首板/趋势回踩/突破（可多个，逗号分隔） */
    private String signalType;

    /** 综合分 */
    private BigDecimal strengthScore;

    /** 证伪价(止损) */
    private BigDecimal stopPrice;

    /** 打分/信号依据 */
    private String reason;

    /** 排名 */
    private Integer rankNo;

    private Date createTime;

    private Date updateTime;
}
