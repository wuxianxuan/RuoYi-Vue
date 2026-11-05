-- ============================================================
-- 移除「量价齐升」技术分组，任务5 改为维护「观察池」
--
-- 变更后：
--   任务5  连续上涨（每日全量覆盖） + 观察池（每日并入连涨成员，只增不减） + 首板二板
--   任务6  推荐池仅保留连续上涨来源（上限 50）
--   任务7  仅保留首板二板、连续上涨两个来源（名额：首板2 + 连涨10 = 12）
--
-- 观察池由任务5 自动创建，无需手工插入。
-- 执行本脚本后重启后端，并手动重跑一次任务5。
-- ============================================================

DELETE sgs
FROM stock_group_stock sgs
INNER JOIN stock_group g ON g.id = sgs.group_id
WHERE g.group_name = '量价齐升';

DELETE FROM stock_group
WHERE group_name = '量价齐升';

-- 同步任务5 的说明，避免定时任务页面还显示量价齐升
UPDATE `sys_job`
SET remark = '维护连续上涨(5日，每日覆盖)、观察池(连涨历史累积)、首板二板'
WHERE job_id = 5;

-- 推荐池中的历史 VOLUME_PRICE 行不影响新逻辑（任务6 重跑会按目标日覆盖）。
-- 如需彻底清掉历史来源标记，取消下面这行注释：
-- DELETE FROM stock_recommend_pool WHERE source = 'VOLUME_PRICE';
