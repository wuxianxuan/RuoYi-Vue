package com.ruoyi.quartz.task;

import com.ruoyi.system.service.IStockTechnicalScreenService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 任务5. 技术选股固定分组：连续上涨、观察池（连涨入池，ATR20 回撤/时间止损出池）、首板二板。
 */
@Component("stockTechnicalScreenTask")
public class StockTechnicalScreenTask
{
    @Autowired
    private IStockTechnicalScreenService stockTechnicalScreenService;

    public void screen()
    {
        stockTechnicalScreenService.screen();
    }

    /**
     * 指定截止日重算，供回测/补数据使用（yyyy-MM-dd）。
     */
    public void screen(String date)
    {
        stockTechnicalScreenService.screen(java.time.LocalDate.parse(date));
    }
}
