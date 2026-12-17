-- ============================================================
-- 脚本统计：攻击性 / 防御性 股票分组（不做成功能，仅脚本）
--
-- 数据：stock_market_breadth（每日涨跌记录，avg_change = 全市场平均涨跌幅%）
--       stock_kline（日K收盘）
-- 口径：
--   大跌日   = 全市场平均涨跌幅 <= -1.5%
--   好行情日 = 全市场平均涨跌幅 >= +1.5%
--   防御性   = 大跌日相对市场均值「抗跌超额收益」靠前
--   攻击性   = 好行情日相对市场均值「进攻超额收益」靠前
-- 结果：写入 stock_group / stock_group_stock
--       分组名：防御性股票 / 攻击性股票（各取前 100 只，沪深、剔除 ST）
-- 可重复执行：每次重算并覆盖这两个分组
-- ============================================================

SET @down_threshold = -1.5;   -- 大跌日阈值（avg_change <= 该值）
SET @up_threshold   = 1.5;    -- 好行情日阈值（avg_change >= 该值）
SET @min_down_sample = 6;     -- 至少参与多少次大跌日
SET @min_up_sample   = 5;     -- 至少参与多少次好行情日

SET @minB = (SELECT MIN(trade_date) FROM stock_market_breadth);
SET @maxB = (SELECT MAX(trade_date) FROM stock_market_breadth);
SET @startK = DATE_SUB(@minB, INTERVAL 15 DAY);

-- 1) 窗口内每只股票每日收益（%）
DROP TEMPORARY TABLE IF EXISTS tmp_ret;
CREATE TEMPORARY TABLE tmp_ret AS
SELECT stock_code, d, (close_price / prev_close - 1) * 100 AS r
FROM (
    SELECT stock_code,
           DATE(trade_time) AS d,
           close_price,
           LAG(close_price) OVER (PARTITION BY stock_code ORDER BY trade_time) AS prev_close
    FROM stock_kline
    WHERE kline_type = 'D'
      AND trade_time >= @startK
      AND trade_time <= @maxB
) t
WHERE prev_close > 0 AND close_price > 0;

-- 2) 大跌日 / 好行情日
DROP TEMPORARY TABLE IF EXISTS tmp_down;
CREATE TEMPORARY TABLE tmp_down AS
SELECT trade_date, avg_change
FROM stock_market_breadth
WHERE trade_date BETWEEN @minB AND @maxB
  AND avg_change IS NOT NULL
  AND avg_change <= @down_threshold;

DROP TEMPORARY TABLE IF EXISTS tmp_up;
CREATE TEMPORARY TABLE tmp_up AS
SELECT trade_date, avg_change
FROM stock_market_breadth
WHERE trade_date BETWEEN @minB AND @maxB
  AND avg_change IS NOT NULL
  AND avg_change >= @up_threshold;

SET @m_down = (SELECT AVG(avg_change) FROM tmp_down);
SET @m_up   = (SELECT AVG(avg_change) FROM tmp_up);

-- 3) 每只股票在大跌日 / 好行情日的平均涨跌幅
DROP TEMPORARY TABLE IF EXISTS tmp_down_metric;
CREATE TEMPORARY TABLE tmp_down_metric AS
SELECT d.stock_code, COUNT(*) AS n, AVG(d.r) AS avg_r
FROM tmp_ret d
JOIN tmp_down b ON d.d = b.trade_date
GROUP BY d.stock_code;

DROP TEMPORARY TABLE IF EXISTS tmp_up_metric;
CREATE TEMPORARY TABLE tmp_up_metric AS
SELECT d.stock_code, COUNT(*) AS n, AVG(d.r) AS avg_r
FROM tmp_ret d
JOIN tmp_up b ON d.d = b.trade_date
GROUP BY d.stock_code;

-- 4) 创建两个分组（已存在则保留）
INSERT INTO stock_group (group_name, create_by, create_time, update_by, update_time, remark)
SELECT '防御性股票', 'system', sysdate(), 'system', sysdate(),
       '行情大跌日抗跌（全市场平均涨跌幅<=-1.5%时相对市场超额收益靠前）'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM (SELECT id FROM stock_group WHERE group_name = '防御性股票') x);

INSERT INTO stock_group (group_name, create_by, create_time, update_by, update_time, remark)
SELECT '攻击性股票', 'system', sysdate(), 'system', sysdate(),
       '行情好时涨幅大（全市场平均涨跌幅>=1.5%时相对市场超额收益靠前）'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM (SELECT id FROM stock_group WHERE group_name = '攻击性股票') x);

SET @gid_def = (SELECT id FROM stock_group WHERE group_name = '防御性股票' LIMIT 1);
SET @gid_atk = (SELECT id FROM stock_group WHERE group_name = '攻击性股票' LIMIT 1);

-- 5) 覆盖两个分组的成员
DELETE FROM stock_group_stock WHERE group_id IN (@gid_def, @gid_atk);

-- 防御性：大跌日超额收益（avg_r - 市场大跌日均值）降序前 100
INSERT INTO stock_group_stock (group_id, stock_code, create_time, is_manual)
SELECT @gid_def, m.stock_code, NOW(), 0
FROM tmp_down_metric m
JOIN stock s ON s.stock_code = m.stock_code
WHERE m.n >= @min_down_sample
  AND s.market IN ('SH', 'SZ')
  AND UPPER(s.stock_name) NOT LIKE '%ST%'
ORDER BY (m.avg_r - @m_down) DESC
LIMIT 100;

-- 攻击性：好行情日超额收益（avg_r - 市场好行情日均值）降序前 100
INSERT INTO stock_group_stock (group_id, stock_code, create_time, is_manual)
SELECT @gid_atk, m.stock_code, NOW(), 0
FROM tmp_up_metric m
JOIN stock s ON s.stock_code = m.stock_code
WHERE m.n >= @min_up_sample
  AND s.market IN ('SH', 'SZ')
  AND UPPER(s.stock_name) NOT LIKE '%ST%'
ORDER BY (m.avg_r - @m_up) DESC
LIMIT 100;

-- 6) 摘要
SELECT '防御性股票' AS grp, COUNT(*) AS cnt FROM stock_group_stock WHERE group_id = @gid_def
UNION ALL
SELECT '攻击性股票', COUNT(*) FROM stock_group_stock WHERE group_id = @gid_atk;
