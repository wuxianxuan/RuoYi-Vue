package com.ruoyi.quartz.task;

import com.ruoyi.system.service.IStockCycleService;
import com.ruoyi.system.service.IStockMarketBreadthService;
import com.ruoyi.system.service.IStockMarketRegimeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 盘后分析任务：市场宽度 + 环境档位 + 周期分析（风格轮动 + 行业景气）。
 * 与数据同步（任务1）解耦，可独立重跑，无需重拉K线。
 * 调用目标字符串: stockPostCloseAnalysisTask.analyze()
 * 建议 cron: 0 45 15 ? * MON-FRI
 *
 * @author ruoyi
 */
@Component("stockPostCloseAnalysisTask")
public class StockPostCloseAnalysisTask
{
    private static final Logger log = LoggerFactory.getLogger(StockPostCloseAnalysisTask.class);

    @Autowired
    private IStockMarketBreadthService stockMarketBreadthService;

    @Autowired
    private IStockMarketRegimeService stockMarketRegimeService;

    @Autowired
    private IStockCycleService stockCycleService;

    public void analyze()
    {
        // 1) 市场涨跌宽度
        try
        {
            stockMarketBreadthService.calculateAndSaveLatest();
        }
        catch (Exception e)
        {
            log.error("市场宽度统计失败", e);
        }

        // 2) 环境档位
        try
        {
            stockMarketRegimeService.calculateAndSaveLatest();
        }
        catch (Exception e)
        {
            log.error("环境档位判定失败", e);
        }

        // 3) 周期分析（风格轮动 + 行业景气）
        try
        {
            stockCycleService.analyze();
        }
        catch (Exception e)
        {
            log.error("周期分析失败", e);
        }

        log.info("盘后分析完成（市场宽度 + 环境档位 + 周期分析）");
    }
}
