package com.ruoyi.web.runner;

import com.ruoyi.system.mapper.StockKlineMapper;
import com.ruoyi.system.service.IStockRecommendPoolService;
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

import java.time.LocalDate;
import java.util.List;

/**
 * 历史回测/补数据运行器。仅在显式传入 --stock.backtest.run=true 时启动，
 * 正常启动不会执行。
 *
 * 用法：
 *   java -jar ruoyi-admin.jar --stock.backtest.run=true \
 *        --stock.backtest.start=2026-08-01 --stock.backtest.end=2026-10-30 \
 *        --spring.quartz.auto-startup=false --server.port=0
 */
@Component
@ConditionalOnProperty(name = "stock.backtest.run", havingValue = "true")
public class StockBacktestRunner implements ApplicationRunner
{
    private static final Logger log = LoggerFactory.getLogger(StockBacktestRunner.class);

    @Autowired
    private StockKlineMapper stockKlineMapper;

    @Autowired
    private IStockTechnicalScreenService technicalScreenService;

    @Autowired
    private IStockRecommendPoolService recommendPoolService;

    @Autowired
    private ConfigurableApplicationContext applicationContext;

    @Override
    public void run(ApplicationArguments args)
    {
        String start = args.getOptionValues("stock.backtest.start") == null
                ? null : args.getOptionValues("stock.backtest.start").get(0);
        String end = args.getOptionValues("stock.backtest.end") == null
                ? null : args.getOptionValues("stock.backtest.end").get(0);
        if (start == null || end == null)
        {
            log.error("回测缺少参数：--stock.backtest.start / --stock.backtest.end");
            exit(1);
            return;
        }

        List<String> dates = stockKlineMapper.selectDistinctTradeDates(start, end);
        log.info("回测开始：{} ~ {}，交易日 {} 个", start, end, dates == null ? 0 : dates.size());
        if (dates == null || dates.isEmpty())
        {
            log.warn("回测区间没有日K交易日，结束");
            exit(0);
            return;
        }

        int ok = 0;
        int failed = 0;
        for (String date : dates)
        {
            try
            {
                LocalDate dataDate = LocalDate.parse(date);
                // 任务5：按历史截止日重算 3 个固定分组
                technicalScreenService.screen(dataDate);
                // 任务6：基于该日分组生成次日推荐池
                recommendPoolService.buildPool(dataDate);
                ok++;
                if (ok % 5 == 0 || ok == dates.size())
                {
                    log.info("回测进度：{}/{}，当前数据日 {}", ok, dates.size(), date);
                }
            }
            catch (Exception e)
            {
                failed++;
                log.error("回测失败：数据日 {}", date, e);
            }
        }
        log.info("回测完成：成功 {} 个交易日，失败 {} 个", ok, failed);
        exit(failed == 0 ? 0 : 1);
    }

    private void exit(int code)
    {
        SpringApplication.exit(applicationContext, () -> code);
        System.exit(code);
    }
}
