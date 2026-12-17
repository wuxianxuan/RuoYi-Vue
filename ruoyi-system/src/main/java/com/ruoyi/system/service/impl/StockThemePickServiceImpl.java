package com.ruoyi.system.service.impl;

import com.ruoyi.system.domain.stock.StockThemePick;
import com.ruoyi.system.mapper.StockThemePickMapper;
import com.ruoyi.system.service.IStockThemePickService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 题材选股实现。
 *
 * 口径：
 * 1) 题材归属：该股最近一次涨停的板块必须属于该题材；
 * 2) 该股上一次涨停日距最新交易日至少间隔 3 个交易日（按该股日K计）；
 * 3) 从「上一次涨停日收盘」到「最新交易日收盘」，累计涨幅在 -10% ~ +10% 之间；
 * 4) 期间每日涨跌幅（收盘相对前收）均在 ±5% 以内；
 * 排序：上一次涨停日期倒序、区间涨幅升序。
 */
@Service
public class StockThemePickServiceImpl implements IStockThemePickService
{
    /** 上一次涨停日距最新交易日的最小间隔（交易日） */
    private static final int MIN_GAP_DAYS = 3;

    @Autowired
    private StockThemePickMapper stockThemePickMapper;

    @Override
    public List<StockThemePick> pick(String plateName)
    {
        if (plateName == null || plateName.trim().isEmpty())
        {
            return Collections.emptyList();
        }
        Date today = stockThemePickMapper.selectLatestTradeDate();
        if (today == null)
        {
            return Collections.emptyList();
        }
        List<StockThemePick> list = stockThemePickMapper.selectThemePick(plateName.trim(), today, MIN_GAP_DAYS);
        for (StockThemePick p : list)
        {
            p.setUpTags(cleanTags(p.getUpTags()));
        }
        return list;
    }

    /**
     * up_tags 里既有逗号又有斜杠，拆分去重后统一用顿号连接
     */
    private String cleanTags(String raw)
    {
        if (raw == null || raw.trim().isEmpty())
        {
            return null;
        }
        Set<String> tags = new LinkedHashSet<>();
        for (String part : raw.split("[/,]"))
        {
            String t = part.trim();
            if (!t.isEmpty())
            {
                tags.add(t);
            }
        }
        return tags.isEmpty() ? null : String.join("、", tags);
    }
}
