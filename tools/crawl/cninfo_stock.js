const crypto = require('crypto');

function mcode() {
  const ts = Math.floor(Date.now() / 1000).toString();
  const key = Buffer.from('1234567887654321', 'utf8');
  const iv = Buffer.from('1234567887654321', 'utf8');
  const cipher = crypto.createCipheriv('aes-128-cbc', key, iv);
  let enc = cipher.update(ts, 'utf8', 'base64');
  enc += cipher.final('base64');
  return enc;
}

const H = {
  'Accept-Enckey': mcode(),
  'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36',
  'Referer': 'https://webapi.cninfo.com.cn/',
  'Origin': 'https://webapi.cninfo.com.cn',
  'X-Requested-With': 'XMLHttpRequest'
};

async function main() {
  const url = 'https://webapi.cninfo.com.cn/api/stock/p_stock2110?scode=000001&sdate=2020-01-01&edate=2026-12-12';
  const r = await fetch(url, { method: 'POST', headers: H });
  const j = await r.json();
  console.log('status', r.status, 'resultcode', j.resultcode);
  const recs = j.records || [];
  console.log('records:', recs.length);
  console.log(JSON.stringify(recs, null, 1));
}
main().catch(e => console.error(e));
