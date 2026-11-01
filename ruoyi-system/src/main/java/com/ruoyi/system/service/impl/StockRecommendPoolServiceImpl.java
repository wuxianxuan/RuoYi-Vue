package com.ruoyi.system.service.impl;

import com.ruoyi.common.utils.stock.TradingDayUtils;
import com.ruoyi.system.domain.stock.Stock;
import com.ruoyi.system.domain.stock.StockGroup;
import com.ruoyi.system.domain.stock.StockLockupSchedule;
import com.ruoyi.system.domain.stock.StockRecommendPool;
import com.ruoyi.system.mapper.StockKlineMapper;
import com.ruoyi.system.mapper.StockRecommendPoolMapper;
import com.ruoyi.system.service.IStockGroupService;
import com.ruoyi.system.service.IStockLockupService;
import com.ruoyi.system.service.IStockRecommendPoolService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 次日推荐池实现
 *
 * 5 个来源：连续上涨 / 量价齐升 / 观察池 / 连续上涨带小幅回调 / 首板二板，
 * 分别读任务5 的固定分组，按入池上限取候选。
 * 解禁不做硬过滤：未来 30 天最近一笔解禁写 reason；0~15 天额外写 unlockAlert 告警，但仍保留。
 *
 * @author ruoyi
 */
@Service
public class StockRecommendPoolServiceImpl implements IStockRecommendPoolService
{
    private static final Logger log = LoggerFactory.getLogger(StockRecommendPoolServiceImpl.class);

    private static final String SOURCE_CONTINUOUS_RISE = "CONTINUOUS_RISE";
    private static final String SOURCE_VOLUME_PRICE = "VOLUME_PRICE";
    private static final String SOURCE_WATCH = "WATCH";
    private static final String SOURCE_SMALL_PULLBACK = "SMALL_PULLBACK";
    private static final String SOURCE_FIRST_SECOND = "FIRST_SECOND";
    private static final double YI = 100000000d;
    private static final int DB_BATCH_SIZE = 200;

    @Autowired
    private IStockGroupService stockGroupService;

    @Autowired
    private StockKlineMapper stockKlineMapper;

    @Autowired
    private StockRecommendPoolMapper stockRecommendPoolMapper;

    @Autowired
    private IStockLockupService stockLockupService;

    @Value("${stock.recommend-pool.group-name:次日推荐池}")
    private String poolGroupName;

    @Value("${stock.recommend-pool.continuous-size:12}")
    private int continuousSize;

    @Value("${stock.recommend-pool.volume-price-size:12}")
    private int volumePriceSize;

    @Value("${stock.recommend-pool.watch-size:10}")
    private int watchSize;

    @Value("${stock.recommend-pool.small-pullback-size:12}")
    private int smallPullbackSize;

    @Value("${stock.recommend-pool.first-second-size:20}")
    private int firstSecondSize;

    @Value("${stock.recommend-pool.min-turnover-rate:3}")
    private double minTurnoverRate;

    @Value("${stock.recommend-pool.small-cap-turnover-rate:5}")
    private double smallCapTurnoverRate;

    @Value("${stock.recommend-pool.large-cap-turnover-rate:1.5}")
    private double largeCapTurnoverRate;

    @Value("${stock.recommend-pool.small-cap-yi:50}")
    private double smallCapYi;

    @Value("${stock.recommend-pool.large-cap-yi:200}")
    private double largeCapYi;

    @Override
    @Transactional
    public void buildPool(LocalDate date)
    {
        // 数据日 = 最近一个有日K的交易日（<= 请求日）。周末/节假日手动执行时不能用今天，
        // 否则涨停表、趋势状态、日K统计都会取不到数据。
        String maxTradeDate = stockKlineMapper.selectMaxTradeDateBefore(date.plusDays(1).toString());
        LocalDate dataDate = date;
        if (maxTradeDate != null && !maxTradeDate.isEmpty())
        {
            dataDate = LocalDate.parse(maxTradeDate);
        }
        // 目标日优先取日K日历中的下一个交易日，能跳过法定节假日；最新一天没有未来K线时退回跳周末
        String nextTradeDate = stockKlineMapper.selectNextTradeDateAfter(dataDate.toString());
        LocalDate targetDate = (nextTradeDate == null || nextTradeDate.isEmpty())
                ? nextTradingDay(dataDate) : LocalDate.parse(nextTradeDate);
        log.info("========== 生成次日推荐池: 请求日={}, 数据日={}, 目标交易日={} ==========",
                date, dataDate, targetDate);

        // 重跑覆盖
        stockRecommendPoolMapper.deleteByTargetDate(java.sql.Date.valueOf(targetDate));

        List<StockRecommendPool> pool = new ArrayList<>();
        pool.addAll(buildGroupPool("连续上涨", SOURCE_CONTINUOUS_RISE, continuousSize));
        pool.addAll(buildGroupPool("量价齐升", SOURCE_VOLUME_PRICE, volumePriceSize));
        pool.addAll(buildGroupPool("观察池", SOURCE_WATCH, watchSize));
        pool.addAll(buildGroupPool("连续上涨带小幅回调", SOURCE_SMALL_PULLBACK, smallPullbackSize));
        pool.addAll(buildGroupPool("首板二板", SOURCE_FIRST_SECOND, firstSecondSize));

        // 解禁提示：任何比例都备注；0~15 天额外告警，但不拦截
        applyUnlockNotes(pool, dataDate);

        if (pool.isEmpty())
        {
            log.warn("推荐池为空：5 个技术分组均无候选");
            return;
        }

        // 统一写入目标交易日（各来源只负责 code/source，不重复设置日期）
        java.sql.Date targetSqlDate = java.sql.Date.valueOf(targetDate);
        for (StockRecommendPool row : pool)
        {
            row.setTargetDate(targetSqlDate);
        }

        for (int i = 0; i < pool.size(); i += DB_BATCH_SIZE)
        {
            List<StockRecommendPool> batch = pool.subList(i, Math.min(i + DB_BATCH_SIZE, pool.size()));
            stockRecommendPoolMapper.batchUpsert(new ArrayList<>(batch));
        }

        Map<String, Long> counts = pool.stream()
                .collect(Collectors.groupingBy(StockRecommendPool::getSource, Collectors.counting()));
        String summary = String.format("连续%d/量价%d/观察%d/小幅%d/首板%d",
                counts.getOrDefault(SOURCE_CONTINUOUS_RISE, 0L),
                counts.getOrDefault(SOURCE_VOLUME_PRICE, 0L),
                counts.getOrDefault(SOURCE_WATCH, 0L),
                counts.getOrDefault(SOURCE_SMALL_PULLBACK, 0L),
                counts.getOrDefault(SOURCE_FIRST_SECOND, 0L));
        createPoolGroup(targetDate, pool, summary);

        log.info("推荐池生成完成：{}，合计 {} 只", summary, pool.size());
    }

    @Override
    public List<StockRecommendPool> selectByTargetDate(LocalDate targetDate)
    {
        return stockRecommendPoolMapper.selectByTargetDate(java.sql.Date.valueOf(targetDate));
    }

    @Override
    public LocalDate latestTargetDate(LocalDate date)
    {
        Date latest = stockRecommendPoolMapper.selectLatestTargetDateBefore(java.sql.Date.valueOf(date));
        return latest == null ? null : new java.sql.Date(latest.getTime()).toLocalDate();
    }

    // ==================== 分组来源（5 个技术分组） ====================

    private List<StockRecommendPool> buildGroupPool(String groupName, String source, int limit)
    {
        StockGroup group = findGroupByName(groupName);
        if (group == null)
        {
            log.warn("未找到技术分组 [{}]，来源为空", groupName);
            return new ArrayList<>();
        }
        List<Stock> stocks = stockGroupService.selectStocksByGroupId(group.getId());
        if (stocks == null || stocks.isEmpty())
        {
            log.warn("技术分组 [{}] 为空", groupName);
            return new ArrayList<>();
        }
        List<Stock> candidates = new ArrayList<>();
        for (Stock stock : stocks)
        {
            if (stock.getStockCode() != null && !isLowLiquidity(stock))
            {
                candidates.add(stock);
            }
        }
        candidates.sort(Comparator.comparingDouble(this::groupScore).reversed());
        if (limit > 0 && candidates.size() > limit)
        {
            candidates = new ArrayList<>(candidates.subList(0, limit));
        }

        List<StockRecommendPool> result = new ArrayList<>(candidates.size());
        for (Stock stock : candidates)
        {
            StockRecommendPool row = new StockRecommendPool();
            row.setStockCode(stock.getStockCode());
            row.setStockName(stock.getStockName());
            row.setSource(source);
            row.setScore(BigDecimal.valueOf(groupScore(stock)).setScale(4, java.math.RoundingMode.HALF_UP));
            row.setStatus(groupName);
            row.setReason(String.format("%s · 换手%s%%", groupName,
                    stock.getTurnoverRate() == null ? "-" : stock.getTurnoverRate().toPlainString()));
            row.setExtra(String.format("{\"group\":\"%s\"}", groupName));
            result.add(row);
        }
        log.info("分组来源 [{}]：池内 {} 只，入池 {} 只", groupName, stocks.size(), result.size());
        return result;
    }

    private double groupScore(Stock stock)
    {
        double volumeRatio = stock.getVolumeRatio() == null ? 0 : stock.getVolumeRatio().doubleValue();
        double vol = clamp01(volumeRatio / 2.0);
        double turnover = stock.getTurnoverRate() == null ? 0 : stock.getTurnoverRate().doubleValue();
        double turn = clamp01(1 - Math.abs(turnover - 6.0) / 10.0);
        double change = stock.getChangeRate() == null ? 0 : stock.getChangeRate().doubleValue();
        double chg = clamp01(1 - Math.abs(change - 3.0) / 5.0);
        return 0.40 * vol + 0.35 * turn + 0.25 * chg;
    }

    /**
     * 解禁提示：取未来 30 天内最近一笔，任何比例都备注；0~15 天额外告警，但不拦截。
     */
    private void applyUnlockNotes(List<StockRecommendPool> pool, LocalDate dataDate)
    {
        if (pool == null || pool.isEmpty())
        {
            return;
        }
        List<StockLockupSchedule> schedules = stockLockupService.selectByFreeDateRange(
                dataDate, dataDate.plusDays(30));
        if (schedules == null || schedules.isEmpty())
        {
            return;
        }
        Map<String, StockLockupSchedule> nearest = new HashMap<>();
        for (StockLockupSchedule schedule : schedules)
        {
            if (schedule.getStockCode() == null || schedule.getFreeDate() == null)
            {
                continue;
            }
            StockLockupSchedule exist = nearest.get(schedule.getStockCode());
            if (exist == null || schedule.getFreeDate().before(exist.getFreeDate()))
            {
                nearest.put(schedule.getStockCode(), schedule);
            }
        }

        for (StockRecommendPool row : pool)
        {
            StockLockupSchedule schedule = nearest.get(row.getStockCode());
            if (schedule == null)
            {
                continue;
            }
            LocalDate unlockDate = new java.sql.Date(schedule.getFreeDate().getTime()).toLocalDate();
            long days = ChronoUnit.DAYS.between(dataDate, unlockDate);
            if (days < 0 || days > 30)
            {
                continue;
            }
            double ratio = schedule.getFreeRatio() == null ? 0 : schedule.getFreeRatio().doubleValue();
            boolean alert = days <= 15;
            String note = alert
                    ? String.format(" · 临近解禁%s（%d天，比例%.1f%%）", unlockDate, days, ratio * 100)
                    : String.format(" · 解禁%s（比例%.1f%%）", unlockDate, ratio * 100);
            row.setReason((row.getReason() == null ? "" : row.getReason()) + note);
            row.setExtra(appendUnlockExtra(row.getExtra(), unlockDate.toString(), days, ratio, alert));
        }
    }

    private String appendUnlockExtra(String extra, String unlockDate, long days, double ratio, boolean alert)
    {
        String base = (extra == null || extra.trim().isEmpty()) ? "{}" : extra.trim();
        if (base.endsWith("}"))
        {
            base = base.substring(0, base.length() - 1);
        }
        return base + String.format(
                ",\"unlockDate\":\"%s\",\"unlockDays\":%d,\"unlockRatio\":%.8f,\"unlockAlert\":%s}",
                unlockDate, days, ratio, alert);
    }

    // ==================== 辅助 ====================

    private boolean isLowLiquidity(Stock stock)
    {
        if (stock == null || stock.getCurrentPrice() == null
                || stock.getCurrentPrice().doubleValue() <= 0)
        {
            return true;
        }
        if (stock.getTurnoverRate() == null)
        {
            return false;
        }
        return stock.getTurnoverRate().doubleValue() < turnoverThreshold(stock);
    }

    private double turnoverThreshold(Stock stock)
    {
        BigDecimal cap = stock.getCircMarketCap();
        if (cap == null || cap.doubleValue() <= 0)
        {
            return minTurnoverRate;
        }
        double capYi = cap.doubleValue() / YI;
        if (capYi < smallCapYi)
        {
            return smallCapTurnoverRate;
        }
        if (capYi > largeCapYi)
        {
            return largeCapTurnoverRate;
        }
        return minTurnoverRate;
    }

    private double clamp01(double value)
    {
        return Math.max(0, Math.min(1, value));
    }

    private LocalDate nextTradingDay(LocalDate date)
    {
        LocalDate next = date.plusDays(1);
        while (TradingDayUtils.isWeekend(next))
        {
            next = next.plusDays(1);
        }
        return next;
    }

    private StockGroup findGroupByName(String name)
    {
        StockGroup query = new StockGroup();
        query.setGroupName(name);
        List<StockGroup> groups = stockGroupService.selectGroupList(query);
        if (groups == null)
        {
            return null;
        }
        for (StockGroup group : groups)
        {
            if (name.equals(group.getGroupName()))
            {
                return group;
            }
        }
        return null;
    }

    private void createPoolGroup(LocalDate targetDate, List<StockRecommendPool> pool, String summary)
    {
        String name = poolGroupName + "_" + targetDate;
        Set<String> codes = new HashSet<>();
        for (StockRecommendPool row : pool)
        {
            codes.add(row.getStockCode());
        }
        String[] stockCodes = codes.toArray(new String[0]);
        String remark = String.format("%s（目标交易日 %s，%s）", name, targetDate, summary);

        StockGroup existing = findGroupByName(name);
        if (existing != null)
        {
            existing.setGroupName(name);
            existing.setStockCodes(stockCodes);
            existing.setRemark(remark);
            existing.setUpdateBy("system");
            stockGroupService.updateGroup(existing);
            log.info("覆盖推荐池分组 [{}]，{} 只", name, stockCodes.length);
        }
        else
        {
            StockGroup group = new StockGroup();
            group.setGroupName(name);
            group.setStockCodes(stockCodes);
            group.setCreateBy("system");
            group.setRemark(remark);
            stockGroupService.insertGroup(group);
            log.info("创建推荐池分组 [{}]，{} 只", name, stockCodes.length);
        }
    }

}
