-- ============================================================
-- 盘后分析任务（任务15）：从任务1 拆分出来的轻量分析
-- 市场宽度 + 环境档位 + 周期分析（风格轮动 + 行业景气），可独立重跑
-- ============================================================

insert into sys_job (job_name, job_group, invoke_target, cron_expression, misfire_policy, concurrent, status, create_by, create_time, remark)
select '15.盘后分析(15:45)', 'DEFAULT', 'stockPostCloseAnalysisTask.analyze()', '0 45 15 ? * MON-FRI', '3', '1', '0', 'system', sysdate(), '市场宽度+环境档位+周期分析（风格轮动+行业景气），与数据同步解耦'
from dual
where not exists (select 1 from sys_job where invoke_target='stockPostCloseAnalysisTask.analyze()');
