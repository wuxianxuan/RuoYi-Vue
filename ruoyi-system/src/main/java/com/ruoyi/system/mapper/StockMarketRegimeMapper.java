package com.ruoyi.system.mapper;

import com.ruoyi.system.domain.stock.StockMarketRegime;
import org.apache.ibatis.annotations.Param;

import java.util.Date;

public interface StockMarketRegimeMapper
{
    /** 按交易日写入或覆盖 */
    int upsert(StockMarketRegime regime);

    /** 查询指定交易日 */
    StockMarketRegime selectByTradeDate(@Param("tradeDate") Date tradeDate);

    /** 查询最近一个交易日的环境档位 */
    StockMarketRegime selectLatest();
}
