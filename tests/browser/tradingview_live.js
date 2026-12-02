/*
  The indicator step on the live TradingView site, through the AI 브라우저's page bridge (app/src/main/assets/browser/content.js)
  driven as BrowserEngine drives it (준: the AI found the indicator in the search but clicking it never inserted it).
  Both run in a desktop window and, with PHONE=1, as a phone (the AI 브라우저's mobile mode).
  1. kr.tradingview.com/chart, signed out: 지표 → type "Moving Average" → the result rows are listed in the dialog → a click on
     one is accepted → TradingView adds nothing to a signed-out chart and floats its free-account box (무료 회원 가입) over the
     dialog: the next read puts that box first with its words, so the AI can say what blocked it → the box closes.
  2. TradingView's widget chart (s.tradingview.com/widgetembed, no account needed): 인디케이터 → type "Moving Average" → a row
     is listed → a click on it adds the indicator: its name shows in the chart's legend and in the AI's read → 메뉴 닫기
     closes the dialog.
  It needs the network (HTTPS_PROXY is used when set), so npm test leaves it out: run it by hand after changing content.js.
  Run: node tradingview_live.js   (PHONE=1 as a phone; CONTENT_JS=<file> checks another copy of the bridge)
*/
const { chromium } = require('playwright');
const fs = require('fs'), path = require('path');
const CONTENT = fs.readFileSync(process.env.CONTENT_JS || path.join(__dirname, '../../app/src/main/assets/browser/content.js'), 'utf8');
let failures = 0;
const check = (yes, what) => { console.log((yes ? 'ok   ' : 'FAIL ') + what); if (!yes) failures++; };
const SYMBOL = 'BINANCE%3ASOXLUSDT.P';

async function open(browser, url) {
  const window = process.env.PHONE ? require('playwright').devices['Pixel 7'] : { viewport: { width: 1280, height: 900 } };
  const p = await (await browser.newContext({ ...window, locale: 'ko-KR', bypassCSP: true })).newPage();
  await p.goto(url, { waitUntil: 'domcontentloaded', timeout: 60000 });
  await p.waitForTimeout(10000);
  // The cookie notice and the first-visit tips.
  await p.keyboard.press('Escape'); await p.waitForTimeout(400);
  await p.evaluate(() => { const b = [...document.querySelectorAll('button')].find(b => b.innerText.trim() === '알겠습니다'); if (b) b.click(); });
  await p.evaluate(() => {
    window.__said = []; window.__listeners = [];
    const port = { postMessage: m => window.__said.push(m), onMessage: { addListener: f => window.__listeners.push(f) }, onDisconnect: { addListener() {} } };
    window.browser = { runtime: { connectNative: () => port } };
  });
  await p.addScriptTag({ content: CONTENT });
  let id = 0;
  p.ask = args => p.evaluate(async ({ id, args }) => {
    for (const f of window.__listeners) f({ id, args });
    for (let i = 0; i < 200; i++) { const m = window.__said.find(x => x.id === id && x.result); if (m) return m.result; await new Promise(r => setTimeout(r, 50)); }
    return { timeout: true };
  }, { id: ++id, args });
  // The chart's legend: the titles drawn at the top left of each pane (the price, 볼륨, then each indicator added).
  p.legend = () => p.evaluate(() => [...document.querySelectorAll('[data-qa-id*="legend" i] [class*="title" i], [data-name*="legend" i] [class*="title" i]')]
    .map(e => e.innerText.trim()).filter(t => t && t.length < 60 && !/\n/.test(t)).filter((t, i, a) => a.indexOf(t) === i));
  return p;
}
/** 지표 (or 인디케이터) → its search box → the words typed: the read that follows, with the dialog's rows. */
async function search(p, button, words, where) {
  let read = await p.ask({ action: 'read' });
  const open = (read.elements || []).find(e => button.test(e.label));
  check(!!open, where + ': the indicators button is listed: ' + (open && open.label));
  if (!open) return null;
  await p.ask({ action: 'click', document: read.document, ref: open.ref });
  // The phone layout slides its sheet in: read again until its search box is there, as the AI's next read would.
  let box = null;
  for (let i = 0; i < 10 && !box; i++) { await p.waitForTimeout(700); read = await p.ask({ action: 'read' }); box = (read.elements || []).find(e => e.in_dialog && e.editable); }
  check(!!box, where + ': the dialog\'s search box is listed: ' + (box && box.label));
  if (!box) return null;
  const typed = await p.ask({ action: 'type', document: read.document, ref: box.ref, text: words });
  check(typed.ok && typed.input_verified, where + ': "' + words + '" is typed into it ' + JSON.stringify({ ok: typed.ok, error: typed.error }));
  await p.waitForTimeout(1500);
  return p.ask({ action: 'read' });
}

(async () => {
  setTimeout(() => { console.log('FAIL the run did not finish in 240 s'); process.exit(1); }, 240000).unref();
  const proxy = process.env.HTTPS_PROXY || process.env.https_proxy;
  const browser = await chromium.launch(proxy ? { proxy: { server: proxy } } : {});

  {
    const where = 'chart (signed out)';
    const p = await open(browser, 'https://kr.tradingview.com/chart/?symbol=' + SYMBOL + '&interval=240');
    const before = await p.legend();
    const read = await search(p, /^지표/, 'Moving Average', where);
    const row = read && (read.elements || []).find(e => e.in_dialog && /^Simple moving average$/i.test(e.label));
    check(!!row, where + ': the found row is listed in the dialog: ' + JSON.stringify(read && (read.elements || []).filter(e => e.in_dialog).slice(0, 16).map(e => e.label)));
    if (row) {
      const done = await p.ask({ action: 'click', document: read.document, ref: row.ref });
      check(done.ok && done.action_accepted, where + ': the click on it is accepted');
      await p.waitForTimeout(2500);
      const after = await p.ask({ action: 'read' });
      const first = (after.elements || [])[0], join = (after.elements || []).find(e => e.label === '무료 회원 가입');
      const added = (await p.legend()).filter(t => !before.includes(t));
      if (added.length) check(true, where + ': the indicator was added (signed in?): ' + JSON.stringify(added));
      else {
        check(!!join && join.in_dialog && first && first.in_dialog && first.label !== '메뉴 닫기', where + ': nothing added; the free-account box comes first: ' + JSON.stringify((after.elements || []).slice(0, 5).map(e => e.label)));
        check(/무료 계정이 필요/.test(after.text || ''), where + ': its words (an account is needed) are in the read');
        const close = (after.elements || []).find(e => e.in_dialog && e.label === '닫기');
        if (close) { await p.ask({ action: 'click', document: after.document, ref: close.ref }); await p.waitForTimeout(800); }
        check(!(await p.evaluate(() => !!document.querySelector('[data-dialog-name="gopro"]'))), where + ': the box is closed by its own 닫기');
      }
    }
    await p.context().close();
  }

  {
    const where = 'widget chart';
    const p = await open(browser, 'https://s.tradingview.com/widgetembed/?symbol=' + SYMBOL + '&interval=240&locale=kr');
    const before = await p.legend();
    const read = await search(p, /^인디케이터|^지표/, 'Moving Average', where);
    const row = read && (read.elements || []).find(e => e.in_dialog && /^Moving average crossover$/i.test(e.label));
    check(!!row, where + ': the found row is listed in the dialog: ' + JSON.stringify(read && (read.elements || []).filter(e => e.in_dialog).slice(0, 8).map(e => e.label)));
    if (row) {
      const done = await p.ask({ action: 'click', document: read.document, ref: row.ref });
      check(done.ok && done.action_accepted, where + ': the click on it is accepted');
      await p.waitForTimeout(2500);
      const added = (await p.legend()).filter(t => !before.includes(t));
      check(added.includes('Moving average crossover'), where + ': the indicator is inserted: the chart\'s legend shows it ' + JSON.stringify(added));
      const after = await p.ask({ action: 'read' });
      check((after.text || '').includes('Moving average crossover'), where + ': and the AI\'s next read has it');
      const close = (after.elements || []).find(e => e.in_dialog && e.label === '메뉴 닫기');
      if (close) { await p.ask({ action: 'click', document: after.document, ref: close.ref }); await p.waitForTimeout(800); }
      check(!!close && !(await p.evaluate(() => !!document.querySelector('[data-name="indicators-dialog"]'))), where + ': 메뉴 닫기 closes the dialog');
      check((await p.legend()).includes('Moving average crossover'), where + ': the indicator stays on the chart');
    }
    await p.context().close();
  }

  await browser.close();
  console.log(failures ? failures + ' check(s) failed' : 'TradingView live checks passed');
  process.exit(failures ? 1 : 0);
})().catch(e => { console.error(e); process.exit(1); });
