package com.ruoyi.system.mapper;

import com.ruoyi.system.domain.stock.StockPick;
import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

/**
 * 盘后选股推荐 Mapper。
 */
public interface StockPickMapper
{
    int upsert(StockPick pick);

    int deleteByDate(@Param("tradeDate") Date tradeDate);

    List<StockPick> selectByDate(@Param("tradeDate") Date tradeDate);

    Date selectLatestDate();
}
