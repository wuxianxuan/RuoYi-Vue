package com.ruoyi.web.controller.stock;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

import com.ruoyi.system.domain.stock.StockKline;
import com.ruoyi.system.service.IStockKlineService;
import com.ruoyi.system.service.IStockMarketBreadthService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;

/**
 * K线查询Controller
 *
 * @author ruoyi
 */
@RestController
@RequestMapping("/stock/kline")
public class StockKlineController extends BaseController
{
    @Autowired
    private IStockKlineService stockKlineService;

    @Autowired
    private IStockMarketBreadthService stockMarketBreadthService;

    @GetMapping("/query")
    public AjaxResult query(String stockCode, String klineType, String startDate, String endDate)
    {
        List<StockKline> list = stockKlineService.getKline(stockCode, klineType, startDate, endDate);
        return success(list);
    }

    /**
     * 查询日期区间内的市场涨跌宽度，供日K悬浮窗 tooltip 使用。
     */
    @GetMapping("/breadth")
    public AjaxResult breadth(String startDate, String endDate)
    {
        if (startDate == null || endDate == null)
        {
            return AjaxResult.error("日期不能为空");
        }
        LocalDate start;
        LocalDate end;
        try
        {
            start = LocalDate.parse(startDate);
            end = LocalDate.parse(endDate);
        }
        catch (DateTimeParseException e)
        {
            return AjaxResult.error("日期格式不正确，应为 yyyy-MM-dd");
        }
        return success(stockMarketBreadthService.selectByDateRange(start, end));
    }
}
