package com.ruoyi.web.controller.stock;

import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.system.service.IStockPlateMonitorService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 板块监控Controller（手动选中热门板块 + 板块涨幅）
 */
@RestController
@RequestMapping("/stock/plate-monitor")
public class StockPlateMonitorController extends BaseController
{
    @Autowired
    private IStockPlateMonitorService plateMonitorService;

    /** 板块候选 */
    @GetMapping("/options")
    public AjaxResult options(@RequestParam(required = false) String keyword)
    {
        return success(plateMonitorService.selectPlateOptions(keyword));
    }

    /** 已选中板块 */
    @GetMapping("/selected")
    public AjaxResult selected()
    {
        return success(plateMonitorService.listSelectedPlates());
    }

    /** 添加选中板块 */
    @Log(title = "板块监控-添加板块", businessType = BusinessType.INSERT)
    @PostMapping("/add")
    public AjaxResult add(@RequestBody List<String> plateNames)
    {
        return success(plateMonitorService.addPlates(plateNames));
    }

    /** 移除选中板块 */
    @Log(title = "板块监控-移除板块", businessType = BusinessType.DELETE)
    @DeleteMapping("/remove")
    public AjaxResult remove(@RequestBody List<String> plateNames)
    {
        return success(plateMonitorService.removePlates(plateNames));
    }

    /** 各选中板块最新涨幅 */
    @GetMapping("/gains")
    public AjaxResult gains()
    {
        return success(plateMonitorService.listLatestGains());
    }

    /** 某板块涨幅历史 */
    @GetMapping("/history/{plateName}")
    public AjaxResult history(@PathVariable String plateName)
    {
        return success(plateMonitorService.listGainHistory(plateName));
    }

    /** 手动触发一次涨幅计算 */
    @Log(title = "板块监控-计算涨幅", businessType = BusinessType.OTHER)
    @PostMapping("/calc")
    public AjaxResult calc()
    {
        plateMonitorService.calcPlateGains();
        return success();
    }
}
