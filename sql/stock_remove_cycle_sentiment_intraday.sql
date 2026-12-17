-- ============================================================
-- 下线 定时任务2(周期分析)/4(情绪分析)/8(盘中综合分析)
--
-- 变更：
--   1) 删除 周期分析 / 情绪分析 / 盘中综合分析 三个任务
--   2) 市场宽度并入 任务1（数据同步）
--   3) 盘中行情刷新保留为轻量任务（stockIntradayQuoteTask.refresh）
--   4) 剩余任务重排为连续编号 1..6
--   5) 删除 周期/情绪/盘中推荐 相关表
--   6) 删除 stock.industry 字段
-- 注意：改了 job_id，执行后必须重启后端（Quartz 按 TASK_+job_id 重建）
-- ============================================================

-- 1) 删除三个任务
DELETE FROM sys_job WHERE invoke_target IN (
    'stockPostCloseAnalysisTask.analyze()',
    'stockSentimentTask.analyze()',
    'stockIntradayTask.analyze()'
);

-- 2) 剩余任务重排为连续编号
UPDATE sys_job SET job_id = job_id + 1000 WHERE invoke_target LIKE 'stock%';

UPDATE sys_job SET job_id = 1,
       job_name = '1.数据同步(行情+日K+市场宽度 15:30)',
       remark = '腾讯行情+日K+市场宽度统计；各步骤失败互不影响'
 WHERE invoke_target = 'stockKlineSyncTask.syncKline("7")';

UPDATE sys_job SET job_id = 2, job_name = '2.涨停同步(16:00)'
 WHERE invoke_target = 'stockLimitUpCollectTask.syncLimitUpData("7")';

UPDATE sys_job SET job_id = 3, job_name = '3.解禁同步(16:20)'
 WHERE invoke_target = 'stockLockupSyncTask.sync()';

UPDATE sys_job SET job_id = 4, job_name = '4.排雷(16:50)'
 WHERE invoke_target = 'stockRiskCheckTask.check()';

UPDATE sys_job SET job_id = 5, job_name = '5.数据校验(17:20)'
 WHERE invoke_target = 'stockDataCheckTask.check()';

INSERT INTO sys_job (job_id, job_name, job_group, invoke_target, cron_expression, misfire_policy, concurrent, status, create_by, create_time, remark)
SELECT 6, '6.盘中行情刷新(9:45/10:45/13:45/14:45)', 'DEFAULT', 'stockIntradayQuoteTask.refresh()',
       '0 45 9,10,13,14 ? * MON-FRI', '3', '1', '0', 'system', sysdate(),
       '盘中仅刷新实时行情（现价/涨跌幅），不做情绪/推荐/邮件'
  FROM DUAL
 WHERE NOT EXISTS (SELECT 1 FROM (SELECT job_id FROM sys_job WHERE invoke_target = 'stockIntradayQuoteTask.refresh()') x);

ALTER TABLE sys_job AUTO_INCREMENT = 7;

-- 3) 删除周期/情绪/盘中推荐相关表
DROP TABLE IF EXISTS stock_market_regime;
DROP TABLE IF EXISTS stock_style_rotation;
DROP TABLE IF EXISTS stock_industry_strength;
DROP TABLE IF EXISTS stock_market_sentiment;
DROP TABLE IF EXISTS stock_theme_line;

-- 4) 删除行业字段
ALTER TABLE stock DROP COLUMN industry;
