package com.ruoyi.system.service;

import com.ruoyi.system.domain.stock.StockPlateGain;
import com.ruoyi.system.domain.stock.StockSelectedPlate;

import java.util.List;
import java.util.Map;

/**
 * 板块监控 Service（手动选中热门板块 + 每半小时算板块涨幅）
 */
public interface IStockPlateMonitorService
{
    /** 板块候选（从涨停热门取，按涨停次数排序） */
    List<Map<String, Object>> selectPlateOptions(String keyword);

    /** 已选中的板块 */
    List<StockSelectedPlate> listSelectedPlates();

    /** 添加选中板块 */
    int addPlates(List<String> plateNames);

    /** 移除选中板块 */
    int removePlates(List<String> plateNames);

    /** 计算并落库各选中板块的实时平均涨幅 */
    void calcPlateGains();

    /** 各选中板块最新一条涨幅 */
    List<StockPlateGain> listLatestGains();

    /** 某板块涨幅历史 */
    List<StockPlateGain> listGainHistory(String plateName);
}
