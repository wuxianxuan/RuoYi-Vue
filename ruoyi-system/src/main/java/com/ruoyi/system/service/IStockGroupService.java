package com.ruoyi.system.service;

import com.ruoyi.system.domain.stock.StockGroup;
import com.ruoyi.system.domain.stock.StockGroupMember;

import java.util.List;
import java.util.Map;

public interface IStockGroupService {
    public StockGroup selectGroupById(Long id);

    public List<StockGroup> selectGroupList(StockGroup stockGroup);

    public int insertGroup(StockGroup stockGroup);

    public int updateGroup(StockGroup stockGroup);

    public int deleteGroupByIds(Long[] ids);

    public List<com.ruoyi.system.domain.stock.Stock> selectStocksByGroupId(Long groupId);

    public int insertGroupStocks(Long groupId, String[] stockCodes);

    /**
     * 增量插入分组股票（INSERT IGNORE，主键 (group_id, stock_code) 去重，重复忽略）
     * 用于趋势累加等场景，避免读-改-全量写并发丢数据。
     */
    public int insertGroupStocksIgnore(Long groupId, String[] stockCodes);

    /**
     * 全量替换分组的规则成员（is_manual=0），保留手工成员；连续上涨10日候选池每日重算用。
     */
    public int replaceRuleGroupStocksWithTime(Long groupId, List<StockGroupMember> members);

    /**
     * 全量替换分组的所有成员（含手工成员）：先清空再写入。快照类分组每日覆盖用。
     */
    public int replaceAllGroupStocksWithTime(Long groupId, List<StockGroupMember> members);

    /**
     * 追加规则成员（INSERT IGNORE），保留已有成员与手工成员；观察池累积用。
     */
    public int appendGroupStocksWithTime(Long groupId, List<StockGroupMember> members);

    public int deleteGroupStocks(Long groupId, String[] stockCodes);

    /**
     * 清空分组下的全部股票（含手工成员）
     */
    public int clearGroupStocks(Long groupId);

    /**
     * 从 TXT/SEL 解析出的股票代码导入分组：自动去重、跳过不存在/已存在，返回统计。
     */
    public Map<String, Object> importGroupStocks(Long groupId, String[] stockCodes);

    public List<com.ruoyi.system.domain.stock.Stock> selectStocksNotInGroup(Long groupId, com.ruoyi.system.domain.stock.Stock stock);
}
