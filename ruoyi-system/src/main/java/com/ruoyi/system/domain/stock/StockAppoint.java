package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.time.LocalDate;

/**
 * 财报预约披露日期（东财 RPT_PUBLIC_BS_APPOIN，排雷用）
 *
 * @author ruoyi
 */
@Data
public class StockAppoint
{
    /** 预约披露日 */
    private LocalDate date;

    /** 报告名称，如「2026年三季报」 */
    private String report;

    /** 报告期 */
    private LocalDate reportDate;

    /** 实际披露日（空表示未披露） */
    private LocalDate actual;
}
