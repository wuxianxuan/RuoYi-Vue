package com.ruoyi.system.service;

/**
 * 技术选股固定分组维护：连续上涨5日（每日覆盖）、连续上涨10日（候选池）、连续上涨观察池（合格累积池）、跌停反转（5日窗口）。
 */
public interface IStockTechnicalScreenService
{
    /**
     * 按最新日K重算固定分组：日常只加载最近10个交易日；观察池保留已有成员并追加新合格。
     */
    void screen();

    /**
     * 按指定截止日重算，供历史回测/补数据：加载90个日历日做全量重放。
     */
    void screen(java.time.LocalDate asOf);
}
