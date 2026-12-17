package com.ruoyi.web.controller.stock;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import com.ruoyi.system.domain.stock.Stock;
import com.ruoyi.system.domain.stock.StockGroup;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.system.service.IStockGroupService;

/**
 * 股票分组Controller
 *
 * @author ruoyi
 */
@RestController
@RequestMapping("/stock/group")
public class StockGroupController extends BaseController
{
    @Autowired
    private IStockGroupService stockGroupService;

    @GetMapping("/list")
    public TableDataInfo list(StockGroup stockGroup)
    {
        startPage();
        List<StockGroup> list = stockGroupService.selectGroupList(stockGroup);
        return getDataTable(list);
    }

    @GetMapping(value = "/{id}")
    public AjaxResult getInfo(@PathVariable Long id)
    {
        return success(stockGroupService.selectGroupById(id));
    }

    @Log(title = "股票分组", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@Validated @RequestBody StockGroup stockGroup)
    {
        stockGroup.setCreateBy(getUsername());
        return toAjax(stockGroupService.insertGroup(stockGroup));
    }

    @Log(title = "股票分组", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody StockGroup stockGroup)
    {
        stockGroup.setUpdateBy(getUsername());
        return toAjax(stockGroupService.updateGroup(stockGroup));
    }

    @Log(title = "股票分组", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids)
    {
        return toAjax(stockGroupService.deleteGroupByIds(ids));
    }

    @GetMapping("/all")
    public AjaxResult listAll()
    {
        List<StockGroup> list = stockGroupService.selectGroupList(new StockGroup());
        return success(list);
    }

    /**
     * 导出分组股票代码（TXT，一行一个代码）
     */
    @Log(title = "股票分组", businessType = BusinessType.EXPORT)
    @PostMapping("/{id}/stocks/exportTxt")
    public void exportStocksTxt(@PathVariable Long id, HttpServletResponse response) throws IOException
    {
        StockGroup group = stockGroupService.selectGroupById(id);
        if (group == null)
        {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "分组不存在");
            return;
        }
        List<Stock> list = stockGroupService.selectStocksByGroupId(id);
        StringBuilder sb = new StringBuilder();
        if (list != null)
        {
            for (Stock stock : list)
            {
                if (stock.getStockCode() != null && !stock.getStockCode().isEmpty())
                {
                    sb.append(stock.getStockCode()).append('\n');
                }
            }
        }
        response.setContentType("text/plain;charset=utf-8");
        response.setHeader("Content-Disposition", "attachment; filename=group_stocks.txt");
        response.getWriter().write(sb.toString());
    }

    /**
     * 从 TXT/SEL 解析出的股票代码导入分组（自动去重、跳过不存在/已存在）
     */
    @Log(title = "股票分组", businessType = BusinessType.IMPORT)
    @PostMapping("/{id}/stocks/import")
    public AjaxResult importStocks(@PathVariable Long id, @RequestBody String[] stockCodes)
    {
        Map<String, Object> result = stockGroupService.importGroupStocks(id, stockCodes);
        AjaxResult ajax = AjaxResult.success(String.valueOf(result.get("message")));
        ajax.put("result", result);
        return ajax;
    }

    /**
     * 获取分组下的股票列表（分页）
     */
    @GetMapping("/{id}/stocks")
    public TableDataInfo getStocks(@PathVariable Long id)
    {
        startPage();
        List<Stock> list = stockGroupService.selectStocksByGroupId(id);
        return getDataTable(list);
    }

    /**
     * 批量添加股票到分组
     */
    @Log(title = "股票分组", businessType = BusinessType.UPDATE)
    @PostMapping("/{id}/stocks")
    public AjaxResult addStocks(@PathVariable Long id, @RequestBody String[] stockCodes)
    {
        return toAjax(stockGroupService.insertGroupStocks(id, stockCodes));
    }

    /**
     * 从分组中移除股票
     */
    @Log(title = "股票分组", businessType = BusinessType.UPDATE)
    @DeleteMapping("/{id}/stocks")
    public AjaxResult removeStocks(@PathVariable Long id, @RequestBody String[] stockCodes)
    {
        return toAjax(stockGroupService.deleteGroupStocks(id, stockCodes));
    }

    /**
     * 一键清空分组下的全部股票
     */
    @Log(title = "股票分组", businessType = BusinessType.UPDATE)
    @DeleteMapping("/{id}/stocks/all")
    public AjaxResult clearStocks(@PathVariable Long id)
    {
        int count = stockGroupService.clearGroupStocks(id);
        return success("已清空 " + count + " 只股票");
    }

    /**
     * 查询不在该分组的股票（用于新增弹窗）
     */
    @GetMapping("/{id}/stocks/exclude")
    public TableDataInfo listExcludeStocks(@PathVariable Long id, Stock stock)
    {
        startPage();
        List<Stock> list = stockGroupService.selectStocksNotInGroup(id, stock);
        return getDataTable(list);
    }
}
