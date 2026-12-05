package com.ruoyi.system.service;

/**
 * 技术选股固定分组维护：连涨8天突破（购入推荐，邮件推送）、连涨9天突破、9天趋势上涨（三者每日全量覆盖），
 * 观察池（连涨9天突破 + 9天趋势上涨 的合格股票累积池，手动维护）。
 */
public interface IStockTechnicalScreenService
{
    /**
     * 按最新日K重算固定分组：快照组每日全量覆盖，观察池累积追加。
     */
    void screen();

    /**
     * 按指定截止日重算，供历史回测/补数据。
     */
    void screen(java.time.LocalDate asOf);

    /**
     * 14:30 实时预测：取「9天趋势上涨前置」组股票，用实时价算9日累计≥阈值，排序取前N，发邮件。
     */
    void predictNineTrendCandidates();
}
