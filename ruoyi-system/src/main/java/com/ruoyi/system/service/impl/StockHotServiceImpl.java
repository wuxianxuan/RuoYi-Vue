package com.ruoyi.system.service.impl;

import com.ruoyi.system.domain.stock.StockHotDay;
import com.ruoyi.system.domain.stock.StockHotStock;
import com.ruoyi.system.mapper.StockHotMapper;
import com.ruoyi.system.service.IStockHotService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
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
}
