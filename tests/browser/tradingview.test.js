/*
  The AI 브라우저's page bridge (app/src/main/assets/browser/content.js) on TradingView's chart page (준: "트레이딩뷰
  조작실패": asked to set the chart up freely and analyse it, the AI could not add a moving average, and said it could not see
  the candles). The page is fixtures/tradingview_chart.html, a trimmed copy of kr.tradingview.com/chart's real DOM laid out as
  it was drawn, with React's click handlers given back the way React keeps them (__reactProps$…).
  Checked: the indicators dialog's rows and side categories (plain <div>s with a React onClick, no role, no tab stop) are listed
  and a click on a row reaches its handler; the interval menu (a role=treegrid drop-down at the end of the page) comes first
  as the open layer, its rows listed and pressed; the chart's canvas is listed as a drawing, the page says how much of it is
  drawn, and a click with x and y (a look picture's pixels) presses that point on the canvas, while a point over a button is
  left to that button's own ref. A row clicked on a signed-out chart adds nothing: TradingView floats its free-account box
  (data-dialog-name="gopro", a plain <div>, saved from the live page) over the indicators dialog, and that box comes first with
  its own buttons and words, so the AI says what blocked the step instead of clicking the same row again (준: the indicator it
  found could not be inserted). That a click on a row really adds the indicator is checked on the live page by
  tradingview_live.js (it needs the network, so npm test leaves it out).
  Run: node tradingview.test.js   (CONTENT_JS=<file> checks another copy of the bridge, an older one to see these fail)
*/
const { chromium } = require('playwright');
const fs = require('fs'), path = require('path');
const CONTENT = fs.readFileSync(process.env.CONTENT_JS || path.join(__dirname, '../../app/src/main/assets/browser/content.js'), 'utf8');
const FIXTURE = fs.readFileSync(path.join(__dirname, 'fixtures/tradingview_chart.html'), 'utf8');
let failures = 0;
const check = (yes, what) => { console.log((yes ? 'ok   ' : 'FAIL ') + what); if (!yes) failures++; };
const part = name => { const m = FIXTURE.match(new RegExp('<template data-part="' + name + '">([\\s\\S]*?)</template>')); if (!m) throw Error('no ' + name); return m[1]; };

/** The chart page with one layer open (the indicators dialog or the interval menu), laid out as saved, React's handlers back. */
const page = layer => '<!doctype html><html><head><meta charset="utf-8"><title>SOXLUSDT.P 38.90 ▲ +1.04%</title><style>'
  + 'body{margin:0;font:13px sans-serif;width:1280px;height:900px;overflow:hidden;position:relative}[data-box]{position:absolute;margin:0;box-sizing:border-box;white-space:nowrap}'
  + '</style></head><body><div id="layout">' + part('top') + part('left') + part('right') + part('chart') + '</div><div id="overlap-manager-root">' + [].concat(layer).map(part).join('') + '</div>'
  + '<script>(' + (() => {
    for (const e of document.querySelectorAll('[data-box]')) {
      const box = e.dataset.box; if (box === 'none') { e.style.display = 'none'; continue; }
      const [l, t, w, h] = box.split(' '); Object.assign(e.style, { left: l + 'px', top: t + 'px', width: w + 'px', height: h + 'px' });
      const look = e.dataset.look || '';
      if (/hidden/.test(look)) e.style.visibility = 'hidden';
      if (/scroll/.test(look)) e.style.overflow = 'auto'; else if (/clip/.test(look)) e.style.overflow = 'hidden';
      if (/pointer/.test(look)) e.style.cursor = 'pointer';
      if (/clear/.test(look)) e.style.opacity = '0';
      e.style.pointerEvents = /through/.test(look) ? 'none' : 'auto';
      if (e.dataset.z) e.style.zIndex = e.dataset.z;
    }
    // React keeps an element's props on it (__reactProps$<id>) and runs them from one listener at the root.
    window.__handled = []; window.__points = [];
    const KEY = '__reactProps$fixture';
    for (const e of document.querySelectorAll('[data-react]')) {
      const props = {};
      for (const name of e.dataset.react.split(',')) props[name] = () => window.__handled.push([name, e.dataset.title || e.getAttribute('aria-label') || e.innerText.trim()]);
      e[KEY] = props; e.removeAttribute('data-react');
    }
    document.addEventListener('click', ev => { for (let n = ev.target; n; n = n.parentElement) if (n[KEY] && n[KEY].onClick) n[KEY].onClick(ev); });
    // The chart's top canvas: TradingView's own listeners take the pointer there (a drawing tool's points).
    const canvas = document.querySelector('canvas[data-qa-id="pane-top-canvas"]');
    for (const type of ['pointerdown', 'mousedown', 'mouseup', 'click']) canvas.addEventListener(type, e => window.__points.push([type, Math.round(e.clientX), Math.round(e.clientY)]));
  }).toString() + ')()</script></body></html>';

async function open(browser, layer) {
  const p = await browser.newPage({ viewport: { width: 1280, height: 900 } });
  p.on('pageerror', e => console.log('page error: ' + e.message));
  await p.route('**/*', route => route.request().url() === 'https://kr.tradingview.com/chart/' ? route.fulfill({ status: 200, contentType: 'text/html; charset=utf-8', body: page(layer) }) : route.fulfill({ status: 404, body: '' }));
  await p.goto('https://kr.tradingview.com/chart/');
  await p.evaluate(() => {
    window.__said = []; window.__listeners = [];
    const port = { postMessage: m => window.__said.push(m), onMessage: { addListener: f => window.__listeners.push(f) }, onDisconnect: { addListener() {} } };
    window.browser = { runtime: { connectNative: () => port } };
  });
  await p.addScriptTag({ content: CONTENT });
  return p;
}
let asked = 0;
async function ask(p, args) {
  const id = ++asked;
  return p.evaluate(async ({ id, args }) => {
    for (const f of window.__listeners) f({ id, args });
    for (let i = 0; i < 100; i++) {
      const m = window.__said.find(x => x.id === id && x.result);
      if (m) return m.result;
      await new Promise(r => setTimeout(r, 50));
    }
    return { timeout: true };
  }, { id, args });
}
const find = (read, label) => (read.elements || []).find(e => e.label === label);

(async () => {
  setTimeout(() => { console.log('FAIL the run did not finish in 120 s'); process.exit(1); }, 120000).unref();
  const browser = await chromium.launch(process.env.CHROME ? { executablePath: process.env.CHROME } : {});

  // The indicators dialog: its rows and side categories are what the AI presses to add an indicator.
  {
    const p = await open(browser, 'dialog');
    const read = await ask(p, { action: 'read' });
    const row = find(read, 'Accumulation/distribution'), side = find(read, '기술적 지표');
    check(!!row && row.in_dialog, 'indicators dialog: a row (a <div> with a React onClick) is listed in the dialog: ' + JSON.stringify(row));
    check(['24-hour volume', 'Advance-decline line', 'Awesome oscillator'].every(name => find(read, name)), 'indicators dialog: every row kept in the copy is listed');
    check(!!side && side.in_dialog && !!find(read, '펀더멘탈'), 'indicators dialog: the side categories are listed: ' + JSON.stringify(side));
    check(!!find(read, '찾기') && find(read, '찾기').editable && !!find(read, '메뉴 닫기'), 'indicators dialog: its search box and its close button are there as before');
    const first = (read.elements || []).findIndex(e => !e.in_dialog);
    check(first > 0 && (read.elements || []).slice(0, first).every(e => e.in_dialog), 'indicators dialog: the dialog\'s controls come first');
    check(!(read.elements || []).some(e => e.in_dialog && /즐겨찾기에 넣기|설명 보기/.test(e.label)), 'indicators dialog: a row\'s own icons are not listed apart from the row');
    if (row) {
      const done = await ask(p, { action: 'click', document: read.document, ref: row.ref });
      const handled = await p.evaluate(() => window.__handled);
      check(done.ok && done.action_accepted, 'indicators dialog: the click on the row is accepted: ' + JSON.stringify({ ok: done.ok, error: done.error }));
      check(handled.some(([name, what]) => name === 'onClick' && what === 'Accumulation/distribution'), 'indicators dialog: the click reaches the row\'s own handler (the indicator is added): ' + JSON.stringify(handled));
    } else check(false, 'indicators dialog: no row to click');
    await p.close();
  }

  // A signed-out chart answers the row's click with its free-account box over the indicators dialog: the box is the top layer.
  {
    const p = await open(browser, ['dialog', 'gopro']);
    const read = await ask(p, { action: 'read' });
    const join = find(read, '무료 회원 가입'), close = find(read, '닫기');
    check(!!join && join.in_dialog && !!close && close.in_dialog, 'free-account box: its buttons (무료 회원 가입, 닫기) are listed as the open layer\'s: ' + JSON.stringify({ join, close }));
    const first = (read.elements || []).findIndex(e => !e.in_dialog);
    check(first > 0 && (read.elements || []).slice(0, first).every(e => !/Accumulation|Advance|Awesome|메뉴 닫기/.test(e.label)), 'free-account box: it comes first, before the indicators dialog under it: '
      + JSON.stringify((read.elements || []).slice(0, 6).map(e => e.label)));
    check(/무료 계정이 필요합니다/.test(read.text || ''), 'free-account box: its words (an account is needed) are in the read');
    check(!!find(read, 'Accumulation/distribution') && !find(read, 'Accumulation/distribution').in_dialog, 'free-account box: the dialog\'s rows under it are still listed, not as the open layer\'s');
    if (close) {
      await ask(p, { action: 'click', document: read.document, ref: close.ref });
      check((await p.evaluate(() => window.__handled)).some(([name, what]) => name === 'onClick' && what === '닫기'), 'free-account box: its close button is pressed');
    }
    await p.close();
  }

  // The interval menu: a drop-down at the end of the page, after more than a hundred toolbar controls.
  {
    const p = await open(browser, 'intervals');
    const read = await ask(p, { action: 'read' });
    const minutes = find(read, '15 분');
    check(!!minutes && minutes.in_dialog, 'interval menu: a row ("15 분", a role=row <div>) is listed as part of the open menu: ' + JSON.stringify(minutes));
    check((read.elements || [])[0] && (read.elements || [])[0].in_dialog, 'interval menu: the open menu\'s controls come first');
    const at = (read.elements || []).findIndex(e => e.label === '1 분');
    check(at >= 0 && read.elements[at + 1] && read.elements[at + 1].label === '즐겨찾기에 넣기', 'interval menu: a row\'s own ☆ comes right after its row');
    if (minutes) {
      await ask(p, { action: 'click', document: read.document, ref: minutes.ref });
      const handled = await p.evaluate(() => window.__handled);
      check(handled.some(([name, what]) => name === 'onClick' && what === '15 분'), 'interval menu: the click reaches the row\'s handler: ' + JSON.stringify(handled));
    } else check(false, 'interval menu: no row to click');
    await p.close();
  }

  // The chart itself is a canvas: listed as a drawing, said to be most of the page, and pressed at a point of a look picture.
  {
    const p = await open(browser, 'dialog');
    await p.evaluate(() => { document.getElementById('overlap-manager-root').innerHTML = ''; });
    const read = await ask(p, { action: 'read' });
    const chart = (read.elements || []).find(e => e.tag === 'canvas');
    check(!!chart && chart.drawing && /차트/.test(chart.label), 'chart: its canvas is listed as a drawing with its name: ' + JSON.stringify(chart));
    check(read.drawn && read.drawn.share >= 0.25 && /look/.test(read.drawn.note || ''), 'chart: the page says most of it is drawn and how to see it: ' + JSON.stringify(read.drawn));
    check(read.viewport && read.viewport.width === 1280 && read.viewport.height === 900, 'chart: the page says its viewport: ' + JSON.stringify(read.viewport));
    if (chart) {
      // A look picture twice the CSS size (a phone at 2x): its (900, 800) is the page's (450, 400), inside the chart.
      const done = await ask(p, { action: 'click', document: read.document, ref: chart.ref, x: 900, y: 800, picture_width: 2560, picture_height: 1800 });
      const points = await p.evaluate(() => window.__points);
      check(done.ok && done.point && done.point.x === 450 && done.point.y === 400, 'chart: the point click lands at the picture\'s point in page pixels: ' + JSON.stringify({ ok: done.ok, point: done.point, error: done.error }));
      check(['pointerdown', 'mousedown', 'mouseup', 'click'].every(type => points.some(([t, x, y]) => t === type && x === 450 && y === 400)),
        'chart: the canvas hears a finger\'s press there (pointerdown, mousedown, mouseup, click): ' + JSON.stringify(points));
      // The legend's symbol button is drawn over the chart's top left: a point there is that button's, pressed by its ref.
      let fresh = await ask(p, { action: 'read' });
      const legend = await ask(p, { action: 'click', document: fresh.document, ref: (fresh.elements || []).find(e => e.tag === 'canvas').ref, x: 200, y: 115, picture_width: 2560, picture_height: 1800 });
      check(!legend.ok && /종목바꾸기/.test(legend.error || '') && !(await p.evaluate(() => window.__points.length > 4)), 'chart: a point over a button on the chart is not pressed through the canvas; the button is named: ' + JSON.stringify(legend.error));
      fresh = await ask(p, { action: 'read' });
      const outside = await ask(p, { action: 'click', document: fresh.document, ref: (fresh.elements || []).find(e => e.tag === 'canvas').ref, x: 2500, y: 60, picture_width: 2560, picture_height: 1800 });
      check(!outside.ok && /밖/.test(outside.error || ''), 'chart: a point outside the canvas is refused: ' + JSON.stringify(outside.error));
      fresh = await ask(p, { action: 'read' });
      const unseen = await ask(p, { action: 'click', document: fresh.document, ref: (fresh.elements || []).find(e => e.tag === 'canvas').ref, x: 900, y: 800 });
      check(!unseen.ok && /look/.test(unseen.error || ''), 'chart: a point with no look picture to place it is refused: ' + JSON.stringify(unseen.error));
    } else check(false, 'chart: no canvas to press');
    // A look paints over only what the words hide (sign-in, code, card fields): nothing on the chart page.
    const looked = await ask(p, { action: 'read', masks: true });
    check(looked.masks && looked.masks.width === 1280 && Array.isArray(looked.masks.boxes) && looked.masks.boxes.length === 0, 'chart: a look covers nothing of it: ' + JSON.stringify(looked.masks));
    await p.close();
  }

  await browser.close();
  console.log(failures ? failures + ' check(s) failed' : 'TradingView checks passed');
  process.exit(failures ? 1 : 0);
})().catch(e => { console.error(e); process.exit(1); });
