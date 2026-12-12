package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;

/**
 * 每日主线题材榜单（情绪层）。
 */
@Data
public class StockThemeLine
{
    private Long id;

    /** 交易日 */
    private Date tradeDate;

    /** 题材/板块名称 */
    private String plateName;

    /** 持续天数（近5日出现涨停的天数） */
    private Integer sustainDays;

    /** 题材强度分 */
    private BigDecimal strengthScore;

    /** 当日涨停家数 */
    private Integer limitUpCount;

    /** 近5日累计涨停家数 */
    private Integer totalLimitUpCount;

    /** 首板数 */
    private Integer firstBoardCount;

    /** 连板数(≥2) */
    private Integer multiBoardCount;

    /** 最高连板 */
    private Integer maxBoard;

    /** 龙头代码 */
    private String leaderCode;

    /** 龙头名称 */
    private String leaderName;

    /** 当日排名 */
    private Integer rankNo;

    /** 打分依据摘要 */
    private String reason;

    private Date createTime;

    private Date updateTime;
}
