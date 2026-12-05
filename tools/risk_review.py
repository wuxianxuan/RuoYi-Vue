# -*- coding: utf-8 -*-
"""
周度排雷复盘：读 stock_risk_check，输出一份 ~20 行的紧凑摘要，供 DSH 判断。

用法：python tools/risk_review.py [分组名]
输出：stdout（markdown），不落文件。
"""
import datetime as dt
import json
import os
import re
import sys

import pymysql

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
YML = os.path.join(ROOT, "ruoyi-admin", "src", "main", "resources", "application-druid.yml")

STRONG = ["立案", "终止", "被否", "未通过", "不予核准", "预亏", "首亏", "续亏", "下修",
          "处罚", "非标", "退市", "爆炸", "火灾", "停产", "事故", "冻结", "清仓"]
SKIP = ["回复", "和解", "届满", "已完成", "解除", "终止减持", "不减持", "撤回"]


def db_config():
    host, port, db, user, pwd = "127.0.0.1", 3306, "ry-vue", "test", "wxx201233"
    if os.path.exists(YML):
        txt = open(YML, encoding="utf-8").read()
        m = re.search(r"jdbc:mysql://([^:/\s]+):(\d+)/([^?\s]+)", txt)
        if m:
            host, port, db = m.group(1), int(m.group(2)), m.group(3)
        m = re.search(r"master:\s*\n\s*url:[^\n]*\n\s*username:\s*(\S+)\s*\n\s*password:\s*(\S+)", txt)
        if m:
            user, pwd = m.group(1), m.group(2)
    return host, port, db, user, pwd


def load(cur, group, date):
    cur.execute("""select stock_code, stock_name, risk_level, action, summary, ignored_json
                   from stock_risk_check where group_name=%s and check_date=%s""", (group, date))
    return {r["stock_code"]: r for r in cur.fetchall()}


def main():
    group = sys.argv[1] if len(sys.argv) > 1 else "预购股"
    host, port, db, user, pwd = db_config()
    conn = pymysql.connect(host=host, port=port, user=user, password=pwd, database=db, charset="utf8mb4")
    cur = conn.cursor(pymysql.cursors.DictCursor)

    cur.execute("select distinct check_date from stock_risk_check where group_name=%s "
                "order by check_date desc limit 15", (group,))
    dates = [r["check_date"] for r in cur.fetchall()]
    if not dates:
        print(f"（{group} 还没有排雷数据）")
        return

    latest = dates[0]
    base = next((d for d in dates if (latest - d).days >= 6), None)
    if base is None and len(dates) >= 2:
        base = dates[1]

    cur_rows = load(cur, group, latest)
    base_rows = load(cur, group, base) if base else {}

    new, cleared, near = [], [], []
    a = b = p = 0
    for code, r in cur_rows.items():
        risk = r["risk_level"] in ("A", "B")
        if r["risk_level"] == "A":
            a += 1
        elif r["risk_level"] == "B":
            b += 1
        else:
            p += 1
        prev = base_rows.get(code)
        prev_risk = bool(prev) and prev["risk_level"] in ("A", "B")
        if risk and (base is None or not prev_risk):
            new.append(r)
        if not risk and prev_risk:
            cleared.append(prev)
        if len(near) < 8:
            for it in json.loads(r["ignored_json"] or "[]"):
                t = it.get("text", "")
                if any(k in t for k in SKIP):
                    continue
                if any(k in t for k in STRONG):
                    near.append((r, it))

    new.sort(key=lambda r: (r["risk_level"] != "A", r["stock_code"]))
    print(f"## 排雷复盘 {latest}" + (f"（对比 {base}）" if base else "（首次，无对比基准）"))
    print(f"{group} {len(cur_rows)} 只：A {a} / B {b} / 通过 {p}")
    print()
    print(f"### 新增 {len(new)}")
    for r in new:
        print(f"- {r['stock_code']} {r['stock_name']} {r['risk_level']} {r['action']} — {r['summary'][:90]}")
    if not new:
        print("- 无")
    print()
    print(f"### 解除 {len(cleared)}")
    for r in cleared:
        print(f"- {r['stock_code']} {r['stock_name']} 原 {r['risk_level']} — {r['summary'][:70]}")
    if not cleared:
        print("- 无")
    print()
    print(f"### 近失（命中强词但没算雷）{len(near)}")
    for r, it in near:
        print(f"- {r['stock_code']} {r['stock_name']} {it.get('date','')} {it.get('text','')[:80]}")
    if not near:
        print("- 无")


if __name__ == "__main__":
    main()
