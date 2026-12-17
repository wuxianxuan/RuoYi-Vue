package com.ruoyi.web.controller.stock;

import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.system.service.IStockRiskCheckService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 股票排雷Controller
 *
 * @author ruoyi
 */
@RestController
@RequestMapping("/stock/risk")
public class StockRiskController extends BaseController
{
    @Autowired
    private IStockRiskCheckService stockRiskCheckService;

    /**
     * 排雷进度（前端轮询展示进度条）
     */
    @GetMapping("/progress")
    public AjaxResult progress()
    {
        return success(stockRiskCheckService.getProgress());
    }

    /**
     * 某分组最近一次排雷结果
     */
    @GetMapping("/latest")
    public AjaxResult latest(@RequestParam(defaultValue = "预购股") String groupName)
    {
        return success(stockRiskCheckService.selectLatest(groupName));
    }

    /**
     * 周度复盘：与上周相比的新增/解除 + 近失名单
     */
    @GetMapping("/review")
    public AjaxResult review(@RequestParam(defaultValue = "预购股") String groupName)
    {
        return success(stockRiskCheckService.review(groupName));
    }

    /**
     * 立即重跑（不等定时任务）
     */
    @Log(title = "股票排雷", businessType = BusinessType.OTHER)
    @PostMapping("/run")
    public AjaxResult run(@RequestParam(defaultValue = "预购股") String groupName)
    {
        int count = stockRiskCheckService.check(groupName, java.time.LocalDate.now());
        return success("已检查 " + count + " 只");
    }

    /**
     * TXT 导入排雷：按代码列表逐只检查（结果不写入分组表）
     */
    @Log(title = "股票排雷", businessType = BusinessType.OTHER)
    @PostMapping("/checkTxt")
    public AjaxResult checkTxt(@RequestBody List<String> codes)
    {
        return success(stockRiskCheckService.checkTxt(codes, java.time.LocalDate.now()));
    }
}
