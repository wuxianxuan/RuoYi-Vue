package com.ruoyi.system.mapper;

import com.ruoyi.system.domain.stock.StockPlateGain;
import com.ruoyi.system.domain.stock.StockSelectedPlate;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/**
 * 板块监控 Mapper（手动选中板块 + 板块涨幅历史）
 */
public interface StockPlateMonitorMapper
{
    // ===== 选中板块 =====
    int insertSelectedPlate(@Param("plateName") String plateName);

    int deleteSelectedPlates(@Param("plateNames") List<String> plateNames);

    List<StockSelectedPlate> selectSelectedPlates();

    // ===== 板块涨幅 =====
    int insertPlateGain(StockPlateGain gain);

    /** 查询指定板块列表各自最新一条涨幅 */
    List<StockPlateGain> selectLatestGains(@Param("plateNames") List<String> plateNames);

    /** 查询某板块的涨幅历史（按时间倒序，limit 条） */
    List<StockPlateGain> selectGainHistory(@Param("plateName") String plateName, @Param("limit") int limit);

    // ===== 最近涨停成分股（含市场，用于拉行情） =====
    List<Map<String, Object>> selectRecentPlateStocks(@Param("startDate") String startDate);
}
