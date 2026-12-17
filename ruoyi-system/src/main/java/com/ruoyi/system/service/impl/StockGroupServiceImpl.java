package com.ruoyi.system.service.impl;

import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.system.domain.stock.StockGroup;
import com.ruoyi.system.domain.stock.StockGroupMember;
import com.ruoyi.system.domain.stock.Stock;
import com.ruoyi.system.mapper.StockGroupMapper;
import com.ruoyi.system.mapper.StockMapper;
import com.ruoyi.system.service.IStockGroupService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class StockGroupServiceImpl implements IStockGroupService
{
    @Autowired
    private StockGroupMapper stockGroupMapper;

    @Autowired
    private StockMapper stockMapper;

    @Override
    public StockGroup selectGroupById(Long id)
    {
        return stockGroupMapper.selectGroupById(id);
    }

    @Override
    public List<StockGroup> selectGroupList(StockGroup stockGroup)
    {
        return stockGroupMapper.selectGroupList(stockGroup);
    }

    @Override
    @Transactional
    public int insertGroup(StockGroup stockGroup)
    {
        int rows = stockGroupMapper.insertGroup(stockGroup);
        String[] stockCodes = stockGroup.getStockCodes();
        if (stockCodes != null && stockCodes.length > 0)
        {
            stockGroupMapper.insertGroupStocks(stockGroup.getId(), stockCodes);
            stockGroupMapper.touchGroup(stockGroup.getId());
        }
        return rows;
    }

    @Override
    @Transactional
    public int updateGroup(StockGroup stockGroup)
    {
        int rows = stockGroupMapper.updateGroup(stockGroup);
        String[] stockCodes = stockGroup.getStockCodes();
        // 仅当显式传入 stockCodes 时才重建成员（null=仅改元数据，[]=清空成员，非空=重建）
        if (stockCodes != null)
        {
            // 重建前先取回旧成员的时间和手工标记，避免每日重算把入池时间刷成今天
            Map<String, StockGroupMember> existingMembers = new HashMap<>();
            List<StockGroupMember> oldMembers = stockGroupMapper.selectMemberTimesByGroupId(stockGroup.getId());
            if (oldMembers != null)
            {
                for (StockGroupMember member : oldMembers)
                {
                    if (member.getStockCode() != null)
                    {
                        existingMembers.put(member.getStockCode(), member);
                    }
                }
            }
            stockGroupMapper.deleteGroupStocksByGroupId(stockGroup.getId());
            if (stockCodes.length > 0)
            {
                Date now = new Date();
                List<StockGroupMember> members = new ArrayList<>(stockCodes.length);
                for (String stockCode : stockCodes)
                {
                    StockGroupMember old = existingMembers.get(stockCode);
                    StockGroupMember member = new StockGroupMember();
                    member.setStockCode(stockCode);
                    member.setCreateTime(old != null && old.getCreateTime() != null
                            ? old.getCreateTime() : now);
                    member.setIsManual(old != null && old.getIsManual() != null
                            ? old.getIsManual() : 0);
                    members.add(member);
                }
                stockGroupMapper.insertGroupStocksWithTime(stockGroup.getId(), members);
            }
        }
        return rows;
    }

    @Override
    @Transactional
    public int deleteGroupByIds(Long[] ids)
    {
        for (Long id : ids)
        {
            stockGroupMapper.deleteGroupStocksByGroupId(id);
        }
        return stockGroupMapper.deleteGroupByIds(ids);
    }

    @Override
    @Transactional
    public int replaceRuleGroupStocksWithTime(Long groupId, List<StockGroupMember> members)
    {
        // 只删除规则成员，保留手工加入的成员
        stockGroupMapper.deleteRuleGroupStocksByGroupId(groupId);
        if (members != null && !members.isEmpty())
        {
            for (StockGroupMember member : members)
            {
                member.setIsManual(0);
            }
            stockGroupMapper.insertGroupStocksWithTime(groupId, members);
        }
        stockGroupMapper.touchGroup(groupId);
        return members == null ? 0 : members.size();
    }

    @Override
    @Transactional
    public int replaceAllGroupStocksWithTime(Long groupId, List<StockGroupMember> members)
    {
        // 清空所有成员（含手工），再写入规则成员
        stockGroupMapper.deleteGroupStocksByGroupId(groupId);
        if (members != null && !members.isEmpty())
        {
            for (StockGroupMember member : members)
            {
                member.setIsManual(0);
            }
            stockGroupMapper.insertGroupStocksWithTime(groupId, members);
        }
        stockGroupMapper.touchGroup(groupId);
        return members == null ? 0 : members.size();
    }

    @Override
    @Transactional
    public Map<String, Object> importGroupStocks(Long groupId, String[] stockCodes)
    {
        if (stockCodes == null || stockCodes.length == 0)
        {
            throw new ServiceException("请提供股票代码");
        }
        if (stockGroupMapper.selectGroupById(groupId) == null)
        {
            throw new ServiceException("分组不存在");
        }

        Set<String> unique = new LinkedHashSet<>();
        for (String raw : stockCodes)
        {
            if (raw == null)
            {
                continue;
            }
            String code = raw.trim();
            if (code.matches("\\d{6}"))
            {
                unique.add(code);
            }
        }
        if (unique.isEmpty())
        {
            throw new ServiceException("没有有效的6位股票代码");
        }

        // 只允许导入 stock 表中存在的股票，避免脏代码进入分组
        List<Map<String, Object>> rows = stockMapper.selectNamesByCodes(new ArrayList<>(unique));
        Set<String> valid = new LinkedHashSet<>();
        if (rows != null)
        {
            for (Map<String, Object> row : rows)
            {
                Object code = row.get("stockCode");
                if (code != null)
                {
                    valid.add(code.toString());
                }
            }
        }
        List<String> invalid = new ArrayList<>();
        for (String code : unique)
        {
            if (!valid.contains(code))
            {
                invalid.add(code);
            }
        }

        int added = 0;
        if (!valid.isEmpty())
        {
            added = stockGroupMapper.insertGroupStocksIgnore(groupId, valid.toArray(new String[0]));
            stockGroupMapper.touchGroup(groupId);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", unique.size());
        result.put("added", added);
        result.put("duplicate", valid.size() - added);
        result.put("invalid", invalid.size());
        result.put("invalidCodes", invalid);
        result.put("message", String.format("导入完成：新增 %d 只，已存在 %d 只，无效 %d 只",
                added, valid.size() - added, invalid.size()));
        return result;
    }

    @Override
    @Transactional
    public int appendGroupStocksWithTime(Long groupId, List<StockGroupMember> members)
    {
        if (groupId == null || members == null || members.isEmpty())
        {
            return 0;
        }
        for (StockGroupMember member : members)
        {
            member.setIsManual(0);
        }
        int rows = stockGroupMapper.insertGroupStocksWithTime(groupId, members);
        stockGroupMapper.touchGroup(groupId);
        return rows;
    }

    @Override
    public List<Stock> selectStocksByGroupId(Long groupId)
    {
        return stockMapper.selectStocksByGroupId(groupId);
    }

    @Override
    public int insertGroupStocks(Long groupId, String[] stockCodes)
    {
        if (stockCodes != null && stockCodes.length > 0)
        {
            int rows = stockGroupMapper.insertGroupStocks(groupId, stockCodes);
            stockGroupMapper.touchGroup(groupId);
            return rows;
        }
        return 0;
    }

    @Override
    public int insertGroupStocksIgnore(Long groupId, String[] stockCodes)
    {
        if (stockCodes != null && stockCodes.length > 0)
        {
            int rows = stockGroupMapper.insertGroupStocksIgnore(groupId, stockCodes);
            stockGroupMapper.touchGroup(groupId);
            return rows;
        }
        return 0;
    }

    @Override
    public int deleteGroupStocks(Long groupId, String[] stockCodes)
    {
        if (stockCodes != null && stockCodes.length > 0)
        {
            int rows = stockGroupMapper.deleteGroupStocks(groupId, stockCodes);
            stockGroupMapper.touchGroup(groupId);
            return rows;
        }
        return 0;
    }

    @Override
    @Transactional
    public int clearGroupStocks(Long groupId)
    {
        if (groupId == null || stockGroupMapper.selectGroupById(groupId) == null)
        {
            throw new ServiceException("分组不存在");
        }
        int rows = stockGroupMapper.deleteGroupStocksByGroupId(groupId);
        stockGroupMapper.touchGroup(groupId);
        return rows;
    }

    @Override
    public List<Stock> selectStocksNotInGroup(Long groupId, Stock stock)
    {
        return stockMapper.selectStocksNotInGroup(groupId, stock);
    }
}