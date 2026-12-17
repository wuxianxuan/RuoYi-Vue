package com.ruoyi.system.service.impl;

import com.ruoyi.system.domain.stock.StockHotDay;
import com.ruoyi.system.domain.stock.StockPlateTimeline;
import com.ruoyi.system.domain.stock.StockPlateTimelineRow;
import com.ruoyi.system.mapper.StockHotMapper;
import com.ruoyi.system.mapper.StockKlineMapper;
import com.ruoyi.system.service.IStockHotService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 主线题材 Service 实现：题材热度热力图数据。
 */
@Service
public class StockHotServiceImpl implements IStockHotService
{
    @Autowired
    private StockHotMapper stockHotMapper;

    @Autowired
    private StockKlineMapper stockKlineMapper;

    @Override
    public StockPlateTimeline selectPlateTimeline(LocalDate start, LocalDate end)
    {
        StockPlateTimeline tl = new StockPlateTimeline();
        List<String> calendar = stockKlineMapper.selectDistinctTradeDates(start.toString(), end.toString());
        if (calendar == null)
        {
            calendar = Collections.emptyList();
        }
        tl.setDates(calendar);

        List<StockHotDay> days = stockHotMapper.selectPlateDateCounts(start, end);
        if (days == null || days.isEmpty() || calendar.isEmpty())
        {
            tl.setRows(Collections.emptyList());
            return tl;
        }

        // 数据中最近一个涨停交易日 = 「今日」
        String today = null;
        for (StockHotDay d : days)
        {
            String ds = fmt(d.getTradeDate());
            if (ds != null && (today == null || ds.compareTo(today) > 0))
            {
                today = ds;
            }
        }

        // 题材 -> (日期 -> 涨停家数)
        Map<String, Map<String, Integer>> byPlate = new HashMap<>();
        Map<String, Integer> totalByPlate = new HashMap<>();
        for (StockHotDay d : days)
        {
            String plate = d.getPlateName();
            String ds = fmt(d.getTradeDate());
            if (plate == null || plate.isEmpty() || ds == null)
            {
                continue;
            }
            int c = d.getCnt() == null ? 0 : d.getCnt();
            byPlate.computeIfAbsent(plate, k -> new HashMap<>()).put(ds, c);
            totalByPlate.merge(plate, c, Integer::sum);
        }

        Map<String, Integer> calIdx = new HashMap<>();
        for (int i = 0; i < calendar.size(); i++)
        {
            calIdx.put(calendar.get(i), i);
        }

        List<StockPlateTimelineRow> rows = new ArrayList<>();
        for (Map.Entry<String, Map<String, Integer>> e : byPlate.entrySet())
        {
            String plate = e.getKey();
            Map<String, Integer> dateCnt = e.getValue();

            List<String> activeDates = new ArrayList<>(dateCnt.keySet());
            Collections.sort(activeDates);
            String firstDate = activeDates.get(0);
            String lastDate = activeDates.get(activeDates.size() - 1);
            int todayCnt = dateCnt.getOrDefault(today, 0);
            int totalCnt = totalByPlate.get(plate);

            // 持续天数：从最后活跃日起往前连续出现在日历里的天数
            int sustain = 0;
            Integer idx = calIdx.get(lastDate);
            if (idx != null)
            {
                for (int i = idx; i >= 0; i--)
                {
                    if (dateCnt.containsKey(calendar.get(i)))
                    {
                        sustain++;
                    }
                    else
                    {
                        break;
                    }
                }
            }
            else
            {
                sustain = activeDates.size();
            }

            List<Integer> data = new ArrayList<>(calendar.size());
            for (String d : calendar)
            {
                data.add(dateCnt.getOrDefault(d, 0));
            }

            StockPlateTimelineRow row = new StockPlateTimelineRow();
            row.setName(plate);
            row.setToday(todayCnt);
            row.setTotal(totalCnt);
            row.setSustain(sustain);
            row.setActive(activeDates.size());
            row.setFirstDate(firstDate);
            row.setLastDate(lastDate);
            row.setData(data);
            rows.add(row);
        }

        rows.sort((a, b) -> {
            // 按「最后活跃日」倒序：今天涨停的最上面，昨天、前天……依次往下
            int ld = b.getLastDate().compareTo(a.getLastDate());
            if (ld != 0)
            {
                return ld;
            }
            int t = Integer.compare(b.getToday(), a.getToday());
            if (t != 0)
            {
                return t;
            }
            int tot = Integer.compare(b.getTotal(), a.getTotal());
            if (tot != 0)
            {
                return tot;
            }
            return a.getName().compareTo(b.getName());
        });

        // 过滤噪声 + 限制条数：今日涨停的必留，其余累计 ≥2；最多 50 条
        List<StockPlateTimelineRow> filtered = new ArrayList<>();
        for (StockPlateTimelineRow r : rows)
        {
            if (filtered.size() >= 50)
            {
                break;
            }
            if (r.getToday() >= 1 || r.getTotal() >= 2)
            {
                filtered.add(r);
            }
        }
        tl.setRows(filtered);
        return tl;
    }

    private String fmt(Date d)
    {
        if (d == null)
        {
            return null;
        }
        return new java.sql.Date(d.getTime()).toLocalDate().toString();
    }
}
