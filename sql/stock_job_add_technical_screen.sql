-- 用技术选股任务替换旧的趋势状态机任务：
-- 任务 5 改为 stockTechnicalScreenTask.screen()，16:40 先维护分组/状态，17:00 的 119 再读取。
-- 先清理旧的 job 5 与已废弃的 job 11，避免重复触发器。
DELETE FROM `ry-vue`.sys_job WHERE job_id IN (5, 11);

INSERT INTO `ry-vue`.sys_job (
    job_id, job_name, job_group, invoke_target, cron_expression,
    misfire_policy, concurrent, status, create_by, create_time, remark
) VALUES (
    5, '5.技术选股分组(16:40)', 'DEFAULT', 'stockTechnicalScreenTask.screen()', '0 40 16 ? * MON-FRI',
    '3', '1', '0', 'system', sysdate(),
    '维护连续上涨(5日)、量价齐升(3日)、观察池(7/5)、连续上涨带小幅回调(5日+每4日1次回调)、首板二板，并写入 stock_rising_state 供 119 使用'
);
