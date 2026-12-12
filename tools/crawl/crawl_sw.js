const crypto = require('crypto');
const fs = require('fs');

const CODES = fs.readFileSync('C:\\Users\\wxx13\\IdeaProjects\\RuoYi-Vue\\tools\\crawl\\codes.txt', 'utf8')
  .split(/\r?\n/).map(s => s.trim()).filter(s => /^\d{6}$/.test(s));
const OUT = 'C:\\Users\\wxx13\\IdeaProjects\\RuoYi-Vue\\tools\\industry_sw.csv';

function mcode() {
  const ts = Math.floor(Date.now() / 1000).toString();
  const key = Buffer.from('1234567887654321', 'utf8');
  const iv = Buffer.from('1234567887654321', 'utf8');
  const cipher = crypto.createCipheriv('aes-128-cbc', key, iv);
  return cipher.update(ts, 'utf8', 'base64') + cipher.final('base64');
}

async function fetchStock(code) {
  const url = 'https://webapi.cninfo.com.cn/api/stock/p_stock2110?scode=' + code + '&sdate=2019-01-01&edate=2026-12-31';
  const r = await fetch(url, {
    method: 'POST',
    headers: {
      'Accept-Enckey': mcode(),
      'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36',
      'Referer': 'https://webapi.cninfo.com.cn/',
      'Origin': 'https://webapi.cninfo.com.cn',
      'X-Requested-With': 'XMLHttpRequest'
    }
  });
  const j = await r.json();
  const recs = j.records || [];
  // 找申万标准 (F001V=008003)，取最新一条（数组按时间升序，取最后）
  let sw = null;
  for (const rec of recs) {
    if (rec.F001V === '008003') sw = rec;
  }
  return sw ? sw.F004V : null;
}

async function main() {
  const map = {};
  let done = 0, hit = 0;
  const CONCURRENCY = 10;

  async function worker() {
    while (true) {
      const code = CODES[done++];
      if (code === undefined) return;
      try {
        const ind = await fetchStock(code);
        if (ind) { map[code] = ind; hit++; }
      } catch (e) {
        // 忽略单只失败
      }
      if (done % 200 === 0) console.log('  progress', done + '/' + CODES.length, 'hit', hit);
    }
  }

  await Promise.all(Array.from({ length: CONCURRENCY }, () => worker()));

  let csv = 'stock_code,industry\n';
  for (const code of Object.keys(map).sort()) csv += code + ',' + map[code] + '\n';
  fs.writeFileSync(OUT, csv, 'utf-8');
  console.log('DONE: total', CODES.length, 'hit', hit, '->', OUT);
}
main().catch(e => { console.error(e); process.exit(1); });
