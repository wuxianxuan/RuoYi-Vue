package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.time.LocalDate;
import java.util.Date;

/**
 * 信号日记录：股票某次回调后首次满足条件的信号日。
 * 每只股票可有多条（每次回调后再满足记一条）。
 */
@Data
public class StockSignalRecord
{
    private Long id;

    private String stockCode;

    /** 信号日（回调后首次满足条件的交易日） */
    private LocalDate entryDate;

    private Date createTime;
}
