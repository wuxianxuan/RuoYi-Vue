# -*- coding: utf-8 -*-
"""模拟任务8盘中推荐：机器人概念分组成分股按6日四条件筛选（用周五2026-12-11当今天）"""
import csv
import io
import sys
from collections import defaultdict

sys.stdout = io.TextIOWrapper(sys.stdout.buffer, encoding='utf-8')
BASE = 'C:\\Users\\wxx13\\IdeaProjects\\RuoYi-Vue\\tools\\'
TODAY = '2026-12-11'

names = {}
with open(BASE + 'sim_stocks.csv', encoding='utf-8-sig') as f:
    for r in csv.reader(f, delimiter='\t'):
        if len(r) >= 2:
            names[r[0].strip()] = r[1].strip()

kline = defaultdict(list)
with open(BASE + 'sim_kline.csv', encoding='utf-8-sig') as f:
    for r in csv.reader(f, delimiter='\t'):
        if len(r) >= 3:
            code, d, c = r[0].strip(), r[1].strip(), r[2].strip()
            try:
                kline[code].append((d, float(c)))
            except ValueError:
                pass
for code in kline:
    kline[code].sort(key=lambda x: x[0])

results = []
fails = defaultdict(int)

for code in names:
    kl = kline.get(code, [])
    hist = [k for k in kl if k[0] < TODAY]
    today_k = [k for k in kl if k[0] == TODAY]
    if len(hist) < 6 or not today_k:
        fails['数据不足'] += 1
        continue
    c = [hist[i][1] for i in range(len(hist) - 6, len(hist))]
    c.append(today_k[0][1])
    if c[0] <= 0:
        fails['数据不足'] += 1
        continue

    up = down = 0
    minDaily = float('inf')
    for j in range(1, 7):
        daily = (c[j] - c[j - 1]) / c[j - 1]
        if daily > 0:
            up += 1
        elif daily < 0:
            down += 1
        minDaily = min(minDaily, daily)

    if up <= down:
        fails['涨多跌少'] += 1
        continue
    if minDaily < -0.03:
        fails['单日跌幅'] += 1
        continue
    cum6 = c[6] / c[0] - 1
    if cum6 < 0.10:
        fails['累计涨幅'] += 1
        continue
    n1 = (c[1] + c[2]) / 2
    n2 = (c[3] + c[4]) / 2
    n3 = (c[5] + c[6]) / 2
    if not (n1 < n2 < n3):
        fails['节点递增'] += 1
        continue

    today_change = (c[6] / c[5] - 1) * 100
    results.append((code, names.get(code, ''), today_change, cum6 * 100))

results.sort(key=lambda x: -x[3])

print('【机器人概念】 最大5板 涨停6只')
for code, name, tc, cum in results:
    print('  %s %s  当天 %+.2f%%  6日累计 %.2f%%' % (code, name, tc, cum))
print()
print('通过 %d 只' % len(results))
print('失败分布：')
for k, v in sorted(fails.items(), key=lambda x: -x[1]):
    print('  %s: %d' % (k, v))
