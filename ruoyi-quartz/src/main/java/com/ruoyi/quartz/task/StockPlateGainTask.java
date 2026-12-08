package com.ruoyi.quartz.task;

import com.ruoyi.system.service.IStockPlateMonitorService;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Component;

/**
 * 板块涨幅监控任务：开盘期间每半小时，计算各选中热门板块的实时平均涨幅。
 */
@Component("stockPlateGainTask")
public class StockPlateGainTask
{
    @Resource
    private IStockPlateMonitorService plateMonitorService;

    /** 无参调用 */
    public void calc()
    {
        plateMonitorService.calcPlateGains();
    }
}
