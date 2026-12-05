package com.ruoyi.web.controller.stock;

import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.system.domain.stock.StockHotStock;
import com.ruoyi.system.service.IStockHotService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * 涨停热门Controller
 *
 * 按「板块名称 + 涨停时间范围」查财联社涨停股，前端展示日K/分时趋势。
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
     *
     * @param plateName 板块名称（模糊）
     * @param days      最近天数（默认 7，startDate/endDate 优先）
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

    /**
     * 板块候选（按区间内涨停次数排序）
     */
    @GetMapping("/plates")
    public AjaxResult plates(@RequestParam(required = false) String keyword,
                             @RequestParam(required = false) Integer days)
    {
        int n = (days == null || days <= 0) ? 30 : days;
        LocalDate end = LocalDate.now();
        LocalDate start = end.minusDays(n - 1L);
        return success(stockHotService.selectPlateOptions(keyword, start, end));
    }

    /**
     * 板块热度甘特图：近 N 天涨停家数 top 板块的每日涨停家数
     *
     * @param endDate 参照日（可选，默认今天）；窗口为 [endDate - (days-1), endDate]
     */
    @GetMapping("/calendar")
    public AjaxResult calendar(@RequestParam(required = false) Integer days,
                               @RequestParam(required = false) Integer limit,
                               @RequestParam(required = false) String endDate)
    {
        int n = (days == null || days <= 0) ? 30 : days;
        LocalDate end = parseDate(endDate, LocalDate.now());
        LocalDate start = end.minusDays(n - 1L);
        return success(stockHotService.selectPlateDaily(start, end, limit == null ? 40 : limit));
    }

    /**
     * 导出 TXT：一行一个股票代码（与当前筛选条件一致）
     */
    @Log(title = "涨停热门", businessType = BusinessType.EXPORT)
    @PostMapping("/exportTxt")
    public void exportTxt(HttpServletResponse response,
                          @RequestParam(required = false) String plateName,
                          @RequestParam(required = false) Integer days,
                          @RequestParam(required = false) String startDate,
                          @RequestParam(required = false) String endDate) throws IOException
    {
        LocalDate end = parseDate(endDate, LocalDate.now());
        LocalDate start = parseDate(startDate, end.minusDays((days == null || days <= 0 ? 7 : days) - 1L));
        List<StockHotStock> list = stockHotService.selectHotStocks(plateName, start, end);

        StringBuilder sb = new StringBuilder();
        for (StockHotStock stock : list)
        {
            if (stock.getStockCode() != null && !stock.getStockCode().isEmpty())
            {
                sb.append(stock.getStockCode()).append('\n');
            }
        }
        response.setContentType("text/plain;charset=utf-8");
        response.setHeader("Content-Disposition", "attachment; filename=hot_stocks.txt");
        response.getWriter().write(sb.toString());
    }

    /**
     * 生成板块分组：取该板块股票，筛选参照日最近6个交易日趋势上涨的，写入同名分组
     */
    @Log(title = "涨停热门-生成板块分组", businessType = BusinessType.INSERT)
    @PostMapping("/createPlateGroup")
    public AjaxResult createPlateGroup(@RequestParam String plateName,
                                       @RequestParam String refDate)
    {
        return success(stockHotService.createPlateGroup(plateName, refDate));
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
