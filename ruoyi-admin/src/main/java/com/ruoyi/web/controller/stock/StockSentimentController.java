package com.ruoyi.web.controller.stock;

import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.system.domain.stock.StockMarketSentiment;
import com.ruoyi.system.service.IStockCycleService;
import com.ruoyi.system.service.IStockMarketRegimeService;
import com.ruoyi.system.service.IStockSentimentService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Collections;

/**
 * 情绪层 Controller：情绪周期阶段 + 主线题材榜单。
 */
@RestController
@RequestMapping("/stock/sentiment")
public class StockSentimentController extends BaseController
{
    @Autowired
    private IStockSentimentService stockSentimentService;

    @Autowired
    private IStockMarketRegimeService stockMarketRegimeService;

    @Autowired
    private IStockCycleService stockCycleService;

    /**
     * 最近一个交易日的风格轮动（大小盘/价值成长）。
     */
    @GetMapping("/style")
    public AjaxResult style()
    {
        return success(stockCycleService.getLatestStyle());
    }

    /**
     * 最近一个交易日的行业景气榜。
     */
    @GetMapping("/industries")
    public AjaxResult industries()
    {
        return success(stockCycleService.getLatestIndustries());
    }

    /**
     * 某行业近 N 个交易日的趋势（每日平均涨跌幅 + 累计涨幅）。
     */
    @GetMapping("/industry-trend")
    public AjaxResult industryTrend(@RequestParam String industry,
                                    @RequestParam(defaultValue = "30") int days)
    {
        return success(stockCycleService.getIndustryTrend(industry, days));
    }

    /**
     * 最近一个交易日的环境档位（周期层）。
     */
    @GetMapping("/regime")
    public AjaxResult regime()
    {
        return success(stockMarketRegimeService.getLatest());
    }

    /**
     * 最近一个交易日的情绪周期阶段。
     */
    @GetMapping("/latest")
    public AjaxResult latest()
    {
        return success(stockSentimentService.getLatestSentiment());
    }

    /**
     * 主线题材榜单：不传 date 取最近一个交易日。
     */
    @GetMapping("/themes")
    public AjaxResult themes(@RequestParam(required = false) String date)
    {
        LocalDate d;
        if (date != null && !date.trim().isEmpty())
        {
            d = LocalDate.parse(date.trim());
        }
        else
        {
            StockMarketSentiment s = stockSentimentService.getLatestSentiment();
            if (s == null || s.getTradeDate() == null)
            {
                return success(Collections.emptyList());
            }
            d = new java.sql.Date(s.getTradeDate().getTime()).toLocalDate();
        }
        return success(stockSentimentService.getThemeLinesByDate(d));
    }
}
