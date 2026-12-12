const { chromium } = require('playwright');
const fs = require('fs');

const OUT = 'C:\\Users\\wxx13\\IdeaProjects\\RuoYi-Vue\\tools\\industry_em.csv';

async function main() {
  const browser = await chromium.launch({
    channel: 'msedge',
    headless: true,
    args: ['--disable-blink-features=AutomationControlled', '--no-sandbox']
  });
  const context = await browser.newContext({
    userAgent: 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36 Edg/120.0.0.0'
  });
  const page = await context.newPage();

  async function fetchJson(url) {
    try {
      const response = await page.goto(url, { waitUntil: 'domcontentloaded', timeout: 30000 });
      const text = await response.text();
      return JSON.parse(text);
    } catch (e) {
      console.log('  fetch error:', e.message);
      return null;
    }
  }

  // 1. 东财行业板块列表
  const listUrl = 'https://push2.eastmoney.com/api/qt/clist/get?pn=1&pz=200&po=1&np=1&fltt=2&invt=2&fid=f3&fs=m:90+t:2&fields=f12,f14';
  const listJson = await fetchJson(listUrl);
  if (!listJson || !listJson.data || !listJson.data.diff) {
    console.log('东财行业列表失败:', JSON.stringify(listJson).slice(0, 300));
    await browser.close();
    process.exit(1);
  }
  const industries = listJson.data.diff || [];
  console.log('行业数:', industries.length, JSON.stringify(industries.slice(0, 5)));

  // 2. 逐行业成分股
  const map = {};
  let done = 0;
  for (const ind of industries) {
    const bk = ind.f12;
    const name = ind.f14;
    const compUrl = 'https://push2.eastmoney.com/api/qt/clist/get?pn=1&pz=1000&po=1&np=1&fltt=2&invt=2&fid=f3&fs=b:' + bk + '&fields=f12,f14';
    const compJson = await fetchJson(compUrl);
    const comps = compJson && compJson.data && compJson.data.diff ? compJson.data.diff : [];
    for (const c of comps) {
      if (c.f12) map[c.f12] = name;
    }
    done++;
    if (done % 10 === 0) console.log('  progress', done + '/' + industries.length, 'stocks', Object.keys(map).length);
  }

  // 3. 输出
  let csv = 'stock_code,industry\n';
  for (const code of Object.keys(map).sort()) {
    csv += code + ',' + map[code] + '\n';
  }
  fs.writeFileSync(OUT, csv, 'utf-8');
  console.log('TOTAL stocks:', Object.keys(map).length, '->', OUT);
  await browser.close();
}

main().catch(e => { console.error(e); process.exit(1); });
