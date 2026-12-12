-- ============================================================
-- 盘后选股（预期层）：主线内选股，落预购股 + stock_pick 表
-- ============================================================

CREATE TABLE IF NOT EXISTS `stock_pick` (
    `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
    `trade_date` date NOT NULL COMMENT '交易日',
    `stock_code` varchar(20) NOT NULL COMMENT '股票代码',
    `stock_name` varchar(50) NOT NULL COMMENT '股票名称',
    `plate_name` varchar(100) DEFAULT NULL COMMENT '所属主线题材',
    `signal_type` varchar(100) DEFAULT NULL COMMENT '信号类型：首板/趋势回踩/突破（可多个，逗号分隔）',
    `strength_score` decimal(10,2) DEFAULT NULL COMMENT '综合分',
    `stop_price` decimal(10,4) DEFAULT NULL COMMENT '证伪价(止损)',
    `reason` varchar(500) DEFAULT NULL COMMENT '打分/信号依据',
    `rank_no` int NOT NULL DEFAULT 0 COMMENT '排名',
    `create_time` datetime DEFAULT NULL,
    `update_time` datetime DEFAULT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_date_code` (`trade_date`, `stock_code`),
    KEY `idx_trade_date` (`trade_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='盘后选股推荐（预期层）';

-- 任务重排：解禁 5→6、排雷 6→7、校验 7→8，插入选股为任务5
update sys_job set job_id = job_id + 10 where job_id in (5, 6, 7);
update sys_job set job_id = 6, job_name = '6.解禁日程同步(16:20)'   where job_id = 15;
update sys_job set job_id = 7, job_name = '7.股票排雷(16:50)'       where job_id = 16;
update sys_job set job_id = 8, job_name = '8.数据完整性校验(17:20)' where job_id = 17;

insert into sys_job (job_id, job_name, job_group, invoke_target, cron_expression, misfire_policy, concurrent, status, create_by, create_time, remark)
select 5, '5.盘后选股(16:15)', 'DEFAULT', 'stockPickTask.pick()', '0 15 16 ? * MON-FRI', '3', '1', '0', 'system', sysdate(), '主线内选股（首板/趋势回踩/突破），落预购股+stock_pick'
from dual
where not exists (select 1 from sys_job where job_id = 5);

alter table sys_job auto_increment = 9;
