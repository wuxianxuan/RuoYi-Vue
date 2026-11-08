package com.ruoyi.web.runner;

import com.ruoyi.system.mapper.StockDailyQuoteMapper;
import com.ruoyi.system.service.IStockMarketBreadthService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.Date;
import java.util.List;

/**
 * 市场宽度历史回填。仅在显式传入 --stock.breadth.run=true 时启动。
 *
 * 用法：
 *   java -jar ruoyi-admin.jar --stock.breadth.run=true \
 *        --spring.quartz.auto-startup=false --server.port=0
 */
@Component
@ConditionalOnProperty(name = "stock.breadth.run", havingValue = "true")
public class StockBreadthRunner implements ApplicationRunner
{
    private static final Logger log = LoggerFactory.getLogger(StockBreadthRunner.class);

    @Autowired
    private IStockMarketBreadthService stockMarketBreadthService;

    @Autowired
    private StockDailyQuoteMapper stockDailyQuoteMapper;

    @Autowired
    private ConfigurableApplicationContext applicationContext;

    @Override
    public void run(ApplicationArguments args)
    {
        List<Date> dates = stockDailyQuoteMapper.selectRecentTradeDates(5000);
        int saved = 0;
        if (dates != null)
        {
            for (Date date : dates)
            {
                LocalDate tradeDate = new java.sql.Date(date.getTime()).toLocalDate();
                try
                {
                    if (stockMarketBreadthService.calculateAndSave(tradeDate) != null)
                    {
                        saved++;
                    }
                }
                catch (Exception e)
                {
                    log.error("市场宽度回填失败：{}", tradeDate, e);
                }
            }
        }
        log.info("市场宽度回填完成：日期 {} 个，成功 {} 个", dates == null ? 0 : dates.size(), saved);
        SpringApplication.exit(applicationContext, () -> 0);
        System.exit(0);
    }
}
