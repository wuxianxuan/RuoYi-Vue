-- ============================================================
-- 分组成员增加入池时间，供分组股票列表按入池时间倒序展示
-- 观察池的 create_time 由任务5 按状态机首次入池日覆盖写入；
-- 其他分组保留首次加入时间。
-- ============================================================

ALTER TABLE stock_group_stock
    ADD COLUMN create_time datetime NULL COMMENT '加入分组时间（观察池为首次入池日）' AFTER stock_code;

-- 已有成员先用分组更新时间兜底，观察池下次重算会被真实入池日覆盖
UPDATE stock_group_stock sgs
INNER JOIN stock_group g ON g.id = sgs.group_id
SET sgs.create_time = COALESCE(g.update_time, NOW())
WHERE sgs.create_time IS NULL;

ALTER TABLE stock_group_stock
    ADD INDEX idx_group_create_time (group_id, create_time);
