package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;

/**
 * 每日情绪周期阶段（情绪层）。
 */
@Data
public class StockMarketSentiment
{
    public static final String ICE = "ICE";         // 冰点
    public static final String REPAIR = "REPAIR";   // 修复
    public static final String CLIMAX = "CLIMAX";   // 高潮
    public static final String RECEDE = "RECEDE";   // 退潮

    private Long id;

    /** 交易日 */
    private Date tradeDate;

    /** 情绪阶段：ICE/REPAIR/CLIMAX/RECEDE */
    private String stage;

    /** 当日涨停家数 */
    private Integer limitUpCount;

    /** 5日均涨停家数 */
    private Integer limitUpCount5d;

    /** 当日最高连板 */
    private Integer maxBoard;

    /** 近5日最高连板 */
    private Integer maxBoard5d;

    /** 昨日涨停今日平均涨跌幅(%)（赚钱效应） */
    private BigDecimal prevLimitUpPerf;

    /** 近5日平均赚钱效应(%) */
    private BigDecimal prevPerf5d;

    /** 判定依据摘要 */
    private String reason;

    private Date createTime;

    private Date updateTime;

    public static String labelOf(String stage)
    {
        if (ICE.equals(stage)) return "冰点";
        if (REPAIR.equals(stage)) return "修复";
        if (CLIMAX.equals(stage)) return "高潮";
        if (RECEDE.equals(stage)) return "退潮";
        return stage;
    }
}
