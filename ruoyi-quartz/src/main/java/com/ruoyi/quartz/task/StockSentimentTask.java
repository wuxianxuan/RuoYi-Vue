package com.ruoyi.quartz.task;

import com.ruoyi.system.service.IStockSentimentService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 任务14. 情绪分析：涨停梯队归集 → 题材强度打分 → 主线榜单 + 情绪周期阶段。
 */
@Component("stockSentimentTask")
public class StockSentimentTask
{
    @Autowired
    private IStockSentimentService stockSentimentService;

    public void analyze()
    {
        stockSentimentService.analyze();
    }
}
