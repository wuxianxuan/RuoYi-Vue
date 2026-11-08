package com.ruoyi.system.domain.stock;

import lombok.Data;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

/**
 * 3-5 天持仓排雷结果
 *
 * @author ruoyi
 */
@Data
public class StockRiskCheck
{
    private Long id;

    /** 检查基准日 */
    private Date checkDate;

    /** 分组名 */
    private String groupName;

    private String stockCode;

    private String stockName;

    /** 风险级别：A/B/N */
    private String riskLevel;

    /** 动作：放弃/清仓、放弃、减半、通过、待确认 */
    private String action;

    /** 命中明细 JSON（落库） */
    private String hitJson;

    /** 近失明细 JSON：命中但被降级/超时效，供每周复核（落库） */
    private String ignoredJson;

    /** 一句话结论 */
    private String summary;

    private Date createTime;

    /** 命中明细（接口返回用，不落库） */
    private List<StockRiskHit> hits;

    /** 近失明细（接口返回用，不落库） */
    private List<StockRiskHit> ignored;
}
