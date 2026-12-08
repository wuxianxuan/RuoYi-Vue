package com.ruoyi.system.service.impl;

import com.ruoyi.system.datasource.TencentQuoteDataSource;
import com.ruoyi.system.domain.stock.Stock;
import com.ruoyi.system.domain.stock.StockPlateGain;
import com.ruoyi.system.domain.stock.StockQuoteSnapshot;
import com.ruoyi.system.domain.stock.StockSelectedPlate;
import com.ruoyi.system.mapper.StockPlateMonitorMapper;
import com.ruoyi.system.service.IMailNotifyService;
import com.ruoyi.system.service.IStockHotService;
import com.ruoyi.system.service.IStockPlateMonitorService;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 板块监控 Service 实现
 */
@Service
public class StockPlateMonitorServiceImpl implements IStockPlateMonitorService
{
    private static final Logger log = LoggerFactory.getLogger(StockPlateMonitorServiceImpl.class);

    /** 最近多少自然日的涨停股票作为板块成分股 */
    private static final int COMPONENT_DAYS = 15;

    @Resource
    private StockPlateMonitorMapper stockPlateMonitorMapper;

    @Resource
    private IStockHotService stockHotService;

    @Resource
    private TencentQuoteDataSource quoteDataSource;

    @Resource
    private IMailNotifyService mailNotifyService;

    @Override
    public List<Map<String, Object>> selectPlateOptions(String keyword)
    {
        LocalDate end = LocalDate.now();
        LocalDate start = end.minusDays(30 - 1L);
        return stockHotService.selectPlateOptions(keyword, start, end);
    }

    @Override
    public List<StockSelectedPlate> listSelectedPlates()
    {
        return stockPlateMonitorMapper.selectSelectedPlates();
    }

    @Override
    public int addPlates(List<String> plateNames)
    {
        if (plateNames == null || plateNames.isEmpty())
        {
            return 0;
        }
        int n = 0;
        for (String name : plateNames)
        {
            if (name == null || name.trim().isEmpty())
            {
                continue;
            }
            n += stockPlateMonitorMapper.insertSelectedPlate(name.trim());
        }
        return n;
    }

    @Override
    public int removePlates(List<String> plateNames)
    {
        if (plateNames == null || plateNames.isEmpty())
        {
            return 0;
        }
        return stockPlateMonitorMapper.deleteSelectedPlates(plateNames);
    }

    @Override
    public void calcPlateGains()
    {
        List<StockSelectedPlate> selected = stockPlateMonitorMapper.selectSelectedPlates();
        if (selected == null || selected.isEmpty())
        {
            log.info("板块涨幅计算：无选中板块，跳过");
            return;
        }

        // 最近 N 自然日的涨停成分股（含市场，用于拉行情）
        String startDate = LocalDate.now().minusDays(COMPONENT_DAYS).toString();
        List<Map<String, Object>> rows = stockPlateMonitorMapper.selectRecentPlateStocks(startDate);
        Map<String, List<Stock>> plateStocks = new HashMap<>();
        for (Map<String, Object> row : rows)
        {
            Object plate = row.get("plateName");
            Object code = row.get("stockCode");
            if (plate == null || code == null)
            {
                continue;
            }
            Stock s = new Stock();
            s.setStockCode(code.toString());
            Object market = row.get("market");
            s.setMarket(market == null ? null : market.toString());
            plateStocks.computeIfAbsent(plate.toString(), k -> new ArrayList<>()).add(s);
        }

        List<StockPlateGain> gains = new ArrayList<>();
        for (StockSelectedPlate sp : selected)
        {
            StockPlateGain gain = new StockPlateGain();
            gain.setPlateName(sp.getPlateName());
            List<Stock> stocks = plateStocks.get(sp.getPlateName());
            if (stocks == null || stocks.isEmpty())
            {
                gain.setGain(null);
                gain.setStockCount(0);
            }
            else
            {
                List<StockQuoteSnapshot> quotes = quoteDataSource.fetchQuotes(stocks);
                BigDecimal sum = BigDecimal.ZERO;
                int n = 0;
                for (StockQuoteSnapshot q : quotes)
                {
                    if (q.getChangeRate() != null)
                    {
                        sum = sum.add(q.getChangeRate());
                        n++;
                    }
                }
                gain.setStockCount(n);
                gain.setGain(n > 0 ? sum.divide(BigDecimal.valueOf(n), 2, RoundingMode.HALF_UP) : null);
            }
            stockPlateMonitorMapper.insertPlateGain(gain);
            gains.add(gain);
        }
        log.info("板块涨幅计算完成：{} 个板块", selected.size());

        sendGainEmail(gains);
    }

    /**
     * 把板块涨幅结果按涨幅降序发邮件。
     */
    private void sendGainEmail(List<StockPlateGain> gains)
    {
        if (gains == null || gains.isEmpty())
        {
            return;
        }
        gains.sort((a, b) -> {
            BigDecimal ga = a.getGain();
            BigDecimal gb = b.getGain();
            if (ga == null && gb == null)
            {
                return 0;
            }
            if (ga == null)
            {
                return 1;
            }
            if (gb == null)
            {
                return -1;
            }
            return gb.compareTo(ga);
        });

        StringBuilder sb = new StringBuilder();
        sb.append("板块涨幅监控 ").append(LocalDate.now()).append("\n\n");
        for (StockPlateGain g : gains)
        {
            sb.append(g.getPlateName()).append("  ");
            if (g.getGain() == null)
            {
                sb.append("无成分股");
            }
            else
            {
                String sign = g.getGain().compareTo(BigDecimal.ZERO) >= 0 ? "+" : "";
                sb.append(sign).append(g.getGain()).append("%");
                sb.append("  (").append(g.getStockCount()).append("只)");
            }
            sb.append("\n");
        }
        mailNotifyService.send("板块涨幅监控 " + LocalDate.now(), sb.toString());
    }

    @Override
    public List<StockPlateGain> listLatestGains()
    {
        List<StockSelectedPlate> selected = stockPlateMonitorMapper.selectSelectedPlates();
        if (selected == null || selected.isEmpty())
        {
            return new ArrayList<>();
        }
        Set<String> names = selected.stream().map(StockSelectedPlate::getPlateName).collect(Collectors.toSet());
        List<StockPlateGain> gains = stockPlateMonitorMapper.selectLatestGains(new ArrayList<>(names));
        // 无涨幅数据的板块补一个空记录
        Set<String> hasGain = gains.stream().map(StockPlateGain::getPlateName).collect(Collectors.toSet());
        for (StockSelectedPlate sp : selected)
        {
            if (!hasGain.contains(sp.getPlateName()))
            {
                StockPlateGain g = new StockPlateGain();
                g.setPlateName(sp.getPlateName());
                g.setGain(null);
                g.setStockCount(0);
                gains.add(g);
            }
        }
        return gains;
    }

    @Override
    public List<StockPlateGain> listGainHistory(String plateName)
    {
        return stockPlateMonitorMapper.selectGainHistory(plateName, 200);
    }
}
