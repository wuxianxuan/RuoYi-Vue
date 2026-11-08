-- ============================================================
-- 每日市场涨跌宽度：任务1 最后统计当天上涨/下跌家数与比值
-- 供任务5 技术分组后续使用；重跑按 trade_date 覆盖
-- ============================================================

CREATE TABLE IF NOT EXISTS `stock_market_breadth` (
    `trade_date` date NOT NULL COMMENT '交易日',
    `total_count` int NOT NULL DEFAULT 0 COMMENT '有行情的股票数',
    `up_count` int NOT NULL DEFAULT 0 COMMENT '上涨家数',
    `down_count` int NOT NULL DEFAULT 0 COMMENT '下跌家数',
    `flat_count` int NOT NULL DEFAULT 0 COMMENT '平盘家数',
    `up_down_ratio` decimal(10,4) DEFAULT NULL COMMENT '上涨/下跌，下跌为0时为空',
    `up_ratio` decimal(10,4) DEFAULT NULL COMMENT '上涨/总数',
    `down_ratio` decimal(10,4) DEFAULT NULL COMMENT '下跌/总数',
    `avg_change` decimal(10,4) DEFAULT NULL COMMENT '平均涨跌幅(%)',
    `median_change` decimal(10,4) DEFAULT NULL COMMENT '中位涨跌幅(%)',
    `create_time` datetime DEFAULT NULL,
    `update_time` datetime DEFAULT NULL,
    PRIMARY KEY (`trade_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='每日市场涨跌宽度';
