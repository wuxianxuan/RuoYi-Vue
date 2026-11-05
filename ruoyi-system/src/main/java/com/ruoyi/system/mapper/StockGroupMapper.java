package com.ruoyi.system.mapper;

import com.ruoyi.system.domain.stock.StockGroup;
import com.ruoyi.system.domain.stock.StockGroupMember;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface StockGroupMapper {
    public StockGroup selectGroupById(Long id);

    public List<StockGroup> selectGroupList(StockGroup stockGroup);

    public int insertGroup(StockGroup stockGroup);

    public int updateGroup(StockGroup stockGroup);

    public int deleteGroupById(Long id);

    public int deleteGroupByIds(Long[] ids);

    public int insertGroupStocks(@Param("groupId") Long groupId, @Param("stockCodes") String[] stockCodes);

    public int insertGroupStocksIgnore(@Param("groupId") Long groupId, @Param("stockCodes") String[] stockCodes);

    /**
     * 批量插入成员并指定各自的入池时间（观察池用）
     */
    public int insertGroupStocksWithTime(@Param("groupId") Long groupId,
                                         @Param("items") List<StockGroupMember> items);

    /**
     * 查询分组现有成员的入池时间，用于全量重建时保留原时间
     */
    public List<StockGroupMember> selectMemberTimesByGroupId(@Param("groupId") Long groupId);

    /**
     * 只删除规则写入的成员（is_manual=0），保留手工成员
     */
    public int deleteRuleGroupStocksByGroupId(@Param("groupId") Long groupId);

    public int deleteGroupStocks(@Param("groupId") Long groupId, @Param("stockCodes") String[] stockCodes);

    public int deleteGroupStocksByGroupId(Long groupId);

    /**
     * 刷新分组更新时间（加/删成员时调用，供列表按 update_time 排序）
     */
    public int touchGroup(@Param("groupId") Long groupId);

    /**
     * 批量查询股票所属分组名称（按 stock_code IN 列表，返回 stock_code 和分组名称）
     */
    public List<java.util.Map<String, Object>> selectGroupNamesByStockCodes(@Param("stockCodes") List<String> stockCodes);

    /**
     * 查询名称以 _yyyy-MM-dd 结尾且创建超过指定天数的日期分组
     */
    public List<StockGroup> selectExpiredDatedGroups(@Param("days") int days);
}
