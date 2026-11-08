package com.ruoyi.web.runner;

import com.ruoyi.system.service.IStockTechnicalScreenService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;

/**
 * 手动执行一次任务5 日常模式（最近10个交易日，不回放180天）。
 * 仅显式传入 --stock.screen.daily.run=true 时启动。
 */
@Component
@ConditionalOnProperty(name = "stock.screen.daily.run", havingValue = "true")
public class StockDailyScreenRunner implements ApplicationRunner
{
    private static final Logger log = LoggerFactory.getLogger(StockDailyScreenRunner.class);

    @Autowired
    private IStockTechnicalScreenService stockTechnicalScreenService;

    @Autowired
    private ConfigurableApplicationContext applicationContext;

    @Override
    public void run(ApplicationArguments args)
    {
        try
        {
            stockTechnicalScreenService.screen();
        }
        catch (Exception e)
        {
            log.error("任务5 日常模式执行失败", e);
        }
        SpringApplication.exit(applicationContext, () -> 0);
        System.exit(0);
    }
}
