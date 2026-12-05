package com.ruoyi.system.service.impl;

import com.ruoyi.system.domain.stock.StockGroup;
import com.ruoyi.system.domain.stock.StockGroupMember;
import com.ruoyi.system.domain.stock.StockHotDay;
import com.ruoyi.system.domain.stock.StockHotStock;
import com.ruoyi.system.domain.stock.StockKline;
import com.ruoyi.system.mapper.StockHotMapper;
import com.ruoyi.system.mapper.StockKlineMapper;
import com.ruoyi.system.service.IStockGroupService;
import com.ruoyi.system.service.IStockHotService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 涨停热门 Service 实现
 *
 * @author ruoyi
 */
@Service
public class StockHotServiceImpl implements IStockHotService
{
    @Autowired
    private StockHotMapper stockHotMapper;

    @Autowired
    private StockKlineMapper stockKlineMapper;

    @Autowired
    private IStockGroupService stockGroupService;

    /** 趋势判断：观察窗口交易日数（含参照日） */
    @Value("${stock.hot.trend-days:6}")
    private int trendDays;

    /** 趋势判断：窗口内累计涨幅阈值（%） */
    @Value("${stock.hot.trend-gain-threshold:5.0}")
    private double trendGainThreshold;

    /** 趋势判断：窗口内单日最大跌幅阈值（%） */
    @Value("${stock.hot.trend-drop-threshold:5.0}")
    private double trendDropThreshold;

    @Override
    public List<StockHotStock> selectHotStocks(String plateName, LocalDate start, LocalDate end)
    {
        return stockHotMapper.selectHotStocks(plateName, start, end);
    }

    @Override
    public List<Map<String, Object>> selectPlateOptions(String keyword, LocalDate start, LocalDate end)
    {
        return stockHotMapper.selectPlateOptions(keyword, start, end);
    }

    @Override
    public List<StockHotDay> selectPlateDaily(LocalDate start, LocalDate end, int limit)
    {
        return stockHotMapper.selectPlateDaily(start, end, limit <= 0 ? 40 : limit);
    }

    @Override
    public int createPlateGroup(String plateName, String refDate)
    {
        LocalDate end = LocalDate.parse(refDate);
        List<String> codes = stockHotMapper.selectCodesByPlate(plateName);
        if (codes == null || codes.isEmpty())
        {
            return 0;
        }

        List<StockKline> klines = stockKlineMapper.selectKlineByCodesAndDays(
                codes, "D", end.minusDays(40).toString(), end.toString());
        Map<String, List<StockKline>> byCode = new HashMap<>();
        if (klines != null)
        {
            for (StockKline kline : klines)
            {
                if (kline.getStockCode() != null && kline.getClosePrice() != null)
                {
                    byCode.computeIfAbsent(kline.getStockCode(), k -> new ArrayList<>()).add(kline);
                }
            }
        }

        // 趋势判断：观察窗口内「涨多跌少 + 累计涨幅达标 + 单日跌幅不超阈值」
        int days = trendDays > 0 ? trendDays : 6;
        double gainThreshold = trendGainThreshold / 100.0;
        double dropThreshold = trendDropThreshold / 100.0;
        List<StockGroupMember> members = new ArrayList<>();
        for (String code : codes)
        {
            List<StockKline> bars = byCode.get(code);
            if (bars == null || bars.size() < days + 1)
            {
                continue;
            }
            bars.sort(Comparator.comparing(StockKline::getTradeTime));
            int lastIdx = bars.size() - 1;
            int startIdx = lastIdx - days;

            int up = 0;
            int down = 0;
            double worst = 0;
            for (int i = startIdx + 1; i <= lastIdx; i++)
            {
                double prevClose = bars.get(i - 1).getClosePrice().doubleValue();
                double curClose = bars.get(i).getClosePrice().doubleValue();
                if (prevClose <= 0)
                {
                    continue;
                }
                double change = curClose / prevClose - 1;
                if (change > 0)
                {
                    up++;
                }
                else if (change < 0)
                {
                    down++;
                    worst = Math.min(worst, change);
                }
            }

            double firstClose = bars.get(startIdx).getClosePrice().doubleValue();
            double lastClose = bars.get(lastIdx).getClosePrice().doubleValue();
            if (firstClose <= 0)
            {
                continue;
            }
            double gain = lastClose / firstClose - 1;

            // 节点递增：6条K线 2+2+2 合成3个节点，节点均值严格递增
            double node1 = (bars.get(startIdx + 1).getClosePrice().doubleValue()
                    + bars.get(startIdx + 2).getClosePrice().doubleValue()) / 2;
            double node2 = (bars.get(startIdx + 3).getClosePrice().doubleValue()
                    + bars.get(startIdx + 4).getClosePrice().doubleValue()) / 2;
            double node3 = (bars.get(startIdx + 5).getClosePrice().doubleValue()
                    + bars.get(startIdx + 6).getClosePrice().doubleValue()) / 2;
            boolean nodesIncreasing = node1 < node2 && node2 < node3;

            if (up > down && gain >= gainThreshold && worst >= -dropThreshold && nodesIncreasing)
            {
                StockGroupMember member = new StockGroupMember();
                member.setStockCode(code);
                member.setCreateTime(java.sql.Date.valueOf(end));
                member.setIsManual(0);
                members.add(member);
            }
        }

        StockGroup group = ensureGroup(plateName, refDate);
        stockGroupService.replaceAllGroupStocksWithTime(group.getId(), members);
        return members.size();
    }

    private StockGroup ensureGroup(String name, String refDate)
    {
        String remark = "涨停热门板块；参照日 " + refDate + "，趋势上涨(涨多跌少+累计涨幅+单日跌幅+3节点递增)";
        StockGroup query = new StockGroup();
        query.setGroupName(name);
        List<StockGroup> groups = stockGroupService.selectGroupList(query);
        if (groups != null)
        {
            for (StockGroup group : groups)
            {
                if (name.equals(group.getGroupName()))
                {
                    group.setRemark(remark);
                    group.setUpdateBy("system");
                    stockGroupService.updateGroup(group);
                    return group;
                }
            }
        }
        StockGroup group = new StockGroup();
        group.setGroupName(name);
        group.setRemark(remark);
        group.setCreateBy("system");
        stockGroupService.insertGroup(group);
        return group;
    }
}
