package com.ruoyi.system.service.impl;

import com.ruoyi.system.domain.stock.StockDailyQuote;
import com.ruoyi.system.domain.stock.StockLimitUpRecord;
import com.ruoyi.system.domain.stock.StockMarketSentiment;
import com.ruoyi.system.domain.stock.StockThemeLine;
import com.ruoyi.system.mapper.StockDailyQuoteMapper;
import com.ruoyi.system.mapper.StockKlineMapper;
import com.ruoyi.system.mapper.StockLimitUpRecordMapper;
import com.ruoyi.system.mapper.StockSentimentMapper;
import com.ruoyi.system.service.IStockSentimentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 每日情绪分析（情绪层）。
 *
 * 主线榜单：把当日涨停股按财联社题材归集，题材强度分 = 涨停家数 + 最高连板×2 + 连板数×1.5，降序排名。
 * 情绪周期：涨停家数 + 最高连板 + 昨日涨停今日平均涨跌幅（赚钱效应）→ 冰点/修复/高潮/退潮。
 */
@Service
public class StockSentimentServiceImpl implements IStockSentimentService
{
    private static final Logger log = LoggerFactory.getLogger(StockSentimentServiceImpl.class);

    /** 冰点：涨停家数低于该值或最高连板断档 */
    private static final int ICE_LIMIT_UP = 30;
    /** 高潮：涨停家数不低于该值且最高连板达标 */
    private static final int CLIMAX_LIMIT_UP = 60;
    private static final int CLIMAX_MAX_BOARD = 5;
    /** 退潮：昨日涨停今日平均涨跌幅低于该值（亏钱效应） */
    private static final double RECEDE_PREV_PERF = -1.0;
    /** 主线识别：持续天数观察窗口（交易日） */
    private static final int THEME_SUSTAIN_DAYS = 5;

    @Autowired
    private StockLimitUpRecordMapper stockLimitUpRecordMapper;

    @Autowired
    private StockDailyQuoteMapper stockDailyQuoteMapper;

    @Autowired
    private StockKlineMapper stockKlineMapper;

    @Autowired
    private StockSentimentMapper stockSentimentMapper;

    /** 归集/打分时忽略的非板块分类（如 其他、业绩超预期、ST股） */
    @Value("${stock.limit-up.skip-plates:其他,业绩超预期,ST股}")
    private String skipPlates;

    @Override
    public void analyze()
    {
        List<Date> dates = stockDailyQuoteMapper.selectRecentTradeDates(1);
        if (dates == null || dates.isEmpty())
        {
            log.warn("情绪分析：没有可用行情快照交易日，跳过");
            return;
        }
        LocalDate dataDate = new java.sql.Date(dates.get(0).getTime()).toLocalDate();
        analyze(dataDate);
    }

    @Override
    public void analyze(LocalDate dataDate)
    {
        if (dataDate == null)
        {
            return;
        }
        List<StockLimitUpRecord> records = stockLimitUpRecordMapper.selectByTradeDate(dataDate.toString());
        if (records == null || records.isEmpty())
        {
            log.warn("情绪分析：{} 没有涨停记录，跳过", dataDate);
            return;
        }

        // 1) 主线题材榜单（近5日数据，判断持续性）
        List<StockLimitUpRecord> recentRecords = loadRecentRecords(dataDate, THEME_SUSTAIN_DAYS);
        List<StockThemeLine> lines = buildThemeLines(dataDate, recentRecords);
        for (StockThemeLine line : lines)
        {
            stockSentimentMapper.upsertThemeLine(line);
        }
        log.info("情绪分析：{} 主线题材 {} 个", dataDate, lines.size());

        // 2) 情绪周期阶段
        StockMarketSentiment sentiment = buildSentiment(dataDate, records);
        stockSentimentMapper.upsertSentiment(sentiment);
        log.info("情绪分析：{} 情绪阶段 {}（涨停 {} 家，最高 {} 板，昨日涨停今日均涨幅 {}%）",
                dataDate, StockMarketSentiment.labelOf(sentiment.getStage()),
                sentiment.getLimitUpCount(), sentiment.getMaxBoard(), sentiment.getPrevLimitUpPerf());
    }

    @Override
    public StockMarketSentiment getLatestSentiment()
    {
        return stockSentimentMapper.selectLatestSentiment();
    }

    @Override
    public StockMarketSentiment getSentimentByDate(LocalDate tradeDate)
    {
        if (tradeDate == null)
        {
            return null;
        }
        return stockSentimentMapper.selectSentimentByDate(java.sql.Date.valueOf(tradeDate));
    }

    @Override
    public List<StockThemeLine> getThemeLinesByDate(LocalDate tradeDate)
    {
        if (tradeDate == null)
        {
            return Collections.emptyList();
        }
        return stockSentimentMapper.selectThemeLinesByDate(java.sql.Date.valueOf(tradeDate));
    }

    /** 涨停梯队归集（近5日）→ 题材强度打分（持续性优先）→ 排名 */
    private List<StockThemeLine> buildThemeLines(LocalDate dataDate, List<StockLimitUpRecord> recentRecords)
    {
        Map<String, List<StockLimitUpRecord>> byPlate = new LinkedHashMap<>();
        for (StockLimitUpRecord r : recentRecords)
        {
            String plate = r.getPlateSecuName();
            if (plate == null || plate.trim().isEmpty() || isSkipPlate(plate))
            {
                continue;
            }
            byPlate.computeIfAbsent(plate, k -> new ArrayList<>()).add(r);
        }

        List<StockThemeLine> lines = new ArrayList<>();
        for (Map.Entry<String, List<StockLimitUpRecord>> entry : byPlate.entrySet())
        {
            String plate = entry.getKey();
            List<StockLimitUpRecord> list = entry.getValue();

            Set<String> dates = new HashSet<>();
            int totalCount = list.size();
            int todayCount = 0;
            int maxBoard = 0;
            int firstBoard = 0;
            int multiBoard = 0;
            String leaderCode = null;
            String leaderName = null;
            for (StockLimitUpRecord r : list)
            {
                int board = parseBoardCount(r.getUpNum());
                if (board > maxBoard)
                {
                    maxBoard = board;
                    leaderCode = r.getSecuCode();
                    leaderName = r.getSecuName();
                }
                if (r.getTradeDate() == null)
                {
                    continue;
                }
                String d = new java.sql.Date(r.getTradeDate().getTime()).toLocalDate().toString();
                dates.add(d);
                if (d.equals(dataDate.toString()))
                {
                    todayCount++;
                    if (board <= 1)
                    {
                        firstBoard++;
                    }
                    else
                    {
                        multiBoard++;
                    }
                }
            }
            int sustainDays = dates.size();

            // 持续性权重最大：持续天数×5 + 龙头高度×2 + 当日广度 + 连板接力
            double score = sustainDays * 5.0 + maxBoard * 2.0 + todayCount + multiBoard * 1.5;

            StockThemeLine line = new StockThemeLine();
            line.setTradeDate(java.sql.Date.valueOf(dataDate));
            line.setPlateName(plate);
            line.setSustainDays(sustainDays);
            line.setStrengthScore(BigDecimal.valueOf(score).setScale(2, RoundingMode.HALF_UP));
            line.setLimitUpCount(todayCount);
            line.setTotalLimitUpCount(totalCount);
            line.setFirstBoardCount(firstBoard);
            line.setMultiBoardCount(multiBoard);
            line.setMaxBoard(maxBoard);
            line.setLeaderCode(leaderCode);
            line.setLeaderName(leaderName);
            line.setReason(String.format("持续%d天 近%d日涨停%d家 当日%d家 最高%d板",
                    sustainDays, THEME_SUSTAIN_DAYS, totalCount, todayCount, maxBoard));
            lines.add(line);
        }

        lines.sort((a, b) -> {
            int sc = b.getStrengthScore().compareTo(a.getStrengthScore());
            if (sc != 0) return sc;
            int sd = Integer.compare(b.getSustainDays(), a.getSustainDays());
            if (sd != 0) return sd;
            return Integer.compare(b.getLimitUpCount(), a.getLimitUpCount());
        });
        for (int i = 0; i < lines.size(); i++)
        {
            lines.get(i).setRankNo(i + 1);
        }
        return lines;
    }

    /** 近 N 个交易日的涨停记录（含当日），用于主线持续性判断 */
    private List<StockLimitUpRecord> loadRecentRecords(LocalDate dataDate, int days)
    {
        List<String> dayStrs = stockKlineMapper.selectDistinctTradeDates(
                dataDate.minusDays(30).toString(), dataDate.toString());
        if (dayStrs == null || dayStrs.size() <= 1)
        {
            return stockLimitUpRecordMapper.selectByTradeDate(dataDate.toString());
        }
        String start = dayStrs.get(Math.max(0, dayStrs.size() - days));
        return stockLimitUpRecordMapper.selectByTradeDateRange(start, dataDate.toString());
    }

    /** 情绪周期阶段判定（用 5 日滚动口径） */
    private StockMarketSentiment buildSentiment(LocalDate dataDate, List<StockLimitUpRecord> records)
    {
        int limitUpCount = records.size();
        int maxBoard = 0;
        for (StockLimitUpRecord r : records)
        {
            maxBoard = Math.max(maxBoard, parseBoardCount(r.getUpNum()));
        }
        Double prevPerf = computePrevLimitUpPerf(dataDate);

        int[] m5 = computeFiveDayMetrics(dataDate, records);
        int limitUpCount5d = m5[0];
        int maxBoard5d = m5[1];
        Double prevPerf5d = computePrevPerf5d(dataDate);

        String stage;
        if (limitUpCount5d < ICE_LIMIT_UP || maxBoard5d <= 1)
        {
            stage = StockMarketSentiment.ICE;
        }
        else if (prevPerf5d != null && prevPerf5d < RECEDE_PREV_PERF)
        {
            stage = StockMarketSentiment.RECEDE;
        }
        else if (limitUpCount5d >= CLIMAX_LIMIT_UP && maxBoard5d >= CLIMAX_MAX_BOARD)
        {
            stage = StockMarketSentiment.CLIMAX;
        }
        else
        {
            stage = StockMarketSentiment.REPAIR;
        }

        StockMarketSentiment sentiment = new StockMarketSentiment();
        sentiment.setTradeDate(java.sql.Date.valueOf(dataDate));
        sentiment.setStage(stage);
        sentiment.setLimitUpCount(limitUpCount);
        sentiment.setLimitUpCount5d(limitUpCount5d);
        sentiment.setMaxBoard(maxBoard);
        sentiment.setMaxBoard5d(maxBoard5d);
        sentiment.setPrevLimitUpPerf(prevPerf == null ? null : BigDecimal.valueOf(prevPerf).setScale(4, RoundingMode.HALF_UP));
        sentiment.setPrevPerf5d(prevPerf5d == null ? null : BigDecimal.valueOf(prevPerf5d).setScale(4, RoundingMode.HALF_UP));
        sentiment.setReason(String.format("5日均涨停%d家 5日最高%d板 5日均赚钱效应%s",
                limitUpCount5d, maxBoard5d, prevPerf5d == null ? "-" : String.format("%.2f%%", prevPerf5d)));
        return sentiment;
    }

    /** 近5个交易日的平均涨停家数 + 最高连板 */
    private int[] computeFiveDayMetrics(LocalDate dataDate, List<StockLimitUpRecord> todayRecords)
    {
        List<String> dayStrs = stockKlineMapper.selectDistinctTradeDates(
                dataDate.minusDays(25).toString(), dataDate.toString());
        if (dayStrs == null || dayStrs.size() < 2)
        {
            int mb = 0;
            for (StockLimitUpRecord r : todayRecords)
            {
                mb = Math.max(mb, parseBoardCount(r.getUpNum()));
            }
            return new int[]{todayRecords.size(), mb};
        }
        List<String> last5 = new ArrayList<>();
        for (int i = Math.max(0, dayStrs.size() - 5); i < dayStrs.size(); i++)
        {
            last5.add(dayStrs.get(i));
        }
        List<StockLimitUpRecord> range = stockLimitUpRecordMapper.selectByTradeDateRange(
                last5.get(0), last5.get(last5.size() - 1));
        Map<String, int[]> byDate = new HashMap<>();
        if (range != null)
        {
            for (StockLimitUpRecord r : range)
            {
                if (r.getTradeDate() == null)
                {
                    continue;
                }
                String d = new java.sql.Date(r.getTradeDate().getTime()).toLocalDate().toString();
                int board = parseBoardCount(r.getUpNum());
                int[] v = byDate.get(d);
                if (v == null)
                {
                    v = new int[]{0, 0};
                    byDate.put(d, v);
                }
                v[0]++;
                v[1] = Math.max(v[1], board);
            }
        }
        int sumCount = 0;
        int maxBoard5d = 0;
        for (String d : last5)
        {
            int[] v = byDate.get(d);
            if (v != null)
            {
                sumCount += v[0];
                maxBoard5d = Math.max(maxBoard5d, v[1]);
            }
        }
        int avgCount = last5.isEmpty() ? todayRecords.size() : (int) Math.round((double) sumCount / last5.size());
        return new int[]{avgCount, maxBoard5d};
    }

    /** 近5个交易日平均赚钱效应（每日「昨日涨停今日表现」取均值） */
    private Double computePrevPerf5d(LocalDate dataDate)
    {
        List<String> dayStrs = stockKlineMapper.selectDistinctTradeDates(
                dataDate.minusDays(25).toString(), dataDate.toString());
        if (dayStrs == null || dayStrs.size() < 2)
        {
            return computePrevLimitUpPerf(dataDate);
        }
        double sum = 0;
        int n = 0;
        for (int i = Math.max(1, dayStrs.size() - 5); i < dayStrs.size(); i++)
        {
            Double p = computePrevLimitUpPerf(LocalDate.parse(dayStrs.get(i)));
            if (p != null)
            {
                sum += p;
                n++;
            }
        }
        return n > 0 ? sum / n : null;
    }

    /** 昨日涨停股今日平均涨跌幅（赚钱效应），无数据返回 null */
    private Double computePrevLimitUpPerf(LocalDate dataDate)
    {
        String prevDate = stockKlineMapper.selectMaxTradeDateBefore(dataDate.toString());
        if (prevDate == null || prevDate.isEmpty())
        {
            return null;
        }
        List<StockLimitUpRecord> prevRecords = stockLimitUpRecordMapper.selectByTradeDate(prevDate);
        if (prevRecords == null || prevRecords.isEmpty())
        {
            return null;
        }
        Set<String> codes = prevRecords.stream()
                .map(StockLimitUpRecord::getSecuCode)
                .filter(c -> c != null && !c.isEmpty())
                .collect(Collectors.toSet());
        if (codes.isEmpty())
        {
            return null;
        }
        List<StockDailyQuote> todayQuotes = stockDailyQuoteMapper.selectByTradeDates(
                Collections.singletonList(java.sql.Date.valueOf(dataDate)));
        Map<String, BigDecimal> changeByCode = new HashMap<>();
        if (todayQuotes != null)
        {
            for (StockDailyQuote q : todayQuotes)
            {
                if (q.getStockCode() != null && q.getChangeRate() != null)
                {
                    changeByCode.put(q.getStockCode(), q.getChangeRate());
                }
            }
        }
        double sum = 0;
        int n = 0;
        for (String code : codes)
        {
            BigDecimal chg = changeByCode.get(code);
            if (chg != null)
            {
                sum += chg.doubleValue();
                n++;
            }
        }
        return n > 0 ? sum / n : null;
    }

    /** 解析财联社 up_num（如 "5天4板"）里的连板数；空 = 首板 = 1 */
    private int parseBoardCount(String upNum)
    {
        if (upNum == null || upNum.trim().isEmpty())
        {
            return 1;
        }
        int idx = upNum.lastIndexOf('板');
        if (idx <= 0)
        {
            return 1;
        }
        int start = idx - 1;
        while (start >= 0 && Character.isDigit(upNum.charAt(start)))
        {
            start--;
        }
        try
        {
            return Integer.parseInt(upNum.substring(start + 1, idx));
        }
        catch (NumberFormatException e)
        {
            return 1;
        }
    }

    private boolean isSkipPlate(String plate)
    {
        if (plate == null || plate.isEmpty() || skipPlates == null || skipPlates.trim().isEmpty())
        {
            return false;
        }
        for (String p : skipPlates.split(","))
        {
            if (p.trim().equals(plate))
            {
                return true;
            }
        }
        return false;
    }
}
