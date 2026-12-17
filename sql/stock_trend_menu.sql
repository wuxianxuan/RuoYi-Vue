-- ============================================================
-- 股票管理下新增「趋势选股」菜单（放在 股票基础 和 分组管理 之间）
-- 两个 Tab：最近9天连续收红 / 节点趋势上升
-- 注意：order_num 调整了 分组管理(5)、股票排雷(6)
-- ============================================================

UPDATE `sys_menu` SET `order_num` = 5 WHERE `menu_id` = 2002 AND `parent_id` = 2000;
UPDATE `sys_menu` SET `order_num` = 6 WHERE `menu_id` = 2004 AND `parent_id` = 2000;

DELETE FROM `sys_role_menu` WHERE `menu_id` = 2042;
DELETE FROM `sys_menu` WHERE `menu_id` = 2042;

INSERT INTO `sys_menu`
(menu_id, menu_name, parent_id, order_num, path, component, query, route_name,
 is_frame, is_cache, menu_type, visible, status, perms, icon,
 create_by, create_time, update_by, update_time, remark)
VALUES
(2042, '趋势选股', 2000, 4, 'trend', 'stock/trend/index', '', '',
 1, 0, 'C', '0', '0', '', 'chart',
 'admin', sysdate(), '', null, '连续收红 / 节点趋势上升');

INSERT IGNORE INTO `sys_role_menu` (role_id, menu_id) VALUES (1, 2042);
INSERT IGNORE INTO `sys_role_menu` (role_id, menu_id) VALUES (2, 2042);
