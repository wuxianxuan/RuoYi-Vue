package com.ruoyi.system.mapper;

import com.ruoyi.system.domain.stock.StockMarketSentiment;
import com.ruoyi.system.domain.stock.StockThemeLine;
import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

public interface StockSentimentMapper
{
    int upsertSentiment(StockMarketSentiment sentiment);

    int upsertThemeLine(StockThemeLine line);

    StockMarketSentiment selectLatestSentiment();

    StockMarketSentiment selectSentimentByDate(@Param("tradeDate") Date tradeDate);

    List<StockThemeLine> selectThemeLinesByDate(@Param("tradeDate") Date tradeDate);
}
