package com.ruoyi.system.datasource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.system.domain.stock.StockAnnouncement;
import com.ruoyi.system.domain.stock.StockAppoint;
import com.ruoyi.system.domain.stock.StockForecast;
import com.ruoyi.system.domain.stock.StockReduce;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 东方财富「排雷」相关数据源：公告标题、预约披露、业绩预告、股东减持。
 *
 * 接口：
 *  - 公告列表：https://np-anotice-stock.eastmoney.com/api/security/ann
 *  - 数据中心：https://datacenter-web.eastmoney.com/api/data/v1/get
 *      RPT_PUBLIC_BS_APPOIN（预约披露）
 *      RPT_PUBLIC_OP_NEWPREDICT（业绩预告）
 *      RPT_SHARE_HOLDER_INCREASE（股东增减持）
 *
 * @author ruoyi
 */
@Component
public class EastmoneyRiskDataSource
{
    private static final Logger log = LoggerFactory.getLogger(EastmoneyRiskDataSource.class);

    private static final String ANN_URL = "https://np-anotice-stock.eastmoney.com/api/security/ann";

    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
            + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0 Safari/537.36";

    @Autowired
    private RestTemplate restTemplate;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${stock.lockup.api-url:https://datacenter-web.eastmoney.com/api/data/v1/get}")
    private String dataUrl;

    /**
     * 最近公告（默认 100 条，足够覆盖 3 个月）
     */
    public List<StockAnnouncement> fetchAnnouncements(String stockCode)
    {
        List<StockAnnouncement> result = new ArrayList<>();
        try
        {
            URI uri = UriComponentsBuilder.fromUriString(ANN_URL)
                    .queryParam("sr", "-1")
                    .queryParam("page_size", "100")
                    .queryParam("page_index", "1")
                    .queryParam("ann_type", "A")
                    .queryParam("client_source", "web")
                    .queryParam("stock_list", stockCode)
                    .queryParam("f_node", "0")
                    .queryParam("s_node", "0")
                    .build().encode().toUri();

            HttpHeaders headers = new HttpHeaders();
            headers.set("User-Agent", USER_AGENT);
            ResponseEntity<String> resp = restTemplate.exchange(uri, HttpMethod.GET,
                    new HttpEntity<>(headers), String.class);
            JsonNode root = objectMapper.readTree(resp.getBody());
            JsonNode list = root.path("data").path("list");
            if (list.isArray())
            {
                for (JsonNode item : list)
                {
                    StockAnnouncement ann = new StockAnnouncement();
                    ann.setDate(parseDate(text(item, "notice_date")));
                    ann.setTitle(text(item, "title"));
                    ann.setArtCode(text(item, "art_code"));
                    if (ann.getDate() != null && ann.getTitle() != null)
                    {
                        result.add(ann);
                    }
                }
            }
        }
        catch (Exception e)
        {
            log.warn("东财公告获取失败: code={}, err={}", stockCode, e.getMessage());
        }
        return result;
    }

    /**
     * 财报预约披露日期
     */
    public List<StockAppoint> fetchAppoint(String stockCode)
    {
        List<StockAppoint> result = new ArrayList<>();
        JsonNode rows = query("RPT_PUBLIC_BS_APPOIN", "(SECURITY_CODE=\"" + stockCode + "\")", 20);
        for (JsonNode r : rows)
        {
            StockAppoint a = new StockAppoint();
            a.setDate(parseDate(text(r, "APPOINT_PUBLISH_DATE")));
            a.setReport(text(r, "REPORT_TYPE_NAME"));
            a.setReportDate(parseDate(text(r, "REPORT_DATE")));
            a.setActual(parseDate(text(r, "ACTUAL_PUBLISH_DATE")));
            if (a.getDate() != null)
            {
                result.add(a);
            }
        }
        result.sort(Comparator.comparing(StockAppoint::getDate).reversed());
        return result;
    }

    /**
     * 业绩预告
     */
    public List<StockForecast> fetchForecast(String stockCode)
    {
        List<StockForecast> result = new ArrayList<>();
        JsonNode rows = query("RPT_PUBLIC_OP_NEWPREDICT", "(SECURITY_CODE=\"" + stockCode + "\")", 20);
        for (JsonNode r : rows)
        {
            StockForecast f = new StockForecast();
            f.setNotice(parseDate(text(r, "NOTICE_DATE")));
            f.setReport(parseDate(text(r, "REPORT_DATE")));
            f.setType(text(r, "PREDICT_TYPE"));
            if (f.getNotice() != null)
            {
                result.add(f);
            }
        }
        result.sort(Comparator.comparing(StockForecast::getNotice).reversed());
        return result;
    }

    /**
     * 股东增减持
     */
    public List<StockReduce> fetchReduce(String stockCode, LocalDate since)
    {
        List<StockReduce> result = new ArrayList<>();
        String filter = "(SECURITY_CODE=\"" + stockCode + "\")(NOTICE_DATE>='" + since + "')";
        JsonNode rows = query("RPT_SHARE_HOLDER_INCREASE", filter, 50);
        for (JsonNode r : rows)
        {
            StockReduce d = new StockReduce();
            d.setNotice(parseDate(text(r, "NOTICE_DATE")));
            d.setHolder(text(r, "HOLDER_NAME"));
            d.setDirection(text(r, "DIRECTION"));
            d.setNumWan(decimal(r, "CHANGE_NUM"));
            d.setRate(decimal(r, "CHANGE_RATE"));
            d.setAfter(decimal(r, "AFTER_CHANGE_RATE"));
            if (d.getNotice() != null)
            {
                result.add(d);
            }
        }
        result.sort(Comparator.comparing(StockReduce::getNotice).reversed());
        return result;
    }

    // ------------------------------------------------------------ 内部

    private JsonNode query(String reportName, String filter, int size)
    {
        try
        {
            URI uri = UriComponentsBuilder.fromUriString(dataUrl)
                    .queryParam("reportName", reportName)
                    .queryParam("columns", "ALL")
                    .queryParam("pageNumber", 1)
                    .queryParam("pageSize", size)
                    .queryParam("source", "WEB")
                    .queryParam("client", "WEB")
                    .queryParam("filter", filter)
                    .build().encode().toUri();

            HttpHeaders headers = new HttpHeaders();
            headers.set("User-Agent", USER_AGENT);
            ResponseEntity<String> resp = restTemplate.exchange(uri, HttpMethod.GET,
                    new HttpEntity<>(headers), String.class);
            JsonNode root = objectMapper.readTree(resp.getBody());
            if (!root.path("success").asBoolean(false))
            {
                return objectMapper.createArrayNode();
            }
            JsonNode data = root.path("result").path("data");
            return data.isArray() ? data : objectMapper.createArrayNode();
        }
        catch (Exception e)
        {
            log.warn("东财 {} 获取失败: filter={}, err={}", reportName, filter, e.getMessage());
            return objectMapper.createArrayNode();
        }
    }

    private String text(JsonNode node, String field)
    {
        JsonNode v = node.get(field);
        if (v == null || v.isNull())
        {
            return null;
        }
        String s = v.asText();
        return s == null || s.isEmpty() ? null : s;
    }

    private BigDecimal decimal(JsonNode node, String field)
    {
        String s = text(node, field);
        if (s == null || "-".equals(s) || "--".equals(s))
        {
            return null;
        }
        try
        {
            return new BigDecimal(s);
        }
        catch (NumberFormatException e)
        {
            return null;
        }
    }

    private LocalDate parseDate(String s)
    {
        if (s == null || s.length() < 10)
        {
            return null;
        }
        try
        {
            return LocalDate.parse(s.substring(0, 10));
        }
        catch (Exception e)
        {
            return null;
        }
    }
}
