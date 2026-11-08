# -*- coding: utf-8 -*-
"""
生成《自动化任务台账》：把 sys_job + sys_job_log 汇总成一份 markdown。

用途：过一段时间回头看，能一眼知道"系统里到底有哪些定时任务、还开没开、上次跑成没成"。
运行：python tools/job_ledger.py
输出：docs/自动化任务台账.md
"""
import datetime as dt
import os
import re
import sys

import pymysql

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "docs", "自动化任务台账.md")
YML = os.path.join(ROOT, "ruoyi-admin", "src", "main", "resources", "application-druid.yml")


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


def main():
    host, port, db, user, pwd = db_config()
    conn = pymysql.connect(host=host, port=port, user=user, password=pwd, database=db, charset="utf8mb4")
    cur = conn.cursor(pymysql.cursors.DictCursor)

    cur.execute("select job_id, job_name, invoke_target, cron_expression, status, remark "
                "from sys_job order by job_id")
    jobs = cur.fetchall()

    # 每个任务最近一次执行
    last = {}
    cur.execute("""select job_name, status, start_time, end_time, job_message
                   from sys_job_log where job_log_id in
                   (select max(job_log_id) from sys_job_log group by job_name)""")
    for r in cur.fetchall():
        last[r["job_name"]] = r

    lines = [
        "# 自动化任务台账",
        "",
        f"> 自动生成于 {dt.datetime.now():%Y-%m-%d %H:%M}，数据源 `sys_job` + `sys_job_log`。"
        "重新生成：`python tools/job_ledger.py`。",
        "",
        f"共 {len(jobs)} 个任务，"
        f"{sum(1 for j in jobs if j['status'] == '0')} 个运行中，"
        f"{sum(1 for j in jobs if j['status'] != '0')} 个暂停。",
        "",
        "| # | 任务 | cron | 状态 | 上次执行 | 结果 | 耗时 | 说明 |",
        "|---|---|---|---|---|---|---|---|",
    ]

    for j in jobs:
        name = j["job_name"]
        log = last.get(name)
        state = "运行中" if j["status"] == "0" else "暂停"
        if log:
            start = log["start_time"]
            end = log["end_time"]
            last_time = start.strftime("%m-%d %H:%M") if start else "-"
            ok = "成功" if str(log["status"]) == "0" else "**失败**"
            cost = f"{int((end - start).total_seconds())}s" if start and end else "-"
        else:
            last_time, ok, cost = "无记录", "-", "-"
        remark = (j["remark"] or "").replace("|", "/")
        lines.append(f"| {j['job_id']} | {name} | `{j['cron_expression']}` | {state} | {last_time} | {ok} | {cost} | {remark} |")

    fails = [j for j in jobs if last.get(j["job_name"]) and str(last[j["job_name"]]["status"]) != "0"]
    lines += ["", "## 最近失败", ""]
    if fails:
        for j in fails:
            log = last[j["job_name"]]
            lines.append(f"- **{j['job_name']}** 上次执行失败：{(log['job_message'] or '').strip()[:200]}")
    else:
        lines.append("- 无")

    lines += [
        "",
        "## 说明",
        "",
        "- 任务的增删改在 RuoYi「系统监控 → 定时任务」页面，或 `sql/stock_job_*.sql`。",
        "- 改 `sys_job` 后要**重启后端**：RuoYi 启动时按 job_id 重建 Quartz 触发器。",
        "- 本文件只做记录，不参与执行；执行始终在 RuoYi 服务端。",
        "",
    ]

    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", encoding="utf-8") as f:
        f.write("\n".join(lines))
    print(f"已生成 {OUT}")


if __name__ == "__main__":
    main()
