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
 * 题材选股 Controller（按财联社历史涨停数据统计维度）。
 */
@RestController
@RequestMapping("/stock/theme")
public class StockThemePickController extends BaseController
{
    @Autowired
    private IStockThemePickService stockThemePickService;

    /**
     * 题材选股：plateName=电力&days=20
     */
    @GetMapping("/pick")
    public AjaxResult pick(@RequestParam String plateName,
                           @RequestParam(defaultValue = "20") int days)
    {
        return success(stockThemePickService.pick(plateName, days));
    }
}
