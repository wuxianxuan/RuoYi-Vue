# -*- coding: utf-8 -*-
"""从 industry_sw.csv 生成 SQL：先清空沪深行业，再只写申万一级（不再用证监会门类兜底）"""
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
    f.write('-- 重置沪深行业为空，再写入申万一级（不保留证监会门类兜底）\n')
    f.write("update stock set industry = NULL where market in ('SH','SZ');\n")
    for code, ind in rows:
        f.write("update stock set industry='%s' where stock_code='%s';\n" % (ind, code))
    f.write("select count(*) as has_industry from stock where industry is not null and industry <> '';\n")

print('generated %d updates' % len(rows))
