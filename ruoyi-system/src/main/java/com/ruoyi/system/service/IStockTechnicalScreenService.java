package com.ruoyi.system.service;

/**
 * 技术选股固定分组维护：连续上涨（每日覆盖）、观察池（连涨入池，ATR/时间止损出池）、首板二板。
 */
public interface IStockTechnicalScreenService
{
    /**
     * 按最新日K重算固定分组：连续上涨/首板二板全量覆盖，观察池按出池规则全量重算。
     */
    void screen();

    /**
     * 按指定截止日重算，供历史回测使用。
     */
    void screen(java.time.LocalDate asOf);
}
