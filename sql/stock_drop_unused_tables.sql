-- 清理已废弃的趋势波段状态表（5 分组推荐池不再依赖）
DROP TABLE IF EXISTS `ry-vue`.stock_rising_state;
