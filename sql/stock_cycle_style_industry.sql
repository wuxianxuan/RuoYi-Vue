-- ============================================================
-- 周期层升级：风格轮动（大小盘/价值成长）+ 行业景气
-- 1) stock 表补 industry（东财行业）
-- 2) 风格轮动表 + 行业景气表
-- ============================================================

alter table `stock` add column `industry` varchar(50) default null comment '东财行业' after `market`;

CREATE TABLE IF NOT EXISTS `stock_style_rotation` (
    `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
    `trade_date` date NOT NULL COMMENT '交易日',
    `size_style` varchar(10) DEFAULT NULL COMMENT '大小盘风格：大盘/小盘',
    `size_rs` decimal(10,4) DEFAULT NULL COMMENT '近20日小盘-大盘累计相对强弱(%)',
    `value_style` varchar(10) DEFAULT NULL COMMENT '价值成长风格：价值/成长',
    `value_rs` decimal(10,4) DEFAULT NULL COMMENT '近20日成长-价值累计相对强弱(%)',
    `reason` varchar(500) DEFAULT NULL COMMENT '判定依据摘要',
    `create_time` datetime DEFAULT NULL,
    `update_time` datetime DEFAULT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_trade_date` (`trade_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='每日风格轮动（周期层）';

CREATE TABLE IF NOT EXISTS `stock_industry_strength` (
    `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
    `trade_date` date NOT NULL COMMENT '交易日',
    `industry` varchar(50) NOT NULL COMMENT '东财行业',
    `strength` decimal(10,4) DEFAULT NULL COMMENT '近20日平均累计涨跌幅(%)',
    `stock_count` int NOT NULL DEFAULT 0 COMMENT '成分股数量',
    `is_cyclical` tinyint NOT NULL DEFAULT 0 COMMENT '是否周期行业',
    `rank_no` int NOT NULL DEFAULT 0 COMMENT '景气排名',
    `create_time` datetime DEFAULT NULL,
    `update_time` datetime DEFAULT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_date_industry` (`trade_date`, `industry`),
    KEY `idx_trade_date` (`trade_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='每日行业景气（周期层）';
