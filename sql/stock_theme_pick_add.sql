-- ============================================================
-- 重新加回「题材选股」菜单（业务重构：上一次涨停 → 当天涨幅 -10% ~ +10%）
-- ============================================================

INSERT IGNORE INTO sys_menu
    (menu_id, menu_name, parent_id, order_num, path, component, query, route_name,
     is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
VALUES
    (2041, '题材选股', 2000, 2, 'theme', 'stock/theme/index', '', '',
     1, 0, 'C', '0', '0', '', 'chart', 'admin', sysdate(), '上一次涨停到当天累计涨幅 -10% ~ +10% 的题材股');

INSERT IGNORE INTO sys_role_menu (role_id, menu_id) VALUES (1, 2041), (2, 2041);

UPDATE sys_menu SET order_num = 3 WHERE menu_id = 2001 AND parent_id = 2000;
UPDATE sys_menu SET order_num = 4 WHERE menu_id = 2042 AND parent_id = 2000;
UPDATE sys_menu SET order_num = 5 WHERE menu_id = 2002 AND parent_id = 2000;
UPDATE sys_menu SET order_num = 6 WHERE menu_id = 2004 AND parent_id = 2000;
