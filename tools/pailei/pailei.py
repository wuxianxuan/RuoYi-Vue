#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""
3-5 天持仓「排雷」批量版
========================
把同花顺手机版教程里的 5 个排雷项，改成「给一串股票代码 -> 输出排雷表」。

5 个排雷项（对应教程）：
  ① 财报/业绩预告：未来 5 个交易日是否披露，且预亏/预减/首亏/续亏/下修
  ② 并购重组：终止/中止/被否/问询/摊薄/停牌/上会审核
  ③ 解禁/减持：未来 5 日大比例解禁；大股东大额减持/高质押
  ④ 监管/诉讼：立案/问询/处罚/诉讼/审计非标
  ⑤ 其他利空：商誉或资产减值/事故/停产/召回/定增摊薄

用法：
  python pailei.py 600519 000001 002209
  python pailei.py --file list.txt
  python pailei.py --file list.txt --asof 2026-11-08 --out out

数据源：东方财富公开接口（公告/预约披露/业绩预告/解禁/减持/质押）+ 腾讯行情。
仅做风险提示，不构成投资建议。
"""
import argparse
import concurrent.futures
import datetime as dt
import json
import os
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8")

UA = ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
      "(KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36")
HEADERS = {"User-Agent": UA, "Referer": "https://data.eastmoney.com/"}
EM = "https://datacenter-web.eastmoney.com/api/data/v1/get"
ANN = "https://np-anotice-stock.eastmoney.com/api/security/ann"
CACHE_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "cache")

# 阈值（可按自己习惯改）
CFG = {
    "ann_lookback_days": 90,      # 公告回看天数
    "lift_forward_days": 30,      # 解禁往后看天数
    "reduce_lookback_days": 90,   # 减持回看天数
    "window_days": 5,             # 核心窗口：未来 5 个交易日
    "lift_float_a": 100.0,        # 解禁占流通 ≥100% -> A（供应冲击级）
    "lift_total_a": 30.0,         # 解禁占总股本 ≥30% -> A
    "lift_ratio_a": 20.0,         # 5 日内占流通 ≥20% -> A
    "lift_ratio_b": 10.0,         # 5 日内占流通 ≥10% -> B
    "lift_total_b": 10.0,         # 占总股本 ≥10% -> B
    "lift_cap_b": 20e8,           # 5 日内 ≥20 亿且占流通 ≥5% -> B
    "lift_ratio_note": 5.0,
    "lift_near_float": 20.0,      # 6~15 个交易日占流通 ≥20% -> B
    "lift_near_cap": 50e8,        # 6~15 个交易日 ≥50 亿 -> B
    "pledge_high": 50.0,          # 质押比例 >=50% -> B
    "pledge_warn": 30.0,          # >=30% -> 提示
}


def lift_level(ratio, total_pct, cap, in_window):
    """解禁分级：先看绝对供应冲击，再看是否落在 5 日窗口。"""
    r, t = ratio or 0.0, total_pct or 0.0
    if r >= CFG["lift_float_a"] or t >= CFG["lift_total_a"]:
        return "A"
    if in_window:
        if r >= CFG["lift_ratio_a"]:
            return "A"
        if r >= CFG["lift_ratio_b"] or t >= CFG["lift_total_b"]:
            return "B"
        if cap >= CFG["lift_cap_b"] and r >= CFG["lift_ratio_note"]:
            return "B"
        return "无"
    if r >= CFG["lift_near_float"] or cap >= CFG["lift_near_cap"]:
        return "B"
    return "无"


# ---------------------------------------------------------------- 基础工具
def http_get(url, headers=None, timeout=20, retries=2):
    last = None
    for i in range(retries + 1):
        try:
            req = urllib.request.Request(url, headers=headers or HEADERS)
            with urllib.request.urlopen(req, timeout=timeout) as r:
                return r.read()
        except Exception as e:  # noqa: BLE001
            last = e
            time.sleep(0.4 * (i + 1))
    raise last


def em(report, filt, sort="", size=50, page=1, columns="ALL"):
    q = {"reportName": report, "columns": columns, "pageNumber": page,
         "pageSize": size, "source": "WEB", "client": "WEB", "filter": filt}
    if sort:
        # 东财该接口只接受升序，降序一律本地排序
        q["sortColumns"] = sort.lstrip("-")
        q["sortTypes"] = ",".join("1" for _ in sort.split(","))
    url = EM + "?" + urllib.parse.urlencode(q, safe="()'=,")
    try:
        j = json.loads(http_get(url).decode("utf-8", "replace"))
    except Exception:
        return []
    if not j.get("success") or not j.get("result"):
        return []
    return j["result"].get("data") or []


def d10(v):
    return (v or "")[:10]


def parse_date(v):
    try:
        return dt.date.fromisoformat(d10(v))
    except Exception:
        return None


def next_trading_days(asof, n):
    """简化版交易日：跳过周末（节假日窗口内请人工确认）。"""
    out, d = [], asof
    while len(out) < n:
        d += dt.timedelta(days=1)
        if d.weekday() < 5:
            out.append(d)
    return out


def market_prefix(code):
    if code.startswith(("60", "68", "90")):
        return "sh"
    if code.startswith(("00", "30", "20")):
        return "sz"
    if code.startswith(("8", "4", "92")):
        return "bj"
    return "sh"


# ---------------------------------------------------------------- 行情
def fetch_quotes(codes):
    out = {}
    for i in range(0, len(codes), 50):
        chunk = codes[i:i + 50]
        qs = ",".join(market_prefix(c) + c for c in chunk)
        try:
            body = http_get("https://qt.gtimg.cn/q=" + qs).decode("gb18030", "replace")
        except Exception:
            continue
        for line in body.split(";"):
            line = line.strip()
            if not line or "=" not in line:
                continue
            payload = line.split("=", 1)[1].strip().strip('"')
            p = payload.split("~")
            if len(p) < 46:
                continue
            code = p[2]
            out[code] = {
                "name": p[1].replace(" ", ""),
                "price": to_f(p[3]),
                "pct": to_f(p[32]),
                "chg": to_f(p[31]),
                "high": to_f(p[33]),
                "low": to_f(p[34]),
                "amount_yi": to_f(p[37]) / 1e4 if to_f(p[37]) else None,
                "turnover": to_f(p[38]),
                "pe": to_f(p[39]),
                "float_cap_yi": to_f(p[44]),
                "total_cap_yi": to_f(p[45]),
                "pb": to_f(p[46]),
                "suspended": (to_f(p[3]) == 0 and to_f(p[4]) > 0),
            }
    return out


def to_f(v):
    try:
        return float(v)
    except Exception:
        return None


# ---------------------------------------------------------------- 各路数据
def cache_path(code, key, asof):
    os.makedirs(CACHE_DIR, exist_ok=True)
    return os.path.join(CACHE_DIR, f"{asof}_{key}_{code}.json")


def cached(code, key, asof, fn):
    p = cache_path(code, key, asof)
    if os.path.exists(p):
        try:
            with open(p, encoding="utf-8") as f:
                return json.load(f)
        except Exception:
            pass
    val = fn()
    try:
        with open(p, "w", encoding="utf-8") as f:
            json.dump(val, f, ensure_ascii=False)
    except Exception:
        pass
    return val


def fetch_announcements(code, asof):
    def _f():
        u = (f"{ANN}?sr=-1&page_size=100&page_index=1&ann_type=A&client_source=web"
             f"&stock_list={code}&f_node=0&s_node=0")
        j = json.loads(http_get(u).decode("utf-8", "replace"))
        rows = ((j.get("data") or {}).get("list")) or []
        return [{"date": d10(r.get("notice_date")), "title": (r.get("title") or "").strip(),
                 "code": r.get("art_code")} for r in rows]
    return cached(code, "ann", asof, _f)


def fetch_appoint(code, asof):
    def _f():
        rows = em("RPT_PUBLIC_BS_APPOIN", f'(SECURITY_CODE="{code}")', size=20)
        out = [{"date": d10(r.get("APPOINT_PUBLISH_DATE")),
                "report": r.get("REPORT_TYPE_NAME"),
                "report_date": d10(r.get("REPORT_DATE")),
                "actual": d10(r.get("ACTUAL_PUBLISH_DATE")),
                "published": str(r.get("IS_PUBLISH")) == "1"} for r in rows]
        out.sort(key=lambda x: x["date"] or "", reverse=True)
        return out
    return cached(code, "appoint", asof, _f)


def fetch_forecast(code, asof):
    def _f():
        rows = em("RPT_PUBLIC_OP_NEWPREDICT", f'(SECURITY_CODE="{code}")', size=20)
        out = [{"notice": d10(r.get("NOTICE_DATE")), "report": d10(r.get("REPORT_DATE")),
                "type": r.get("PREDICT_TYPE"), "content": (r.get("PREDICT_CONTENT") or "")[:300],
                "change": r.get("CHANGE_REASON_EXPLAIN")} for r in rows]
        out.sort(key=lambda x: x["notice"] or "", reverse=True)
        return out
    return cached(code, "fc", asof, _f)


def fetch_lift(code, asof, until):
    def _f():
        rows = em("RPT_LIFT_STAGE",
                  f'(SECURITY_CODE="{code}")(FREE_DATE>=\'{asof}\')(FREE_DATE<=\'{until}\')',
                  sort="FREE_DATE", size=20)
        return [{"date": d10(r.get("FREE_DATE")),
                 "shares_wan": to_f(r.get("CURRENT_FREE_SHARES")),
                 "cap_wan": to_f(r.get("LIFT_MARKET_CAP")),
                 "ratio": to_f(r.get("FREE_RATIO")),
                 "total": to_f(r.get("TOTAL_RATIO")),
                 "type": r.get("FREE_SHARES_TYPE")} for r in rows]
    return cached(code, "lift", asof, _f)


def fetch_reduce(code, asof, since):
    def _f():
        rows = em("RPT_SHARE_HOLDER_INCREASE",
                  f'(SECURITY_CODE="{code}")(NOTICE_DATE>=\'{since}\')', size=50)
        out = [{"notice": d10(r.get("NOTICE_DATE")), "holder": r.get("HOLDER_NAME"),
                "direction": r.get("DIRECTION"), "num_wan": to_f(r.get("CHANGE_NUM")),
                "rate": to_f(r.get("CHANGE_RATE")),
                "after": to_f(r.get("AFTER_CHANGE_RATE"))} for r in rows]
        out.sort(key=lambda x: x["notice"] or "", reverse=True)
        return out
    return cached(code, "red", asof, _f)


def fetch_pledge(code, asof):
    def _f():
        rows = em("RPT_CSDC_LIST", f'(SECURITY_CODE="{code}")', size=5)
        if not rows:
            return None
        r = max(rows, key=lambda x: x.get("TRADE_DATE") or "")
        return {"date": d10(r.get("TRADE_DATE")), "ratio": to_f(r.get("PLEDGE_RATIO")),
                "balance_wan": to_f(r.get("REPURCHASE_BALANCE"))}
    return cached(code, "pledge", asof, _f)


# ---------------------------------------------------------------- 公告分类
RULES = [
    # (检查项, 级别, 关键词, 上下文词 or None, 事件最长有效天数)
    ("1", "A", ["预亏", "首亏", "续亏", "下修", "业绩变脸"], ["业绩", "预告", "快报", "财报"], 10),
    ("1", "B", ["预减", "略减"], ["业绩", "预告", "快报"], 10),
    ("2", "A", ["终止重组", "终止本次重组", "终止重大资产重组", "重组终止", "未获通过",
                "未通过", "被否", "不予核准", "终止审查", "中止审查", "终止收购"],
     ["重组", "收购", "资产", "发行股份", "合并", "控制权", "股权"], 45),
    ("2", "B", ["问询", "摊薄", "调整方案", "停牌", "延期回复", "中止", "暂缓", "上会"],
     ["重组", "收购", "资产", "发行股份", "合并", "控制权", "股权"], 30),
    ("3", "A", ["清仓式减持"], None, 90),
    ("3", "B", ["减持计划", "拟减持", "减持股份", "集中竞价减持", "大宗交易减持",
                "减持进展", "股份减持"], None, 60),
    ("4", "A", ["立案", "调查通知书", "行政处罚", "市场禁入", "刑事", "逮捕", "留置",
                "保留意见", "无法表示意见", "否定意见", "非标", "退市风险"], None, 240),
    ("4", "B", ["问询函", "关注函", "监管函", "警示函", "通报批评", "纪律处分", "诉讼",
                "仲裁", "被执行", "失信", "冻结"], None, 90),
    ("5", "A", ["重大事故", "爆炸", "火灾", "停产整顿"], None, 60),
    ("5", "B", ["商誉减值", "大额减值", "事故", "停产", "召回", "下修",
                "定增", "向特定对象发行", "摊薄"], None, 30),
]

# 这些标题虽然命中关键词，但其实不是新雷
SKIP_TITLE = ["上市流通", "业绩说明会", "投资者关系", "网上说明会", "路演", "股东大会通知",
              "章程", "制度", "独立董事", "监事会决议", "董事会决议",
              "可转债", "转债", "转股价", "回售", "付息",
              "募集说明书", "保荐书", "受托管理", "法律意见书", "可行性分析报告",
              "尽职调查报告", "核查意见"]

# 命中关键词但属于“雷已解除”的表述，降级为无
SOFT_NEG = ["届满", "实施完毕", "已完成", "撤回", "和解", "结案", "不减持", "终止减持",
            "增持", "回购", "中标", "不向下修正"]


def classify_ann(title):
    # “未获……审核通过”“未获得证监会核准”这类不连续表述
    if "未获" in title and any(k in title for k in ["通过", "核准", "注册"]):
        if any(k in title for k in ["重组", "收购", "资产", "发行股份", "合并", "控制权"]):
            return ("2", "A", 45)
    hits = []
    for check, level, kws, ctx, max_age in RULES:
        if not any(k in title for k in kws):
            continue
        if ctx and not any(c in title for c in ctx):
            continue
        hits.append((check, level, max_age))
    if not hits:
        return None
    # 同一标题按 1->2->3->4->5 取第一条（避免一条公告重复计入多个检查项）
    order = {"1": 1, "2": 2, "3": 3, "4": 4, "5": 5}
    hits.sort(key=lambda x: (order[x[0]], 0 if x[1] == "A" else 1))
    return hits[0]


LV_RANK = {"A": 2, "B": 1, "待确认": 0, "无": -1, "数据缺失": -2}


# ---------------------------------------------------------------- 单票排雷
def level_of(items):
    lv = "无"
    for it in items:
        if LV_RANK[it["level"]] > LV_RANK[lv]:
            lv = it["level"]
    return lv


def analyze(code, asof, quotes):
    q = quotes.get(code) or {}
    name = q.get("name") or code
    tdays = next_trading_days(asof, CFG["window_days"])
    win_start, win_end = tdays[0], tdays[-1]
    lift_until = asof + dt.timedelta(days=CFG["lift_forward_days"])
    ann_since = asof - dt.timedelta(days=CFG["ann_lookback_days"])
    red_since = asof - dt.timedelta(days=CFG["reduce_lookback_days"])

    res = {"code": code, "name": name, "quote": q,
           "checks": {k: [] for k in "12345"},
           "notes": [], "window": (win_start, win_end), "detail": [],
           "next_lift": None}

    # 风险警示股 / 停牌
    if "ST" in name.upper():
        res["checks"]["4"].append({
            "level": "B", "date": "",
            "text": f"风险警示股（{name}），退市与流动性风险高于普通股", "url": ""})
    if name.endswith("退") or "退市" in name:
        res["checks"]["4"].append({
            "level": "A", "date": "", "text": f"{name} 处于退市整理期", "url": ""})
    if q.get("suspended"):
        res["notes"].append("当前停牌，复牌后波动可能较大")

    # ① 财报/预告
    try:
        app = fetch_appoint(code, asof)
        fcs = fetch_forecast(code, asof)

        def _done(a):
            return bool(a.get("actual")) and a["actual"] <= asof.isoformat()

        upcoming = [a for a in app if not _done(a) and a["date"]
                    and parse_date(a["date"]) and win_start <= parse_date(a["date"]) <= win_end]
        if upcoming:
            a = upcoming[0]
            same = [f for f in fcs if f["report"] == a["report_date"]]
            f = same[0] if same else None
            if f and f["type"]:
                if any(k in f["type"] for k in ["预亏", "首亏", "续亏", "下修", "业绩变脸"]):
                    lv = "A"
                elif any(k in f["type"] for k in ["预减", "略减"]):
                    lv = "B"
                else:
                    lv = "无"
                res["checks"]["1"].append({
                    "level": lv, "date": a["date"],
                    "text": f"披露 {(a['report'] or '').replace(' ', '')}，预告类型「{f['type']}」", "url": ""})
            else:
                res["checks"]["1"].append({
                    "level": "待确认", "date": a["date"],
                    "text": f"披露 {(a['report'] or '').replace(' ', '')}，未查到业绩预告，盈亏未知", "url": ""})
        else:
            fut = sorted([a for a in app if not _done(a) and a["date"]
                          and parse_date(a["date"]) and parse_date(a["date"]) > win_end],
                         key=lambda x: x["date"])
            if fut:
                res["notes"].append(f"下期预约披露 {fut[0]['date']}（{fut[0]['report'].replace(' ', '')}），不在 5 日窗口内")
            elif app:
                last = app[0]
                res["notes"].append(
                    f"最近一期 {last['report'].replace(' ', '')} 已于 {last['actual'] or last['date']} 披露")

        # 近 10 天刚出的预告（哪怕披露日不在窗口内）
        for f in fcs[:6]:
            nd = parse_date(f["notice"])
            if not nd or (asof - nd).days > 10 or (asof - nd).days < 0 or not f["type"]:
                continue
            if any(k in f["type"] for k in ["预亏", "首亏", "续亏", "下修", "业绩变脸"]):
                res["checks"]["1"].append({
                    "level": "A", "date": f["notice"],
                    "text": f"{f['notice']} 业绩预告「{f['type']}」（{f['report'][:7]}）", "url": ""})
            elif "预减" in f["type"]:
                res["checks"]["1"].append({
                    "level": "B", "date": f["notice"],
                    "text": f"{f['notice']} 业绩预告「{f['type']}」（{f['report'][:7]}）", "url": ""})
            break
    except Exception as e:  # noqa: BLE001
        res["checks"]["1"].append({"level": "数据缺失", "date": "",
                                   "text": f"预约披露/预告获取失败 {e}", "url": ""})

    # ②③④⑤ 公告扫描
    try:
        anns = [a for a in fetch_announcements(code, asof)
                if a["date"] and parse_date(a["date"]) and parse_date(a["date"]) >= ann_since]
    except Exception as e:  # noqa: BLE001
        anns = []
        res["notes"].append(f"公告获取失败：{e}")

    seen, per_check = set(), {}
    for a in anns:
        title = a["title"]
        if any(x in title for x in SKIP_TITLE):
            continue
        hit = classify_ann(title)
        if not hit:
            continue
        check, lv, max_age = hit
        ad = parse_date(a["date"])
        if not ad:
            continue
        if (asof - ad).days > max_age:
            # 超出时效：不再算雷，但重组/控制权/定增/减持这类长周期事项仍记一笔
            if check in ("2", "3") and not any(p in title for p in ["届满", "完成", "终止", "撤回"]):
                if len([n for n in res["notes"] if n.startswith("累计")]) < 2:
                    res["notes"].append(f"累计：{a['date']} {title[:60]}")
            continue
        # “雷已解除”的表述降级；但重组终止/被否仍算 A
        if not (check == "2" and lv == "A") and any(p in title for p in SOFT_NEG):
            lv = "无"
        if any(p in title for p in ["解除冻结", "解冻", "解除质押", "解除限售"]):
            lv = "无"
        # 减持“结果/完成”公告，超过 30 天已属旧闻
        if check == "3" and ("结果" in title or "完成" in title) and (asof - ad).days > 30:
            lv = "无"
        # 诉讼/冻结类按性质区分时效
        if check == "4" and lv == "B":
            if any(k in title for k in ["冻结", "被执行", "失信", "轮候"]):
                pass
            elif any(k in title for k in ["诉讼", "仲裁", "判决", "裁决"]):
                if (asof - ad).days > 45:
                    lv = "无"
            elif (asof - ad).days > 60:
                lv = "无"
        # 问询函“回复”属于流程推进，不是新雷
        if "回复" in title and not any(k in title for k in ["延期", "逾期"]):
            lv = "无"
        # 减持：只有控股股东/实控人/5%以上股东才算
        if check == "3" and lv != "A" and not any(
                k in title for k in ["控股", "实际控制", "5%以上", "大股东"]):
            lv = "无"
        key = re.sub(r"[0-9]+", "", title)[-30:]
        if (check, key) in seen:
            continue
        if per_check.get(check, 0) >= 3:
            continue
        seen.add((check, key))
        per_check[check] = per_check.get(check, 0) + 1
        if lv == "无":
            continue
        url = f"https://data.eastmoney.com/notices/detail/{code}/{a['code']}.html" if a.get("code") else ""
        res["checks"][check].append({
            "level": lv, "date": a["date"],
            "text": title.split(":", 1)[-1] if ":" in title else title,
            "url": url})

    # ③ 解禁：按"供应冲击"分级
    #   A：占流通 ≥100% 或 占总股本 ≥30%（清仓级）；或 5 日内占流通 ≥20%
    #   B：5 日内占流通 ≥10% / 占总股本 ≥10% / 金额 ≥20 亿；6~15 交易日占流通 ≥20% 或 ≥50 亿
    try:
        lifts = fetch_lift(code, asof, lift_until)
        near_end = next_trading_days(asof, 15)[-1]
        for L in sorted(lifts, key=lambda x: x["date"]):
            fd = parse_date(L["date"])
            if not fd:
                continue
            cap = (L["cap_wan"] or 0) * 1e4
            float_cap = (q.get("float_cap_yi") or 0) * 1e8
            ratio = (cap / float_cap * 100) if float_cap else None
            total_pct = (L["total"] * 100) if L.get("total") is not None else None
            if res["next_lift"] is None:
                res["next_lift"] = {"date": L["date"], "ratio": ratio, "cap": cap}
            lv = lift_level(ratio, total_pct, cap, fd <= win_end)
            if lv == "无":
                if cap < 1e8:
                    res["notes"].append(f"{L['date']} 小额解禁约 {cap / 1e4:.0f} 万元，影响可忽略")
                else:
                    res["notes"].append(
                        f"{L['date']} 解禁 约{cap / 1e8:.1f} 亿元"
                        + (f"（占流通 {ratio:.1f}%）" if ratio is not None else "")
                        + "，未达阈值")
                continue
            body = (f"解禁 {L['shares_wan'] or 0:.0f} 万股 / 约 {cap / 1e8:.1f} 亿元"
                    + (f"，占流通 {ratio:.1f}%" if ratio is not None else "")
                    + (f"，占总股本 {total_pct:.1f}%" if total_pct is not None else ""))
            if fd > win_end:
                body = f"临近解禁：{L['date']}（{(fd - asof).days} 天后）" + body
            res["checks"]["3"].append({"level": lv, "date": L["date"], "text": body, "url": ""})
    except Exception as e:  # noqa: BLE001
        res["notes"].append(f"解禁数据获取失败：{e}")

    # ③ 减持（结构化记录）
    try:
        recs = [r for r in fetch_reduce(code, asof, red_since) if (r.get("direction") or "") == "减持"]
        recs.sort(key=lambda r: (r.get("rate") or 0), reverse=True)
        for r in recs[:3]:
            rate = r.get("rate") or 0
            holder = r.get("holder") or ""
            age = (asof - parse_date(r["notice"])).days if parse_date(r["notice"]) else 999
            big = any(k in holder for k in ["控股", "实际控制", "集团", "投资"])
            lv = "B" if (rate >= 1.0 or (big and rate >= 0.5)) else "无"
            if lv == "B" and age > 30:
                lv = "无"
                res["notes"].append(f"{r['notice']} 有减持 {rate:.2f}%（{holder[:12]}），已超 30 天")
            if lv == "无":
                continue
            res["checks"]["3"].append({
                "level": lv, "date": r["notice"],
                "text": f"{holder} 减持 {r['num_wan'] or 0:.0f} 万股"
                        f"（{rate:.2f}%），减持后持股 {r['after'] or 0:.2f}%",
                "url": ""})
    except Exception as e:  # noqa: BLE001
        res["notes"].append(f"减持数据获取失败：{e}")

    # ③ 质押（东财中登数据更新滞后，超过 180 天视为无效）
    try:
        pl = fetch_pledge(code, asof)
        if pl and pl.get("ratio") is not None and parse_date(pl["date"]):
            aged = (asof - parse_date(pl["date"])).days
            if aged <= 180 and pl["ratio"] >= CFG["pledge_high"]:
                res["checks"]["3"].append({"level": "B", "date": pl["date"],
                                           "text": f"质押比例 {pl['ratio']:.1f}%（{pl['date']}）", "url": ""})
            elif aged <= 180 and pl["ratio"] >= CFG["pledge_warn"]:
                res["notes"].append(f"质押比例 {pl['ratio']:.1f}%（{pl['date']}），偏高")
    except Exception:
        pass

    # 汇总结论
    all_items = [it for k in "12345" for it in res["checks"][k]]
    res["level"] = level_of(all_items)
    risk_checks = [k for k in "12345" if any(it["level"] in ("A", "B") for it in res["checks"][k])]
    n_risk = len(risk_checks)
    has_a = any(it["level"] == "A" for it in all_items)
    if has_a:
        res["action"] = "放弃/清仓"
    elif n_risk >= 2:
        res["action"] = "放弃"
    elif n_risk == 1:
        res["action"] = "减半"
    elif any(it["level"] == "待确认" for it in all_items):
        res["action"] = "待确认"
    else:
        res["action"] = "通过"
    res["n_risk"] = n_risk
    res["risk_checks"] = risk_checks
    return res


# ---------------------------------------------------------------- 输出
def cell(check_items):
    if not check_items:
        return "无"
    lv = level_of(check_items)
    if lv == "无":
        return "无"
    return "有(A)" if lv == "A" else ("有(B)" if lv == "B" else lv)


def summarize(r):
    parts = []
    for k in "12345":
        for it in r["checks"][k]:
            if it["level"] in ("A", "B", "待确认"):
                parts.append(f"{k}:{it['text']}")
    return "；".join(parts[:5]) if parts else "5 项均未触发"


def lift_hint(r):
    nl = r.get("next_lift")
    if not nl:
        return "-"
    ratio = f"{nl['ratio']:.0f}%" if nl.get("ratio") is not None else "-"
    return f"{nl['date'][5:]} {ratio}"


def print_md(results, asof):
    w = results[0]["window"] if results else (asof, asof)
    print(f"\n## 排雷结果（基准日 {asof}，窗口 {w[0]} ~ {w[1]} 共 5 个交易日）\n")
    cnt = {}
    for r in results:
        cnt[r["action"]] = cnt.get(r["action"], 0) + 1
    print("**概览**：" + "，".join(f"{k} {v} 只" for k, v in
                                  sorted(cnt.items(), key=lambda x: -x[1])) + "\n")
    print("| 代码 | 名称 | 现价 | 涨跌 | 解禁提示 | ①财报 | ②重组 | ③解禁/减持 | ④监管 | ⑤其他 | 级别 | 动作 |")
    print("|---|---|---|---|---|---|---|---|---|---|---|---|")
    for r in results:
        q = r["quote"]
        print("| {code} | {name} | {price} | {pct} | {lh} | {c1} | {c2} | {c3} | {c4} | {c5} | {lv} | {act} |".format(
            code=r["code"], name=r["name"],
            price=f"{q['price']:.2f}" if q.get("price") is not None else "-",
            pct=f"{q['pct']:+.2f}%" if q.get("pct") is not None else "-", lh=lift_hint(r),
            c1=cell(r["checks"]["1"]), c2=cell(r["checks"]["2"]), c3=cell(r["checks"]["3"]),
            c4=cell(r["checks"]["4"]), c5=cell(r["checks"]["5"]),
            lv=r["level"], act=r["action"]))
    show_all = len(results) <= 15
    print("\n### 明细" + ("" if show_all else "（只列未通过的，全量见 Excel）") + "\n")
    for r in results:
        if not show_all and r["action"] == "通过" and r["level"] == "无":
            continue
        print(f"**{r['code']} {r['name']} — {r['action']}**")
        for k, label in [("1", "①财报/预告"), ("2", "②并购重组"), ("3", "③解禁/减持"),
                         ("4", "④监管/诉讼"), ("5", "⑤其他利空")]:
            items = r["checks"][k]
            if not items:
                print(f"- {label}：无")
                continue
            for it in items:
                print(f"- {label}：[{it['level']}] {it['date']} {it['text']}")
        for n in r["notes"]:
            print(f"- 注：{n}")
        print()


def to_excel(results, asof, path):
    from openpyxl import Workbook
    from openpyxl.styles import Alignment, Font, PatternFill
    from openpyxl.utils import get_column_letter

    wb = Workbook()
    ws = wb.active
    ws.title = "汇总"
    heads = ["代码", "名称", "现价", "涨跌幅", "流通市值(亿)", "临近解禁", "①财报", "②重组", "③解禁减持",
             "④监管", "⑤其他", "有雷项", "级别", "动作", "结论摘要"]
    ws.append(heads)
    fills = {"A": "FFC7CE", "B": "FFEB9C", "待确认": "DDEBF7"}
    for r in results:
        q = r["quote"]
        ws.append([r["code"], r["name"],
                   q.get("price"), q.get("pct"), q.get("float_cap_yi"), lift_hint(r),
                   cell(r["checks"]["1"]), cell(r["checks"]["2"]), cell(r["checks"]["3"]),
                   cell(r["checks"]["4"]), cell(r["checks"]["5"]),
                   r["n_risk"], r["level"], r["action"], summarize(r)])
    for c in ws[1]:
        c.font = Font(bold=True, color="FFFFFF")
        c.fill = PatternFill("solid", fgColor="305496")
        c.alignment = Alignment(horizontal="center")
    for row in ws.iter_rows(min_row=2):
        lv = row[12].value
        if lv in fills:
            for c in row:
                c.fill = PatternFill("solid", fgColor=fills[lv])
    widths = [10, 12, 9, 9, 12, 12, 10, 9, 12, 9, 9, 8, 8, 12, 70]
    for i, wd in enumerate(widths, 1):
        ws.column_dimensions[get_column_letter(i)].width = wd
    ws.freeze_panes = "A2"

    ws2 = wb.create_sheet("证据明细")
    ws2.append(["代码", "名称", "检查项", "级别", "日期", "内容", "链接"])
    for r in results:
        for k, label in [("1", "①财报/预告"), ("2", "②并购重组"), ("3", "③解禁/减持"),
                         ("4", "④监管/诉讼"), ("5", "⑤其他利空")]:
            for it in r["checks"][k]:
                ws2.append([r["code"], r["name"], label, it["level"], it["date"], it["text"], it["url"]])
        for n in r["notes"]:
            ws2.append([r["code"], r["name"], "备注", "", "", n, ""])
    for c in ws2[1]:
        c.font = Font(bold=True, color="FFFFFF")
        c.fill = PatternFill("solid", fgColor="305496")
    for i, wd in enumerate([10, 12, 14, 8, 12, 80, 60], 1):
        ws2.column_dimensions[get_column_letter(i)].width = wd
    ws2.freeze_panes = "A2"

    ws3 = wb.create_sheet("说明")
    for line in [
        ["排雷规则（对应同花顺手机版 3-5 天持仓教程）"],
        ["① 财报/预告：未来 5 个交易日披露，且预告为预亏/首亏/续亏/下修(A)、预减(B)；无预告则记「待确认」"],
        ["② 并购重组：终止/中止/被否/未通过(A)；问询/摊薄/停牌(B)"],
        ["③ 解禁/减持：占流通≥100% 或 占总股本≥30% → A（供应冲击级，清仓）"],
        ["　　　　　　 5 个交易日内：占流通≥20% → A；≥10% 或占总股本≥10% → B；≥20 亿且≥5% → B"],
        ["　　　　　　 6~15 个交易日：占流通≥20% 或 ≥50 亿 → B；30 日内大股东减持≥1% → B"],
        ["④ 监管/诉讼：立案/处罚/审计非标(A)；问询函/诉讼/冻结(B)"],
        ["⑤ 其他利空：重大事故(A)；减值/停产/召回/定增摊薄(B)"],
        ["处置：任一 A → 放弃/清仓；B≥2 项 → 放弃；B=1 项 → 减半；全部通过 → 通过"],
        [""],
        [f"数据基准日：{asof}；窗口：{results[0]['window'][0]} ~ {results[0]['window'][1]}" if results else ""],
        ["数据源：东方财富公告/预约披露/业绩预告/解禁/减持/质押，腾讯行情"],
        ["「未触发」只代表公开数据里没扫到，不等于没有雷；重大事项请以公司公告原文为准。"],
        ["本表仅做风险提示，不构成投资建议。"],
    ]:
        ws3.append(line)
    ws3.column_dimensions["A"].width = 110
    wb.save(path)


# ---------------------------------------------------------------- 入口
def resolve_names(names):
    """名称 -> 代码，用腾讯 smartbox。返回 [(code, name), ...]"""
    out = []
    for n in names:
        try:
            u = "https://smartbox.gtimg.cn/s3/?q=" + urllib.parse.quote(n) + "&t=all"
            body = http_get(u).decode("gb18030", "replace")
            m = re.search(r'v_hint="([^"]*)"', body)
            if not m:
                continue
            hint = json.loads('"' + m.group(1) + '"')  # 还原 \uXXXX
            for item in hint.split("^")[:1]:
                parts = item.split("~")
                if len(parts) >= 3 and re.fullmatch(r"\d{6}", parts[1]):
                    out.append((parts[1], parts[2]))
        except Exception:
            pass
    return out


def normalize(tokens):
    codes, names = [], []
    for t in tokens:
        t = t.strip().replace("，", ",").replace("；", ";")
        for part in re.split(r"[,;\s]+", t):
            part = part.strip()
            if not part:
                continue
            m = re.match(r"^(?:sh|sz|bj)?(\d{6})(?:\.(?:sh|sz|bj))?$", part, re.I)
            if m:
                codes.append(m.group(1))
            elif re.match(r"^\d{6}$", part):
                codes.append(part)
            else:
                names.append(part)
    return codes, names


def db_codes(group):
    """从本机 stock 库的固定分组里取股票代码（可选，方便直接用系统里的池子）。"""
    try:
        import pymysql
    except ImportError:
        print("未安装 pymysql，跳过 --group（pip install pymysql 后可启用）")
        return []
    root = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
    yml = os.path.join(root, "ruoyi-admin", "src", "main", "resources", "application-druid.yml")
    host, port, db, user, pwd = "127.0.0.1", 3306, "ry-vue", "test", "wxx201233"
    if os.path.exists(yml):
        txt = open(yml, encoding="utf-8").read()
        m = re.search(r"jdbc:mysql://([^:/\s]+):(\d+)/([^?\s]+)", txt)
        if m:
            host, port, db = m.group(1), int(m.group(2)), m.group(3)
        m = re.search(r"master:\s*\n\s*url:[^\n]*\n\s*username:\s*(\S+)\s*\n\s*password:\s*(\S+)", txt)
        if m:
            user, pwd = m.group(1), m.group(2)
    try:
        conn = pymysql.connect(host=host, port=port, user=user, password=pwd, database=db, charset="utf8mb4")
        with conn.cursor() as cur:
            cur.execute("select sgs.stock_code from stock_group_stock sgs "
                        "join stock_group g on g.id = sgs.group_id where g.group_name = %s", (group,))
            return [r[0] for r in cur.fetchall()]
    except Exception as e:  # noqa: BLE001
        print(f"--group 读取失败：{e}")
        return []


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("codes", nargs="*", help="股票代码，空格或逗号分隔")
    ap.add_argument("--file", help="股票列表文件（一行一个代码/名称）")
    ap.add_argument("--group", help="从本地 stock 库的固定分组取（如：连续上涨5日 / 连续上涨观察池）")
    ap.add_argument("--alert", action="store_true", help="只输出未通过的（适合每天推送，输出很小）")
    ap.add_argument("--asof", default=dt.date.today().isoformat())
    ap.add_argument("--out", default=os.path.join(os.path.dirname(os.path.abspath(__file__)), "out"))
    args = ap.parse_args()

    tokens = list(args.codes)
    if args.file:
        with open(args.file, encoding="utf-8-sig") as f:
            tokens += [ln.strip() for ln in f if ln.strip()]
    codes, names = normalize(tokens)
    if args.group:
        gcodes = db_codes(args.group)
        if gcodes:
            print(f"分组「{args.group}」：{len(gcodes)} 只")
            codes += gcodes
    if names:
        for c, n in resolve_names(names):
            print(f"名称解析：{n} -> {c}")
            codes.append(c)
    codes = list(dict.fromkeys(codes))
    if not codes:
        print("没有识别到股票代码。")
        return

    asof = dt.date.fromisoformat(args.asof)
    print(f"基准日 {asof}，共 {len(codes)} 只：{','.join(codes)}")
    quotes = fetch_quotes(codes)

    results = []
    with concurrent.futures.ThreadPoolExecutor(max_workers=8) as ex:
        futs = {ex.submit(analyze, c, asof, quotes): c for c in codes}
        for fu in concurrent.futures.as_completed(futs):
            c = futs[fu]
            try:
                results.append(fu.result())
            except Exception as e:  # noqa: BLE001
                results.append({"code": c, "name": c, "quote": {}, "checks": {k: [] for k in "12345"},
                                "notes": [f"分析失败：{e}"], "window": (asof, asof),
                                "level": "数据缺失", "action": "人工核查", "n_risk": 0})
    order = {c: i for i, c in enumerate(codes)}
    results.sort(key=lambda r: (LV_RANK.get(r["level"], -9) * -1, order.get(r["code"], 0)))

    if args.alert:
        results = [r for r in results if r["action"] != "通过"]
        if not results:
            print("全部通过，无风险项。")
            return

    print_md(results, asof)

    os.makedirs(args.out, exist_ok=True)
    tag = args.group or f"{len(results)}只"
    if args.alert:
        tag += "_风险"
    path = os.path.join(args.out, f"排雷_{asof}_{tag}.xlsx")
    try:
        to_excel(results, asof, path)
    except PermissionError:
        # 文件被 Excel/WPS 占用时另存一份，避免白跑
        path = os.path.join(args.out, f"排雷_{asof}_{tag}_{dt.datetime.now():%H%M}.xlsx")
        to_excel(results, asof, path)
    print(f"\nExcel 已生成：{path}")


if __name__ == "__main__":
    main()
