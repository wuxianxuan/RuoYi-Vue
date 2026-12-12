-- ============================================================
-- 每日市场环境档位（周期层）：日历效应 + 市场宽度 三合一判定
-- 由任务1 在「市场涨跌宽度统计」之后计算；任务5/12 作为开新仓闸门读取
-- 重跑按 trade_date 覆盖
-- ============================================================

CREATE TABLE IF NOT EXISTS `stock_market_regime` (
    `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
    `trade_date` date NOT NULL COMMENT '交易日',
    `regime` varchar(20) NOT NULL COMMENT '环境档位：OFFENSE进攻/NEUTRAL中性/DEFENSE防守/FREEZE冰点',
    `position_cap` decimal(5,2) DEFAULT NULL COMMENT '总仓位上限(%)',
    `new_order_limit` int NOT NULL DEFAULT 0 COMMENT '明日可开新仓数',
    `month_flag` varchar(20) DEFAULT NULL COMMENT '日历窗口：STRONG强势/NEUTRAL中性/WEAK弱势',
    `up_ratio` decimal(10,4) DEFAULT NULL COMMENT '上涨/总数',
    `up_down_ratio` decimal(10,4) DEFAULT NULL COMMENT '上涨/下跌',
    `median_change` decimal(10,4) DEFAULT NULL COMMENT '中位涨跌幅(%)',
    `reason` varchar(500) DEFAULT NULL COMMENT '判定依据摘要',
    `create_time` datetime DEFAULT NULL,
    `update_time` datetime DEFAULT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_trade_date` (`trade_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='每日市场环境档位（周期层）';
