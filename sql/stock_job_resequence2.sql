-- ============================================================
-- 定时任务重排：按业务流程顺序 + 连续编号 1~9
-- 注意：执行后必须重启后端（Quartz 按 job_id 重建触发器）
-- ============================================================

-- 先整体移位避免主键冲突
update sys_job set job_id = job_id + 1000 where invoke_target like 'stock%';

-- 按业务流程顺序重排
update sys_job set job_id = 1, job_name = '1.数据同步(日K+分时+行情 15:30)'     where invoke_target = 'stockKlineSyncTask.syncKline("7")';
update sys_job set job_id = 2, job_name = '2.盘后分析(15:45)'                    where invoke_target = 'stockPostCloseAnalysisTask.analyze()';
update sys_job set job_id = 3, job_name = '3.涨停采集(16:00)'                    where invoke_target = 'stockLimitUpCollectTask.syncLimitUpData("7")';
update sys_job set job_id = 4, job_name = '4.情绪分析(16:10)'                    where invoke_target = 'stockSentimentTask.analyze()';
update sys_job set job_id = 5, job_name = '5.解禁日程同步(16:20)'                where invoke_target = 'stockLockupSyncTask.sync()';
update sys_job set job_id = 6, job_name = '6.技术选股分组(16:40)'                where invoke_target = 'stockTechnicalScreenTask.screen()';
update sys_job set job_id = 7, job_name = '7.持仓排雷(16:50)'                    where invoke_target = 'stockRiskCheckTask.check()';
update sys_job set job_id = 8, job_name = '8.数据完整性校验(17:20)'              where invoke_target = 'stockDataCheckTask.check()';
update sys_job set job_id = 9, job_name = '9.9天趋势上涨实时预测(14:45)'         where invoke_target = 'stockNineTrendPredictTask.predict()';

-- 重置自增，避免后续新任务 id 跳得太大
alter table sys_job auto_increment = 10;
