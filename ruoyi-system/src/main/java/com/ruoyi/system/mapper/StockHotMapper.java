package com.ruoyi.system.mapper;

import com.ruoyi.system.domain.stock.StockHotDay;
import com.ruoyi.system.domain.stock.StockHotStock;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 涨停热门 Mapper
 *
 * @author ruoyi
 */
public interface StockHotMapper
{
    /**
     * 按板块名称 + 涨停时间范围，聚合涨停股
     */
    List<StockHotStock> selectHotStocks(@Param("plateName") String plateName,
                                        @Param("start") LocalDate start,
                                        @Param("end") LocalDate end);

    /**
     * 板块名称候选（按区间内涨停次数排序）
     */
    List<Map<String, Object>> selectPlateOptions(@Param("keyword") String keyword,
                                                 @Param("start") LocalDate start,
                                                 @Param("end") LocalDate end);

    /**
     * 近 N 天涨停家数最多的板块，及其每日涨停家数（甘特图用）
     */
    List<StockHotDay> selectPlateDaily(@Param("start") LocalDate start,
                                       @Param("end") LocalDate end,
                                       @Param("limit") int limit);

    /**
     * 某板块下的股票代码（去重）
     */
    List<String> selectCodesByPlate(@Param("plateName") String plateName);
}
