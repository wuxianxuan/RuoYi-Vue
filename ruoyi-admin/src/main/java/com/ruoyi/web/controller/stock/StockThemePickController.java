package com.ruoyi.web.controller.stock;

import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.system.service.IStockThemePickService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 题材选股 Controller。
 */
@RestController
@RequestMapping("/stock/theme")
public class StockThemePickController extends BaseController
{
    @Autowired
    private IStockThemePickService stockThemePickService;

    /**
     * 题材选股：plateName=机器人概念
     */
    @GetMapping("/pick")
    public AjaxResult pick(@RequestParam String plateName)
    {
        return success(stockThemePickService.pick(plateName));
    }
}
