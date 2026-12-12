package com.ruoyi.quartz.task;

import com.ruoyi.system.domain.stock.StockIntradayRecommend;
import com.ruoyi.system.domain.stock.StockLimitUpRecord;
import com.ruoyi.system.domain.stock.StockMarketRegime;
import com.ruoyi.system.domain.stock.StockMarketSentiment;
import com.ruoyi.system.domain.stock.StockStyleRotation;
import com.ruoyi.system.domain.stock.StockThemeLine;
import com.ruoyi.system.service.IMailNotifyService;
import com.ruoyi.system.service.IStockCycleService;
import com.ruoyi.system.service.IStockIntradayRecommendService;
import com.ruoyi.system.service.IStockLimitUpRecordService;
import com.ruoyi.system.service.IStockMarketBreadthService;
import com.ruoyi.system.service.IStockMarketRegimeService;
import com.ruoyi.system.service.IStockQuoteSyncService;
import com.ruoyi.system.service.IStockSentimentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * 盘中综合分析任务：实时行情 → 环境/风格/行业（当天口径落表）→ 临时涨停 → 情绪/主线（不落表）→ 邮件。
 * 调用目标字符串: stockIntradayTask.analyze()
 * cron: 0 45 9,10,13,14 ? * MON-FRI（9:45/10:45/13:45/14:45）
 *
 * @author ruoyi
 */
@Component("stockIntradayTask")
public class StockIntradayTask
{
    private static final Logger log = LoggerFactory.getLogger(StockIntradayTask.class);

    @Autowired
    private IStockQuoteSyncService stockQuoteSyncService;

    @Autowired
    private IStockMarketBreadthService stockMarketBreadthService;

    @Autowired
    private IStockMarketRegimeService stockMarketRegimeService;

    @Autowired
    private IStockCycleService stockCycleService;

    @Autowired
    private IStockLimitUpRecordService stockLimitUpRecordService;

    @Autowired
    private IStockSentimentService stockSentimentService;

    @Autowired
    private IStockIntradayRecommendService stockIntradayRecommendService;

    @Autowired
    private IMailNotifyService mailNotifyService;

    public void analyze()
    {
        LocalDate today = LocalDate.now();

        // 1) 实时行情（落表覆盖当日）
        try { stockQuoteSyncService.syncDailyQuote(); } catch (Exception e) { log.error("盘中行情同步失败", e); }
        // 2) 市场宽度 + 环境档位 + 周期（风格/行业，当天口径）
        try { stockMarketBreadthService.calculateAndSaveLatest(); } catch (Exception e) { log.error("盘中市场宽度失败", e); }
        try { stockMarketRegimeService.calculateAndSaveLatest(); } catch (Exception e) { log.error("盘中环境档位失败", e); }
        try { stockCycleService.analyze(); } catch (Exception e) { log.error("盘中周期分析失败", e); }
        // 3) 临时涨停（不落库）+ 情绪/主线（不落库）
        List<StockLimitUpRecord> todayRecords = null;
        try
        {
            todayRecords = stockLimitUpRecordService.fetchLimitUpRecords(
                    today.format(DateTimeFormatter.ofPattern("yyyyMMdd")));
        }
        catch (Exception e)
        {
            log.error("盘中涨停拉取失败", e);
        }
        Map<String, Object> senti = null;
        try
        {
            senti = stockSentimentService.analyzeIntraday(today, todayRecords);
        }
        catch (Exception e)
        {
            log.error("盘中情绪分析失败", e);
        }
        // 4) 盘中推荐（主线TopN → 匹配分组 → 6日四条件）
        List<StockIntradayRecommend> recommends = null;
        try
        {
            @SuppressWarnings("unchecked")
            List<StockThemeLine> themes = senti == null ? null : (List<StockThemeLine>) senti.get("themes");
            recommends = stockIntradayRecommendService.recommend(today, themes);
        }
        catch (Exception e)
        {
            log.error("盘中推荐失败", e);
        }
        // 5) 邮件
        try { sendEmail(today, senti, recommends); } catch (Exception e) { log.error("盘中邮件发送失败", e); }

        log.info("盘中综合分析完成");
    }

    private void sendEmail(LocalDate today, Map<String, Object> senti, List<StockIntradayRecommend> recommends)
    {
        StockMarketRegime regime = stockMarketRegimeService.getLatest();
        StockStyleRotation style = stockCycleService.getLatestStyle();
        StockMarketSentiment sentiment = senti == null ? null : (StockMarketSentiment) senti.get("sentiment");
        @SuppressWarnings("unchecked")
        List<StockThemeLine> themes = senti == null ? null : (List<StockThemeLine>) senti.get("themes");

        StringBuilder sb = new StringBuilder();
        sb.append("【主线情绪】").append(today).append('\n');
        sb.append("环境：").append(regime == null ? "-" : StockMarketRegime.labelOf(regime.getRegime()));
        if (regime != null)
        {
            sb.append("（仓位").append(regime.getPositionCap()).append("%·可开").append(regime.getNewOrderLimit()).append("笔）");
        }
        sb.append('\n');
        sb.append("情绪：").append(sentiment == null ? "-" : StockMarketSentiment.labelOf(sentiment.getStage()));
        if (sentiment != null)
        {
            sb.append("（涨停").append(sentiment.getLimitUpCount()).append("家·最高").append(sentiment.getMaxBoard()).append("板）");
        }
        sb.append('\n');
        sb.append("风格：").append(style == null || style.getSizeStyle() == null ? "-" : style.getSizeStyle())
                .append(" + ").append(style == null || style.getValueStyle() == null ? "-" : style.getValueStyle());
        sb.append('\n');
        sb.append("主线Top3：");
        if (themes != null && !themes.isEmpty())
        {
            int n = Math.min(3, themes.size());
            for (int i = 0; i < n; i++)
            {
                if (i > 0)
                {
                    sb.append("、");
                }
                StockThemeLine t = themes.get(i);
                sb.append(t.getPlateName());
                if (t.getSustainDays() != null)
                {
                    sb.append('(').append(t.getSustainDays()).append("天)");
                }
            }
        }
        else
        {
            sb.append('-');
        }
        sb.append('\n');
        sb.append("推荐：");
        if (recommends != null && !recommends.isEmpty())
        {
            for (StockIntradayRecommend rec : recommends)
            {
                sb.append('\n').append("【").append(rec.getThemeName()).append("】")
                        .append(" 最大").append(rec.getMaxBoard() == null ? "-" : rec.getMaxBoard()).append("板")
                        .append(" 涨停").append(rec.getLimitUpCount() == null ? 0 : rec.getLimitUpCount()).append("只");
                for (StockIntradayRecommend.RecStock rs : rec.getStocks())
                {
                    sb.append('\n').append("  ").append(rs.getStockCode()).append(" ").append(rs.getStockName())
                            .append("  当天 ").append(fmtPct(rs.getTodayChange()))
                            .append("  6日累计 ").append(fmtPct(rs.getCum6Change()));
                }
            }
        }
        else
        {
            sb.append('-');
        }

        mailNotifyService.send("主线情绪 " + today, sb.toString());
    }

    private String fmtPct(BigDecimal v)
    {
        if (v == null)
        {
            return "-";
        }
        return String.format("%.2f%%", v);
    }
}
