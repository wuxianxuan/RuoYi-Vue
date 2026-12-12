# -*- coding: utf-8 -*-
"""akshare 探测：申万行业分类 via 巨潮 cninfo"""
import sys, io
sys.stdout = io.TextIOWrapper(sys.stdout.buffer, encoding='utf-8')

import akshare as ak

for sym in ["申银万国行业分类标准", "证监会行业分类标准"]:
    try:
        df = ak.stock_industry_change_cninfo(symbol=sym)
        print('=== symbol=%s ===' % sym)
        print('columns:', list(df.columns))
        print('shape:', df.shape)
        print(df.head(5).to_string())
        break
    except Exception as e:
        print('symbol=%s error: %r' % (sym, e))
