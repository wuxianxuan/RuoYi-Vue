package com.ruoyi.system.domain.stock;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;
import org.apache.commons.lang3.builder.ToStringBuilder;
import org.apache.commons.lang3.builder.ToStringStyle;
import com.ruoyi.common.annotation.Excel;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 股票基础对象 stock
 *
 * @author ruoyi
 * @date 2026-05-30
 */
public class Stock extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 主键 */
    private Long id;

    /** 股票代码 */
    @Excel(name = "股票代码", sort = 1)
    private String stockCode;

    /** 股票名称 */
    @Excel(name = "股票名称", sort = 2)
    private String stockName;

    /** 市场：SH / SZ / BJ / HK / US */
    private String market;

    /** 市场名称（非持久化，导出用） */
    @Excel(name = "市场", sort = 3)
    private String marketName;

    /** 板块名称（非持久化，导出用，对应 remark） */
    @Excel(name = "板块", sort = 5)
    private String plateName;

    /** 东财行业 */
    private String industry;

    /** 所属分组名称列表（非持久化，联表 stock_group_stock 填充） */
    private List<String> groupNames;

    /** 所属分组名称（顿号拼接，用于导出） */
    @Excel(name = "所属分组", width = 20, sort = 4)
    private String groupNamesStr;

    /** 加入分组时间（非持久化，分组股票列表联表 stock_group_stock.create_time 填充） */
    private Date groupCreateTime;

    /** 现价 */
    @Excel(name = "现价", sort = 11)
    private BigDecimal currentPrice;

    /** 涨跌幅(%) */
    @Excel(name = "涨跌幅(%)", sort = 12)
    private BigDecimal changeRate;

    /** 年初至今涨幅(%)（非持久化，展示用，基准为上年末收盘价） */
    private BigDecimal ytdChangeRate;

    /** 涨跌 */
    private BigDecimal priceChange;

    /** 涨速(%) */
    private BigDecimal speed;

    /** 换手率(%) */
    @Excel(name = "换手(%)", sort = 15)
    private BigDecimal turnoverRate;

    /** 量比 */
    @Excel(name = "量比", sort = 16)
    private BigDecimal volumeRatio;

    /** 振幅(%) */
    @Excel(name = "振幅(%)", sort = 17)
    private BigDecimal amplitude;

    /** 成交额 */
    @Excel(name = "成交额", sort = 18)
    private BigDecimal turnoverAmount;

    /** 流通股 */
    private BigDecimal circulatingShares;

    /** 流通市值 */
    @Excel(name = "流通市值", sort = 20)
    private BigDecimal circMarketCap;

    /** 市盈率（PE） */
    @Excel(name = "市盈率", sort = 21)
    private BigDecimal peRatio;

    /** 分组筛选参数（非持久化，支持多选） */
    private Long[] groupIds;

    /** 最新涨停日期（持久化，由涨停数据采集任务写入） */
    private Date lastLimitUpDate;

    /** 历史最高连板数（持久化，由涨停数据采集任务写入，仅增不减） */
    private Integer maxLimitUpBoard;

    /** 历史最高连板数对应交易日（持久化，与 maxLimitUpBoard 一起写入） */
    private Date maxLimitUpBoardDate;

    /** 历史板块（非持久化，从 stock_limit_up_record 聚合去重填充，忽略 其他/业绩超预期/ST股） */
    @Excel(name = "历史板块", width = 30, sort = 6)
    private String historyPlates;

    /** 现价下限筛选参数（非持久化） */
    private BigDecimal minCurrentPrice;

    /** 现价上限筛选参数（非持久化） */
    private BigDecimal maxCurrentPrice;

    /** 涨跌幅下限筛选参数（非持久化） */
    private BigDecimal minChangeRate;

    /** 涨跌幅上限筛选参数（非持久化） */
    private BigDecimal maxChangeRate;

    /** 换手率下限筛选参数（非持久化） */
    private BigDecimal minTurnoverRate;

    /** 换手率上限筛选参数（非持久化） */
    private BigDecimal maxTurnoverRate;

    /** 量比下限筛选参数（非持久化） */
    private BigDecimal minVolumeRatio;

    /** 量比上限筛选参数（非持久化） */
    private BigDecimal maxVolumeRatio;

    /** 成交额下限筛选参数（非持久化） */
    private BigDecimal minTurnoverAmount;

    /** 成交额上限筛选参数（非持久化） */
    private BigDecimal maxTurnoverAmount;

    /** 最近一次涨停日期下限（非持久化，筛选参数） */
    private String lastLimitUpStartDate;

    /** 最近一次涨停日期上限（非持久化，筛选参数） */
    private String lastLimitUpEndDate;

    /** 仅沪深主板（非持久化，筛选参数：排除北交所/创业板/科创板/ST） */
    private Boolean mainBoardOnly;

    public void setId(Long id)
    {
        this.id = id;
    }

    public Long getId()
    {
        return id;
    }

    public void setStockCode(String stockCode)
    {
        this.stockCode = stockCode;
    }

    public String getStockCode()
    {
        return stockCode;
    }

    public void setStockName(String stockName)
    {
        this.stockName = stockName;
    }

    public String getStockName()
    {
        return stockName;
    }

    public void setMarket(String market)
    {
        this.market = market;
    }

    public String getMarket()
    {
        return market;
    }

    public String getMarketName()
    {
        if (marketName != null && !marketName.isEmpty()) return marketName;
        if ("SH".equals(market)) return "上证";
        if ("SZ".equals(market)) return "深证";
        if ("BJ".equals(market)) return "北证";
        return market;
    }

    public void setMarketName(String marketName) { this.marketName = marketName; }

    public String getPlateName()
    {
        return getRemark();
    }

    public void setPlateName(String plateName) { this.plateName = plateName; }

    public void setIndustry(String industry) { this.industry = industry; }
    public String getIndustry() { return industry; }

    public void setPeRatio(BigDecimal peRatio)
    {
        this.peRatio = peRatio;
    }

    public BigDecimal getPeRatio()
    {
        return peRatio;
    }

    public void setCircMarketCap(BigDecimal circMarketCap)
    {
        this.circMarketCap = circMarketCap;
    }

    public BigDecimal getCircMarketCap()
    {
        return circMarketCap;
    }

    public void setCurrentPrice(BigDecimal currentPrice) { this.currentPrice = currentPrice; }
    public BigDecimal getCurrentPrice() { return currentPrice; }

    public void setChangeRate(BigDecimal changeRate) { this.changeRate = changeRate; }
    public BigDecimal getChangeRate() { return changeRate; }

    public void setYtdChangeRate(BigDecimal ytdChangeRate) { this.ytdChangeRate = ytdChangeRate; }
    public BigDecimal getYtdChangeRate() { return ytdChangeRate; }

    public void setPriceChange(BigDecimal priceChange) { this.priceChange = priceChange; }
    public BigDecimal getPriceChange() { return priceChange; }

    public void setSpeed(BigDecimal speed) { this.speed = speed; }
    public BigDecimal getSpeed() { return speed; }

    public void setTurnoverRate(BigDecimal turnoverRate) { this.turnoverRate = turnoverRate; }
    public BigDecimal getTurnoverRate() { return turnoverRate; }

    public void setVolumeRatio(BigDecimal volumeRatio) { this.volumeRatio = volumeRatio; }
    public BigDecimal getVolumeRatio() { return volumeRatio; }

    public void setAmplitude(BigDecimal amplitude) { this.amplitude = amplitude; }
    public BigDecimal getAmplitude() { return amplitude; }

    public void setTurnoverAmount(BigDecimal turnoverAmount) { this.turnoverAmount = turnoverAmount; }
    public BigDecimal getTurnoverAmount() { return turnoverAmount; }

    public void setCirculatingShares(BigDecimal circulatingShares) { this.circulatingShares = circulatingShares; }
    public BigDecimal getCirculatingShares() { return circulatingShares; }

    public List<String> getGroupNames()
    {
        return groupNames;
    }

    public void setGroupNames(List<String> groupNames)
    {
        this.groupNames = groupNames;
    }

    public String getGroupNamesStr()
    {
        return groupNamesStr;
    }

    public void setGroupNamesStr(String groupNamesStr)
    {
        this.groupNamesStr = groupNamesStr;
    }

    public Date getGroupCreateTime()
    {
        return groupCreateTime;
    }

    public void setGroupCreateTime(Date groupCreateTime)
    {
        this.groupCreateTime = groupCreateTime;
    }

    public Long[] getGroupIds()
    {
        return groupIds;
    }

    public void setGroupIds(Long[] groupIds)
    {
        this.groupIds = groupIds;
    }

    public Date getLastLimitUpDate() { return lastLimitUpDate; }
    public void setLastLimitUpDate(Date lastLimitUpDate) { this.lastLimitUpDate = lastLimitUpDate; }

    public Integer getMaxLimitUpBoard() { return maxLimitUpBoard; }
    public void setMaxLimitUpBoard(Integer maxLimitUpBoard) { this.maxLimitUpBoard = maxLimitUpBoard; }

    public Date getMaxLimitUpBoardDate() { return maxLimitUpBoardDate; }
    public void setMaxLimitUpBoardDate(Date maxLimitUpBoardDate) { this.maxLimitUpBoardDate = maxLimitUpBoardDate; }

    public String getHistoryPlates() { return historyPlates; }
    public void setHistoryPlates(String historyPlates) { this.historyPlates = historyPlates; }

    public BigDecimal getMinCurrentPrice() { return minCurrentPrice; }
    public void setMinCurrentPrice(BigDecimal minCurrentPrice) { this.minCurrentPrice = minCurrentPrice; }

    public BigDecimal getMaxCurrentPrice() { return maxCurrentPrice; }
    public void setMaxCurrentPrice(BigDecimal maxCurrentPrice) { this.maxCurrentPrice = maxCurrentPrice; }

    public BigDecimal getMinChangeRate() { return minChangeRate; }
    public void setMinChangeRate(BigDecimal minChangeRate) { this.minChangeRate = minChangeRate; }

    public BigDecimal getMaxChangeRate() { return maxChangeRate; }
    public void setMaxChangeRate(BigDecimal maxChangeRate) { this.maxChangeRate = maxChangeRate; }

    public BigDecimal getMinTurnoverRate() { return minTurnoverRate; }
    public void setMinTurnoverRate(BigDecimal minTurnoverRate) { this.minTurnoverRate = minTurnoverRate; }

    public BigDecimal getMaxTurnoverRate() { return maxTurnoverRate; }
    public void setMaxTurnoverRate(BigDecimal maxTurnoverRate) { this.maxTurnoverRate = maxTurnoverRate; }

    public BigDecimal getMinVolumeRatio() { return minVolumeRatio; }
    public void setMinVolumeRatio(BigDecimal minVolumeRatio) { this.minVolumeRatio = minVolumeRatio; }

    public BigDecimal getMaxVolumeRatio() { return maxVolumeRatio; }
    public void setMaxVolumeRatio(BigDecimal maxVolumeRatio) { this.maxVolumeRatio = maxVolumeRatio; }

    public BigDecimal getMinTurnoverAmount() { return minTurnoverAmount; }
    public void setMinTurnoverAmount(BigDecimal minTurnoverAmount) { this.minTurnoverAmount = minTurnoverAmount; }

    public BigDecimal getMaxTurnoverAmount() { return maxTurnoverAmount; }
    public void setMaxTurnoverAmount(BigDecimal maxTurnoverAmount) { this.maxTurnoverAmount = maxTurnoverAmount; }

    public String getLastLimitUpStartDate() { return lastLimitUpStartDate; }
    public void setLastLimitUpStartDate(String lastLimitUpStartDate) { this.lastLimitUpStartDate = lastLimitUpStartDate; }

    public String getLastLimitUpEndDate() { return lastLimitUpEndDate; }
    public void setLastLimitUpEndDate(String lastLimitUpEndDate) { this.lastLimitUpEndDate = lastLimitUpEndDate; }

    public Boolean getMainBoardOnly() { return mainBoardOnly; }
    public void setMainBoardOnly(Boolean mainBoardOnly) { this.mainBoardOnly = mainBoardOnly; }

    @Override
    public String toString() {
        return new ToStringBuilder(this,ToStringStyle.MULTI_LINE_STYLE)
                .append("id", getId())
                .append("stockCode", getStockCode())
                .append("stockName", getStockName())
                .append("market", getMarket())
                .append("peRatio", getPeRatio())
                .append("circMarketCap", getCircMarketCap())
                .append("currentPrice", getCurrentPrice())
                .append("changeRate", getChangeRate())
                .append("turnoverRate", getTurnoverRate())
                .append("createBy", getCreateBy())
                .append("createTime", getCreateTime())
                .append("updateBy", getUpdateBy())
                .append("updateTime", getUpdateTime())
                .append("remark", getRemark())
                .toString();
    }
}