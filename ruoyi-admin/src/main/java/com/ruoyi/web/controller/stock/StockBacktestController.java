package com.ruoyi.web.controller.stock;

import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.system.domain.stock.StockBacktestSummary;
import com.ruoyi.system.service.IStockBacktestService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * 回测引擎 Controller（P4）。
 */
@RestController
@RequestMapping("/stock/backtest")
public class StockBacktestController extends BaseController
{
    @Autowired
    private IStockBacktestService stockBacktestService;

    /**
     * 回测指定区间（默认最近 90 个日历日），返回 R 口径绩效摘要 + 交易明细。
     */
    @GetMapping("/run")
    public AjaxResult run(@RequestParam(required = false) String start,
                          @RequestParam(required = false) String end)
    {
        LocalDate endDate = parseDate(end, LocalDate.now());
        LocalDate startDate = parseDate(start, endDate.minusDays(90));
        StockBacktestSummary summary = stockBacktestService.run(startDate, endDate);
        return success(summary);
    }

    private LocalDate parseDate(String text, LocalDate fallback)
    {
        if (text == null || text.trim().isEmpty())
        {
            return fallback;
        }
        try
        {
            return LocalDate.parse(text.trim());
        }
        catch (Exception e)
        {
            return fallback;
        }
    }
}
