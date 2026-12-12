package com.ruoyi.system.mapper;

import com.ruoyi.system.domain.stock.StockHotStock;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.List;

/**
 * 涨停热门 Mapper
 */
public interface StockHotMapper
{
    /**
     * 按板块名称 + 涨停时间范围，聚合涨停股
     */
    List<StockHotStock> selectHotStocks(@Param("plateName") String plateName,
                                        @Param("start") LocalDate start,
                                        @Param("end") LocalDate end);
}
