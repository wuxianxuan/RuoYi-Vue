# -*- coding: utf-8 -*-
"""抓取 A 股行业分类（证监会行业）：深交所 / 上交所 / 北交所，输出 CSV。"""
import urllib.request
import json
import re
import sys
import io
import ssl
import time

sys.stdout = io.TextIOWrapper(sys.stdout.buffer, encoding='utf-8')
ctx = ssl._create_unverified_context()

def fetch(url, referer=None, timeout=25, tries=3):
    last = None
    for i in range(tries):
        try:
            req = urllib.request.Request(url, headers={
                'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36',
                'Accept': 'application/json, text/plain, */*',
            })
            if referer:
                req.add_header('Referer', referer)
            with urllib.request.urlopen(req, timeout=timeout, context=ctx) as r:
                return r.read().decode('utf-8', 'ignore')
        except Exception as e:
            last = e
            time.sleep(1.0 * (i + 1))
    raise last

def clean_ind(ind):
    return re.sub(r'^[A-Z]\s+', '', (ind or '').strip())

rows = {}

# ---- 深交所 SZSE（循环分页 + 重试）----
print('=== 深交所 SZSE ===', flush=True)
try:
    page = 1
    while True:
        url = ('http://www.szse.cn/api/report/ShowReport/data?SHOWTYPE=JSON'
               '&CATALOGID=1110&TABKEY=tab1&PAGENO=%d&PAGESIZE=20' % page)
        arr = json.loads(fetch(url))
        tab = arr[0]
        data = tab.get('data') or []
        if not data:
            break
        for d in data:
            code = d.get('agdm')
            if code:
                rows[code] = clean_ind(d.get('sshymc'))
        pc = tab['metadata'].get('pagecount', 1)
        if page % 20 == 0:
            print('  page %d/%d, total %d' % (page, pc, len(rows)), flush=True)
        if page >= pc:
            break
        page += 1
        time.sleep(0.12)
    print('  SZSE done', flush=True)
except Exception as e:
    print('  SZSE error: %r' % e, flush=True)

# ---- 上交所 SSE ----
print('=== 上交所 SSE ===', flush=True)
try:
    url = ('http://query.sse.com.cn/sseQuery/commonQuery.do?'
           'sqlId=COMMON_SSE_CP_GPJCTPZ_GPLB_GP_L&type=inParams&STOCK_TYPE=1&isPagination=false')
    obj = json.loads(fetch(url, referer='http://www.sse.com.cn/'))
    result = obj.get('result') or []
    ind_samples = {}
    for it in result:
        code = it.get('A_STOCK_CODE')
        ind = clean_ind(it.get('CSRC_CODE_DESC'))
        if code:
            rows[code] = ind
            ind_samples[ind] = ind_samples.get(ind, 0) + 1
    print('  SSE count: %d, industry samples: %s' % (len(result), ind_samples), flush=True)
except Exception as e:
    print('  SSE error: %r' % e, flush=True)

# ---- 北交所 BSE ----
print('=== 北交所 BSE ===', flush=True)
try:
    url = 'https://www.bse.cn/nqhqController/nqhq.do?page=1&type=1'
    txt = fetch(url, referer='https://www.bse.cn/')
    print('  BSE raw head:', txt[:300], flush=True)
except Exception as e:
    print('  BSE error: %r' % e, flush=True)

# ---- 输出 ----
out = 'C:\\Users\\wxx13\\IdeaProjects\\RuoYi-Vue\\tools\\industry_map.csv'
with open(out, 'w', encoding='utf-8-sig', newline='') as f:
    f.write('stock_code,industry\n')
    for code in sorted(rows):
        f.write('%s,%s\n' % (code, rows[code]))
print('=== TOTAL: %d rows -> %s ===' % (len(rows), out), flush=True)
