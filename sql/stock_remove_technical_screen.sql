-- ============================================================
-- 移除技术选股（任务6）+ 9天趋势预测（任务9）
-- 分组只保留 预购股、历史持仓
-- 剩余任务重新连续编号 1~7
-- ============================================================

-- 1. 删除任务 6、9
delete from sys_job where job_id in (6, 9);

-- 2. 重新编号 7→6、8→7（先移位避免主键冲突）
update sys_job set job_id = job_id + 100 where job_id in (7, 8);
update sys_job set job_id = 6, job_name = '6.持仓排雷(16:50)'       where job_id = 107;
update sys_job set job_id = 7, job_name = '7.数据完整性校验(17:20)' where job_id = 108;

-- 3. 删除分组（只保留 预购股、历史持仓）
delete from stock_group_stock where group_id in (select id from stock_group where group_name not in ('预购股', '历史持仓'));
delete from stock_group where group_name not in ('预购股', '历史持仓');

-- 4. 删除信号记录表
drop table if exists stock_signal_record;

-- 5. 重置自增
alter table sys_job auto_increment = 8;
