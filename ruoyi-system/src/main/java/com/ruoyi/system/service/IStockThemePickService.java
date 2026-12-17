package com.ruoyi.system.service;

import com.ruoyi.system.domain.stock.StockThemePick;

import java.util.List;

/**
 * 题材选股：该股最近一次涨停属于该题材，上一次涨停日距今天至少 3 个交易日，
 * 从上一次涨停日收盘到当天累计涨幅在 -10% ~ +10%，且期间每日涨跌幅均在 ±5% 以内的股票。
 */
public interface IStockThemePickService
{
    /**
     * @param plateName 题材名（如「机器人概念」）
     */
    List<StockThemePick> pick(String plateName);
}
