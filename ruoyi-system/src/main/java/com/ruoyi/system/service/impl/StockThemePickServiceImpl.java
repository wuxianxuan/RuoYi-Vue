package com.ruoyi.system.service.impl;

import com.ruoyi.system.domain.stock.StockThemePick;
import com.ruoyi.system.mapper.StockThemePickMapper;
import com.ruoyi.system.service.IStockThemePickService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;

/**
 * 题材选股实现。
 *
 * 综合分 = 今日涨停×50 + 历史涨停次数×1 + 近N日涨停×5 + 最高连板×3 + 连板密度×10。
 * 分类：A类·爆发核心（今日涨停）、B类·回调埋伏（今日未涨停但历史涨停≥10次）、其余为跟风。
 */
@Service
public class StockThemePickServiceImpl implements IStockThemePickService
{
    @Autowired
    private StockThemePickMapper stockThemePickMapper;

    @Override
    public List<StockThemePick> pick(String plateName, int days)
    {
        if (plateName == null || plateName.trim().isEmpty())
        {
            return Collections.emptyList();
        }
        if (days <= 0)
        {
            days = 20;
        }
        List<StockThemePick> list = stockThemePickMapper.selectThemePick(plateName.trim(), days);
        for (StockThemePick p : list)
        {
            int maxBoard = p.getMaxBoard() == null ? 1 : p.getMaxBoard();
            double density = p.getMaxDensity() == null ? 0 : p.getMaxDensity().doubleValue();
            int todayUp = p.getTodayUp() == null ? 0 : p.getTodayUp();
            int limitUpCount = p.getLimitUpCount() == null ? 0 : p.getLimitUpCount();
            int recentCount = p.getRecentCount() == null ? 0 : p.getRecentCount();

            int score = todayUp * 50 + limitUpCount + recentCount * 5 + maxBoard * 3 + (int) Math.round(density * 10);
            p.setScore(score);
            p.setCategory(todayUp > 0 ? "A类·爆发核心" : (limitUpCount >= 10 ? "B类·回调埋伏" : "跟风"));
        }
        list.sort((a, b) ->
        {
            int c = Integer.compare(b.getScore(), a.getScore());
            if (c != 0)
            {
                return c;
            }
            return Integer.compare(b.getLimitUpCount(), a.getLimitUpCount());
        });
        return list;
    }
}
