package com.ruoyi.web.runner;

import com.ruoyi.system.service.IStockTechnicalScreenService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * 只跑任务5 的回测模式（90个日历日全量重放），不触发任务6/7。
 * 用法：--stock.screen.backtest.date=2026-11-06
 */
@Component
@ConditionalOnProperty(name = "stock.screen.backtest.date")
public class StockScreenBacktestRunner implements ApplicationRunner
{
    private static final Logger log = LoggerFactory.getLogger(StockScreenBacktestRunner.class);

    @Autowired
    private IStockTechnicalScreenService stockTechnicalScreenService;

    @Autowired
    private ConfigurableApplicationContext applicationContext;

    @Value("${stock.screen.backtest.date}")
    private String date;

    @Override
    public void run(ApplicationArguments args)
    {
        try
        {
            log.info("任务5 回测模式：截止日 {}", date);
            stockTechnicalScreenService.screen(LocalDate.parse(date));
        }
        catch (Exception e)
        {
            log.error("任务5 回测模式执行失败", e);
        }
        SpringApplication.exit(applicationContext, () -> 0);
        System.exit(0);
    }
}
