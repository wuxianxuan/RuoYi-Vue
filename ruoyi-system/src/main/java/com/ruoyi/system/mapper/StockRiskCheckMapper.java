package com.ruoyi.system.mapper;

import com.ruoyi.system.domain.stock.StockRiskCheck;
import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

/**
 * 3-5 天持仓排雷结果 Mapper
 *
 * @author ruoyi
 */
public interface StockRiskCheckMapper
{
    /**
     * 查询某分组某日的排雷结果
     */
    List<StockRiskCheck> selectByGroup(@Param("groupName") String groupName,
                                       @Param("checkDate") Date checkDate);

    /**
     * 查询某分组最近一次检查日
     */
    Date selectLatestDate(@Param("groupName") String groupName);

    /**
     * 查询某分组最近的检查日列表（倒序）
     */
    List<Date> selectDates(@Param("groupName") String groupName, @Param("limit") int limit);

    /**
     * 删除某分组某日结果（重跑时先删后插）
     */
    int deleteByGroupAndDate(@Param("groupName") String groupName,
                             @Param("checkDate") Date checkDate);

    /**
     * 批量插入
     */
    int batchInsert(@Param("list") List<StockRiskCheck> list);
}
