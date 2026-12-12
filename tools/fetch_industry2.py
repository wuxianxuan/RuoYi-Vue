# -*- coding: utf-8 -*-
"""补全：上交所科创板 + 北交所，合并进 industry_map.csv"""
import urllib.request
import json
import re
import io
import ssl
import sys
import csv
import pandas as pd

sys.stdout = io.TextIOWrapper(sys.stdout.buffer, encoding='utf-8')
ctx = ssl._create_unverified_context()

def fetch(url, referer=None, timeout=30):
    req = urllib.request.Request(url, headers={
        'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36',
    })
    if referer:
        req.add_header('Referer', referer)
    with urllib.request.urlopen(req, timeout=timeout, context=ctx) as r:
        return r.read()

def clean_ind(ind):
    return re.sub(r'^[A-Z]\s+', '', (ind or '').strip())

rows = {}
path = 'C:\\Users\\wxx13\\IdeaProjects\\RuoYi-Vue\\tools\\industry_map.csv'
try:
    with open(path, encoding='utf-8-sig') as f:
        rd = csv.reader(f)
        next(rd, None)
        for r in rd:
            if len(r) >= 2 and r[0]:
                rows[r[0]] = r[1]
    print('loaded existing:', len(rows), flush=True)
except Exception as e:
    print('load error:', e, flush=True)

# ---- 上交所 科创板 (STOCK_TYPE=8) ----
print('=== SSE 科创板 ===', flush=True)
try:
    url = ('http://query.sse.com.cn/sseQuery/commonQuery.do?'
           'sqlId=COMMON_SSE_CP_GPJCTPZ_GPLB_GP_L&type=inParams&STOCK_TYPE=8&isPagination=false')
    obj = json.loads(fetch(url, referer='http://www.sse.com.cn/').decode('utf-8', 'ignore'))
    result = obj.get('result') or []
    n = 0
    for it in result:
        code = it.get('A_STOCK_CODE')
        ind = clean_ind(it.get('CSRC_CODE_DESC'))
        if code:
            rows[code] = ind
            n += 1
    print('  SSE 科创板 added:', n, flush=True)
except Exception as e:
    print('  SSE 科创板 error: %r' % e, flush=True)

# ---- 北交所 BSE ----
print('=== 北交所 BSE ===', flush=True)
try:
    html = fetch('https://www.bse.cn/nq/listedcompany.html', referer='https://www.bse.cn/').decode('utf-8', 'ignore')
    tables = pd.read_html(io.StringIO(html))
    print('  tables:', len(tables), flush=True)
    n = 0
    for t in tables:
        cols = [str(c) for c in t.columns]
        # 找代码列和行业列
        code_col = next((c for c in cols if '代码' in c or '证券代码' in c), None)
        ind_col = next((c for c in cols if '行业' in c), None)
        if code_col and ind_col:
            for _, r in t.iterrows():
                code = str(r[code_col]).strip()
                ind = clean_ind(str(r[ind_col]))
                if code and re.match(r'^\d{6}$', code):
                    rows[code] = ind
                    n += 1
    print('  BSE added:', n, flush=True)
except Exception as e:
    print('  BSE error: %r' % e, flush=True)

# ---- 输出 ----
with open(path, 'w', encoding='utf-8-sig', newline='') as f:
    f.write('stock_code,industry\n')
    for code in sorted(rows):
        f.write('%s,%s\n' % (code, rows[code]))
print('=== TOTAL: %d rows ===' % len(rows), flush=True)
