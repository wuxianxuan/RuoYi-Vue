# -*- coding: utf-8 -*-
"""
股票列表同步（交易所官方接口，替代东财）：
  深交所 A股列表 + 上交所（主板+科创板）→ upsert stock 表（code/name/market）
  北交所不采（买不了，行业置空由其它脚本处理）。
运行后自动 docker 导入，无需东财。
"""
import urllib.request
import json
import re
import io
import sys
import ssl
import time
import subprocess

sys.stdout = io.TextIOWrapper(sys.stdout.buffer, encoding='utf-8')
ctx = ssl._create_unverified_context()

SQL_PATH = 'C:\\Users\\wxx13\\IdeaProjects\\RuoYi-Vue\\tools\\sync_stock_list.sql'


def fetch(url, referer=None, timeout=25, tries=3):
    last = None
    for i in range(tries):
        try:
            req = urllib.request.Request(url, headers={
                'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36',
            })
            if referer:
                req.add_header('Referer', referer)
            with urllib.request.urlopen(req, timeout=timeout, context=ctx) as r:
                return r.read().decode('utf-8', 'ignore')
        except Exception as e:
            last = e
            time.sleep(1.0 * (i + 1))
    raise last


def strip_tag(s):
    return re.sub(r'<[^>]+>', '', s or '').strip()


def main():
    rows = {}  # code -> (name, market)

    # ---- 深交所 ----
    print('=== 深交所 ===', flush=True)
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
                rows[code] = (strip_tag(d.get('agjc')), 'SZ')
        pc = tab['metadata'].get('pagecount', 1)
        if page >= pc:
            break
        page += 1
        time.sleep(0.12)
    print('  SZSE: %d' % len(rows), flush=True)

    # ---- 上交所（主板 + 科创板）----
    print('=== 上交所 ===', flush=True)
    for stype in ('1', '8'):
        url = ('http://query.sse.com.cn/sseQuery/commonQuery.do?'
               'sqlId=COMMON_SSE_CP_GPJCTPZ_GPLB_GP_L&type=inParams&STOCK_TYPE=%s&isPagination=false' % stype)
        obj = json.loads(fetch(url, referer='http://www.sse.com.cn/'))
        for it in obj.get('result') or []:
            code = it.get('A_STOCK_CODE')
            if code:
                rows[code] = (it.get('COMPANY_ABBR') or '', 'SH')
    print('  SSE(+科创板): %d' % len(rows), flush=True)

    # ---- 生成 SQL ----
    lines = ['-- 股票列表同步（交易所官方接口）\n']
    for code in sorted(rows):
        name, market = rows[code]
        name = name.replace("'", "''")
        lines.append("insert into stock (stock_code, stock_name, market) values ('%s','%s','%s') "
                     "on duplicate key update stock_name='%s', market='%s';\n"
                     % (code, name, market, name, market))
    lines.append("select count(*) as total from stock;\n")
    with open(SQL_PATH, 'w', encoding='utf-8') as f:
        f.writelines(lines)
    print('生成 SQL: %d 条 -> %s' % (len(rows), SQL_PATH), flush=True)

    # ---- docker 导入 ----
    try:
        subprocess.run(['docker', 'cp', SQL_PATH, 'mysql-db:/tmp/sync_stock_list.sql'], check=True)
        r = subprocess.run(['docker', 'exec', 'mysql-db', 'sh', '-c',
                            'mysql -utest -pwxx201233 --default-character-set=utf8mb4 ry-vue < /tmp/sync_stock_list.sql'],
                           capture_output=True, text=True)
        print('导入结果:', (r.stdout or '').strip() or r.stderr or 'ok', flush=True)
    except Exception as e:
        print('docker 导入失败（可手动执行 docker cp + exec）: %r' % e, flush=True)


if __name__ == '__main__':
    main()
