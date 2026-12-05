package com.ruoyi.system.mapper;

import com.ruoyi.system.domain.stock.StockLimitUpRecord;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

public interface StockLimitUpRecordMapper {
    int batchInsertStockLimitUpRecords(List<StockLimitUpRecord> records);

    /** 查询已采集的最大交易日期（yyyyMMdd），用于增量采集；表为空返回 null */
    String selectMaxTradeDate();

    /** 查询指定交易日的涨停记录 */
    List<StockLimitUpRecord> selectByTradeDate(@Param("tradeDate") String tradeDate);

    /** 查询日期区间内的涨停记录（含首尾），用于观察池历史重放 */
    List<StockLimitUpRecord> selectByTradeDateRange(@Param("startDate") String startDate,
                                                    @Param("endDate") String endDate);

    /** 查询指定股票列表的板块名称（去重），返回 [secuCode, plateName] */
    List<Map<String, Object>> selectPlatesByCodes(@Param("codes") List<String> codes);
}
