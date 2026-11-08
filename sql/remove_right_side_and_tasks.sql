-- ============================================================
-- 移除右侧交易模块 + 删除定时任务 6/7/8
-- 说明：
--   1. 任务 6（次日推荐池）、7（尾盘推荐）、8（尾盘回填）此前已暂停，这里彻底删除
--   2. 右侧交易（任务12）连同菜单一起移除
--   3. 数据表保留（stock_recommend_pool / stock_tail_recommend_* / stock_right_side_*），
--      需要彻底清库时执行文件末尾注释掉的 DROP
-- ============================================================

-- 定时任务：6 次日推荐池、7 尾盘推荐、8 尾盘回填、12 右侧交易信号
DELETE FROM `sys_job` WHERE `job_id` IN (6, 7, 8, 12);

-- 右侧交易菜单
DELETE FROM `sys_role_menu` WHERE `menu_id` = 2003;
DELETE FROM `sys_menu` WHERE `menu_id` = 2003;

-- 右侧交易自动生成的两个分组（持仓分组保留，里面有手工录入的持仓）
DELETE FROM `stock_group_stock`
WHERE `group_id` IN (
    SELECT `id` FROM (
        SELECT `id` FROM `stock_group` WHERE `group_name` IN ('右侧交易_委托单', '右侧交易_复核建议')
    ) t
);
DELETE FROM `stock_group` WHERE `group_name` IN ('右侧交易_委托单', '右侧交易_复核建议');

-- 如需彻底清空数据，取消下面注释后执行：
-- DROP TABLE IF EXISTS `stock_right_side_signal`;
-- DROP TABLE IF EXISTS `stock_right_side_position`;
-- DROP TABLE IF EXISTS `stock_recommend_pool`;
-- DROP TABLE IF EXISTS `stock_tail_recommend_record`;
-- DROP TABLE IF EXISTS `stock_tail_recommend_run`;
