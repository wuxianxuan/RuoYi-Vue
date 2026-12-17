-- ============================================================
-- 清空「题材选股」及其同花顺/东财热榜相关内容
--   1) 删除菜单 2041（题材选股）及角色授权
--   2) 删除定时任务 7（热榜同步）
--   3) 删除热榜快照表
--   4) 股票管理子菜单 order_num 顺延为 1..5
-- 注意：改了 sys_job，执行后需重启后端
-- ============================================================

DELETE FROM sys_role_menu WHERE menu_id = 2041;
DELETE FROM sys_menu WHERE menu_id = 2041;

DELETE FROM sys_job WHERE invoke_target = 'stockThsHotTask.sync()';

DROP TABLE IF EXISTS stock_ths_hot_rank;
DROP TABLE IF EXISTS stock_em_hot_rank;

UPDATE sys_menu SET order_num = 1 WHERE menu_id = 2006 AND parent_id = 2000;
UPDATE sys_menu SET order_num = 2 WHERE menu_id = 2001 AND parent_id = 2000;
UPDATE sys_menu SET order_num = 3 WHERE menu_id = 2042 AND parent_id = 2000;
UPDATE sys_menu SET order_num = 4 WHERE menu_id = 2002 AND parent_id = 2000;
UPDATE sys_menu SET order_num = 5 WHERE menu_id = 2004 AND parent_id = 2000;
