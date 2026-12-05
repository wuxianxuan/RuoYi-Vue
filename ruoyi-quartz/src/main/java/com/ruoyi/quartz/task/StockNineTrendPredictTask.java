package com.ruoyi.quartz.task;

import com.ruoyi.system.service.IStockTechnicalScreenService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 任务12. 9天趋势上涨 14:30 实时预测：取前置组，实时价算9日累计，排序取前N发邮件。
 */
@Component("stockNineTrendPredictTask")
public class StockNineTrendPredictTask
{
    @Autowired
    private IStockTechnicalScreenService stockTechnicalScreenService;

    public void predict()
    {
        stockTechnicalScreenService.predictNineTrendCandidates();
    }
}
