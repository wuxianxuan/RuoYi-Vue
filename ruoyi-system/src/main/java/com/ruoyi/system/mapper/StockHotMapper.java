package com.ruoyi.system.mapper;

import com.ruoyi.system.domain.stock.StockHotDay;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.List;

/**
 * 主线题材 Mapper（题材热度）。
 */
public interface StockHotMapper
{
    /**
     * 窗口内每个题材每日的涨停家数（全部题材，不含「其他」）
     */
    List<StockHotDay> selectPlateDateCounts(@Param("start") LocalDate start,
                                            @Param("end") LocalDate end);
}
