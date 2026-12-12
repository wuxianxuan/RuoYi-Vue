package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;

/**
 * 每日市场环境档位（周期层）。
 *
 * 由任务1 在市场宽度统计后计算，任务5/12 作为开新仓闸门读取。
 */
@Data
public class StockMarketRegime
{
    public static final String OFFENSE = "OFFENSE"; // 进攻
    public static final String NEUTRAL = "NEUTRAL"; // 中性
    public static final String DEFENSE = "DEFENSE"; // 防守
    public static final String FREEZE = "FREEZE";   // 冰点

    public static final String CALENDAR_STRONG = "STRONG";
    public static final String CALENDAR_NEUTRAL = "NEUTRAL";
    public static final String CALENDAR_WEAK = "WEAK";

    private Long id;

    /** 交易日 */
    private Date tradeDate;

    /** 环境档位：OFFENSE/NEUTRAL/DEFENSE/FREEZE */
    private String regime;

    /** 总仓位上限(%) */
    private BigDecimal positionCap;

    /** 明日可开新仓数 */
    private Integer newOrderLimit;

    /** 日历窗口：STRONG/NEUTRAL/WEAK */
    private String monthFlag;

    /** 周期阶段：春季躁动/四月决断/夏季蛰伏/中报行情/八月蛰伏/金九银十/年末行情 */
    private String cycleStage;

    /** 上涨/总数 */
    private BigDecimal upRatio;

    /** 上涨/下跌 */
    private BigDecimal upDownRatio;

    /** 中位涨跌幅(%) */
    private BigDecimal medianChange;

    /** 判定依据摘要 */
    private String reason;

    private Date createTime;

    private Date updateTime;

    /** 档位码转中文标签 */
    public static String labelOf(String regime)
    {
        if (OFFENSE.equals(regime)) return "进攻";
        if (NEUTRAL.equals(regime)) return "中性";
        if (DEFENSE.equals(regime)) return "防守";
        if (FREEZE.equals(regime)) return "冰点";
        return regime;
    }
}
