package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.util.List;

/**
 * 板块热度热力图·单行（一个题材）。
 */
@Data
public class StockPlateTimelineRow
{
    /** 题材/板块名称 */
    private String name;

    /** 今日（最近一个涨停交易日）涨停家数 */
    private Integer today;

    /** 窗口内累计涨停次数 */
    private Integer total;

    /** 持续天数：截至最后活跃日连续出现涨停的交易日数 */
    private Integer sustain;

    /** 窗口内出现涨停的交易日数 */
    private Integer active;

    /** 首现日 yyyy-MM-dd */
    private String firstDate;

    /** 最后活跃日 yyyy-MM-dd */
    private String lastDate;

    /** 与时间线 dates 对齐的每日涨停家数 */
    private List<Integer> data;
}
