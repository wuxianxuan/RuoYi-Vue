# -*- coding: utf-8 -*-
"""从 industry_map.csv 生成导入 SQL"""
import csv
import io
import sys

sys.stdout = io.TextIOWrapper(sys.stdout.buffer, encoding='utf-8')

path = 'C:\\Users\\wxx13\\IdeaProjects\\RuoYi-Vue\\tools\\industry_map.csv'
out = 'C:\\Users\\wxx13\\IdeaProjects\\RuoYi-Vue\\sql\\import_industry.sql'

rows = []
with open(path, encoding='utf-8-sig') as f:
    rd = csv.reader(f)
    next(rd, None)
    for r in rd:
        if len(r) >= 2 and r[0] and r[1]:
            rows.append((r[0].strip(), r[1].strip().replace("'", "''")))

with open(out, 'w', encoding='utf-8') as f:
    f.write('-- 行业字段导入（证监会行业）\n')
    for code, ind in rows:
        f.write("update stock set industry='%s' where stock_code='%s';\n" % (ind, code))
    f.write("select count(*) as has_industry from stock where industry is not null and industry <> '';\n")

print('generated %d update statements -> %s' % (len(rows), out))
