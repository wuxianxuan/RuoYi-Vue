-- 3-5 天持仓「排雷」结果表
-- 对应同花顺手机版教程的 5 个排雷项：①财报/预告 ②并购重组 ③解禁/减持 ④监管/诉讼 ⑤其他利空
CREATE TABLE IF NOT EXISTS `stock_risk_check` (
  `id`          bigint       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `check_date`  date         NOT NULL COMMENT '检查基准日',
  `group_name`  varchar(64)  NOT NULL COMMENT '分组名（如：连续上涨观察池）',
  `stock_code`  varchar(16)  NOT NULL COMMENT '股票代码',
  `stock_name`  varchar(64)  DEFAULT NULL COMMENT '股票名称',
  `risk_level`  varchar(8)   NOT NULL DEFAULT 'N' COMMENT '风险级别：A/B/N',
  `action`      varchar(16)  NOT NULL DEFAULT '通过' COMMENT '动作：放弃/清仓、放弃、减半、通过、待确认',
  `hit_json`    text         COMMENT '5 项命中明细 JSON',
  `ignored_json` text        COMMENT '命中但被降级/超时效的明细 JSON（近失，供每周复核）',
  `summary`     varchar(1000) DEFAULT NULL COMMENT '一句话结论',
  `create_time` datetime     DEFAULT NULL COMMENT '生成时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_date_group_code` (`check_date`,`group_name`,`stock_code`),
  KEY `idx_date_group` (`check_date`,`group_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='3-5天持仓排雷结果';

-- 任务 11：每天 16:50（任务5 16:40 更新观察池之后、任务9 17:20 校验之前）
DELETE FROM `sys_job` WHERE job_id = 11;
INSERT INTO `sys_job`
(job_id, job_name, job_group, invoke_target, cron_expression, misfire_policy, concurrent, status, create_by, create_time, remark)
VALUES
(11, '11.持仓排雷(16:50)', 'DEFAULT', 'stockRiskCheckTask.check()', '0 50 16 ? * MON-FRI', '3', '1', '0', 'system', sysdate(),
 '读观察池分组，5 项排雷，写 stock_risk_check；结果在分组管理页查看');
