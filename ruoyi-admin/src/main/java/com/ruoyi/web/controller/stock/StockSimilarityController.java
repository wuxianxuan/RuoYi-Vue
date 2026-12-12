package com.ruoyi.web.controller.stock;

import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.system.service.IStockSimilarityService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 相似形态匹配 Controller（P5）。
 */
@RestController
@RequestMapping("/stock/similarity")
public class StockSimilarityController extends BaseController
{
    @Autowired
    private IStockSimilarityService stockSimilarityService;

    @GetMapping("/find")
    public AjaxResult find(@RequestParam String stockCode,
                           @RequestParam(required = false) Integer windowDays,
                           @RequestParam(required = false) Integer topK)
    {
        return success(stockSimilarityService.findSimilar(stockCode, windowDays, topK));
    }
}
