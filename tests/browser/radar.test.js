/*
  메타 레이더's screen (app/src/main/assets/radar/radar.html) as MetaRadarActivity serves it: the page at https://radar.gyeot.invalid/,
  each /api/<what> answered from build/radar-sample (tools/MetaRadarSample writes it from the radar's fixtures; tools/build.py runs it
  before these checks), a stub RadarApp bridge that records what the page asks.
  Checked at a phone's width (412) and an open fold's (841): every tab draws without an error and without a sideways scroll, the
  bar (34px pills, 32px chips), an empty radar's 시작, the provisional banner in a session, a theme's detail (scores with their coverage,
  members with roles, the catalysts with how verified, links opened through the app), the rotation map's RRG note, the backtest's
  biases, the settings saved through the bridge, and that a name from the data is shown as text, never parsed as HTML.
  Run: node radar.test.js   (RADAR_SHOTS=<dir> saves a picture of each tab; RADAR_SAMPLE=<dir> reads another sample)
*/
const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');

const PAGE = path.join(__dirname, '../../app/src/main/assets/radar/radar.html');
const SAMPLE = process.env.RADAR_SAMPLE || path.join(__dirname, '../../build/radar-sample');
const BASE = 'https://radar.gyeot.invalid/';
const shots = process.env.RADAR_SHOTS;
let failures = 0;
const check = (yes, what) => { console.log((yes ? 'ok   ' : 'FAIL ') + what); if (!yes) failures++; };

if (!fs.existsSync(path.join(SAMPLE, 'overview.json'))) {
  // The APK workflow runs these checks before tools/build.py; the PR workflow runs them after it, with the sample.
  console.log('skip radar.test.js: no ' + SAMPLE + ' (python3 tools/build.py --test-only writes it)');
  process.exit(process.env.RADAR_REQUIRED ? 1 : 0);
}
const read = name => JSON.parse(fs.readFileSync(path.join(SAMPLE, name + '.json'), 'utf8'));

// The page alone: nothing it shows is put in as HTML.
{
  const html = fs.readFileSync(PAGE, 'utf8');
  check(!/innerHTML|outerHTML|insertAdjacentHTML|document\.write/.test(html), 'page: no HTML parsing of data (no innerHTML)');
  check(!/<script[^>]+src=|<link[^>]+href=|@import|https?:\/\/(?!radar\.gyeot\.invalid)[a-z0-9.-]+\/[^'"\s]*\.(js|css)/i.test(html), 'page: no outside scripts or styles');
  check(html.includes('/*APP_COLORS*/'), 'page: the app puts its colors in');
  check(/RRG에서 착안/.test(html) || /RRG/.test(read('overview').rotation_note || ''), 'rotation: said to be RRG-inspired, not a standard RRG');
}

async function open(browser, width, height, answers) {
  const page = await browser.newPage({ viewport: { width, height }, deviceScaleFactor: shots ? 2 : 1 });
  const errors = [];
  page.on('pageerror', e => errors.push(String(e)));
  page.on('console', m => { if (m.type() === 'error') errors.push(m.text()); });
  await page.route('**/*', route => {
    const u = new URL(route.request().url());
    if (u.origin + '/' !== BASE) return route.abort();
    if (u.pathname === '/') return route.fulfill({ status: 200, contentType: 'text/html', body: fs.readFileSync(PAGE, 'utf8') });
    if (u.pathname.startsWith('/api/')) {
      const what = u.pathname.slice(5);
      let body;
      if (answers && answers[what]) body = answers[what](u);
      else if (what === 'detail') { const f = path.join(SAMPLE, 'detail', (u.searchParams.get('id') || '') + '.json'); body = fs.existsSync(f) ? JSON.parse(fs.readFileSync(f, 'utf8')) : { error: '테마를 찾지 못했어요.' }; }
      else if (what === 'settings') body = Object.assign(read('settings'), { engines: [{ engine: 'chatgpt', label: 'ChatGPT · GPT', web: true, x: false, paid: false },
        { engine: 'groq', label: 'Groq · GPT OSS 120B', web: false, x: false, paid: false }, { engine: 'gemini', label: 'Gemini · 3.5 Flash', web: true, x: false, paid: true }] });
      else body = read(what);
      return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(body) });
    }
    return route.fulfill({ status: 404, body: '' });
  });
  // The app's bridge (MetaRadarActivity.Bridge): what the page asked, in order.
  await page.addInitScript(() => {
    window.__asked = [];
    const said = (name, ...args) => { window.__asked.push([name, ...args]); };
    window.RadarApp = {
      refresh: () => { said('refresh'); return ''; }, stop: () => said('stop'),
      saveSettings: j => { said('saveSettings', JSON.parse(j)); return j; },
      setStatus: (id, st) => { said('setStatus', id, st); return ''; },
      addTheme: (n, k, sy) => { said('addTheme', n, k, sy); return 'ok:user_theme'; },
      research: (id, role) => { said('research', id, role); return ''; },
      open: u => said('open', u), back: () => said('back'),
      pickModel: (role, x, y, w, h) => said('pickModel', role, x, y, w, h),
    };
  });
  await page.goto(BASE);
  await page.waitForSelector('#main .card');
  return { page, errors };
}
const asked = page => page.evaluate(() => window.__asked.splice(0));
const sideways = page => page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);

(async () => {
  const browser = await chromium.launch(process.env.CHROME ? { executablePath: process.env.CHROME } : {});
  const tabs = await (async () => { const { page } = await open(browser, 412, 860); const t = await page.$$eval('#tabs .chip', b => b.map(x => x.textContent)); await page.close(); return t; })();
  check(tabs.join(',') === '개요,히트맵,순환,신규,그래프,스캐너,AI 데스크,저널,백테스트,설정', 'tabs: ' + tabs.join(', '));

  for (const [width, height, name] of [[412, 860, 'phone'], [841, 701, 'fold']]) {
    const { page, errors } = await open(browser, width, height);
    // The bar: compact pills and chips (CLAUDE.md: no 48dp bars).
    const sizes = await page.evaluate(() => ({ pill: document.querySelector('#go').getBoundingClientRect().height, chip: document.querySelector('#tabs .chip').getBoundingClientRect().height,
      sub: document.querySelector('#sub').textContent }));
    check(sizes.pill <= 34 && sizes.chip <= 34, name + ': the refresh pill ' + sizes.pill + 'px, tab chips ' + sizes.chip + 'px');
    check(/기준 2026-12-02 마감/.test(sizes.sub), name + ': as of the close, said in the bar: ' + sizes.sub);
    for (let i = 0; i < tabs.length; i++) {
      await page.click('#tabs .chip:nth-child(' + (i + 1) + ')');
      await page.waitForTimeout(250);
      const shown = await page.evaluate(() => ({ cards: document.querySelectorAll('#main .card').length, text: document.querySelector('#main').innerText }));
      const over = await sideways(page);
      check(shown.cards > 0 && over <= 0, name + ' ' + tabs[i] + ': ' + shown.cards + ' cards, sideways ' + over + 'px');
      if (shots) await page.screenshot({ path: path.join(shots, 'radar_' + name + '_' + i + '.png'), fullPage: false });
    }
    // 개요: the themes by 발화, the feeds, the data note.
    await page.click('#tabs .chip:nth-child(1)'); await page.waitForTimeout(150);
    const ov = await page.evaluate(() => document.querySelector('#main').innerText);
    check(/발화 점수 순/.test(ov) && /Nasdaq 시장 전체/.test(ov) && /양자보안 반도체/.test(ov), name + ' 개요: themes by 발화, the feeds');
    // 순환: the map is drawn and labelled RRG-inspired.
    await page.click('#tabs .chip:nth-child(3)'); await page.waitForTimeout(200);
    const rot = await page.evaluate(() => ({ dots: document.querySelectorAll('#main svg circle').length, note: document.querySelector('#main').innerText,
      w: document.querySelector('#main svg').getBoundingClientRect().width }));
    check(rot.dots >= 5 && /RRG/.test(rot.note) && rot.w <= width, name + ' 순환: ' + rot.dots + ' points, ' + Math.round(rot.w) + 'px wide, RRG note');
    await page.locator('#main svg circle[fill=transparent]').first().dispatchEvent('click'); await page.waitForTimeout(150);
    check(/꼬리는 최근/.test(await page.evaluate(() => document.querySelector('#main').innerText)), name + ' 순환: a tapped point shows its name and trail');
    // 백테스트: the run with its biases.
    await page.click('#tabs .chip:nth-child(9)'); await page.waitForTimeout(150);
    await page.click('#main .pill.solid'); await page.waitForSelector('text=이 결과의 한계');
    const bt = await page.evaluate(() => document.querySelector('#main').innerText);
    check(/정밀도/.test(bt) && /미래 데이터 누수/.test(bt) && /워크포워드/.test(bt), name + ' 백테스트: precision, leaks, walk-forward');
    check(read('backtest').biases.every(b => bt.includes(b.slice(0, 20))), name + ' 백테스트: every bias the engine named is shown');
    check(await sideways(page) <= 0, name + ' 백테스트: no sideways scroll');
    if (shots) await page.screenshot({ path: path.join(shots, 'radar_' + name + '_backtest.png'), fullPage: true });
    check(errors.length === 0, name + ': no page errors ' + JSON.stringify(errors.slice(0, 3)));
    await page.close();
  }

  // A theme's detail: scores with coverage, members with roles, catalysts with how verified, links through the app.
  {
    const { page, errors } = await open(browser, 412, 860);
    await page.evaluate(() => window.radarOpen('pqc'));
    await page.waitForSelector('#detail.on .kpis');
    const d = await page.evaluate(() => document.querySelector('#detail').innerText);
    check(/양자내성암호/.test(d) && /발화 가능성/.test(d) && /종목/.test(d), 'detail: name, scores, members');
    check(/검증/.test(d) && /루머/.test(d) && /1차 출처/.test(d) && /2차 출처/.test(d), 'detail: the NIST catalyst verified (1차), the X rumor (2차) kept apart');
    check(/반대 근거/.test(d), 'detail: counter-evidence shown');
    check(/ChatGPT/.test(d) && /한도에 닿았어요/.test(d), 'detail: the AI looks, the failed one with its reason');
    await page.click('#detail .sbar >> nth=0');
    check(/데이터 \d+%/.test(await page.evaluate(() => document.querySelector('#detail .sbar.open').innerText)), 'detail: a score opens to its coverage and parts');
    check(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth && document.querySelector('#detail').scrollWidth <= document.querySelector('#detail').clientWidth), 'detail: no sideways scroll');
    await page.click('#detail .links button >> text=nist.gov');
    let a = await asked(page);
    check(a.some(x => x[0] === 'open' && x[1] === 'https://www.nist.gov/news/pqc'), 'detail: a source opens through the app ' + JSON.stringify(a));
    await page.selectOption('#detail select', 'redteam');
    await page.click('#detail button >> text=AI 조사');
    a = await asked(page);
    check(a.some(x => x[0] === 'research' && x[1] === 'pqc' && x[2] === 'redteam'), 'detail: AI 조사 asks the app for that role ' + JSON.stringify(a));
    if (shots) await page.screenshot({ path: path.join(shots, 'radar_detail.png') });
    // A theme the radar does not compute now: said, not a crash.
    await page.evaluate(() => window.radarOpen('nope'));
    await page.waitForTimeout(200);
    check(/찾지 못했어요|계산하지 않아요/.test(await page.evaluate(() => document.querySelector('#detail').innerText)), 'detail: an unknown theme is said');
    // Back closes the detail first (the app's back button calls radarBack).
    check(await page.evaluate(() => window.radarBack() === true && !document.querySelector('#detail.on')), 'back: closes the detail first');
    check(await page.evaluate(() => window.radarBack() === false), 'back: then leaves to the app');
    check(errors.length === 0, 'detail: no page errors ' + JSON.stringify(errors.slice(0, 3)));
    await page.close();
  }

  // Data is text: a theme name with markup shows as written, no element made from it.
  {
    const ov = read('overview');
    ov.themes[0].name = '<img src=x onerror="window.__pwned=1">악성 이름';
    const { page, errors } = await open(browser, 412, 860, { overview: () => ov });
    await page.waitForTimeout(200);
    const r = await page.evaluate(() => ({ pwned: window.__pwned === 1, img: !!document.querySelector('#main img'), text: document.querySelector('#main').innerText.includes('<img src=x') }));
    check(!r.pwned && !r.img && r.text, 'data: markup in a name stays text ' + JSON.stringify(r));
    check(errors.length === 0, 'data: no page errors');
    await page.close();
  }

  // A session: the provisional run says so (delayed, volume estimated) before anything else.
  {
    const { page } = await open(browser, 412, 860, { overview: () => read('overview_live') });
    const t = await page.evaluate(() => ({ banner: document.querySelector('#main .banner') && document.querySelector('#main .banner').innerText, sub: document.querySelector('#sub').textContent }));
    check(!!t.banner && /잠정/.test(t.banner) && /지연 시세/.test(t.banner) && /추정/.test(t.banner), 'session: the provisional banner ' + JSON.stringify(t.banner));
    check(/장중 잠정/.test(t.sub), 'session: the bar says 장중 잠정');
    if (shots) await page.screenshot({ path: path.join(shots, 'radar_live.png') });
    await page.close();
  }

  // Nothing yet: what it does and a 시작 that asks the app to refresh; the status hook shows the work.
  {
    const { page } = await open(browser, 412, 860, { overview: () => ({ empty: true }) });
    const t = await page.evaluate(() => document.querySelector('#main').innerText);
    check(/시작/.test(t) && /투자 권유가 아니에요/.test(t) && /무료·구독/.test(t), 'empty: what it does, no advice, free AI first');
    await page.click('#main .pill.solid');
    check((await asked(page)).some(x => x[0] === 'refresh'), 'empty: 시작 asks the app to refresh');
    await page.evaluate(() => window.radarStatus({ running: true, doing: '시세 받는 중 (Nasdaq)' }));
    const bar = await page.evaluate(() => ({ strip: document.querySelector('#running').classList.contains('on'), doing: document.querySelector('#doing').textContent, go: document.querySelector('#go').textContent }));
    check(bar.strip && /Nasdaq/.test(bar.doing) && bar.go === '멈추기', 'running: the strip says what it does, the pill stops ' + JSON.stringify(bar));
    await page.click('#go');
    check((await asked(page)).some(x => x[0] === 'stop'), 'running: 멈추기 asks the app to stop');
    await page.close();
  }

  // Settings: saved through the bridge; paid AIs only as ticked.
  {
    const { page } = await open(browser, 412, 860);
    await page.click('#tabs .chip:nth-child(10)'); await page.waitForSelector('text=돈이 드는 AI');
    const t = await page.evaluate(() => document.querySelector('#main').innerText);
    check(/ChatGPT/.test(t) && /Gemini/.test(t) && /학습에 쓰일 수 있어요/.test(t), 'settings: free AIs listed, Gemini as paid with its note');
    check(await sideways(page) <= 0, 'settings: no sideways scroll');
    await page.click('#main .sw button >> text=15분');
    await page.click('#main .pill.solid >> text=저장');
    const a = await asked(page);
    const s = a.find(x => x[0] === 'saveSettings');
    check(!!s && s[1].every === 15 && Array.isArray(s[1].paid_ok) && s[1].paid_ok.length === 0 && s[1].alerts && s[1].alerts.min_score === 60, 'settings: saved through the app, no paid AI unticked ' + JSON.stringify(s && s[1]));
    if (shots) await page.screenshot({ path: path.join(shots, 'radar_settings.png'), fullPage: true });
    await page.close();
  }

  // 신규: a theme of your own goes to the app; a candidate is watched or kept.
  {
    const { page } = await open(browser, 412, 860);
    await page.click('#tabs .chip:nth-child(4)'); await page.waitForSelector('text=새 테마 후보');
    check(/Quantum Key Distribution Satellites/.test(await page.evaluate(() => document.querySelector('#main').innerText)), '신규: the AI-found candidate');
    await page.click('#main .pill.sm >> text=감시');
    let a = await asked(page);
    check(a.some(x => x[0] === 'setStatus' && x[2] === 'active'), '신규: 감시 asks the app ' + JSON.stringify(a));
    // 감시 reloads the tab (the app recomputed): the form is drawn again.
    await page.waitForTimeout(500); await page.waitForSelector('text=테마 직접 추가');
    const inputs = await page.$$('#main input');
    await inputs[0].fill('우주 태양광'); await inputs[2].fill('LUNR, RKLB');
    await page.click('#main button >> text=추가');
    a = await asked(page);
    check(a.some(x => x[0] === 'addTheme' && x[1] === '우주 태양광' && x[3] === 'LUNR, RKLB'), '신규: a theme of your own goes to the app ' + JSON.stringify(a));
    await page.close();
  }

  // AI 데스크 (준: "각각 내가 직접 모델을 설정가능하게 해줘(모든 리스트)"): each AI role's line is the app's model line (the model bold,
  // its level quiet, ⌄) and asks the app for its model menu at that line; the engine's roles are not; after a choice the desk is
  // drawn again where it was.
  for (const [width, height, name] of [[412, 860, 'phone'], [841, 701, 'fold']]) {
    let own = false;
    const desk = () => Object.assign(read('desk'), { routing: [
      { role: 'strategist', label: 'Chief Strategist', need: 'DEEP', by: own ? 'Claude · Opus 5.5' : 'ChatGPT · GPT-5.5', author: own ? 'Claude' : 'ChatGPT',
        model: own ? 'Claude Opus 5.5' : 'GPT-5.5', depth: own ? '최대' : '보통', own, fallback: '', fallback_label: '자동', then: ['Grok · Grok 4.3'],
        note: own ? 'API 키 요금이 들어요' : undefined },
      { role: 'quant', label: 'Quantitative Market', need: 'NONE', by: '엔진 (AI 없이 계산)' },
      { role: 'social', label: 'Social Narrative', need: 'X', by: 'Groq · GPT OSS 120B', author: 'Groq', model: 'GPT OSS 120B', depth: '', own: true,
        fallback: 'none', fallback_label: '넘기지 않음', then: [], note: 'X·웹 검색이 안 돼 출처 없는 답은 \'미확인\'으로만 남아요' },
      { role: 'macro', label: 'Macro Intelligence', need: 'WEB', by: '', why: '웹 검색이 되는 AI가 연결돼 있지 않아요', own: false, fallback: '', then: [] },
    ] });
    const { page, errors } = await open(browser, width, height, { desk });
    await page.click('#tabs .chip:nth-child(7)'); await page.waitForSelector('#main button.pick');
    const rows = await page.$$eval('#main button.pick', bs => bs.map(b => ({ label: b.getAttribute('aria-label'), model: (b.querySelector('.mline b') || {}).textContent,
      depth: (b.querySelector('.mline .muted') || {}).textContent, chev: !!b.querySelector('.mline .chev'), text: b.innerText, h: b.getBoundingClientRect().height })));
    check(rows.length === 3, name + ' 데스크: the three AI roles are buttons, quant is not: ' + rows.map(r => r.label).join(', '));
    const st = rows.find(r => /총괄 전략/.test(r.label));
    check(st && st.model === 'GPT-5.5' && st.depth === '보통' && st.chev && /자동 · ChatGPT · 실패하면 Grok/.test(st.text), name + ' 데스크: the model line, 자동 and who is next: ' + JSON.stringify(st));
    const so = rows.find(r => /소셜/.test(r.label));
    check(so && /직접 고름/.test(so.text) && /실패하면 넘기지 않음/.test(so.text) && /미확인/.test(so.text) && !so.depth, name + ' 데스크: a pick, 넘기지 않음, what it cannot do: ' + JSON.stringify(so));
    check(rows.every(r => r.h <= 96), name + ' 데스크: compact lines (a note in two lines at most) ' + rows.map(r => Math.round(r.h)).join(','));
    check(await page.$$eval('#main .row:not(button)', rs => rs.some(r => /엔진 \(AI 없이 계산\)/.test(r.innerText))), name + ' 데스크: quant shown as the engine');
    check(await sideways(page) <= 0, name + ' 데스크: no sideways scroll');
    if (shots) await page.screenshot({ path: path.join(shots, 'radar_' + name + '_desk_models.png'), fullPage: false });
    // A tap asks the app for the menu at the model line (its box in CSS pixels, from the top of the screen).
    await page.evaluate(() => window.scrollTo(0, 60));
    await page.click('#main button.pick >> nth=0');
    const a = await asked(page);
    const box = await page.$eval('#main button.pick .mline', e => { const b = e.getBoundingClientRect(); return [b.left, b.top, b.width, b.height]; });
    const pick = a.find(x => x[0] === 'pickModel');
    check(pick && pick[1] === 'strategist' && pick.slice(2).every((v, i) => Math.abs(v - box[i]) < 1) && pick[4] > 40 && pick[5] > 10, name + ' 데스크: the menu asked at the line ' + JSON.stringify(pick) + ' ' + JSON.stringify(box));
    // The app's choice made: the desk again, at the same place.
    own = true;
    const y = await page.evaluate(() => window.scrollY);
    await page.evaluate(() => window.radarModels());
    await page.waitForFunction(() => /직접 고름 · Claude/.test(document.querySelector('#main').innerText));
    const after = await page.evaluate(() => ({ y: window.scrollY, text: document.querySelector('#main').innerText }));
    check(/Claude Opus 5\.5/.test(after.text) && /최대/.test(after.text) && /API 키 요금/.test(after.text) && Math.abs(after.y - y) < 2, name + ' 데스크: redrawn with the pick, scroll kept (' + y + ' → ' + after.y + ')');
    check(errors.length === 0, name + ' 데스크: no page errors ' + JSON.stringify(errors.slice(0, 3)));
    await page.close();
  }

  await browser.close();
  console.log(failures ? failures + ' failed' : 'all passed');
  process.exit(failures ? 1 : 0);
})().catch(e => { console.error(e); process.exit(1); });
