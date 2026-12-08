package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.util.Date;

/**
 * 手动选中的热门板块监控
 */
@Data
public class StockSelectedPlate
{
    private Long id;

    private String plateName;

    private Date createTime;
}
