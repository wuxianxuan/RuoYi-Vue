package com.ruoyi.system.service;

/**
 * 技术选股固定分组维护：连续上涨、量价齐升、观察池、小幅回调、首板二板。
 */
public interface IStockTechnicalScreenService
{
    /**
     * 按最新日K重算五个固定分组，并全量覆盖成员。
     */
    void screen();

    /**
     * 按指定截止日重算，供历史回测使用。
     */
    void screen(java.time.LocalDate asOf);
}
