package com.ruoyi.system.service;

import com.ruoyi.system.domain.stock.StockIndustryStrength;
import com.ruoyi.system.domain.stock.StockStyleRotation;

import java.util.List;

/**
 * 周期层：风格轮动（大小盘/价值成长）+ 行业景气。
 */
public interface IStockCycleService
{
    /**
     * 取最近一个交易日分析并落库（风格轮动 + 行业景气）。
     */
    void analyze();

    /**
     * 最近一个交易日的风格轮动。
     */
    StockStyleRotation getLatestStyle();

    /**
     * 最近一个交易日的行业景气榜（按排名升序）。
     */
    List<StockIndustryStrength> getLatestIndustries();
}
