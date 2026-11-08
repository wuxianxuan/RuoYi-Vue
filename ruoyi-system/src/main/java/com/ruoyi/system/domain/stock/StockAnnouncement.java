package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.time.LocalDate;

/**
 * 东财公告标题（排雷用，不落库）
 *
 * @author ruoyi
 */
@Data
public class StockAnnouncement
{
    /** 公告日期 */
    private LocalDate date;

    /** 公告标题 */
    private String title;

    /** 公告编号（拼原文链接用） */
    private String artCode;
}
