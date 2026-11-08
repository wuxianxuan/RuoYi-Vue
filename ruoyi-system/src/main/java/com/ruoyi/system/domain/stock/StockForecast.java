package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.time.LocalDate;

/**
 * 业绩预告（东财 RPT_PUBLIC_OP_NEWPREDICT，排雷用）
 *
 * @author ruoyi
 */
@Data
public class StockForecast
{
    /** 公告日 */
    private LocalDate notice;

    /** 报告期 */
    private LocalDate report;

    /** 预告类型：预增/预减/预亏/首亏/续亏/下修… */
    private String type;
}
