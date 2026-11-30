/*
  Saves fixtures/tradingview_chart.html again from the live page (kr.tradingview.com/chart, signed out, a 1280×900 window):
  the toolbars, the chart's canvases, the indicators dialog (its first 14 rows) and the interval menu (its first 22 rows), each
  element where it was drawn (data-box), what its style made of it (data-look, data-z) and the React handlers on it
  (data-react); class names, style sheets and icon drawings left out. tradingview.test.js reads it.
  Run: node fixtures/save_tradingview.js [out.html]   (HTTPS_PROXY is used when set)
*/
const { chromium } = require('playwright');
const fs = require('fs'), path = require('path');
const OUT = process.argv[2] || path.join(__dirname, 'tradingview_chart.html');
const CHART = 'https://kr.tradingview.com/chart/?symbol=BINANCE%3ASOXLUSDT.P&interval=240';

/** The element's copy with its drawn layout frozen into data attributes (runs in the page). */
function freeze({ src, keep }) {
  const root = eval(src)();
  if (!root) return '';
  const react = e => { const k = Object.keys(e).find(k => k.startsWith('__reactProps')); return k ? Object.keys(e[k]).filter(n => /^on(Click|MouseDown|MouseUp|PointerDown|PointerUp|KeyDown)$/.test(n) && e[k][n]).join(',') : ''; };
  const clone = root.cloneNode(true);
  const a = [root, ...root.querySelectorAll('*')], b = [clone, ...clone.querySelectorAll('*')];
  a.forEach((e, i) => {
    const c = b[i]; if (c.namespaceURI !== 'http://www.w3.org/1999/xhtml') return;
    const s = getComputedStyle(e), r = e.getBoundingClientRect();
    c.removeAttribute('class'); c.removeAttribute('style');
    if (s.display === 'none') { c.setAttribute('data-box', 'none'); return; }
    const pr = e === root ? { left: 0, top: 0 } : e.parentElement.getBoundingClientRect();
    const sx = e === root ? 0 : e.parentElement.scrollLeft, sy = e === root ? 0 : e.parentElement.scrollTop;
    c.setAttribute('data-box', [r.left - pr.left + sx, r.top - pr.top + sy, r.width, r.height].map(Math.round).join(' '));
    const look = [s.visibility === 'hidden' ? 'hidden' : '', /auto|scroll/.test(s.overflowY) ? 'scroll' : s.overflow === 'hidden' ? 'clip' : '',
      s.cursor === 'pointer' ? 'pointer' : '', s.opacity === '0' ? 'clear' : '', s.pointerEvents === 'none' ? 'through' : ''].filter(Boolean).join(' ');
    if (look) c.setAttribute('data-look', look);
    if (s.zIndex !== 'auto') c.setAttribute('data-z', s.zIndex);
    const h = react(e); if (h) c.setAttribute('data-react', h);
  });
  for (const svg of clone.querySelectorAll('svg')) svg.innerHTML = '';
  if (keep) [...clone.querySelectorAll('[data-role="list-item"],[data-role="menuitem"]')].slice(keep).forEach(r => r.remove());
  return clone.outerHTML;
}

(async () => {
  const proxy = process.env.HTTPS_PROXY || process.env.https_proxy;
  const browser = await chromium.launch(proxy ? { proxy: { server: proxy } } : {});
  const page = await (await browser.newContext({ viewport: { width: 1280, height: 900 }, locale: 'ko-KR' })).newPage();
  await page.goto(CHART, { waitUntil: 'domcontentloaded', timeout: 60000 });
  await page.waitForTimeout(10000);
  await page.keyboard.press('Escape'); await page.waitForTimeout(500);
  await page.evaluate(() => { const b = [...document.querySelectorAll('button')].find(b => b.innerText.trim() === '알겠습니다'); if (b) b.click(); });
  const save = (find, keep) => page.evaluate(freeze, { src: find.toString(), keep });
  const parts = {};
  parts.top = await save(() => document.querySelector('.layout__area--top'));
  parts.left = await save(() => document.querySelector('.layout__area--left'));
  parts.right = await save(() => document.querySelector('[data-name="right-toolbar"]'));
  parts.chart = await save(() => document.querySelector('.chart-gui-wrapper'));
  await page.click('#header-toolbar-indicators'); await page.waitForTimeout(1500);
  // A layer is saved whole, from the overlap manager's child that holds it.
  parts.dialog = await save(() => { let n = document.querySelector('[data-name="indicators-dialog"]'); while (n && n.parentElement && n.parentElement.id !== 'overlap-manager-root') n = n.parentElement; return n; }, 14);
  await page.keyboard.press('Escape'); await page.waitForTimeout(600);
  await page.click('#header-toolbar-intervals button'); await page.waitForTimeout(1200);
  parts.intervals = await save(() => { let n = document.querySelector('[role="treegrid"]'); while (n && n.parentElement && n.parentElement.id !== 'overlap-manager-root') n = n.parentElement; return n; }, 22);
  await browser.close();
  const head = fs.existsSync(OUT) ? fs.readFileSync(OUT, 'utf8').split('<template')[0] : '';
  fs.writeFileSync(OUT, head + Object.entries(parts).map(([name, html]) => '<template data-part="' + name + '">' + html + '</template>\n').join(''));
  console.log(Object.fromEntries(Object.entries(parts).map(([k, v]) => [k, v.length])));
})().catch(e => { console.error(e); process.exit(1); });
