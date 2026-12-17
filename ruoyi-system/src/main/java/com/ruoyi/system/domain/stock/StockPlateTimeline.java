package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.util.List;

/**
 * 板块热度热力图数据：交易日历 + 各题材每日涨停家数。
 */
@Data
public class StockPlateTimeline
{
    /** 交易日历（升序，近 N 天） */
    private List<String> dates;

    /** 题材行（按 今日涨停 → 累计涨停 排序） */
    private List<StockPlateTimelineRow> rows;
}
