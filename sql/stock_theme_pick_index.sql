-- ============================================================
-- 题材选股查询提速：按 K线类型 + 时间 取最新交易日
-- ============================================================

SET @idx = (SELECT COUNT(*) FROM information_schema.statistics
            WHERE table_schema = DATABASE() AND table_name = 'stock_kline' AND index_name = 'idx_type_time');
SET @sql = IF(@idx = 0, 'ALTER TABLE stock_kline ADD INDEX idx_type_time (kline_type, trade_time)', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
