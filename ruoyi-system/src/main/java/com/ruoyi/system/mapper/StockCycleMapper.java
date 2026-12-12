package com.ruoyi.system.mapper;

import com.ruoyi.system.domain.stock.StockIndustryStrength;
import com.ruoyi.system.domain.stock.StockStyleRotation;
import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

public interface StockCycleMapper
{
    int upsertStyle(StockStyleRotation style);

    int upsertIndustry(StockIndustryStrength industry);

    int deleteIndustriesByDate(@Param("tradeDate") Date tradeDate);

    StockStyleRotation selectLatestStyle();

    List<StockIndustryStrength> selectIndustriesByDate(@Param("tradeDate") Date tradeDate);
}
