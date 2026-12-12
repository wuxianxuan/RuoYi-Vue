package com.ruoyi.system.service.impl;

import com.ruoyi.system.domain.stock.StockDailyQuote;
import com.ruoyi.system.domain.stock.StockGroup;
import com.ruoyi.system.domain.stock.StockGroupMember;
import com.ruoyi.system.domain.stock.StockKline;
import com.ruoyi.system.domain.stock.StockLimitUpRecord;
import com.ruoyi.system.domain.stock.StockMarketRegime;
import com.ruoyi.system.domain.stock.StockMarketSentiment;
import com.ruoyi.system.domain.stock.StockPick;
import com.ruoyi.system.domain.stock.StockThemeLine;
import com.ruoyi.system.mapper.StockDailyQuoteMapper;
import com.ruoyi.system.mapper.StockGroupMapper;
import com.ruoyi.system.mapper.StockKlineMapper;
import com.ruoyi.system.mapper.StockLimitUpRecordMapper;
import com.ruoyi.system.mapper.StockPickMapper;
import com.ruoyi.system.service.IStockGroupService;
import com.ruoyi.system.service.IStockMarketRegimeService;
import com.ruoyi.system.service.IStockPickService;
import com.ruoyi.system.service.IStockSentimentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 盘后选股（预期层）实现。
 *
 * 流程：闸门(环境×情绪) → 主线 Top N → 主线内近5日涨停股 → 信号判断 → 打分排序 → 写库 + 预购股。
 */
@Service
public class StockPickServiceImpl implements IStockPickService
{
    private static final Logger log = LoggerFactory.getLogger(StockPickServiceImpl.class);

    @Autowired
    private StockLimitUpRecordMapper limitUpRecordMapper;

    @Autowired
    private StockKlineMapper klineMapper;

    @Autowired
    private StockDailyQuoteMapper stockDailyQuoteMapper;

    @Autowired
    private StockPickMapper stockPickMapper;

    @Autowired
    private StockGroupMapper stockGroupMapper;

    @Autowired
    private IStockGroupService stockGroupService;

    @Autowired
    private IStockSentimentService sentimentService;

    @Autowired
    private IStockMarketRegimeService regimeService;

    @Value("${stock.pick.theme-top-n:5}")
    private int themeTopN;

    @Value("${stock.pick.window-days:5}")
    private int windowDays;

    @Value("${stock.pick.top-k-offense:10}")
    private int topKOffense;

    @Value("${stock.pick.top-k-neutral:5}")
    private int topKNeutral;

    /** 盘中选股：当日涨幅下限(%)，强势但未涨停 */
    @Value("${stock.pick.intraday-min-change:5}")
    private double intradayMinChange;

    /** 盘中选股：当日涨幅上限(%)，达到视为涨停买不进 */
    @Value("${stock.pick.intraday-limit-up:9.8}")
    private double intradayLimitUpChange;

    @Override
    public int pick()
    {
        // 1. 闸门：环境(防守/冰点) 或 情绪(退潮/冰点) → 不推
        StockMarketRegime regime = regimeService.getLatest();
        StockMarketSentiment sentiment = sentimentService.getLatestSentiment();
        if (blocked(regime, sentiment))
        {
            log.info("盘后选股跳过：环境={} 情绪={}",
                    regime == null ? "无" : regime.getRegime(),
                    sentiment == null ? "无" : sentiment.getStage());
            return 0;
        }

        LocalDate dataDate = resolveDataDate(sentiment);

        // 2. 主线 Top N
        List<StockThemeLine> themes = sentimentService.getThemeLinesByDate(dataDate);
        if (themes == null || themes.isEmpty())
        {
            log.info("盘后选股跳过：{} 无主线题材榜单", dataDate);
            return 0;
        }
        Map<String, StockThemeLine> themeMap = buildThemeMap(themes);

        // 3. 候选：近 windowDays 日涨停（落表）
        String rangeStart = dataDate.minusDays(windowDays - 1L).toString();
        String rangeEnd = dataDate.toString();
        List<StockLimitUpRecord> records = limitUpRecordMapper.selectByTradeDateRange(rangeStart, rangeEnd);

        List<StockPick> topPicks = computePicks(dataDate, regime, themeMap, records);
        if (topPicks.isEmpty())
        {
            log.info("盘后选股：无候选命中信号");
            return 0;
        }

        // 落库 + 写预购股（覆盖自动部分）
        Date sqlDate = java.sql.Date.valueOf(dataDate);
        stockPickMapper.deleteByDate(sqlDate);
        for (StockPick p : topPicks)
        {
            stockPickMapper.upsert(p);
        }
        writeToPrebuy(topPicks);

        log.info("盘后选股完成：主线 Top{} 题材 {} 个，推荐 {} 只", themeMap.size(), themeMap.size(), topPicks.size());
        return topPicks.size();
    }

    @Override
    public List<StockPick> pickIntraday(LocalDate dataDate, StockMarketRegime regime,
                                        StockMarketSentiment sentiment,
                                        List<StockThemeLine> themes,
                                        List<StockLimitUpRecord> todayRecords)
    {
        if (blocked(regime, sentiment))
        {
            return Collections.emptyList();
        }
        if (themes == null || themes.isEmpty())
        {
            return Collections.emptyList();
        }
        Map<String, StockThemeLine> themeMap = buildThemeMap(themes);

        // 1) 当日已涨停的股票（盘中封板买不进，排除）
        Set<String> limitUpCodes = new HashSet<>();
        if (todayRecords != null)
        {
            for (StockLimitUpRecord r : todayRecords)
            {
                if (r.getSecuCode() != null)
                {
                    limitUpCodes.add(r.getSecuCode());
                }
            }
        }

        // 2) 候选：主线内近5日涨停股（历史落表），排除当日已涨停
        String rangeStart = dataDate.minusDays(windowDays - 1L).toString();
        List<StockLimitUpRecord> history = limitUpRecordMapper.selectByTradeDateRange(rangeStart, dataDate.toString());
        Map<String, Candidate> candidates = new LinkedHashMap<>();
        if (history != null)
        {
            for (StockLimitUpRecord r : history)
            {
                if (r.getSecuCode() == null || r.getPlateSecuName() == null) continue;
                if (limitUpCodes.contains(r.getSecuCode())) continue;
                StockThemeLine theme = themeMap.get(r.getPlateSecuName());
                if (theme == null) continue;
                Candidate c = candidates.get(r.getSecuCode());
                if (c == null)
                {
                    c = new Candidate();
                    c.code = r.getSecuCode();
                    c.name = r.getSecuName();
                    c.plateName = r.getPlateSecuName();
                    c.theme = theme;
                    candidates.put(r.getSecuCode(), c);
                }
            }
        }
        if (candidates.isEmpty())
        {
            return Collections.emptyList();
        }

        // 3) 当日实时涨幅（筛「强势未涨停」）
        List<String> codes = new ArrayList<>(candidates.keySet());
        List<Date> todayDate = Collections.singletonList(java.sql.Date.valueOf(dataDate));
        List<StockDailyQuote> todayQuotes = stockDailyQuoteMapper.selectByTradeDates(todayDate);
        Map<String, Double> changeByCode = new HashMap<>();
        if (todayQuotes != null)
        {
            for (StockDailyQuote q : todayQuotes)
            {
                if (q.getStockCode() != null && q.getChangeRate() != null)
                {
                    changeByCode.put(q.getStockCode(), q.getChangeRate().doubleValue());
                }
            }
        }

        // 4) 历史日K
        String kStart = dataDate.minusDays(60L).toString();
        List<StockKline> allKlines = klineMapper.selectKlineByCodesAndDays(codes, "D", kStart, dataDate.toString());
        Map<String, List<StockKline>> klineByCode = new HashMap<>();
        for (StockKline k : allKlines)
        {
            klineByCode.computeIfAbsent(k.getStockCode(), x -> new ArrayList<>()).add(k);
        }

        // 5) 盘中信号（趋势回踩，不用首板/突破）
        int topK = StockMarketRegime.OFFENSE.equals(regime == null ? null : regime.getRegime())
                ? topKOffense : topKNeutral;
        List<StockPick> picks = new ArrayList<>();
        for (Candidate c : candidates.values())
        {
            Double chg = changeByCode.get(c.code);
            if (chg == null || chg < intradayMinChange || chg >= intradayLimitUpChange)
            {
                continue;
            }
            List<StockKline> klines = klineByCode.get(c.code);
            if (klines == null || klines.size() < 20) continue;
            klines.sort((a, b) -> a.getTradeTime().compareTo(b.getTradeTime()));

            SignalResult sig = detectIntradaySignals(klines, chg, c.theme);
            if (sig.signals.isEmpty()) continue;

            double themeScore = c.theme.getStrengthScore() == null ? 0 : c.theme.getStrengthScore().doubleValue();
            int sustain = c.theme.getSustainDays() == null ? 0 : c.theme.getSustainDays();
            double score = themeScore + sustain * 3.0 + sig.signals.size() * 2.0;

            StockPick p = new StockPick();
            p.setTradeDate(java.sql.Date.valueOf(dataDate));
            p.setStockCode(c.code);
            p.setStockName(c.name);
            p.setPlateName(c.plateName);
            p.setSignalType(String.join(",", sig.signals));
            p.setStrengthScore(BigDecimal.valueOf(score).setScale(2, RoundingMode.HALF_UP));
            p.setStopPrice(sig.stopPrice);
            p.setReason(sig.reason);
            picks.add(p);
        }
        if (picks.isEmpty())
        {
            return Collections.emptyList();
        }

        picks.sort((a, b) -> b.getStrengthScore().compareTo(a.getStrengthScore()));
        int count = Math.min(topK, picks.size());
        List<StockPick> topPicks = picks.subList(0, count);
        for (int i = 0; i < topPicks.size(); i++)
        {
            topPicks.get(i).setRankNo(i + 1);
        }
        return topPicks;
    }

    /** 盘中信号：趋势回踩（不用首板——已涨停买不进；不用突破——需收盘确认） */
    private SignalResult detectIntradaySignals(List<StockKline> klines, double todayChange, StockThemeLine theme)
    {
        SignalResult r = new SignalResult();
        int size = klines.size();
        StockKline last = klines.get(size - 1);
        double close = last.getClosePrice() == null ? 0 : last.getClosePrice().doubleValue();
        double open = last.getOpenPrice() == null ? 0 : last.getOpenPrice().doubleValue();
        double low = last.getLowPrice() == null ? 0 : last.getLowPrice().doubleValue();
        double ma5 = ma(klines, 5);
        double ma10 = ma(klines, 10);
        double ma20 = ma(klines, 20);

        // 趋势回踩：昨日均线多头 + 收阳 + 回踩不破 MA10
        if (ma5 > ma10 && ma10 > ma20 && close > ma5 && close > open && low >= ma10 * 0.995)
        {
            r.signals.add("趋势回踩");
        }
        if (r.signals.isEmpty())
        {
            return r;
        }
        double stop = Math.max(ma10, low * 0.99);
        r.stopPrice = BigDecimal.valueOf(stop).setScale(4, RoundingMode.HALF_UP);
        r.reason = "当日涨幅" + fmt(todayChange) + "% MA5=" + fmt(ma5) + " MA10=" + fmt(ma10)
                + " MA20=" + fmt(ma20) + " 题材最高板=" + (theme.getMaxBoard() == null ? "-" : theme.getMaxBoard());
        return r;
    }

    /** 候选归集 → 日K加载 → 信号判断 + 打分 → 排序取 Top K（不落库） */
    private List<StockPick> computePicks(LocalDate dataDate, StockMarketRegime regime,
                                         Map<String, StockThemeLine> themeMap,
                                         List<StockLimitUpRecord> records)
    {
        Map<String, Candidate> candidates = new LinkedHashMap<>();
        for (StockLimitUpRecord r : records)
        {
            if (r.getSecuCode() == null || r.getPlateSecuName() == null) continue;
            StockThemeLine theme = themeMap.get(r.getPlateSecuName());
            if (theme == null) continue;
            Candidate c = candidates.get(r.getSecuCode());
            if (c == null)
            {
                c = new Candidate();
                c.code = r.getSecuCode();
                c.name = r.getSecuName();
                c.plateName = r.getPlateSecuName();
                c.theme = theme;
                candidates.put(r.getSecuCode(), c);
            }
            if (isSameDay(r.getTradeDate(), dataDate))
            {
                c.board = Math.max(c.board, parseBoard(r.getUpNum()));
            }
        }
        if (candidates.isEmpty())
        {
            return Collections.emptyList();
        }

        List<String> codes = new ArrayList<>(candidates.keySet());
        String kStart = dataDate.minusDays(60L).toString();
        List<StockKline> allKlines = klineMapper.selectKlineByCodesAndDays(codes, "D", kStart, dataDate.toString());
        Map<String, List<StockKline>> klineByCode = new HashMap<>();
        for (StockKline k : allKlines)
        {
            klineByCode.computeIfAbsent(k.getStockCode(), x -> new ArrayList<>()).add(k);
        }

        int topK = StockMarketRegime.OFFENSE.equals(regime == null ? null : regime.getRegime())
                ? topKOffense : topKNeutral;
        List<StockPick> picks = new ArrayList<>();
        for (Candidate c : candidates.values())
        {
            List<StockKline> klines = klineByCode.get(c.code);
            if (klines == null || klines.size() < 20) continue;
            klines.sort((a, b) -> a.getTradeTime().compareTo(b.getTradeTime()));

            SignalResult sig = detectSignals(klines, c.board, c.theme);
            if (sig.signals.isEmpty()) continue;

            double themeScore = c.theme.getStrengthScore() == null ? 0 : c.theme.getStrengthScore().doubleValue();
            int sustain = c.theme.getSustainDays() == null ? 0 : c.theme.getSustainDays();
            double score = themeScore + sustain * 3.0 + sig.signals.size() * 2.0
                    + Math.max(0, c.board - 1) * 1.0;

            StockPick p = new StockPick();
            p.setTradeDate(java.sql.Date.valueOf(dataDate));
            p.setStockCode(c.code);
            p.setStockName(c.name);
            p.setPlateName(c.plateName);
            p.setSignalType(String.join(",", sig.signals));
            p.setStrengthScore(BigDecimal.valueOf(score).setScale(2, RoundingMode.HALF_UP));
            p.setStopPrice(sig.stopPrice);
            p.setReason(sig.reason);
            picks.add(p);
        }

        if (picks.isEmpty())
        {
            return Collections.emptyList();
        }

        picks.sort((a, b) -> b.getStrengthScore().compareTo(a.getStrengthScore()));
        int count = Math.min(topK, picks.size());
        List<StockPick> topPicks = picks.subList(0, count);
        for (int i = 0; i < topPicks.size(); i++)
        {
            topPicks.get(i).setRankNo(i + 1);
        }
        return topPicks;
    }

    private Map<String, StockThemeLine> buildThemeMap(List<StockThemeLine> themes)
    {
        int n = Math.min(themeTopN, themes.size());
        Map<String, StockThemeLine> themeMap = new LinkedHashMap<>();
        for (int i = 0; i < n; i++)
        {
            StockThemeLine t = themes.get(i);
            if (t.getPlateName() != null)
            {
                themeMap.put(t.getPlateName(), t);
            }
        }
        return themeMap;
    }

    @Override
    public List<StockPick> getLatest()
    {
        Date latest = stockPickMapper.selectLatestDate();
        if (latest == null)
        {
            return Collections.emptyList();
        }
        return stockPickMapper.selectByDate(latest);
    }

    // ---------------------------------------------------------------- 内部

    private boolean blocked(StockMarketRegime regime, StockMarketSentiment sentiment)
    {
        boolean regimeBlocked = regime != null
                && (StockMarketRegime.DEFENSE.equals(regime.getRegime())
                || StockMarketRegime.FREEZE.equals(regime.getRegime()));
        boolean sentimentBlocked = sentiment != null
                && (StockMarketSentiment.RECEDE.equals(sentiment.getStage())
                || StockMarketSentiment.ICE.equals(sentiment.getStage()));
        return regimeBlocked || sentimentBlocked;
    }

    private LocalDate resolveDataDate(StockMarketSentiment sentiment)
    {
        if (sentiment != null && sentiment.getTradeDate() != null)
        {
            return sentiment.getTradeDate().toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
        }
        return LocalDate.now();
    }

    private boolean isSameDay(Date tradeDate, LocalDate dataDate)
    {
        if (tradeDate == null) return false;
        LocalDate d = tradeDate.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
        return d.equals(dataDate);
    }

    /** 解析连板数：首板→1，2/2连板→2，依此类推 */
    private int parseBoard(String upNum)
    {
        if (upNum == null || upNum.trim().isEmpty() || upNum.contains("首板"))
        {
            return 1;
        }
        String digits = upNum.replaceAll("[^0-9]", "");
        try
        {
            int b = Integer.parseInt(digits);
            return b > 0 ? b : 1;
        }
        catch (Exception e)
        {
            return 1;
        }
    }

    private SignalResult detectSignals(List<StockKline> klines, int board, StockThemeLine theme)
    {
        SignalResult r = new SignalResult();
        int size = klines.size();
        StockKline last = klines.get(size - 1);
        double close = last.getClosePrice() == null ? 0 : last.getClosePrice().doubleValue();
        double open = last.getOpenPrice() == null ? 0 : last.getOpenPrice().doubleValue();
        double low = last.getLowPrice() == null ? 0 : last.getLowPrice().doubleValue();
        double ma5 = ma(klines, 5);
        double ma10 = ma(klines, 10);
        double ma20 = ma(klines, 20);

        // 首板：当日首板 + 题材内有更高板
        if (board == 1 && theme.getMaxBoard() != null && theme.getMaxBoard() >= 2)
        {
            r.signals.add("首板");
        }

        // 趋势回踩：均线多头 + 收阳 + 回踩不破 MA10
        if (ma5 > ma10 && ma10 > ma20 && close > ma5 && close > open && low >= ma10 * 0.995)
        {
            r.signals.add("趋势回踩");
        }

        // 突破：近20日新高 + 放量 + 收阳
        double high20 = maxClose(klines, Math.max(0, size - 21), size - 1);
        if (close > high20 && close > open)
        {
            double vol5 = avgVol(klines, Math.max(0, size - 6), size - 1);
            Long vol = last.getVolume();
            if (vol != null && vol5 > 0 && vol > vol5 * 1.5)
            {
                r.signals.add("突破");
            }
        }

        if (r.signals.isEmpty())
        {
            return r;
        }

        // 证伪价：趋势/突破 用 max(MA10, 信号日最低×0.99)；纯首板 用 信号日最低×0.99
        boolean onlyFirst = r.signals.size() == 1 && r.signals.contains("首板");
        double stop = onlyFirst ? low * 0.99 : Math.max(ma10, low * 0.99);
        r.stopPrice = BigDecimal.valueOf(stop).setScale(4, RoundingMode.HALF_UP);
        r.reason = "MA5=" + fmt(ma5) + " MA10=" + fmt(ma10) + " MA20=" + fmt(ma20)
                + " 连板=" + board + " 题材最高板=" + (theme.getMaxBoard() == null ? "-" : theme.getMaxBoard());
        return r;
    }

    private double ma(List<StockKline> klines, int days)
    {
        int size = klines.size();
        int start = Math.max(0, size - days);
        double sum = 0;
        int cnt = 0;
        for (int i = start; i < size; i++)
        {
            BigDecimal c = klines.get(i).getClosePrice();
            if (c != null)
            {
                sum += c.doubleValue();
                cnt++;
            }
        }
        return cnt == 0 ? 0 : sum / cnt;
    }

    private double maxClose(List<StockKline> klines, int from, int to)
    {
        double max = Double.MIN_VALUE;
        for (int i = from; i < to && i < klines.size(); i++)
        {
            BigDecimal c = klines.get(i).getClosePrice();
            if (c != null)
            {
                max = Math.max(max, c.doubleValue());
            }
        }
        return max == Double.MIN_VALUE ? 0 : max;
    }

    private double avgVol(List<StockKline> klines, int from, int to)
    {
        double sum = 0;
        int cnt = 0;
        for (int i = Math.max(0, from); i < to && i < klines.size(); i++)
        {
            Long v = klines.get(i).getVolume();
            if (v != null)
            {
                sum += v;
                cnt++;
            }
        }
        return cnt == 0 ? 0 : sum / cnt;
    }

    private String fmt(double v)
    {
        return BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private void writeToPrebuy(List<StockPick> picks)
    {
        StockGroup group = findGroupByName("预购股");
        if (group == null)
        {
            log.warn("盘后选股：找不到「预购股」分组，跳过写入");
            return;
        }
        // 清掉规则写入的成员（is_manual=0），保留手工成员
        stockGroupMapper.deleteRuleGroupStocksByGroupId(group.getId());
        List<StockGroupMember> items = new ArrayList<>(picks.size());
        Date now = new Date();
        for (StockPick p : picks)
        {
            StockGroupMember m = new StockGroupMember();
            m.setGroupId(group.getId());
            m.setStockCode(p.getStockCode());
            m.setCreateTime(now);
            m.setIsManual(0);
            items.add(m);
        }
        stockGroupMapper.insertGroupStocksWithTime(group.getId(), items);
        stockGroupMapper.touchGroup(group.getId());
        log.info("盘后选股：已写入「预购股」{} 只（覆盖自动部分）", items.size());
    }

    private StockGroup findGroupByName(String groupName)
    {
        List<StockGroup> groups = stockGroupService.selectGroupList(new StockGroup());
        for (StockGroup g : groups)
        {
            if (groupName.equals(g.getGroupName()))
            {
                return g;
            }
        }
        return null;
    }

    private static class Candidate
    {
        String code;
        String name;
        String plateName;
        StockThemeLine theme;
        int board = 1;
    }

    private static class SignalResult
    {
        List<String> signals = new ArrayList<>();
        BigDecimal stopPrice;
        String reason;
    }
}
