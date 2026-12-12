package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * 盘中定时推荐结果：一个主线题材/板块的推荐股票集合（仅供盘中邮件，不落库）。
 */
@Data
public class StockIntradayRecommend
{
    /** 板块/题材名 */
    private String themeName;

    /** 最高连板 */
    private Integer maxBoard;

    /** 涨停家数 */
    private Integer limitUpCount;

    /** 通过条件的推荐股票 */
    private List<RecStock> stocks = new ArrayList<>();

    @Data
    public static class RecStock
    {
        private String stockCode;
        private String stockName;
        /** 当天涨幅(%) */
        private BigDecimal todayChange;
        /** 6日累计涨幅(%) */
        private BigDecimal cum6Change;
    }
}
