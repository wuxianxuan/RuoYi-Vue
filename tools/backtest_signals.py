# -*- coding: utf-8 -*-
"""选股信号回测：首板/连板 晋级率 + 首板/连板/趋势回踩/突破 次日收益与胜率（近90天）"""
import csv
import io
import re
import sys
from collections import defaultdict

sys.stdout = io.TextIOWrapper(sys.stdout.buffer, encoding='utf-8')
BASE = 'C:\\Users\\wxx13\\IdeaProjects\\RuoYi-Vue\\tools\\'

def parse_board(up_num):
    if not up_num:
        return 1
    if '首板' in up_num:
        return 1
    idx = up_num.rfind('板')
    if idx <= 0:
        return 1
    start = idx - 1
    while start >= 0 and up_num[start].isdigit():
        start -= 1
    d = up_num[start + 1:idx]
    return int(d) if d else 1

# ---- 涨停记录: date -> [(code, board)] ----
limitup = defaultdict(list)
with open(BASE + 'limitup.csv', encoding='utf-8-sig') as f:
    for r in csv.reader(f, delimiter='\t'):
        if len(r) < 3:
            continue
        d, code, up = r[0].strip(), r[1].strip(), r[2].strip()
        limitup[d].append((code, parse_board(up)))

all_limitup_days = sorted(limitup.keys())
max_day = all_limitup_days[-1]
# 近90天窗口
cutoff = '2026-09-12'
days90 = [d for d in all_limitup_days if d >= cutoff]

# ---- 行情: date -> {code: change_rate} ----
quote = defaultdict(dict)
with open(BASE + 'quote.csv', encoding='utf-8-sig') as f:
    for r in csv.reader(f, delimiter='\t'):
        if len(r) < 3:
            continue
        d, code, chg = r[0].strip(), r[1].strip(), r[2].strip()
        try:
            quote[d][code] = float(chg)
        except ValueError:
            pass
quote_days = sorted(quote.keys())

# ---- 日K: code -> [(date, open, close, high, low, volume)] ----
kline = defaultdict(list)
with open(BASE + 'kline.csv', encoding='utf-8-sig') as f:
    for r in csv.reader(f, delimiter='\t'):
        if len(r) < 7:
            continue
        code, d = r[0].strip(), r[1].strip()
        try:
            o, c, h, l, v = float(r[2]), float(r[3]), float(r[4]), float(r[5]), float(r[6])
        except ValueError:
            continue
        kline[code].append((d, o, c, h, l, v))
for code in kline:
    kline[code].sort(key=lambda x: x[0])

def ma(kl, idx, days):
    start = max(0, idx - days + 1)
    vals = [k[2] for k in kl[start:idx + 1]]
    return sum(vals) / len(vals) if vals else 0.0

# ---- 回测 ----
upgrade = {'首板': [0, 0], '连板': [0, 0]}   # [hit, n] 晋级率
ret_stats = defaultdict(lambda: [0.0, 0, 0])  # [sum, win, n] 次日收益

# 交易日映射（用于找 T+1）
limitup_day_set = set(all_limitup_days)
day_index = {d: i for i, d in enumerate(all_limitup_days)}

for T in days90[:-1]:
    T1 = all_limitup_days[day_index[T] + 1]  # 下一个交易日
    # 晋级率（涨停记录内）
    T1_codes = {c for c, _ in limitup.get(T1, [])}
    for code, board in limitup.get(T, []):
        sig = '首板' if board == 1 else '连板'
        upgrade[sig][1] += 1
        if code in T1_codes:
            upgrade[sig][0] += 1

    # 次日收益（需行情 T+1）
    T1_quote = quote.get(T1, {})
    if not T1_quote:
        continue
    for code, board in limitup.get(T, []):
        ret = T1_quote.get(code)
        if ret is None:
            continue
        # 首板/连板
        sig = '首板' if board == 1 else '连板'
        s = ret_stats[sig]
        s[0] += ret
        s[2] += 1
        if ret > 0:
            s[1] += 1
        # 趋势回踩 / 突破（用 T 日及之前日K）
        kl = kline.get(code)
        if not kl:
            continue
        idx = -1
        for j, k in enumerate(kl):
            if k[0] <= T:
                idx = j
            else:
                break
        if idx < 19:
            continue
        o, c, l, v = kl[idx][1], kl[idx][2], kl[idx][4], kl[idx][5]
        ma5, ma10, ma20 = ma(kl, idx, 5), ma(kl, idx, 10), ma(kl, idx, 20)
        # 趋势回踩
        if ma5 > ma10 and ma10 > ma20 and c > ma5 and c > o and l >= ma10 * 0.995:
            s = ret_stats['趋势回踩']
            s[0] += ret
            s[2] += 1
            if ret > 0:
                s[1] += 1
        # 突破
        high20 = max(k[2] for k in kl[max(0, idx - 19):idx])
        if c > high20 and c > o:
            vol5 = sum(k[5] for k in kl[max(0, idx - 5):idx]) / 5
            if v > vol5 * 1.5:
                s = ret_stats['突破']
                s[0] += ret
                s[2] += 1
                if ret > 0:
                    s[1] += 1

print('=== 次日晋级率（近90天，涨停记录）===')
for sig, (hit, n) in upgrade.items():
    if n:
        print('%s → 次日继续涨停：%d/%d = %.1f%%' % (sig, hit, n, hit / n * 100))

print()
print('=== 次日收益与胜率（近70天，有行情）===')
for sig in ['首板', '连板', '趋势回踩', '突破']:
    s = ret_stats[sig]
    if s[2] == 0:
        print('%s：无样本' % sig)
        continue
    avg = s[0] / s[2]
    win = s[1] / s[2] * 100
    print('%s：样本 %d，次日平均 %+.2f%%，胜率 %.1f%%' % (sig, s[2], avg, win))
