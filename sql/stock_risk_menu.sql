-- ============================================================
-- 股票管理下新增「持仓排雷」菜单（与股票基础、分组管理、右侧交易同级）
-- 页面组件：src/views/stock/rightside/../risk/index.vue → stock/risk/index
-- 内容：任务11 的 5 项排雷结果 + 周度复盘 + 立即重跑
-- ============================================================
DELETE FROM `sys_role_menu` WHERE `menu_id` = 2004;
DELETE FROM `sys_menu` WHERE `menu_id` = 2004;

INSERT INTO `sys_menu`
(menu_id, menu_name, parent_id, order_num, path, component, query, route_name,
 is_frame, is_cache, menu_type, visible, status, perms, icon,
 create_by, create_time, update_by, update_time, remark)
VALUES
(2004, '持仓排雷', 2000, 4, 'risk', 'stock/risk/index', '', '',
 1, 0, 'C', '0', '0', '', 'eye',
 'admin', sysdate(), '', null, '观察池 5 项排雷：①财报 ②并购 ③解禁减持 ④监管诉讼 ⑤其他利空');

-- 授予超级管理员
INSERT IGNORE INTO `sys_role_menu` (role_id, menu_id) VALUES (1, 2004);
