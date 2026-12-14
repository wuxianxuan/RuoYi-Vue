package com.ruoyi.system.service;

import com.ruoyi.system.domain.stock.StockThemePick;

import java.util.List;

/**
 * 题材选股：按财联社历史涨停数据统计维度打分，选出题材内入手候选。
 */
public interface IStockThemePickService
{
    /**
     * @param plateName 题材名（如「电力」）
     * @param days      近 N 日窗口（自然日，默认 20）
     */
    List<StockThemePick> pick(String plateName, int days);
}
