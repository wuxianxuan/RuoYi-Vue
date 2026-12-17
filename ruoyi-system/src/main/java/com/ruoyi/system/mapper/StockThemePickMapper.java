package com.ruoyi.system.mapper;

import com.ruoyi.system.domain.stock.StockThemePick;
import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

/**
 * 题材选股：题材内上一次涨停后累计涨幅在 -10% ~ +10%、且期间每日涨跌幅不超 ±5% 的股票。
 */
public interface StockThemePickMapper
{
    /**
     * 最新日K交易日
     */
    Date selectLatestTradeDate();

    /**
     * @param plateName  题材名（模糊匹配 plate_secu_name；要求该股最近一次涨停属于该题材）
     * @param today      最新交易日
     * @param minGapDays 上一次涨停日距最新交易日的最小间隔（交易日，按该股日K计）
     */
    List<StockThemePick> selectThemePick(@Param("plateName") String plateName,
                                         @Param("today") Date today,
                                         @Param("minGapDays") int minGapDays);
}
