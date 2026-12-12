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
  // 1. 申万行业分类列表 (p_public0002, indtype=008003)
  let url = 'https://webapi.cninfo.com.cn/api/stock/p_public0002?indcode=&indtype=008003&format=json';
  try {
    const r = await fetch(url, { headers: H });
    const j = await r.json();
    console.log('p_public0002 status', r.status, 'keys', Object.keys(j));
    const recs = j.records || [];
    console.log('records:', recs.length);
    if (recs.length) console.log('sample:', JSON.stringify(recs.slice(0, 5)));
  } catch (e) {
    console.log('p_public0002 error:', e.message);
  }

  // 2. 试探行业归属变动 (p_stock2110) 不带 scode 能否批量
  url = 'https://webapi.cninfo.com.cn/api/stock/p_stock2110?scode=&sdate=2026-01-01&edate=2026-12-12';
  try {
    const r = await fetch(url, { method: 'POST', headers: H });
    const j = await r.json();
    console.log('p_stock2110(no scode) status', r.status, JSON.stringify(j).slice(0, 300));
  } catch (e) {
    console.log('p_stock2110 error:', e.message);
  }
}
main();
