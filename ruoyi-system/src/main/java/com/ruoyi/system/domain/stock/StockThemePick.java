package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 题材选股结果（从财联社历史涨停数据按统计维度聚合打分）。
 */
@Data
public class StockThemePick
{
    /** 代码 */
    private String secuCode;

    /** 名称 */
    private String secuName;

    /** 历史涨停总次数 */
    private Integer limitUpCount;

    /** 最高连板数 */
    private Integer maxBoard;

    /** 连板密度（最大 板数/天数） */
    private BigDecimal maxDensity;

    /** 近 N 日涨停次数 */
    private Integer recentCount;

    /** 最近涨停日期 */
    private String lastLimitUpDate;

    /** 今日涨停（0/1，最新交易日是否涨停） */
    private Integer todayUp;

    /** 流通市值 */
    private BigDecimal cmc;

    /** 细分方向（up_tags 去重汇总） */
    private String upTags;

    /** 综合分 */
    private Integer score;

    /** 分类：A类·爆发核心 / B类·回调埋伏 / 跟风 */
    private String category;
}
