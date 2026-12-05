package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.time.LocalDate;
import java.util.Date;

/**
 * 重复突破记录：观察池股票回调后再次满足条件，每次间隔 ≥10 交易日。
 */
@Data
public class StockReentryRecord
{
    private Long id;

    private String stockCode;

    /** 重复突破信号日 */
    private LocalDate entryDate;

    private Date createTime;
}
