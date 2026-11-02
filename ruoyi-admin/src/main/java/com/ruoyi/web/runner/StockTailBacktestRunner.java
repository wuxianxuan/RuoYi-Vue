package com.ruoyi.web.runner;

import com.ruoyi.system.mapper.StockKlineMapper;
import com.ruoyi.system.service.IStockTailRecommendEvalService;
import com.ruoyi.system.service.IStockTailRecommendService;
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

import java.util.List;

/**
 * 尾盘推荐历史回测运行器。只在显式传入 --stock.backtest.tail-run=true 时启动。
 * 仅回测库内已有 m5 分时的交易日；邮件请用 --stock.notify.enabled=false 关闭。
 */
@Component
@ConditionalOnProperty(name = "stock.backtest.tail-run", havingValue = "true")
public class StockTailBacktestRunner implements ApplicationRunner
{
    private static final Logger log = LoggerFactory.getLogger(StockTailBacktestRunner.class);

    @Autowired
    private StockKlineMapper stockKlineMapper;

    @Autowired
    private IStockTailRecommendService stockTailRecommendService;

    @Autowired
    private IStockTechnicalScreenService stockTechnicalScreenService;

    @Autowired
    private IStockTailRecommendEvalService stockTailRecommendEvalService;

    @Autowired
    private ConfigurableApplicationContext applicationContext;

    @Override
    public void run(ApplicationArguments args)
    {
        List<String> startValues = args.getOptionValues("stock.backtest.start");
        List<String> endValues = args.getOptionValues("stock.backtest.end");
        if (startValues == null || endValues == null)
        {
            log.error("尾盘回测缺少参数：--stock.backtest.start / --stock.backtest.end");
            exit(1);
            return;
        }
        String start = startValues.get(0);
        String end = endValues.get(0);
        List<String> dates = stockKlineMapper.selectDistinctMinuteDates(start, end);
        log.info("尾盘回测开始：{} ~ {}，有 m5 的交易日 {} 个", start, end, dates == null ? 0 : dates.size());
        if (dates == null || dates.isEmpty())
        {
            log.warn("区间内没有 m5 分时数据，跳过");
            exit(0);
            return;
        }

        int ok = 0;
        int failed = 0;
        for (String date : dates)
        {
            try
            {
                // 尾盘用的是“上一交易日的首板二板分组”，回测时先按 prevDate 重算任务5 分组
                String prevTradeDate = stockKlineMapper.selectMaxTradeDateBefore(date);
                if (prevTradeDate != null && !prevTradeDate.isEmpty())
                {
                    stockTechnicalScreenService.screen(java.time.LocalDate.parse(prevTradeDate));
                }
                stockTailRecommendService.execute(date);
                ok++;
                log.info("尾盘回测进度：{}/{}，日期 {}", ok, dates.size(), date);
            }
            catch (Exception e)
            {
                failed++;
                log.error("尾盘回测失败：{}", date, e);
            }
        }
        // 回测结束后恢复最后交易日分组，避免分组停留在倒数第二天
        stockTechnicalScreenService.screen(java.time.LocalDate.parse(end));
        try
        {
            stockTailRecommendEvalService.execute();
        }
        catch (Exception e)
        {
            log.error("尾盘回填失败", e);
            failed++;
        }
        log.info("尾盘回测完成：成功 {} 个交易日，失败 {} 个", ok, failed);
        exit(failed == 0 ? 0 : 1);
    }

    private void exit(int code)
    {
        SpringApplication.exit(applicationContext, () -> code);
        System.exit(code);
    }
}
