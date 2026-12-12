package com.ruoyi.system.service.impl;

import com.ruoyi.system.domain.stock.StockMarketBreadth;
import com.ruoyi.system.domain.stock.StockMarketRegime;
import com.ruoyi.system.mapper.StockMarketBreadthMapper;
import com.ruoyi.system.mapper.StockMarketRegimeMapper;
import com.ruoyi.system.service.IStockMarketRegimeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 每日市场环境档位判定（周期层）。
 *
 * 三合一（当前已实现日历 + 宽度两因子，指数 MA20 留待 P1.5 同步上证指数后补齐）：
 *   1. 宽度档位：up_ratio + up_down_ratio
 *   2. 补判据：median_change < -1% → 降一级
 *   3. 日历弱窗口（5/6/8月）→ 降一级（只做先验倾向修正，不单独定生死）
 *
 * 档位 → 仓位上限/可开新仓数：进攻 80%/3，中性 50%/1，防守 20%/0，冰点 0%/0。
 */
@Service
public class StockMarketRegimeServiceImpl implements IStockMarketRegimeService
{
    private static final Logger log = LoggerFactory.getLogger(StockMarketRegimeServiceImpl.class);

    @Autowired
    private StockMarketBreadthMapper stockMarketBreadthMapper;

    @Autowired
    private StockMarketRegimeMapper stockMarketRegimeMapper;

    @Override
    public StockMarketRegime calculateAndSave(StockMarketBreadth breadth)
    {
        if (breadth == null || breadth.getTradeDate() == null)
        {
            return null;
        }
        LocalDate tradeDate = new java.sql.Date(breadth.getTradeDate().getTime()).toLocalDate();
        String monthFlag = calendarFlag(tradeDate.getMonthValue());
        String cycleStage = cycleStageOf(tradeDate.getMonthValue());

        double upRatio = nvl(breadth.getUpRatio());
        double upDownRatio = breadth.getUpDownRatio() == null ? Double.MAX_VALUE : breadth.getUpDownRatio().doubleValue();
        double medianChange = nvl(breadth.getMedianChange());

        // 1) 宽度档位
        String regime;
        if (upRatio < 0.25 || upDownRatio < 0.4)
        {
            regime = StockMarketRegime.FREEZE;
        }
        else if (upRatio < 0.40 || upDownRatio < 0.8)
        {
            regime = StockMarketRegime.DEFENSE;
        }
        else if (upRatio >= 0.55 && upDownRatio >= 1.5)
        {
            regime = StockMarketRegime.OFFENSE;
        }
        else
        {
            regime = StockMarketRegime.NEUTRAL;
        }

        StringBuilder reason = new StringBuilder("宽度档位=").append(StockMarketRegime.labelOf(regime));

        // 2) 补判据：中位涨跌幅 < -1% → 降一级
        if (medianChange < -1.0)
        {
            String prev = regime;
            regime = downgrade(regime);
            reason.append("；中位涨跌幅").append(String.format("%.2f%%", medianChange)).append(" < -1% 降级(")
                    .append(StockMarketRegime.labelOf(prev)).append("→").append(StockMarketRegime.labelOf(regime)).append(")");
        }

        // 3) 日历弱窗口 → 降一级（只做先验倾向修正）
        if (StockMarketRegime.CALENDAR_WEAK.equals(monthFlag))
        {
            String prev = regime;
            regime = downgrade(regime);
            reason.append("；日历弱窗口(").append(tradeDate.getMonthValue()).append("月) 降级(")
                    .append(StockMarketRegime.labelOf(prev)).append("→").append(StockMarketRegime.labelOf(regime)).append(")");
        }

        StockMarketRegime result = new StockMarketRegime();
        result.setTradeDate(breadth.getTradeDate());
        result.setRegime(regime);
        result.setMonthFlag(monthFlag);
        result.setCycleStage(cycleStage);
        result.setUpRatio(breadth.getUpRatio());
        result.setUpDownRatio(breadth.getUpDownRatio());
        result.setMedianChange(breadth.getMedianChange());
        result.setReason(reason.toString());

        switch (regime)
        {
            case StockMarketRegime.OFFENSE:
                result.setPositionCap(new BigDecimal("80"));
                result.setNewOrderLimit(3);
                break;
            case StockMarketRegime.NEUTRAL:
                result.setPositionCap(new BigDecimal("50"));
                result.setNewOrderLimit(1);
                break;
            case StockMarketRegime.DEFENSE:
                result.setPositionCap(new BigDecimal("20"));
                result.setNewOrderLimit(0);
                break;
            default:
                result.setPositionCap(BigDecimal.ZERO);
                result.setNewOrderLimit(0);
                break;
        }

        stockMarketRegimeMapper.upsert(result);
        log.info("市场环境档位：{} {}（仓位上限 {}%，可开新仓 {} 笔）原因：{}",
                tradeDate, StockMarketRegime.labelOf(regime),
                result.getPositionCap(), result.getNewOrderLimit(), result.getReason());
        return result;
    }

    @Override
    public StockMarketRegime calculateAndSaveLatest()
    {
        StockMarketBreadth breadth = stockMarketBreadthMapper.selectLatest();
        if (breadth == null)
        {
            log.warn("市场环境档位：没有可用的市场宽度数据，跳过");
            return null;
        }
        return calculateAndSave(breadth);
    }

    @Override
    public StockMarketRegime getByTradeDate(LocalDate tradeDate)
    {
        if (tradeDate == null)
        {
            return null;
        }
        return stockMarketRegimeMapper.selectByTradeDate(java.sql.Date.valueOf(tradeDate));
    }

    @Override
    public StockMarketRegime getLatest()
    {
        return stockMarketRegimeMapper.selectLatest();
    }

    /** 日历效应：2/11/12 月强势，5/6/8 月弱势，其余中性 */
    private String calendarFlag(int month)
    {
        if (month == 2 || month == 11 || month == 12)
        {
            return StockMarketRegime.CALENDAR_STRONG;
        }
        if (month == 5 || month == 6 || month == 8)
        {
            return StockMarketRegime.CALENDAR_WEAK;
        }
        return StockMarketRegime.CALENDAR_NEUTRAL;
    }

    /** 年内周期阶段：按月映射到具体事件（让用户知道该关注什么） */
    private String cycleStageOf(int month)
    {
        if (month == 12 || month == 1 || month == 2) return "流动性宽松+两会预期+业绩真空";
        if (month == 3 || month == 4) return "年报一季报披露·业绩验证";
        if (month == 5 || month == 6) return "业绩空窗+年中资金紧";
        if (month == 7) return "中报预告·超预期先涨";
        if (month == 8) return "中报披露·暴雷高发";
        if (month == 9 || month == 10) return "消费旺季+三季报预期";
        return "基金排名+年报布局"; // 11月
    }

    /** 档位降一级（冰点到底） */
    private String downgrade(String regime)
    {
        switch (regime)
        {
            case StockMarketRegime.OFFENSE: return StockMarketRegime.NEUTRAL;
            case StockMarketRegime.NEUTRAL: return StockMarketRegime.DEFENSE;
            default: return StockMarketRegime.FREEZE;
        }
    }

    private double nvl(BigDecimal value)
    {
        return value == null ? 0 : value.doubleValue();
    }
}
