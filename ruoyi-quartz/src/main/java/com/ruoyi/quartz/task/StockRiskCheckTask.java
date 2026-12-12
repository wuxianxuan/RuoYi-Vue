package com.ruoyi.quartz.task;

import com.ruoyi.system.service.IStockRiskCheckService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * 任务11. 持仓排雷：读预购股分组，按 5 项检查写 stock_risk_check。
 *
 * @author ruoyi
 */
@Component("stockRiskCheckTask")
public class StockRiskCheckTask
{
    @Autowired
    private IStockRiskCheckService stockRiskCheckService;

    public void check()
    {
        stockRiskCheckService.check();
    }

    /**
     * 指定分组重跑（手动补数据用）
     */
    public void check(String groupName)
    {
        stockRiskCheckService.check(groupName, LocalDate.now());
    }
}
