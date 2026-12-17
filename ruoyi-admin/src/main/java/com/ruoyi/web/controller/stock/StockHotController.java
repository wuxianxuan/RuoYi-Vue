package com.ruoyi.web.controller.stock;

import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.system.service.IStockHotService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * 主线题材 Controller：题材热度热力图数据。
 */
@RestController
@RequestMapping("/stock/hot")
public class StockHotController extends BaseController
{
    @Autowired
    private IStockHotService stockHotService;

    /**
     * 板块热度题材时间线：近 N 天各题材每日涨停家数（热力图数据）
     */
    @GetMapping("/plateTimeline")
    public AjaxResult plateTimeline(@RequestParam(required = false) Integer days)
    {
        int n = (days == null || days <= 0) ? 30 : days;
        LocalDate end = LocalDate.now();
        LocalDate start = end.minusDays(n - 1L);
        return success(stockHotService.selectPlateTimeline(start, end));
    }
}
