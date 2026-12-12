package com.ruoyi.system.service.impl;

import com.ruoyi.system.domain.stock.StockHotStock;
import com.ruoyi.system.mapper.StockHotMapper;
import com.ruoyi.system.service.IStockHotService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;

/**
 * 涨停热门 Service 实现（仅供主线情绪页「涨停股」下钻）。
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
}
