# -*- coding: utf-8 -*-
"""大小盘 20日动量回测：过去20日谁强，未来谁强？"""
import csv
import io
import sys

sys.stdout = io.TextIOWrapper(sys.stdout.buffer, encoding='utf-8')

PATH = 'C:\\Users\\wxx13\\IdeaProjects\\RuoYi-Vue\\tools\\style_data.csv'

rows = []
with open(PATH, encoding='utf-8-sig') as f:
    rd = csv.reader(f, delimiter='\t')
    for r in rd:
        if len(r) < 4:
            continue
        try:
            large = float(r[1]) if r[1] not in ('', 'NULL') else 0.0
            small = float(r[2]) if r[2] not in ('', 'NULL') else 0.0
        except ValueError:
            continue
        rows.append((r[0], large, small))

spread = [s - l for _, l, s in rows]
n = len(spread)
print('交易日数:', n)
print('区间:', rows[0][0], '~', rows[-1][0])

WIN = 20  # 动量窗口

for FWD in (1, 5, 10):
    hits = 0
    total = 0
    small_hit = small_tot = 0
    large_hit = large_tot = 0
    for t in range(WIN, n - FWD):
        sig = sum(spread[t - WIN:t])       # 过去20日 小盘-大盘 累计
        fwd = sum(spread[t:t + FWD])       # 未来FWD日 小盘-大盘 累计
        total += 1
        ok = (sig >= 0 and fwd >= 0) or (sig < 0 and fwd < 0)
        if ok:
            hits += 1
        if sig >= 0:
            small_tot += 1
            if fwd >= 0:
                small_hit += 1
        else:
            large_tot += 1
            if fwd < 0:
                large_hit += 1
    print('--- 未来 %d 日 ---' % FWD)
    print('  总命中率: %.1f%% (%d/%d)' % (hits / total * 100, hits, total))
    print('  小盘信号命中率: %.1f%% (%d/%d)' % (small_hit / small_tot * 100, small_hit, small_tot))
    print('  大盘信号命中率: %.1f%% (%d/%d)' % (large_hit / large_tot * 100, large_hit, large_tot))
