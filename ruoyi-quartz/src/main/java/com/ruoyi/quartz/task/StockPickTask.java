package com.ruoyi.quartz.task;

import com.ruoyi.system.service.IStockPickService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 盘后选股任务（预期层）：主线内选股，落预购股 + stock_pick。
 * 调用目标字符串: stockPickTask.pick()
 * 建议 cron: 0 15 16 * * ?（交易日下午4:15，情绪分析之后）
 *
 * @author ruoyi
 */
@Component("stockPickTask")
public class StockPickTask
{
    @Autowired
    private IStockPickService stockPickService;

    public void pick()
    {
        stockPickService.pick();
    }
}
