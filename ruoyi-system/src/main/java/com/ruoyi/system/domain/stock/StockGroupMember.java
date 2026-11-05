package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.util.Date;

/**
 * 分组成员（stock_group_stock）的入池时间。
 */
@Data
public class StockGroupMember
{
    private Long groupId;

    private String stockCode;

    /** 加入分组时间（观察池为首次入池日） */
    private Date createTime;

    /** 是否手工加入：1=手工，0=规则写入。观察池每日重算只替换规则成员 */
    private Integer isManual;
}
