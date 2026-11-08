package com.ruoyi.system.domain.stock;

import lombok.Data;

/**
 * 排雷命中明细
 *
 * @author ruoyi
 */
@Data
public class StockRiskHit
{
    /** 检查项：1 财报/预告，2 并购重组，3 解禁/减持，4 监管/诉讼，5 其他利空 */
    private String check;

    /** 级别：A/B/待确认 */
    private String level;

    /** 事件日期 */
    private String date;

    /** 说明 */
    private String text;

    /** 公告原文链接（可空） */
    private String url;

    public StockRiskHit()
    {
    }

    public StockRiskHit(String check, String level, String date, String text, String url)
    {
        this.check = check;
        this.level = level;
        this.date = date;
        this.text = text;
        this.url = url;
    }
}
