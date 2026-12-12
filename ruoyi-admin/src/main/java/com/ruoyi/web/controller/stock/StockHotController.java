package com.ruoyi.web.controller.stock;

import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.system.service.IStockHotService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * 涨停热门Controller（仅供主线情绪页「涨停股」下钻）
 *
 * @author ruoyi
 */
@RestController
@RequestMapping("/stock/hot")
public class StockHotController extends BaseController
{
    @Autowired
    private IStockHotService stockHotService;

    /**
     * 涨停热门列表
     */
    @GetMapping("/list")
    public TableDataInfo list(@RequestParam(required = false) String plateName,
                              @RequestParam(required = false) Integer days,
                              @RequestParam(required = false) String startDate,
                              @RequestParam(required = false) String endDate)
    {
        LocalDate end = parseDate(endDate, LocalDate.now());
        LocalDate start = parseDate(startDate, end.minusDays((days == null || days <= 0 ? 7 : days) - 1L));
        startPage();
        List<?> list = stockHotService.selectHotStocks(plateName, start, end);
        return getDataTable(list);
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
        catch (DateTimeParseException e)
        {
            return fallback;
        }
    }
}
