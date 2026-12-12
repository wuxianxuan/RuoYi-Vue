package com.ruoyi.web.controller.stock;

import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.system.service.IStockPickService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 盘后选股Controller（预期层）。
 *
 * @author ruoyi
 */
@RestController
@RequestMapping("/stock/pick")
public class StockPickController extends BaseController
{
    @Autowired
    private IStockPickService stockPickService;

    /**
     * 最近一次选股推荐
     */
    @GetMapping("/latest")
    public AjaxResult latest()
    {
        return success(stockPickService.getLatest());
    }
}
