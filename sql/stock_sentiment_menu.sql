-- ============================================================
-- 主线情绪菜单：合并「涨停热门」+「板块监控」为一页
-- 移除旧两个菜单（保留前端代码，便于回滚）
-- ============================================================

DELETE FROM `sys_role_menu` WHERE `menu_id` = 2006;
DELETE FROM `sys_menu` WHERE `menu_id` = 2006;

DELETE FROM `sys_role_menu` WHERE `menu_id` = 2005;
DELETE FROM `sys_menu` WHERE `menu_id` = 2005;

DELETE FROM `sys_role_menu` WHERE `menu_id` IN (
    SELECT `menu_id` FROM (SELECT `menu_id` FROM `sys_menu` WHERE `menu_name` = '板块监控' AND `parent_id` = 2000) AS t
);
DELETE FROM `sys_menu` WHERE `menu_name` = '板块监控' AND `parent_id` = 2000;

INSERT INTO `sys_menu`
(menu_id, menu_name, parent_id, order_num, path, component, query, route_name,
 is_frame, is_cache, menu_type, visible, status, perms, icon,
 create_by, create_time, update_by, update_time, remark)
VALUES
(2006, '主线情绪', 2000, 5, 'sentiment', 'stock/sentiment/index', '', '',
 1, 0, 'C', '0', '0', '', 'chart',
 'admin', sysdate(), '', null, '情绪周期阶段 + 主线题材榜单（周期层+情绪层）');

INSERT IGNORE INTO `sys_role_menu` (role_id, menu_id) VALUES (1, 2006);
