package com.ruoyi.system.service;

import com.ruoyi.system.domain.stock.StockRiskCheck;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 3-5 天持仓排雷 Service
 *
 * @author ruoyi
 */
public interface IStockRiskCheckService
{
    /**
     * 按配置的默认分组跑一次排雷（今天）
     */
    int check();

    /**
     * 指定分组、指定基准日跑排雷，返回写入条数
     */
    int check(String groupName, LocalDate checkDate);

    /**
     * 按导入的股票代码列表跑排雷（不写入分组结果表）。
     * 返回 { total, rows, unknown }：rows 为检查结果，unknown 为未找到的代码。
     */
    Map<String, Object> checkTxt(List<String> codes, LocalDate checkDate);

    /**
     * 某分组最近一次排雷结果
     */
    List<StockRiskCheck> selectLatest(String groupName);

    /**
     * 周度复盘：和上周比，新增/解除的风险 + 近失名单（页面顶部提示用）
     */
    Map<String, Object> review(String groupName);

    /**
     * 当前排雷进度（供前端轮询展示进度条）
     */
    Map<String, Object> getProgress();
}
