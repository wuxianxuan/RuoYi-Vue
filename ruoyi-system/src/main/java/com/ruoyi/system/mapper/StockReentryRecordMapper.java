package com.ruoyi.system.mapper;

import com.ruoyi.system.domain.stock.StockReentryRecord;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 重复突破记录 Mapper。
 */
public interface StockReentryRecordMapper
{
    int insertStockReentryRecord(StockReentryRecord record);

    /**
     * 查询指定股票列表的最近一次重复突破日（返回 stock_code + max entry_date）。
     */
    List<StockReentryRecord> selectLatestByCodes(@Param("codes") List<String> codes);
}
