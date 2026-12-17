package com.ruoyi.quartz.task;

import com.ruoyi.system.service.IStockQuoteSyncService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 盘中行情刷新（轻量）：只刷新实时行情（现价/涨跌幅），不做情绪/推荐/邮件。
 * 调用目标字符串: stockIntradayQuoteTask.refresh()
 * cron: 0 45 9,10,13,14 ? * MON-FRI
 *
 * @author ruoyi
 */
@Component("stockIntradayQuoteTask")
public class StockIntradayQuoteTask
{
    private static final Logger log = LoggerFactory.getLogger(StockIntradayQuoteTask.class);

    @Autowired
    private IStockQuoteSyncService stockQuoteSyncService;

    public void refresh()
    {
        try
        {
            stockQuoteSyncService.syncDailyQuote();
        }
        catch (Exception e)
        {
            log.error("盘中行情刷新失败", e);
        }
    }
}
