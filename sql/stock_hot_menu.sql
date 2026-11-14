-- 股票管理下新增「涨停热门」菜单
-- 页面组件：src/views/stock/hot/index.vue → stock/hot/index
-- 内容：按板块名称 + 涨停时间范围查财联社涨停股，展示日K / 分时趋势
DELETE FROM `sys_role_menu` WHERE `menu_id` = 2005;
DELETE FROM `sys_menu` WHERE `menu_id` = 2005;

INSERT INTO `sys_menu`
(menu_id, menu_name, parent_id, order_num, path, component, query, route_name,
 is_frame, is_cache, menu_type, visible, status, perms, icon,
 create_by, create_time, update_by, update_time, remark)
VALUES
(2005, '涨停热门', 2000, 5, 'hot', 'stock/hot/index', '', '',
 1, 0, 'C', '0', '0', '', 'chart',
 'admin', sysdate(), '', null, '按板块+时间范围查财联社涨停股，展示日K/分时趋势');

INSERT IGNORE INTO `sys_role_menu` (role_id, menu_id) VALUES (1, 2005);
