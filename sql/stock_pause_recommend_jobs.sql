-- ============================================================
-- 暂停次日推荐池(任务6)、尾盘推荐(任务7)、尾盘回填(任务8)
-- 保留代码、表、分组和历史数据；恢复时把 status 改回 '0'
-- ============================================================

UPDATE `sys_job`
SET `status` = '1',
    `update_by` = 'system',
    `update_time` = NOW()
WHERE `invoke_target` IN (
    'stockRecommendPoolTask.execute()',
    'stockTailRecommendTask.execute()',
    'stockTailRecommendEvalTask.execute()'
);

-- 恢复示例：
-- UPDATE `sys_job` SET `status` = '0', `update_by` = 'system', `update_time` = NOW()
-- WHERE `invoke_target` IN (
--     'stockRecommendPoolTask.execute()',
--     'stockTailRecommendTask.execute()',
--     'stockTailRecommendEvalTask.execute()'
-- );
