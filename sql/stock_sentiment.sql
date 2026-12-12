-- ============================================================
-- 情绪层：每日情绪周期阶段 + 每日主线题材榜单
-- 由任务14（16:10，涨停采集之后）计算；任务5/12 作为开新仓闸门读取
-- 重跑按 (trade_date) / (trade_date, plate_name) 覆盖
-- ============================================================

CREATE TABLE IF NOT EXISTS `stock_market_sentiment` (
    `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
    `trade_date` date NOT NULL COMMENT '交易日',
    `stage` varchar(20) NOT NULL COMMENT '情绪阶段：ICE冰点/REPAIR修复/CLIMAX高潮/RECEDE退潮',
    `limit_up_count` int NOT NULL DEFAULT 0 COMMENT '当日涨停家数',
    `max_board` int NOT NULL DEFAULT 0 COMMENT '当日最高连板',
    `prev_limit_up_perf` decimal(10,4) DEFAULT NULL COMMENT '昨日涨停今日平均涨跌幅(%)（赚钱效应）',
    `reason` varchar(500) DEFAULT NULL COMMENT '判定依据摘要',
    `create_time` datetime DEFAULT NULL,
    `update_time` datetime DEFAULT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_trade_date` (`trade_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='每日情绪周期阶段（情绪层）';

CREATE TABLE IF NOT EXISTS `stock_theme_line` (
    `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
    `trade_date` date NOT NULL COMMENT '交易日',
    `plate_name` varchar(100) NOT NULL COMMENT '题材/板块名称',
    `strength_score` decimal(10,2) DEFAULT NULL COMMENT '题材强度分',
    `limit_up_count` int NOT NULL DEFAULT 0 COMMENT '当日涨停家数',
    `first_board_count` int NOT NULL DEFAULT 0 COMMENT '首板数',
    `multi_board_count` int NOT NULL DEFAULT 0 COMMENT '连板数(≥2)',
    `max_board` int NOT NULL DEFAULT 0 COMMENT '最高连板',
    `leader_code` varchar(20) DEFAULT NULL COMMENT '龙头代码',
    `leader_name` varchar(50) DEFAULT NULL COMMENT '龙头名称',
    `rank_no` int NOT NULL DEFAULT 0 COMMENT '当日排名',
    `reason` varchar(500) DEFAULT NULL COMMENT '打分依据摘要',
    `create_time` datetime DEFAULT NULL,
    `update_time` datetime DEFAULT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_date_plate` (`trade_date`, `plate_name`),
    KEY `idx_trade_date` (`trade_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='每日主线题材榜单（情绪层）';

-- 任务14：情绪分析（涨停采集 16:00 之后，技术选股 16:40 之前）
insert into sys_job (job_name, job_group, invoke_target, cron_expression, misfire_policy, concurrent, status, create_by, create_time, remark)
select '14.情绪分析(16:10)', 'DEFAULT', 'stockSentimentTask.analyze()', '0 10 16 ? * MON-FRI', '3', '1', '0', 'system', sysdate(), '涨停梯队归集→题材强度打分→主线榜单 + 情绪周期阶段'
from dual
where not exists (select 1 from sys_job where invoke_target='stockSentimentTask.analyze()');
