package com.ruoyi.system.service;

import com.ruoyi.system.domain.stock.StockLimitUpRecord;
import com.ruoyi.system.domain.stock.StockMarketRegime;
import com.ruoyi.system.domain.stock.StockMarketSentiment;
import com.ruoyi.system.domain.stock.StockPick;
import com.ruoyi.system.domain.stock.StockThemeLine;

import java.time.LocalDate;
import java.util.List;

/**
 * 盘后选股（预期层）。
 */
public interface IStockPickService
{
    /**
     * 主线内选股（首板/趋势回踩/突破），写 stock_pick + 预购股。
     *
     * @return 推荐数量
     */
    int pick();

    /**
     * 盘中临时选股（不落库）：用实时环境/情绪 + 临时主线 + 临时涨停，返回候选。
     */
    List<StockPick> pickIntraday(LocalDate dataDate, StockMarketRegime regime,
                                 StockMarketSentiment sentiment,
                                 List<StockThemeLine> themes,
                                 List<StockLimitUpRecord> todayRecords);

    /**
     * 最近一次选股结果。
     */
    List<StockPick> getLatest();
}
