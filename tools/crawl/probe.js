const { chromium } = require('playwright');

async function main() {
  const browser = await chromium.launch({
    channel: 'msedge',
    headless: true,
    args: ['--disable-blink-features=AutomationControlled', '--no-sandbox']
  });
  const context = await browser.newContext({
    userAgent: 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36 Edg/120.0.0.0',
    viewport: { width: 1280, height: 800 }
  });
  await context.addInitScript(() => {
    Object.defineProperty(navigator, 'webdriver', { get: () => undefined });
    Object.defineProperty(navigator, 'languages', { get: () => ['zh-CN', 'zh', 'en'] });
    Object.defineProperty(navigator, 'plugins', { get: () => [1, 2, 3, 4, 5] });
  });
  const page = await context.newPage();

  // 1. 东财 push2（stealth）
  console.log('=== 东财 push2 stealth ===');
  try {
    const r = await page.goto('https://push2.eastmoney.com/api/qt/clist/get?pn=1&pz=20&po=1&np=1&fltt=2&invt=2&fid=f3&fs=m:90+t:2&fields=f12,f14', { waitUntil: 'domcontentloaded', timeout: 25000 });
    const txt = await r.text();
    console.log('  东财 status', r.status(), 'len', txt.length, 'head', txt.slice(0, 120));
  } catch (e) {
    console.log('  东财 error:', e.message.split('\n')[0]);
  }

  // 2. 同花顺行业页面
  console.log('=== 同花顺行业页面 ===');
  try {
    const r = await page.goto('http://q.10jqka.com.cn/thshy/', { waitUntil: 'domcontentloaded', timeout: 25000 });
    const html = await r.text();
    console.log('  同花顺 status', r.status(), 'len', html.length);
    const links = await page.$$eval('a[href*="thshy/detail/code"]', els => els.map(e => ({ href: e.href, text: (e.textContent || '').trim() })));
    console.log('  行业链接数:', links.length, JSON.stringify(links.slice(0, 5)));
  } catch (e) {
    console.log('  同花顺 error:', e.message.split('\n')[0]);
  }

  await browser.close();
}
main().catch(e => { console.error(e); process.exit(1); });
