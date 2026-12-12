# -*- coding: utf-8 -*-
"""
周度同步流水线（每周五）：
  1. 同步股票列表（深交所+上交所，新增上市股票）
  2. 导出全部股票代码
  3. 刷新申万一级行业（巨潮接口）
  4. 生成申万导入 SQL
  5. docker 导入申万行业
"""
import subprocess
import sys
import io

sys.stdout = io.TextIOWrapper(sys.stdout.buffer, encoding='utf-8')

PY = r'C:\Users\wxx13\.dsh\dsh-runtimes\dsh-primary-runtime\dependencies\python\python.exe'
NODE = r'C:\Users\wxx13\.dsh\dsh-runtimes\dsh-primary-runtime\dependencies\node\bin\node.exe'
BASE = r'C:\Users\wxx13\IdeaProjects\RuoYi-Vue'


def run(cmd):
    print('>>>', ' '.join(cmd), flush=True)
    subprocess.run(cmd, check=False)


def main():
    # 1. 同步股票列表（新增上市股票）
    run([PY, BASE + r'\tools\sync_stock_list_exchange.py'])

    # 2. 导出全部股票代码（容器内重定向，避免管道捕获）
    query = 'select stock_code from stock order by stock_code;'
    run(['docker', 'exec', 'mysql-db', 'sh', '-c',
         'mysql -utest -pwxx201233 --default-character-set=utf8mb4 ry-vue -N -e "%s" > /tmp/codes.txt' % query])
    run(['docker', 'cp', 'mysql-db:/tmp/codes.txt', BASE + r'\tools\crawl\codes.txt'])

    # 3. 刷新申万一级行业
    run([NODE, BASE + r'\tools\crawl\crawl_sw.js'])

    # 4. 生成申万导入 SQL（先清空沪深再写申万，不保留证监会门类）
    run([PY, BASE + r'\tools\gen_sw_sql2.py'])

    # 5. docker 导入
    run(['docker', 'cp', BASE + r'\sql\import_industry_sw.sql', 'mysql-db:/tmp/import_sw.sql'])
    run(['docker', 'exec', 'mysql-db', 'sh', '-c',
         'mysql -utest -pwxx201233 --default-character-set=utf8mb4 ry-vue < /tmp/import_sw.sql'])

    print('=== weekly sync done ===', flush=True)


if __name__ == '__main__':
    main()
