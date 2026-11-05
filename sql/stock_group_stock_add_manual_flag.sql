-- ============================================================
-- 分组成员增加手工标记：观察池每日重算只替换规则成员（is_manual=0）
-- ============================================================

ALTER TABLE stock_group_stock
    ADD COLUMN is_manual tinyint(1) NOT NULL DEFAULT 0 COMMENT '是否手工加入：1=手工，0=规则' AFTER create_time;
