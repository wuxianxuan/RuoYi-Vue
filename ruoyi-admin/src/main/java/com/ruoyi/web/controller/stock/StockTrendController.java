package com.ruoyi.web.controller.stock;

import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.system.service.IStockTrendService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 趋势选股 Controller：连续收红 / 节点趋势上升。
 */
@RestController
@RequestMapping("/stock/trend")
public class StockTrendController extends BaseController
{
    @Autowired
    private IStockTrendService stockTrendService;

    /**
     * 最近 days 天每天收红（按区间累计涨幅降序）
     */
    @GetMapping("/up")
    public AjaxResult up(@RequestParam(required = false) Integer days)
    {
        int d = days == null || days <= 0 ? 9 : Math.min(days, 60);
        return success(stockTrendService.listContinuousUp(d));
    }

    /**
     * 节点趋势上升：最近 days 天，每 group 条K线聚合为 1 个节点，允许 deviation 个节点偏离
     */
    @GetMapping("/nodes")
    public AjaxResult nodes(@RequestParam(required = false) Integer days,
                            @RequestParam(required = false) Integer group,
                            @RequestParam(required = false) Integer deviation)
    {
        int x = days == null || days <= 0 ? 30 : Math.min(days, 120);
        int y = group == null || group <= 0 ? 3 : Math.min(group, 30);
        int z = deviation == null || deviation < 0 ? 0 : Math.min(deviation, 30);
        return success(stockTrendService.listRisingNodes(x, y, z));
    }
}
