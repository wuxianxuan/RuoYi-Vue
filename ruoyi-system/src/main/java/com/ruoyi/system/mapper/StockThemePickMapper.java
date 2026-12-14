package com.ruoyi.system.mapper;

import com.ruoyi.system.domain.stock.StockThemePick;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 题材选股（按财联社涨停历史聚合统计维度）。
 */
public interface StockThemePickMapper
{
    /**
     * 按题材聚合涨停数据，返回各股统计维度。
     *
     * @param plateName 题材名（模糊匹配 plate_secu_name）
     * @param days      近 N 日窗口（自然日）
     */
    List<StockThemePick> selectThemePick(@Param("plateName") String plateName, @Param("days") int days);
}
