# -*- coding: utf-8 -*-
"""从 industry_sw.csv 生成申万一级行业导入 SQL"""
import csv, io, sys
sys.stdout = io.TextIOWrapper(sys.stdout.buffer, encoding='utf-8')

path = 'C:\\Users\\wxx13\\IdeaProjects\\RuoYi-Vue\\tools\\industry_sw.csv'
out = 'C:\\Users\\wxx13\\IdeaProjects\\RuoYi-Vue\\sql\\import_industry_sw.sql'

rows = []
with open(path, encoding='utf-8-sig') as f:
    rd = csv.reader(f)
    next(rd, None)
    for r in rd:
        if len(r) >= 2 and r[0] and r[1]:
            rows.append((r[0].strip(), r[1].strip().replace("'", "''")))

with open(out, 'w', encoding='utf-8') as f:
    f.write('-- 申万一级行业导入（覆盖，北交所无申万的保留原证监会门类）\n')
    for code, ind in rows:
        f.write("update stock set industry='%s' where stock_code='%s';\n" % (ind, code))
    f.write("select count(*) as has_industry from stock where industry is not null and industry <> '';\n")

print('generated %d updates' % len(rows))
