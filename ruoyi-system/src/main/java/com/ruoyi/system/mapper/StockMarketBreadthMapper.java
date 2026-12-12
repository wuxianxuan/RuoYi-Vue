package com.ruoyi.system.mapper;

import com.ruoyi.system.domain.stock.StockMarketBreadth;
import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

public interface StockMarketBreadthMapper
{
    /** 按交易日写入或覆盖 */
    int upsert(StockMarketBreadth breadth);

    /** 查询指定交易日 */
    StockMarketBreadth selectByTradeDate(@Param("tradeDate") Date tradeDate);

    /** 查询日期区间内的每日宽度（含首尾） */
    List<StockMarketBreadth> selectByDateRange(@Param("startDate") Date startDate,
                                               @Param("endDate") Date endDate);

    /** 查询最近一个交易日的宽度统计 */
    StockMarketBreadth selectLatest();
}
