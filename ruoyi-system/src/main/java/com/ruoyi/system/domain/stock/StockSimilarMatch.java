package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.time.LocalDate;

/**
 * 相似形态匹配结果：一段历史走势与当前走势的相似度 + 其前向收益。
 */
@Data
public class StockSimilarMatch
{
    /** 相似窗口结束日（历史某交易日） */
    private LocalDate matchDate;

    /** 相似度（0~1，越大越相似） */
    private double similarity;

    /** 未来 1 日收益（%） */
    private double forward1;

    /** 未来 3 日收益（%） */
    private double forward3;

    /** 未来 5 日收益（%） */
    private double forward5;

    /** 未来 10 日收益（%） */
    private double forward10;
}
