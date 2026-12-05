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
const btAsked = [];

// The page alone: nothing it shows is put in as HTML.
{
  const html = fs.readFileSync(PAGE, 'utf8');
  check(!/innerHTML|outerHTML|insertAdjacentHTML|document\.write/.test(html), 'page: no HTML parsing of data (no innerHTML)');
  check(!/<script[^>]+src=|<link[^>]+href=|@import|https?:\/\/(?!radar\.gyeot\.invalid)[a-z0-9.-]+\/[^'"\s]*\.(js|css)/i.test(html), 'page: no outside scripts or styles');
  check(html.includes('/*APP_COLORS*/'), 'page: the app puts its colors in');
  check(/RRG에서 착안/.test(html) || /RRG/.test(read('overview').rotation_note || ''), 'rotation: said to be RRG-inspired, not a standard RRG');
}

async function open(browser, width, height, answers, at) {
  const page = await browser.newPage({ viewport: { width, height }, deviceScaleFactor: shots ? 2 : 1 });
  if (at) await page.clock.install({ time: new Date(at) });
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
      else if (what === 'switch') {
        const id = u.searchParams.get('id'), f = path.join(SAMPLE, 'switch', (id || '') + '.json');
        body = id ? (fs.existsSync(f) ? JSON.parse(fs.readFileSync(f, 'utf8')) : Object.assign(read('switch'), { missing: true })) : read('switch');
      }
      else if (what === 'backtest') {
        btAsked.push(u.search);
        body = read('backtest');
        if (u.searchParams.get('members') === 'today') Object.assign(body, { members: 'today', members_label: '오늘의 구성 종목 (생존 편향)',
          biases: ['생존 편향: 오늘의 구성 종목으로 과거를 재현 (그때 없던·사라진 종목 미반영)'].concat(body.biases.filter(b => !/그날 레이더|잘못으로 빼거나/.test(b))) });
      }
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
      switchStart: (a, b) => { said('switchStart', a, b); return ''; },
      stopResearch: () => said('stopResearch'),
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
  check(tabs.join(',') === '개요,추천,환승,히트맵,순환,신규,그래프,스캐너,AI 데스크,저널,백테스트,설정', 'tabs: ' + tabs.join(', '));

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
    await page.click('#tabs .chip:text-is("개요")'); await page.waitForTimeout(150);
    const ov = await page.evaluate(() => document.querySelector('#main').innerText);
    check(/발화 점수 순/.test(ov) && /Nasdaq 시장 전체/.test(ov) && /양자보안 반도체/.test(ov), name + ' 개요: themes by 발화, the feeds');
    // 순환: the map is drawn and labelled RRG-inspired.
    await page.click('#tabs .chip:text-is("순환")'); await page.waitForTimeout(200);
    const rot = await page.evaluate(() => ({ dots: document.querySelectorAll('#main svg circle').length, note: document.querySelector('#main').innerText,
      w: document.querySelector('#main svg').getBoundingClientRect().width }));
    check(rot.dots >= 5 && /RRG/.test(rot.note) && rot.w <= width, name + ' 순환: ' + rot.dots + ' points, ' + Math.round(rot.w) + 'px wide, RRG note');
    await page.locator('#main svg circle[fill=transparent]').first().dispatchEvent('click'); await page.waitForTimeout(150);
    check(/꼬리는 최근/.test(await page.evaluate(() => document.querySelector('#main').innerText)), name + ' 순환: a tapped point shows its name and trail');
    // One daily period: '장중' in a session (it was 장중 and 1일 side by side, the same numbers twice).
    const periods = await page.$$eval('#main .sw button', b => b.map(x => x.textContent));
    check(periods.join(',') === (read('overview').provisional ? '장중' : '1일') + ',5일,20일,60일', name + ' 순환: periods ' + periods.join(', '));
    // 히트맵 (준, 2026-12-04: "물빠진 붉은색만 쓰는데 색상을 적절하게 다양히 활용해줘", "가독성이 별로야"): every tile's words readable on
    // its color (4.5:1, light and dark), the score on the teal ramp in several steps, the return red ↑ / blue ↓, the state in its own
    // color, the groups in their fixed order each with its own color, and nothing on a tile cut short.
    for (const scheme of ['light', 'dark']) {
      await page.emulateMedia({ colorScheme: scheme }); await page.reload(); await page.waitForSelector('#main .card');
      await page.click('#tabs .chip:text-is("히트맵")'); await page.waitForTimeout(150);
      if (await page.locator('#main .sw >> nth=0 >> button >> nth=0').getAttribute('class') !== 'on') { await page.click('#main .sw >> nth=0 >> button >> nth=0'); await page.waitForTimeout(100); }
      for (const [i, what] of [[0, '발화'], [1, '상태'], [3, '5일']]) {
        await page.click('#main .sw >> nth=1 >> button >> nth=' + i); await page.waitForTimeout(120);
        const look = await page.evaluate(() => {
          const rgb = c => { const m = c.match(/[\d.]+/g).map(Number); return /^color\(/.test(c) ? m.slice(0, 3).map(x => x * 255) : m.slice(0, 3); };
          const lum = c => { const [r, g, b] = rgb(c).map(x => { x /= 255; return x <= 0.04045 ? x / 12.92 : ((x + 0.055) / 1.055) ** 2.4; }); return 0.2126 * r + 0.7152 * g + 0.0722 * b; };
          const ratio = (a, b) => { const x = lum(a), y = lum(b); return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05); };
          const tiles = [...document.querySelectorAll('#main .tile')];
          const worst = tiles.filter(t => !t.classList.contains('hx')).map(t => [t.title, ratio(getComputedStyle(t.querySelector('.nm')).color, getComputedStyle(t).backgroundColor)]).sort((a, b) => a[1] - b[1])[0];
          return { theme: document.documentElement.dataset.theme || 'light', n: tiles.length, worst, fills: new Set(tiles.map(t => getComputedStyle(t).backgroundColor)).size,
            classes: [...new Set(tiles.map(t => t.className.replace('tile ', '')))], cut: tiles.filter(t => [...t.querySelectorAll('.vl small')].some(x => x.scrollWidth > x.clientWidth + 1)).map(t => t.title),
            groups: [...document.querySelectorAll('#main .group')].map(g => [g.childNodes[1].textContent, getComputedStyle(g.querySelector('i')).backgroundColor]),
            legend: !!document.querySelector('#main .legend') };
        });
        check(look.theme === scheme, name + ' 히트맵 ' + scheme + ': the data colors follow the app (' + look.theme + ')');
        check(look.n > 20 && (!look.worst || look.worst[1] >= 4.5), name + ' 히트맵 ' + what + ' ' + scheme + ': every tile readable, worst ' + (look.worst ? look.worst[0] + ' ' + look.worst[1].toFixed(2) + ':1' : '–'));
        check(look.cut.length === 0 && look.legend, name + ' 히트맵 ' + what + ' ' + scheme + ': a legend, nothing cut short ' + look.cut.slice(0, 3));
        if (what === '발화') check(look.fills >= 4 && look.classes.some(c => /^h[0-7]$/.test(c)), name + ' 히트맵 발화 ' + scheme + ': the teal ramp in ' + look.fills + ' fills (' + look.classes.join(' ') + ')');
        if (what === '상태') check(look.classes.includes('st-tile') && look.fills >= 2, name + ' 히트맵 상태 ' + scheme + ': each state in its color, ' + look.fills + ' fills');
        if (what === '5일') check(look.classes.some(c => /^[ud][1-4]$|^r0$/.test(c)), name + ' 히트맵 5일 ' + scheme + ': red ↑ / blue ↓ steps ' + look.classes.join(' '));
        const order = ['AI·컴퓨팅', '소재·인프라', '로봇·자동화', '에너지', '보안·양자', '바이오', '우주'], seen = look.groups.map(g => g[0]).filter(g => order.includes(g));
        check(seen.join() === order.filter(g => seen.includes(g)).join() && new Set(look.groups.map(g => g[1])).size === look.groups.length,
          name + ' 히트맵 ' + scheme + ': the groups in their order, each its own color ' + look.groups.map(g => g[0]).join(','));
      }
      if (shots) await page.screenshot({ path: path.join(shots, 'radar_' + name + '_heat_' + scheme + '.png'), fullPage: false });
      await page.click('#main .sw >> nth=1 >> button >> nth=0');
    }
    await page.emulateMedia({ colorScheme: 'light' }); await page.reload(); await page.waitForSelector('#main .card');
    // 개요: the counts and the lifecycle mix, each state named beside its color.
    await page.click('#tabs .chip:text-is("개요")'); await page.waitForTimeout(150);
    const mix = await page.evaluate(() => ({ stats: document.querySelectorAll('#main .stat').length, parts: document.querySelectorAll('#main .mix > i').length,
      keys: [...document.querySelectorAll('#main .mixkeys .key')].map(k => k.textContent) }));
    check(mix.stats >= 4 && mix.parts >= 1 && mix.parts === mix.keys.length, name + ' 개요: ' + mix.stats + ' counts, the lifecycle mix ' + mix.keys.join(', '));
    // 단계·점수 설명 (준: "발화 확산 과열 등 이런 단계를 설명해주는 란이 없어"): from the mix's 단계 설명 every stage with what it
    // means, its 조건 and 다음 (the engine's words); a stage tapped in the mix opens on that stage, in view; 점수 explains the eight
    // scores; readable in light and dark, inside the screen; back and a tap outside close it.
    const stages = read('overview').states;
    for (const scheme of ['light', 'dark']) {
      await page.emulateMedia({ colorScheme: scheme }); await page.reload(); await page.waitForSelector('#main .card');
      await page.click('#tabs .chip:text-is("개요")'); await page.waitForTimeout(120);
      await page.click('#main .qa:text-is("단계 설명")'); await page.waitForSelector('#guide.on .gd');
      const g = await page.evaluate(() => {
        const rgb = c => { const m = c.match(/[\d.]+/g).map(Number); return /^color\(/.test(c) ? m.slice(0, 3).map(x => x * 255) : m.slice(0, 3); };
        const lum = c => { const [r, g, b] = rgb(c).map(x => { x /= 255; return x <= 0.04045 ? x / 12.92 : ((x + 0.055) / 1.055) ** 2.4; }); return 0.2126 * r + 0.7152 * g + 0.0722 * b; };
        const ratio = (a, b) => { const x = lum(a), y = lum(b); return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05); };
        const sheet = document.querySelector('#guide .gsheet'), r = sheet.getBoundingClientRect(), bg = getComputedStyle(sheet).backgroundColor;
        const rows = [...sheet.querySelectorAll('.gd')];
        const inks = [...sheet.querySelectorAll('.gd .mean, .gkv > span, .gkv > div, .gnote')].map(e => ratio(getComputedStyle(e).color, bg));
        return { rows: rows.map(x => [x.dataset.id, x.querySelector('.state').textContent, x.querySelector('.mean').textContent, x.querySelector('.gkv').innerText]),
          worst: Math.min(...inks), left: r.left, right: window.innerWidth - r.right, top: r.top, bottom: window.innerHeight - r.bottom,
          over: sheet.scrollWidth - sheet.clientWidth, note: sheet.innerText, title: sheet.querySelector('h2').textContent };
      });
      check(g.rows.length === stages.length && g.rows.every((x, i) => x[0] === stages[i].id && x[1] === stages[i].label && x[2] === stages[i].meaning
          && x[3].includes('조건') && x[3].includes(stages[i].when) && x[3].includes(stages[i].then)),
        name + ' 단계 설명 ' + scheme + ': every stage, its meaning, 조건 and 다음 (' + g.rows.map(x => x[1]).join(', ') + ')');
      check(/두 번 연달아/.test(g.note) && /재활성화/.test(g.note) && g.title === '단계 설명', name + ' 단계 설명 ' + scheme + ': how a theme moves between stages');
      check(g.worst >= 4.5, name + ' 단계 설명 ' + scheme + ': its words readable (worst ' + g.worst.toFixed(2) + ':1)');
      check(g.left >= 8 && g.right >= 8 && g.top >= 8 && g.bottom >= 8 && g.over <= 0 && await sideways(page) <= 0,
        name + ' 단계 설명 ' + scheme + ': inside the screen, no sideways scroll (' + [g.left, g.right, g.top, g.bottom].map(Math.round).join('/') + ')');
      if (shots) await page.screenshot({ path: path.join(shots, 'radar_' + name + '_guide_' + scheme + '.png') });
      await page.click('#guide .sw button:text-is("점수")'); await page.waitForTimeout(80);
      const sc8 = await page.evaluate(() => [...document.querySelectorAll('#guide .gd')].map(x => [x.dataset.id, x.querySelector('b').textContent, x.querySelector('.mean').textContent]));
      const labels = read('overview').score_labels;
      check(sc8.length === 8 && sc8.every((x, i) => x[0] === labels[i].id && x[1] === labels[i].label && x[2] === labels[i].help && x[2].length > 20),
        name + ' 점수 설명 ' + scheme + ': the eight scores, each what it measures (' + sc8.map(x => x[1]).join(', ') + ')');
      if (shots && scheme === 'light') await page.screenshot({ path: path.join(shots, 'radar_' + name + '_guide_scores.png') });
      await page.mouse.click(3, 3); await page.waitForTimeout(60);
      check(!(await page.evaluate(() => !!document.querySelector('#guide.on'))), name + ' 단계 설명 ' + scheme + ': a tap outside closes it');
    }
    await page.emulateMedia({ colorScheme: 'light' }); await page.reload(); await page.waitForSelector('#main .card');
    await page.click('#tabs .chip:text-is("개요")'); await page.waitForTimeout(120);
    const lastKey = await page.evaluate(() => { const k = [...document.querySelectorAll('#main .mixkeys .key')].pop(); return k ? k.getAttribute('aria-label') : ''; });
    await page.click('#main .mixkeys .key >> nth=-1'); await page.waitForSelector('#guide.on .gd.on');
    const focus = await page.evaluate(() => { const sheet = document.querySelector('#guide .gsheet'), on = sheet.querySelector('.gd.on'), a = on.getBoundingClientRect(), b = sheet.getBoundingClientRect();
      return { id: on.dataset.id, label: on.querySelector('.state').textContent, seen: a.top >= b.top - 1 && a.top < b.bottom - 40, n: sheet.querySelectorAll('.gd.on').length }; });
    check(focus.n === 1 && focus.seen && lastKey.startsWith(focus.label), name + ' 단계 설명: a stage tapped in the mix opens on it, in view (' + focus.label + ')');
    // the last stage, far down the list: scrolled to, not left below the fold
    await page.evaluate(() => guide('stages', 'REACTIVATED')); await page.waitForTimeout(60);
    const deep = await page.evaluate(() => { const sheet = document.querySelector('#guide .gsheet'), on = sheet.querySelector('.gd.on'), a = on.getBoundingClientRect(), b = sheet.getBoundingClientRect(),
      head = sheet.querySelector('.ghead').getBoundingClientRect(); return { id: on.dataset.id, seen: a.top >= head.bottom - 1 && a.top < b.bottom - 40, scrolled: sheet.scrollTop > 0 }; });
    check(deep.id === 'REACTIVATED' && deep.seen && deep.scrolled, name + ' 단계 설명: a stage far down opens scrolled to it ' + JSON.stringify(deep));
    check(await page.evaluate(() => window.radarBack() === true && !document.querySelector('#guide.on') && document.body.style.overflow === ''), name + ' 단계 설명: back closes it');
    check(await page.evaluate(() => window.radarBack() === false), name + ' 단계 설명: then back leaves to the app');
    // the heatmap's legend says where the explanation is: 점수 for the score, 단계 for the states
    await page.click('#tabs .chip:text-is("히트맵")'); await page.waitForTimeout(120);
    if (await page.locator('#main .sw >> nth=0 >> button >> nth=0').getAttribute('class') !== 'on') { await page.click('#main .sw >> nth=0 >> button >> nth=0'); await page.waitForTimeout(100); }
    await page.click('#main .sw >> nth=1 >> button >> nth=0'); await page.waitForTimeout(100);
    await page.click('#main .legend .qa:text-is("점수 설명")'); await page.waitForSelector('#guide.on .gd.on');
    check(await page.evaluate(() => document.querySelector('#guide .gd.on').dataset.id === 'emerging' && document.querySelector('#guide h2').textContent === '점수 설명'),
      name + ' 히트맵 발화: 점수 설명 opens on 발화 가능성');
    await page.evaluate(() => window.radarBack());
    await page.click('#main .sw >> nth=1 >> button >> nth=1'); await page.waitForTimeout(100);
    await page.click('#main .legend .qa:text-is("단계 설명")'); await page.waitForSelector('#guide.on .gd');
    check(await page.evaluate(() => document.querySelector('#guide h2').textContent === '단계 설명'), name + ' 히트맵 상태: 단계 설명 in the legend');
    await page.evaluate(() => window.radarBack());
    await page.click('#main .sw >> nth=1 >> button >> nth=0'); await page.waitForTimeout(80);
    await page.click('#tabs .chip:text-is("개요")'); await page.waitForTimeout(120);
    // 추천 (준: "테마분석기반으로 추천종목도 보여줘 순위매겨서"): the overview's first five, and the tab's ranking in order, each with its
    // theme, why and how sure; the rank's badge readable on its color (light and dark); a tap opens the score's parts; 주도주 keeps
    // the overall ranks; a stock tapped on the overview opens in the tab.
    const ranked = read('picks').picks;
    const card5 = await page.evaluate(() => [...document.querySelectorAll('#main .pk')].map(r => r.querySelector('.sym').textContent));
    check(card5.length === Math.min(5, ranked.length) && card5.join() === ranked.slice(0, 5).map(p => p.symbol).join(), name + ' 개요: the first five picks ' + card5.join(','));
    for (const scheme of ['light', 'dark']) {
      await page.emulateMedia({ colorScheme: scheme }); await page.reload(); await page.waitForSelector('#main .card');
      await page.click('#tabs .chip:text-is("추천")'); await page.waitForSelector('#main .pk');
      const pk = await page.evaluate(() => {
        const rgb = c => { const m = c.match(/[\d.]+/g).map(Number); return /^color\(/.test(c) ? m.slice(0, 3).map(x => x * 255) : m.slice(0, 3); };
        const lum = c => { const [r, g, b] = rgb(c).map(x => { x /= 255; return x <= 0.04045 ? x / 12.92 : ((x + 0.055) / 1.055) ** 2.4; }); return 0.2126 * r + 0.7152 * g + 0.0722 * b; };
        const ratio = (a, b) => { const x = lum(a), y = lum(b); return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05); };
        const rows = [...document.querySelectorAll('#main .pk')];
        return { syms: rows.map(r => r.querySelector('.sym').textContent), ranks: rows.map(r => r.querySelector('.rk').textContent),
          worst: Math.min(...rows.map(r => { const b = r.querySelector('.rk'); return ratio(getComputedStyle(b).color, getComputedStyle(b).backgroundColor); })),
          fills: new Set(rows.map(r => getComputedStyle(r.querySelector('.rk')).backgroundColor)).size,
          whole: rows.every(r => r.querySelector('.sub .state') && r.querySelector('.conf') && r.querySelector('.why')),
          note: document.querySelector('#main').innerText };
      });
      check(pk.syms.join() === ranked.map(p => p.symbol).join() && pk.ranks.join() === ranked.map((p, i) => String(i + 1)).join(), name + ' 추천 ' + scheme + ': the ranking in order, ' + pk.syms.length + ' stocks');
      check(pk.worst >= 4.5 && pk.fills >= 2, name + ' 추천 ' + scheme + ': each rank readable on its score color (worst ' + pk.worst.toFixed(2) + ':1, ' + pk.fills + ' colors)');
      check(pk.whole && /투자 권유가 아니에요/.test(pk.note) && /주문하지 않아요/.test(pk.note), name + ' 추천 ' + scheme + ': theme, state, why, how sure, and not advice');
      check(await sideways(page) <= 0, name + ' 추천 ' + scheme + ': no sideways scroll');
      if (shots) await page.screenshot({ path: path.join(shots, 'radar_' + name + '_picks_' + scheme + '.png'), fullPage: false });
    }
    await page.emulateMedia({ colorScheme: 'light' }); await page.reload(); await page.waitForSelector('#main .card');
    await page.click('#tabs .chip:text-is("추천")'); await page.waitForSelector('#main .pk');
    await page.click('#main .pk >> nth=0'); await page.waitForSelector('#main .pkx');
    const opened = await page.evaluate(() => ({ keys: [...document.querySelectorAll('#main .pkx .legend .key')].map(k => k.textContent), bars: document.querySelectorAll('#main .pkx .comp > i').length,
      expanded: document.querySelector('#main .pk').getAttribute('aria-expanded'), nums: document.querySelectorAll('#main .pkx .nums > div').length }));
    check(opened.bars === 3 && opened.keys.length === 4 && /테마/.test(opened.keys[0]) && /가감/.test(opened.keys[3]) && opened.nums === 6 && opened.expanded === 'true',
      name + ' 추천: a tap opens the parts ' + opened.keys.join(' · '));
    if (shots) await page.screenshot({ path: path.join(shots, 'radar_' + name + '_picks_open.png'), fullPage: false });
    await page.click('#main .pk >> nth=0 >> .sym'); await page.waitForTimeout(100);
    check(await page.locator('#main .pkx').count() === 0, name + ' 추천: a second tap closes it');
    await page.click('#main .sw button:text-is("주도주")'); await page.waitForTimeout(100);
    const leaders = await page.evaluate(() => [...document.querySelectorAll('#main .pk')].map(r => [r.querySelector('.sym').textContent, r.querySelector('.rk').textContent]));
    const want = ranked.map((p, i) => [p.symbol, String(i + 1), p.kind]).filter(x => x[2] === 'leader');
    check(leaders.length === want.length && leaders.every((x, i) => x[0] === want[i][0] && x[1] === want[i][1]), name + ' 추천 주도주: the leaders with their overall ranks ' + leaders.map(x => x.join('#')).join(' '));
    await page.click('#main .sw button:text-is("종합")'); await page.waitForTimeout(100);
    if (ranked.length >= 3) {
      await page.click('#tabs .chip:text-is("개요")'); await page.waitForSelector('#main .pk');
      await page.click('#main .pk >> nth=2'); await page.waitForSelector('#main .pkx');
      const at = await page.evaluate(() => ({ tab: document.querySelector('#tabs .chip.on').textContent, open: document.querySelector('#main .pkx').closest('.pk').querySelector('.sym').textContent }));
      check(at.tab.includes('추천') && at.open === ranked[2].symbol, name + ' 개요 → 추천: the tapped stock opens in the tab (' + at.open + ')');
      await page.click('#main .pk[aria-expanded=true] .sym');
    }
    // 환승 (준: "A주식 B주식 티커를 각각 입력하면 환승하는게 어떤지 평가해주고 / B가 아닌 다른 주식들 추천목록도 같이 표시해줘"): the newest
    // analysis opens with its verdict on the −50…+50 gauge, every reason with its bar toward A or B, the chart, the numbers side by side,
    // the year of 20-day switches with the feared case, the AI's view (links only, as text), the other candidates; readable both ways.
    const items = read('switch').items, newest = JSON.parse(fs.readFileSync(path.join(SAMPLE, 'switch', items[0].id + '.json'), 'utf8')).result;
    for (const scheme of ['light', 'dark']) {
      await page.emulateMedia({ colorScheme: scheme }); await page.reload(); await page.waitForSelector('#main .card');
      await page.click('#tabs .chip:text-is("환승")'); await page.waitForSelector('#main .verdict');
      const sw = await page.evaluate(() => {
        const rgb = c => { const m = c.match(/[\d.]+/g).map(Number); return /^color\(/.test(c) ? m.slice(0, 3).map(x => x * 255) : m.slice(0, 3); };
        const lum = c => { const [r, g, b] = rgb(c).map(x => { x /= 255; return x <= 0.04045 ? x / 12.92 : ((x + 0.055) / 1.055) ** 2.4; }); return 0.2126 * r + 0.7152 * g + 0.0722 * b; };
        const ratio = (a, b) => { const x = lum(a), y = lum(b); return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05); };
        const cardBg = getComputedStyle(document.querySelector('#main .card')).backgroundColor;
        const words = [...document.querySelectorAll('#main .verdict b, #main .sp>span, #main .sp>b, #main td, #main td span, #main .kpi b, #main .alt .sym, #main .gscale span, #main .up, #main .down')];
        // each on what is behind it (the card, or the fill of a number tile)
        const behind = e => { for (let x = e; x; x = x.parentElement) { const c = getComputedStyle(x).backgroundColor; if (!/rgba\(0, 0, 0, 0\)|transparent/.test(c)) return c; } return cardBg; };
        const worst = words.map(e => [e.textContent, ratio(getComputedStyle(e).color, behind(e))]).sort((a, b) => a[1] - b[1])[0];
        const root = getComputedStyle(document.documentElement);
        const bars = [...document.querySelectorAll('#main .dv>i')].map(i => [i.parentElement.getAttribute('aria-label'), getComputedStyle(i).backgroundColor]);
        const g = document.querySelector('#main .gauge'), mark = g.querySelector('b'), gr = g.getBoundingClientRect(), mr = mark.getBoundingClientRect();
        return { a: document.querySelector('#swa').value, b: document.querySelector('#swb').value, verdict: document.querySelector('#main .verdict b').textContent,
          at: (mr.left + mr.width / 2 - gr.left) / gr.width, parts: document.querySelectorAll('#main .sp').length, bars, worst,
          ca: root.getPropertyValue('--g1').trim(), cb: root.getPropertyValue('--g2').trim(),
          lines: document.querySelectorAll('#main .swchart polyline').length, rows: document.querySelectorAll('#main table tbody tr').length,
          kpis: document.querySelectorAll('#main .kpi').length, alts: [...document.querySelectorAll('#main .alt .sym')].map(e => e.textContent),
          text: document.querySelector('#main').innerText, bold: [...document.querySelectorAll('#main b')].some(b => b.textContent === '굵게'),
          past: document.querySelectorAll('#main button.row').length };
      });
      const hex = c => { const m = c.match(/[\d.]+/g).map(Number); return '#' + m.slice(0, 3).map(x => Math.round(x).toString(16).padStart(2, '0')).join(''); };
      check(sw.a === newest.a && sw.b === newest.b && sw.verdict === newest.verdict_label, name + ' 환승 ' + scheme + ': the newest analysis ' + sw.a + ' → ' + sw.b + ' · ' + sw.verdict);
      check(Math.abs(sw.at - (newest.score + 50) / 100) < 0.02, name + ' 환승 ' + scheme + ': the gauge mark at the score ' + newest.score + ' (' + sw.at.toFixed(3) + ')');
      const toward = newest.parts.filter(p => p.points).map(p => p.points > 0 ? sw.cb : sw.ca);
      check(sw.parts === newest.parts.length && sw.bars.length === toward.length && sw.bars.every((b, i) => hex(b[1]) === toward[i].toLowerCase()),
        name + ' 환승 ' + scheme + ': ' + sw.parts + ' reasons, each bar in A\'s or B\'s color by its side');
      check(sw.lines === 3 && sw.rows === newest.table.length && sw.kpis === 4 && /A는 오르고 B는 내린 때/.test(sw.text), name + ' 환승 ' + scheme + ': chart (A, B, SPY), ' + sw.rows + ' rows, the year of switches with the feared case');
      check(sw.worst[1] >= 4.5, name + ' 환승 ' + scheme + ': the words readable, worst "' + sw.worst[0] + '" ' + sw.worst[1].toFixed(2) + ':1');
      check(/일부만 옮기기/.test(sw.text) && /<b>굵게<\/b>/.test(sw.text) && !sw.bold && /AI가 더한 종목/.test(sw.text) && /투자 권유가 아니고|권유가 아니고/.test(sw.text),
        name + ' 환승 ' + scheme + ': the AI\'s view as text (markup shown as written), its outside pick marked, not advice');
      check(sw.alts.length === newest.alternatives.length && sw.alts.length > 0 && !sw.alts.includes(newest.a) && !sw.alts.includes(newest.b), name + ' 환승 ' + scheme + ': other candidates ' + sw.alts.join(' '));
      check(sw.past === items.length && await sideways(page) <= 0, name + ' 환승 ' + scheme + ': ' + sw.past + ' past analyses, no sideways scroll');
      if (shots) await page.screenshot({ path: path.join(shots, 'radar_' + name + '_switch_' + scheme + '.png'), fullPage: true });
    }
    await page.emulateMedia({ colorScheme: 'light' }); await page.reload(); await page.waitForSelector('#main .card');
    await page.click('#tabs .chip:text-is("환승")'); await page.waitForSelector('#main .verdict'); await page.waitForTimeout(300);
    // The chart's hover: the day and both stocks under the finger, inside the card.
    await page.locator('#main .swchart svg').scrollIntoViewIfNeeded();
    const svg = await page.locator('#main .swchart svg').boundingBox();
    await page.mouse.move(svg.x + svg.width * 0.7, svg.y + svg.height / 2);
    const tip = await page.evaluate(() => { const t = document.querySelector('#main .swtip'), r = t.getBoundingClientRect(), c = t.closest('.card').getBoundingClientRect();
      return { on: getComputedStyle(t).display !== 'none', text: t.innerText, inside: r.left >= c.left && r.right <= c.right }; });
    check(tip.on && tip.inside && /2026-\d\d-\d\d/.test(tip.text) && tip.text.includes(newest.a) && tip.text.includes(newest.b), name + ' 환승: the chart tells the day under the finger ' + JSON.stringify(tip.text));
    // A link from the AI opens through the app; another candidate is analyzed against A through the bridge, and the run shows.
    await asked(page);
    await page.click('#main .links button:text-is("sealsq.com")');
    const alt0 = newest.alternatives[0].symbol;
    await page.click('#main .alt .pill.sm >> nth=0');
    await page.waitForSelector('#swrun');
    const run = await asked(page);
    check(run.some(x => x[0] === 'open' && x[1] === 'https://www.sealsq.com/news/pqc') && run.some(x => x[0] === 'switchStart' && x[1] === newest.a && x[2] === alt0),
      name + ' 환승: a news link opens in the app, a candidate is analyzed ' + newest.a + ' → ' + alt0);
    check(await page.evaluate(() => document.querySelector('#doing').textContent.includes('환승 분석') && document.querySelector('.swin .pill').disabled), name + ' 환승: the bar says it runs, 분석 waits');
    await page.evaluate(() => { S.switching = null; clearInterval(swPoll); swPoll = null; window.radarSwitched('', ''); });
    // Wrong input is said, not sent; ⇄ swaps.
    await page.fill('#swa', 'ionq'); await page.fill('#swb', 'IonQ'); await page.click('.swin .pill');
    check(/같은 종목/.test(await page.textContent('#toast')) && !(await asked(page)).some(x => x[0] === 'switchStart'), name + ' 환승: A and B the same is said, not sent');
    await page.fill('#swb', '삼성전자'); await page.click('.swin .pill');
    check(/영문/.test(await page.textContent('#toast')) && !(await asked(page)).some(x => x[0] === 'switchStart'), name + ' 환승: a name that is not a ticker is said');
    await page.fill('#swb', 'nvda'); await page.click('.swin .swap');
    check(await page.evaluate(() => document.querySelector('#swa').value === 'nvda' && document.querySelector('#swb').value === 'ionq'), name + ' 환승: ⇄ swaps A and B');
    await page.click('.swin .pill');
    check((await asked(page)).some(x => x[0] === 'switchStart' && x[1] === 'NVDA' && x[2] === 'IONQ'), name + ' 환승: 분석 sends the tickers in capitals');
    await page.evaluate(() => { S.switching = null; clearInterval(swPoll); swPoll = null; window.radarSwitched('', ''); });
    // The past: a tap opens that one; one that could not be compared says why.
    await page.click('#main button.row:has-text("QBTS → NXPI")'); await page.waitForTimeout(150);
    check((await page.evaluate(() => document.querySelector('#main .verdict b').textContent)) === items[1].verdict_label, name + ' 환승: a past analysis opens (' + items[1].verdict_label + ')');
    await page.click('#main button.row:has-text("ZZZZ → LAES")'); await page.waitForTimeout(150);
    check(/ZZZZ 일봉이 없어/.test(await page.evaluate(() => document.querySelector('#main').innerText)), name + ' 환승: one that could not be compared says why');
    await page.evaluate(() => { keep('swId', ''); });

    // 백테스트: the run with its biases.
    await page.click('#tabs .chip:text-is("백테스트")'); await page.waitForTimeout(150);
    await page.click('#main .pill.solid'); await page.waitForSelector('text=이 결과의 한계');
    const bt = await page.evaluate(() => document.querySelector('#main').innerText);
    check(/정밀도/.test(bt) && /미래 데이터 누수/.test(bt) && /워크포워드/.test(bt), name + ' 백테스트: precision, leaks, walk-forward');
    check(read('backtest').biases.every(b => bt.includes(b.slice(0, 20))), name + ' 백테스트: every bias the engine named is shown');
    check(await sideways(page) <= 0, name + ' 백테스트: no sideways scroll');
    // 지시서 §15: the members are the radar's then by default; today's list is a switch away, its survivorship said.
    check(btAsked.length > 0 && !btAsked[btAsked.length - 1].includes('members='), name + ' 백테스트: the default asks for the members then');
    check(/그날의 구성 종목/.test(bt) && /다음 거래일 시가/.test(bt) && /사는 날: 신호 다음 거래일 시가/.test(bt), name + ' 백테스트: the fill (next open) and the members are said');
    const sigRows = await page.evaluate(() => [...document.querySelectorAll('#main table')].pop().querySelectorAll('tbody tr').length);
    check(sigRows === read('backtest').signal_list.length && await page.evaluate(() => [...document.querySelectorAll('#main table')].pop().querySelector('tbody tr').title.length > 0),
      name + ' 백테스트: each signal row lists its members (' + sigRows + ')');
    const memH = await page.evaluate(() => { const b = document.querySelector('.bt-members'); const r = b.getBoundingClientRect(); return [r.height, b.innerText]; });
    check(memH[0] > 0 && memH[0] <= 40 && /그날 구성/.test(memH[1]) && /오늘 구성/.test(memH[1]), name + ' 백테스트: the members switch is a small one (' + memH[0] + 'px)');
    await page.click('.bt-members button:has-text("오늘 구성")'); await page.waitForSelector('text=생존 편향: 오늘의');
    check(btAsked[btAsked.length - 1].includes('members=today') && /오늘의 구성 종목 \(생존 편향\)/.test(await page.evaluate(() => document.querySelector('#main').innerText)),
      name + ' 백테스트: 오늘 구성 asks for today\'s list and says its survivorship');
    await page.click('.bt-members button:has-text("그날 구성")'); await page.waitForSelector('text=그날 레이더에 있던 것만');
    check(!btAsked[btAsked.length - 1].includes('members='), name + ' 백테스트: back to the members then');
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
    check(/독립 출처로 확인/.test(d) && /루머/.test(d) && /보도 2번/.test(d) && /처음 본 날/.test(d), 'detail: the NIST catalyst confirmed by its pages, reported twice as one event; the X rumor apart');
    check(/nist\.gov · 말함/.test(d) && /출처 미확인/.test(d) && /지어낸 주소일 수 있어요/.test(d) && /날짜 모름/.test(d), 'detail: what a page said, an address that leads nowhere, an unknown date said as unknown');
    check(/AI의 검색 결과에 없던 주소/.test(d), 'detail: addresses the model\'s own search never returned are marked');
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
    // While the look runs, the bar says so; when it ends, the app's words (done, or why not) are shown.
    const looking = await page.evaluate(() => ({ on: document.querySelector('#running').classList.contains('on'), doing: document.querySelector('#doing').textContent }));
    check(looking.on && /AI 조사 중/.test(looking.doing) && /반박/.test(looking.doing), 'detail: the bar shows the running look ' + JSON.stringify(looking));
    await page.evaluate(() => window.radarResearched('pqc', '조사하지 못했어요 · ChatGPT: 한도에 닿았어요'));
    const after = await page.evaluate(() => ({ on: document.querySelector('#running').classList.contains('on'), toast: document.querySelector('#toast').textContent }));
    check(!after.on && /조사하지 못했어요/.test(after.toast), 'detail: a failed look is said as failed, not 마쳤어요 ' + JSON.stringify(after));
    if (shots) await page.screenshot({ path: path.join(shots, 'radar_detail.png') });
    // The stage the theme is in, said in words under it, and 단계 설명 opens on that stage over the theme's page; back closes the
    // explanation and keeps the page.
    const st = JSON.parse(fs.readFileSync(path.join(SAMPLE, 'detail', 'pqc.json'), 'utf8')).state, meaning = read('overview').states.find(x => x.id === st).meaning;
    check((await page.evaluate(() => document.querySelector('#detail').innerText)).includes(meaning), 'detail: the stage in words (' + meaning + ')');
    await page.click('#detail .qa:text-is("단계 설명")'); await page.waitForSelector('#guide.on .gd.on');
    const over = await page.evaluate(() => ({ id: document.querySelector('#guide .gd.on').dataset.id,
      top: document.elementFromPoint(innerWidth / 2, innerHeight / 2).closest('#guide') !== null }));
    check(over.id === st && over.top, 'detail: 단계 설명 opens on its stage, over the page ' + JSON.stringify(over));
    check(await page.evaluate(() => window.radarBack() === true && !document.querySelector('#guide.on') && !!document.querySelector('#detail.on') && document.body.style.overflow === 'hidden'),
      'detail: back closes the explanation first, the page stays');
    await page.click('#detail .qa:text-is("점수 설명")'); await page.waitForSelector('#guide.on .gd');
    check(await page.evaluate(() => document.querySelectorAll('#guide .gd').length === 8), 'detail: 점수 설명 from the scores card');
    await page.click('#guide .ghead .icon'); await page.waitForTimeout(60);
    check(await page.evaluate(() => !document.querySelector('#guide.on') && !!document.querySelector('#detail.on')), 'detail: ✕ closes the explanation');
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
    check(/실시간 아님/.test(t.banner) && /마지막 거래/.test(t.banner) && /분 전/.test(t.banner) && /보통 장중 비율/.test(t.banner), 'session: the trade time, the delay, never real time, where the share came from');
    if (shots) await page.screenshot({ path: path.join(shots, 'radar_live.png') });
    await page.close();
  }

  // After the close, before Nasdaq posts the day's bars (준: "마감한지가 한참됐는데;;"): the run is the closed session's from its
  // last quotes, said as that (마감 시세 · 잠정), never as a session's (장중, 지연 시세, 추정); the next run within the hour.
  for (const [w, hgt, name] of [[412, 860, 'phone'], [841, 701, 'fold']]) {
    const night = Date.parse('2026-12-04T02:00:00Z');
    const { page, errors } = await open(browser, w, hgt, { overview: () => read('overview_closing'), picks: () => read('picks_closing') }, night + 2 * 60000);
    const t = await page.evaluate(() => ({ banner: document.querySelector('#main .banner') && document.querySelector('#main .banner').innerText, sub: document.querySelector('#sub').textContent,
      fresh: document.querySelector('#freshText').textContent, cls: document.querySelector('#fresh').className,
      clipped: document.querySelector('#freshText').scrollWidth > document.querySelector('#freshText').clientWidth + 1 }));
    check(/기준 2026-12-03 마감 시세 · 잠정/.test(t.sub) && !/장중/.test(t.sub), name + ' closing: the bar says the close from quotes ' + JSON.stringify(t.sub));
    check(!!t.banner && /잠정/.test(t.banner) && /마감 시세/.test(t.banner) && /일봉이 오면 확정/.test(t.banner) && /마감 시세 · 감시 종목 \d+개 · Nasdaq 일봉이 아직 없어 종가·하루 거래량으로 계산/.test(t.banner) && (t.banner.match(/잠정/g) || []).length === 1 && !/지연 시세|추정|장중 비율/.test(t.banner),
      name + ' closing: the banner is the close\'s, not a session\'s ' + JSON.stringify(t.banner));
    check(/\bwarn\b/.test(t.cls) && t.fresh === '12/3 마감 시세 · 일봉 전 · 2분 전 새로 고침 · 다음 12:00' && !t.clipped, name + ' closing: the top line, the next run within the hour ' + JSON.stringify(t));
    await page.click('#fresh');
    const more = await page.evaluate(() => document.querySelector('#freshMore').innerText);
    check(/마감 시세 잠정: 감시 종목 \d+개의 2026-12-03 종가·거래량/.test(more) && /1시간 안에 다시/.test(more), name + ' closing: a tap says why ' + JSON.stringify(more));
    await page.click('#tabs .chip:text-is("순환")');
    const periods = await page.$$eval('#main .sw button', b => b.map(x => x.textContent));
    check(periods.join(',') === '1일,5일,20일,60일', name + ' closing: the rotation period is the daily one ' + periods.join(','));
    await page.click('#tabs .chip:text-is("추천")'); await page.waitForSelector('#main .pk');
    const p = await page.evaluate(() => ({ banner: document.querySelector('#main .banner') && document.querySelector('#main .banner').innerText,
      note: [...document.querySelectorAll('#main .note')].map(n => n.innerText).join(' | ') }));
    check(/일봉 전이라 마감 시세로 매긴 순위/.test(p.banner || '') && /마감 시세\(잠정\)/.test(p.note) && !/장중/.test(p.banner + p.note), name + ' closing: the picks say it ' + JSON.stringify(p));
    check((await sideways(page)) <= 0 && errors.length === 0, name + ' closing: no sideways scroll, no page errors ' + JSON.stringify(errors.slice(0, 3)));
    if (shots) { await page.click('#tabs .chip:text-is("개요")'); await page.screenshot({ path: path.join(shots, 'radar_closing_' + name + '.png') }); }
    await page.close();
  }

  // Whether it is up to date, on every tab (준: "제대로 최신으로 갱신중인지 알 수가 없어"): a dot, the session quotes' newest trade,
  // how long ago it refreshed and when next, amber for a session on the last close, red for a failed or late refresh; a tap says why.
  {
    const evening = Date.parse('2026-12-03T01:30:00Z'), session = Date.parse('2026-12-03T16:00:00Z');
    const fresh = page => page.evaluate(() => { const b = document.querySelector('#fresh'), r = b.getBoundingClientRect();
      return { hidden: b.hidden, cls: b.className, text: document.querySelector('#freshText').textContent, h: r.height, w: r.width, more: document.querySelector('#freshMore').hidden,
        moreText: document.querySelector('#freshMore').innerText, label: b.getAttribute('aria-label'), clipped: document.querySelector('#freshText').scrollWidth > document.querySelector('#freshText').clientWidth + 1 }; });
    for (const [w, hgt, name] of [[412, 860, 'phone'], [841, 701, 'fold']]) {
      const { page, errors } = await open(browser, w, hgt, null, evening + 3 * 60000);
      let f = await fresh(page);
      check(!f.hidden && /\bok\b/.test(f.cls) && f.text === '3분 전 새로 고침 · 다음 23:50' && f.h <= 30, name + ' freshness: after the close, up to date ' + JSON.stringify(f));
      check(/최신/.test(f.label), name + ' freshness: TalkBack hears the level ' + f.label);
      await page.click('#fresh');
      f = await fresh(page);
      check(!f.more && /마감 일봉 2026-12-02/.test(f.moreText) && /가장 최근 마감/.test(f.moreText) && /마지막 새로 고침 .* 자동/.test(f.moreText) && /다음 자동 새로 고침/.test(f.moreText),
        name + ' freshness: a tap says why ' + JSON.stringify(f.moreText));
      await page.clock.runFor(5 * 60000);
      f = await fresh(page);
      check(f.text.startsWith('8분 전 새로 고침'), name + ' freshness: the minutes count on ' + f.text);
      for (const tab of ['히트맵', '설정']) {
        await page.click('#tabs .chip:text-is("' + tab + '")');
        check(!(await fresh(page)).hidden && (await sideways(page)) <= 0, name + ' freshness: shown on ' + tab + ', no sideways scroll');
      }
      if (shots) { await page.click('#tabs .chip:text-is("개요")'); await page.screenshot({ path: path.join(shots, 'radar_fresh_' + name + '.png') }); }
      check(errors.length === 0, name + ' freshness: no page errors ' + JSON.stringify(errors.slice(0, 3)));
      await page.close();
    }
    {
      const { page } = await open(browser, 412, 860, { overview: () => read('overview_live') }, session + 60000);
      const f = await fresh(page);
      check(/\bok\b/.test(f.cls) && f.text === '시세 00:55 · 1분 전 새로 고침 · 다음 01:20', 'freshness: in a session, the quotes\' newest trade ' + JSON.stringify(f.text));
      await page.click('#fresh');
      check(/장중 잠정: 감시 종목 \d+개의 오늘 시세/.test((await fresh(page)).moreText) && /실시간 아님/.test((await fresh(page)).moreText), 'freshness: …said provisional, never real time');
      await page.close();
    }
    const variant = change => () => { const o = read('overview'); Object.assign(o.freshness, change); return o; };
    for (const [change, cls, words, what] of [
      [{ level: 'warn', flags: ['장중 반영 안 됨'], phase: 'REGULAR' }, 'warn', /^장중 반영 안 됨 · 3분 전 새로 고침/, 'a session on the last close is amber'],
      [{ level: 'bad', last_ok: false, last_error: 'HTTP 429', overdue: true }, 'bad', /^새로 고침 실패 3분 전 · 다음 예정 지남$/, 'a failed, late refresh is red'],
      [{ level: 'warn', auto: false, next_at: 0 }, 'warn', /^3분 전 새로 고침 · 자동 꺼짐$/, 'refresh off is said'],
      [{ level: 'warn', flags: ['12/3 마감 아직'], latest: false }, 'warn', /^12\/3 마감 아직 · /, 'the latest close not in yet is said']]) {
      const { page } = await open(browser, 412, 860, { overview: variant(change) }, evening + 3 * 60000);
      const f = await fresh(page);
      check(new RegExp('\\b' + cls + '\\b').test(f.cls) && words.test(f.text) && !f.clipped, 'freshness: ' + what + ' ' + JSON.stringify(f.text));
      await page.close();
    }
  }

  // When a signal was first seen in a session, and what the close said (지시서 §16); members' shares so far apart from the estimate (§5).
  for (const [w, hgt] of [[412, 860], [841, 701]]) {
    const live = read('detail_live');
    const { page } = await open(browser, w, hgt, { overview: () => read('overview_live'), detail: () => live });
    const n0 = await page.evaluate(() => [...document.querySelectorAll('#main .card')].find(x => x.querySelector('h2') && x.querySelector('h2').textContent === '장중 감지').querySelectorAll('.row').length);
    await page.evaluate(() => [...document.querySelectorAll('#main .card')].find(x => x.querySelector('h2') && x.querySelector('h2').textContent === '장중 감지').querySelector('button.more').click());
    const n1 = await page.evaluate(() => [...document.querySelectorAll('#main .card')].find(x => x.querySelector('h2') && x.querySelector('h2').textContent === '장중 감지').querySelectorAll('.row').length);
    check(n0 === 8 && n1 > 8, w + ' detections: eight at first, the rest on asking (' + n0 + ' → ' + n1 + ')');
    const d = await page.evaluate(() => {
      const c = [...document.querySelectorAll('#main .card')].find(x => x.querySelector('h2') && x.querySelector('h2').textContent === '장중 감지');
      return c ? { text: c.innerText, tags: [...c.querySelectorAll('.tag')].map(t => t.textContent) } : null;
    });
    check(!!d && d.tags.includes('마감 확인') && d.tags.includes('마감 뒤 취소') && d.tags.includes('장중 잠정'), w + ' detections: confirmed, invalidated and pending ' + JSON.stringify(d && d.tags.slice(0, 8)));
    check(!!d && /처음 /.test(d.text) && /하루 거래량 \d+% 시점/.test(d.text) && /30일 장중 감지 · 확인 \d+ · 취소 \d+/.test(d.text), w + ' detections: when, how far into the day, the tally');
    check(!!d && /마감 기준/.test(d.text) && /감지 뒤 마감까지 SPY 대비/.test(d.text) && /살 수 있었다는 뜻은 아니에요/.test(d.text), w + ' detections: why a sighting was dropped, the move after, and what that is not');
    check(await sideways(page) <= 0, w + ' detections: no sideways scroll');
    await page.evaluate(id => window.openDetail && window.openDetail(id), live.id);
    await page.waitForTimeout(150);
    const m = await page.evaluate(() => document.querySelector('#detail') ? document.querySelector('#detail').innerText : '');
    check(/장중 실제 [\d.]+[MK]?주/.test(m) && /하루 추정 [\d.]+[MK]?주/.test(m) && !/같은 시각 [\d.]+배/.test(m), w + ' detail: shares so far apart from the day\'s estimate, no same-time ratio made up');
    check(/지금까지 거래된 주식 수/.test(m) && /3거래일 넘게 모은 종목만/.test(m), w + ' detail: what each number is');
    if (shots) await page.screenshot({ path: path.join(shots, 'radar_detections_' + w + '.png'), fullPage: false });
    await page.close();
  }

  // Corporate actions (지시서 §7): a member's split rescaled, one suspected (left out of the signals), a ticker followed; the price basis.
  for (const [w, hgt] of [[412, 860], [841, 701]]) {
    const det = read('detail/quantum_security_chips');
    det.actions = { LAES: read('actions_example').list };
    det.member_list = det.member_list.map(x => x.symbol === 'LAES' ? Object.assign({}, x, { active: false, excluded: false, excluded_why: '티커 변경 → LAESN (SEC CIK 1951222)' }) : x);
    const { page } = await open(browser, w, hgt, { detail: () => det });
    await page.evaluate(id => window.openDetail && window.openDetail(id), det.id);
    await page.waitForTimeout(150);
    const r = await page.evaluate(() => {
      const row = [...document.querySelectorAll('#detail tr')].find(t => t.querySelector('.sym') && t.querySelector('.sym').textContent === 'LAES');
      return { row: row ? row.innerText : '', tags: row ? [...row.querySelectorAll('.tag')].map(t => t.textContent) : [], all: document.querySelector('#detail').innerText };
    });
    check(/10:1 분할 반영 \(2026-11-20부터/.test(r.row) && /5:1 분할 추정 · 2026-12-02 하루 -80%/.test(r.row) && /신호에서 빼요/.test(r.row) && /티커 변경 LAES → LAESN \(SEC CIK 1951222\)/.test(r.row),
      w + ' actions: the engine\'s words on the member ' + JSON.stringify(r.row.slice(0, 300)));
    check(r.tags.includes('반영') && r.tags.includes('분할 추정') && r.tags.includes('티커'), w + ' actions: tagged ' + JSON.stringify(r.tags));
    check(/끝남: 티커 변경 → LAESN/.test(r.row), w + ' actions: a member that ended says why');
    check(/가격 기준: 분할 반영·배당 미반영/.test(r.all), w + ' actions: the price basis under the members');
    check(await sideways(page) <= 0, w + ' actions: no sideways scroll');
    if (shots) {
      await page.evaluate(() => { const row = [...document.querySelectorAll('#detail tr')].find(t => t.querySelector('.sym') && t.querySelector('.sym').textContent === 'LAES'); row && row.scrollIntoView({ block: 'center' }); });
      await page.screenshot({ path: path.join(shots, 'radar_actions_' + w + '.png'), fullPage: false });
    }
    await page.close();
  }

  // Early discovery (지시서 §1, core/radar/Early): the fixture's Dec 2 close (no early stocks: the quantum names had all run, and the
  // panel's coverage said), then the made market's early card: groups beyond chance, candidates with the engine's reasons, a tap
  // opens the numbers; the overview shows a few and leads to 신규; readable in light and dark, no sideways scroll.
  for (const [w, hgt] of [[412, 860], [841, 701]]) {
    const real = read('overview');
    {
      const { page } = await open(browser, w, hgt);
      const t = await page.evaluate(() => { const c = [...document.querySelectorAll('#main .card')].find(x => /초기 신호/.test(x.querySelector('h2') ? x.querySelector('h2').textContent : '')); return c ? c.innerText : ''; });
      check(/눈에 띄는 초기 신호가 없어요/.test(t) && t.includes(real.early.note) && /시장 전체 패널 60\/60/.test(t) === false && /지난 일봉 채울 종목 76개 남음/.test(t) && /12\/02 마감 기준/.test(t),
        w + ' early (Dec 2 fixture): none, with what the panel covers ' + JSON.stringify(t.slice(0, 260)));
      const folded = await page.evaluate(() => { const d = document.querySelector('#main details'); return d ? d.textContent : ''; });
      check(/이미 많이 올라 초기 신호에서 뺀 종목 4개/.test(t) && /같이 움직였지만 이미 오른 묶음: LAES·BTQ·ARQQ/.test(folded) && /BTQ 5일 156%/.test(folded), w + ' early (Dec 2 fixture): the quantum names that ran, said apart ' + JSON.stringify(folded.slice(0, 200)));
      await page.close();
    }
    const ex = read('early_example');
    const ov = Object.assign({}, real, { early: ex });
    const { page } = await open(browser, w, hgt, { overview: () => ov });
    for (const scheme of ['light', 'dark']) {
      await page.emulateMedia({ colorScheme: scheme }); await page.reload(); await page.waitForSelector('#main .card');
      const r = await page.evaluate(() => {
        const rgb = c => { const m = c.match(/[\d.]+/g).map(Number); return /^color\(/.test(c) ? m.slice(0, 3).map(x => x * 255) : m.slice(0, 3); };
        const lum = c => { const [r, g, b] = rgb(c).map(x => { x /= 255; return x <= 0.04045 ? x / 12.92 : ((x + 0.055) / 1.055) ** 2.4; }); return 0.2126 * r + 0.7152 * g + 0.0722 * b; };
        const ratio = (a, b) => { const x = lum(a), y = lum(b); return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05); };
        const c = [...document.querySelectorAll('#main .card')].find(x => /초기 신호/.test(x.querySelector('h2') ? x.querySelector('h2').textContent : ''));
        const rows = c ? [...c.querySelectorAll('[data-early]')] : [];
        return { syms: rows.map(x => x.dataset.early), text: c ? c.innerText : '', worst: Math.min(...rows.map(x => { const b = x.querySelector('.rk'); return ratio(getComputedStyle(b).color, getComputedStyle(b).backgroundColor); })),
          order: [...document.querySelectorAll('#main .card h2')].map(x => x.textContent).slice(0, 4) };
      });
      check(r.syms.join() === ex.candidates.slice(0, 5).map(x => x.symbol).join(), w + ' early ' + scheme + ': the overview shows the first five ' + r.syms.join(','));
      check(r.text.includes(ex.groups[0].label) && /우연 기준/.test(r.text) && r.text.includes(ex.candidates[0].why[0]), w + ' early ' + scheme + ': the group and the engine\'s reasons');
      check(r.worst >= 4.5, w + ' early ' + scheme + ': scores readable on their color (worst ' + r.worst.toFixed(2) + ':1)');
      check(r.order.indexOf('가격 반영 전 · 초기 신호') >= 0 && r.order.indexOf('가격 반영 전 · 초기 신호') < r.order.indexOf('발화 점수 순'), w + ' early ' + scheme + ': before the scores on the overview ' + r.order.join(' / '));
      check(await sideways(page) <= 0, w + ' early ' + scheme + ': no sideways scroll');
      if (shots) {
        await page.evaluate(() => { const c = [...document.querySelectorAll('#main .card')].find(x => /초기 신호/.test(x.innerText)); c && c.scrollIntoView({ block: 'start' }); });
        await page.screenshot({ path: path.join(shots, 'radar_early_' + w + '_' + scheme + '.png'), fullPage: false });
      }
    }
    await page.emulateMedia({ colorScheme: 'light' }); await page.reload(); await page.waitForSelector('#main .card');
    await page.click('#main button.more:has-text("신규 탭")'); await page.waitForTimeout(150);
    const tab = await page.evaluate(() => ({ on: document.querySelector('#tabs .chip.on').textContent, rows: [...document.querySelectorAll('#main [data-early]')].map(x => x.dataset.early), text: document.querySelector('#main').innerText }));
    check(tab.on === '신규' && tab.rows.length === Math.min(12, ex.candidates.length) && /백테스트로 맞추지 않음/.test(tab.text) && /매수·매도 신호가 아니에요/.test(tab.text)
      && new RegExp('이미 많이 올라 초기 신호에서 뺀 종목 ' + ex.moved.length + '개').test(tab.text), w + ' early 신규: every candidate, the method, not advice, what was left out');
    await page.click('#main [data-early] >> nth=0'); await page.waitForTimeout(100);
    const open1 = await page.evaluate(() => { const x = document.querySelector('#main [data-early]'); return { exp: x.getAttribute('aria-expanded'), t: x.innerText }; });
    check(open1.exp === 'true' && /5일 [-\d.]+σ/.test(open1.t) && /평소 하루 [\d.]+%/.test(open1.t) && /베타/.test(open1.t), w + ' early 신규: a tap opens the numbers ' + JSON.stringify(open1.t.slice(-160)));
    if (shots) await page.screenshot({ path: path.join(shots, 'radar_early_tab_' + w + '.png'), fullPage: false });
    await page.click('#main [data-early] >> nth=0'); await page.waitForTimeout(100);
    check(await page.evaluate(() => document.querySelector('#main [data-early]').getAttribute('aria-expanded')) === 'false', w + ' early 신규: a second tap closes it');
    check(await sideways(page) <= 0, w + ' early 신규: no sideways scroll');
    await page.close();
  }

  // News, policy, papers and filings (지시서 §2, §14): the narratives found outside the themes on 신규, each source in the data card,
  // a theme's attention with what it was made of (자료 부족 when too little).
  for (const [w, hgt] of [[412, 860], [841, 701]]) {
    const real = read('overview'), nx = read('narratives_example');
    // the sample's market lists INTC but not AMKR, so its narrative was not registered (two listed companies needed): one is put in here
    check(nx.found.length === 1 && (real.narratives || {}).registered && real.narratives.registered.length === 0 && real.narratives.found.length === 1,
      w + ' news: the sample has a narrative outside the themes, not registered with one listed company');
    const found = nx.found.map(f => Object.assign({}, f, { tickers: ['AMKR', 'INTC'], companies: ['AMKOR TECHNOLOGY, INC.', 'INTEL CORP'] }));
    const registered = [{ key: 'n_x', theme: 'c_glass_core', name: 'glass core · core substrate', at: real.narratives.at }];
    const ov = Object.assign({}, real, { narratives: Object.assign({}, real.narratives, { found, registered }) });
    const { page, errors } = await open(browser, w, hgt, { overview: () => ov });
    for (const scheme of ['light', 'dark']) {
      await page.emulateMedia({ colorScheme: scheme }); await page.reload(); await page.waitForSelector('#main .card');
      await page.click('#tabs .chip:text-is("신규")'); await page.waitForTimeout(200);
      const r = await page.evaluate(() => {
        const rgb = c => { const m = c.match(/[\d.]+/g).map(Number); return /^color\(/.test(c) ? m.slice(0, 3).map(x => x * 255) : m.slice(0, 3); };
        const lum = c => { const [r, g, b] = rgb(c).map(x => { x /= 255; return x <= 0.04045 ? x / 12.92 : ((x + 0.055) / 1.055) ** 2.4; }); return 0.2126 * r + 0.7152 * g + 0.0722 * b; };
        const ratio = (a, b) => { const x = lum(a), y = lum(b); return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05); };
        const cards = [...document.querySelectorAll('#main .card')];
        const c = cards.find(x => /먼저 보인 서사/.test(x.querySelector('h2') ? x.querySelector('h2').textContent : ''));
        if (!c) return null;
        const bg = getComputedStyle(c).backgroundColor;
        const links = [...c.querySelectorAll('.links button')];
        const tooWide = links.filter(b => b.getBoundingClientRect().right > c.getBoundingClientRect().right + 1).length;
        return { text: c.innerText, at: cards.indexOf(c), links: links.map(b => b.textContent), title: links.map(b => b.title), tooWide,
          worst: Math.min(...[...c.querySelectorAll('.tiny, .note, .links button, b')].map(x => ratio(getComputedStyle(x).color, getComputedStyle(x).backgroundColor === 'rgba(0, 0, 0, 0)' ? bg : getComputedStyle(x).backgroundColor))) };
      });
      check(r && r.at === 1, w + ' news ' + scheme + ': on 신규 right after the early signals (' + (r && r.at) + ')');
      check(r && r.text.includes(found[0].name) && /테마 밖/.test(r.text) && /이야기 4개 · 사이트 4곳/.test(r.text) && /공시에서 이 낱말을 쓴 회사: AMKR, INTC/.test(r.text),
        w + ' news ' + scheme + ': the narrative, how many stories and sites, the companies ' + JSON.stringify(r && r.text.slice(0, 240)));
      check(r && r.links.filter(t => / · /.test(t)).length >= 3 && r.links.some(t => /tomshardware\.com · Why glass core substrate/.test(t)), w + ' news ' + scheme + ': its stories as links (site · title)');
      check(r && /후보 테마로 등록:/.test(r.text) && r.text.includes(registered[0].name), w + ' news ' + scheme + ': the one registered as a candidate is named');
      check(r && /TF-IDF/.test(r.text) && /AI가 쓴 결과 수는 안 씀/.test(r.text) && /모은 글 15건/.test(r.text), w + ' news ' + scheme + ': how it was found, said');
      check(r && r.tooWide === 0, w + ' news ' + scheme + ': long titles stay inside the card');
      check(r && r.worst >= 4.5, w + ' news ' + scheme + ': text readable (worst ' + (r ? r.worst.toFixed(2) : '-') + ':1)');
      check(await sideways(page) <= 0, w + ' news ' + scheme + ': no sideways scroll');
      if (shots) {
        await page.evaluate(() => { const c = [...document.querySelectorAll('#main .card')].find(x => /먼저 보인 서사/.test(x.innerText)); c && c.scrollIntoView({ block: 'start' }); });
        await page.screenshot({ path: path.join(shots, 'radar_news_' + w + '_' + scheme + '.png'), fullPage: false });
      }
    }
    await page.emulateMedia({ colorScheme: 'light' }); await page.reload(); await page.waitForSelector('#main .card');
    await page.click('#tabs .chip:text-is("신규")'); await page.waitForTimeout(200);
    await page.click('#main .card:has(h2:text("먼저 보인 서사")) .links button >> nth=0');
    const opened = (await asked(page)).filter(x => x[0] === 'open').map(x => x[1]);
    check(opened.length === 1 && opened[0] === found[0].stories[0].url, w + ' news: a story opens through the app ' + opened[0]);
    // the data card: each news source with its clock and what it gave
    await page.click('#tabs .chip:text-is("개요")'); await page.waitForTimeout(150);
    const feeds = await page.evaluate(() => { const c = [...document.querySelectorAll('#main .card')].find(x => (x.querySelector('h2') || {}).textContent === '데이터'); return c ? c.innerText : ''; });
    check(/연방 관보/.test(feeds) && /6시간마다 · \d+건/.test(feeds) && /arXiv/.test(feeds) && /GDELT 테마별 기사 수/.test(feeds) && /GDELT 뉴스 목록/.test(feeds) && /Hacker News/.test(feeds),
      w + ' news: each source in the data status with its clock ' + JSON.stringify(feeds.slice(0, 300)));
    // a theme's attention: what it was made of, or 자료 부족
    const det = JSON.parse(fs.readFileSync(path.join(SAMPLE, 'detail', 'pqc.json'), 'utf8'));
    await page.evaluate(id => window.openDetail && window.openDetail(id), 'pqc'); await page.waitForSelector('[data-attention]');
    const att = await page.evaluate(() => document.querySelector('[data-attention]').innerText);
    check(det.attention && /^관심도 /.test(att) && /글 \d+건 · 사이트 \d+곳/.test(att) && (/GDELT/.test(att)), w + ' news: pqc\'s attention and what it was made of ' + JSON.stringify(att));
    const quiet = fs.readdirSync(path.join(SAMPLE, 'detail')).map(f => JSON.parse(fs.readFileSync(path.join(SAMPLE, 'detail', f), 'utf8'))).find(d => d.attention && d.attention.score === null && d.id);
    if (quiet) {
      await page.evaluate(() => window.closeDetail && window.closeDetail());
      await page.evaluate(id => window.openDetail && window.openDetail(id), quiet.id); await page.waitForTimeout(250);
      const qa = await page.evaluate(() => { const x = [...document.querySelectorAll('[data-attention]')].pop(); return x ? x.innerText : ''; });
      check(/관심도 자료 부족/.test(qa) && /자료 부족 · 10일 동안/.test(qa), w + ' news: a theme with too little is 자료 부족, not zero ' + JSON.stringify(qa));
    } else check(false, w + ' news: the sample has a theme with too little news');
    check(errors.length === 0, w + ' news: no page errors ' + JSON.stringify(errors));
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
    // AI looks run in their own queue: the strip says so while no refresh runs, and its own 멈추기 stops the looks only.
    await page.evaluate(() => window.radarStatus({ running: false, research: { running: true, doing: '기업 조사 · GPT', queued: 2, user_queued: 1 } }));
    const look = await page.evaluate(() => ({ strip: document.querySelector('#running').classList.contains('on'), doing: document.querySelector('#doing').textContent,
      stop: !document.querySelector('#rstop').hidden, go: document.querySelector('#go').textContent }));
    check(look.strip && /AI 조사 중/.test(look.doing) && /기업 조사/.test(look.doing) && /대기 2/.test(look.doing) && look.stop && look.go === '새로 고침',
      'research: the queue shows in the strip with its own stop ' + JSON.stringify(look));
    await page.click('#rstop');
    const after = await asked(page);
    check(after.some(x => x[0] === 'stopResearch') && !after.some(x => x[0] === 'stop'), 'research: its 멈추기 stops the looks, not a refresh');
    await page.evaluate(() => window.radarStatus({ running: true, doing: '테마 계산 중', research: { running: true, queued: 0 } }));
    check(await page.evaluate(() => document.querySelector('#rstop').hidden), 'research: during a refresh the top pill stops (no second button)');
    await page.close();
  }
  // 환승 before the radar's first 시작, and before any analysis: it says how it compares and takes two tickers.
  {
    const { page, errors } = await open(browser, 412, 860, { overview: () => ({ empty: true }), switch: () => ({ items: [], method: '', note: '' }) });
    await page.click('#tabs .chip:text-is("환승")'); await page.waitForSelector('#swa');
    const t = await page.evaluate(() => document.querySelector('#main').innerText);
    check(/이렇게 봐요/.test(t) && /A는 오르고 B는 내린/.test(t) && /주문하지 않아요/.test(t) && !/시작/.test(t.split('이렇게 봐요')[0]), 'empty 환승: works before 시작, says how it compares');
    await page.fill('#swa', 'IONQ'); await page.fill('#swb', 'LAES'); await page.press('#swb', 'Enter');
    check((await asked(page)).some(x => x[0] === 'switchStart' && x[1] === 'IONQ' && x[2] === 'LAES') && errors.length === 0, 'empty 환승: Enter starts it');
    await page.evaluate(() => { clearInterval(swPoll); swPoll = null; });
    await page.close();
  }

  // Settings: saved through the bridge; paid AIs only as ticked.
  {
    const { page } = await open(browser, 412, 860);
    await page.click('#tabs .chip:text-is("설정")'); await page.waitForSelector('text=돈이 드는 AI');
    const t = await page.evaluate(() => document.querySelector('#main').innerText);
    check(/ChatGPT/.test(t) && /Gemini/.test(t) && /학습에 쓰일 수 있어요/.test(t), 'settings: free AIs listed, Gemini as paid with its note');
    check(await sideways(page) <= 0, 'settings: no sideways scroll');
    await page.click('#main .sw button >> text=15분');
    await page.click('#main .pill.solid >> text=저장');
    const a = await asked(page);
    const s = a.find(x => x[0] === 'saveSettings');
    check(!!s && s[1].ai_calls_per_day === read('settings').ai_calls_per_day && s[1].ai_user_per_day === read('settings').ai_user_per_day, 'settings: the calls and the user\'s looks per day are saved apart ' + JSON.stringify(s && [s[1].ai_calls_per_day, s[1].ai_user_per_day]));
    check(!!s && s[1].every === 15 && Array.isArray(s[1].paid_ok) && s[1].paid_ok.length === 0 && s[1].alerts && s[1].alerts.min_score === 60, 'settings: saved through the app, no paid AI unticked ' + JSON.stringify(s && s[1]));
    if (shots) await page.screenshot({ path: path.join(shots, 'radar_settings.png'), fullPage: true });
    await page.close();
  }
  // Settings: the default quiet hours cover the US session, and that is said; an archived theme can be watched again;
  // a rotation period saved before ('intraday') reads as the daily one.
  {
    const answers = { settings: () => Object.assign(read('settings'), { engines: [],
      archived: [{ id: 'old_theme', name: '보관한 <b>테마</b>', group: 'AI·컴퓨팅', members: 4, since: '2026-11-20 09:00 KST' }] }) };
    const { page, errors } = await open(browser, 412, 860, answers);
    await page.evaluate(() => { localStorage.setItem('radar.rot', 'intraday'); localStorage.setItem('radar.tab', 'rotation'); });
    await page.reload(); await page.waitForSelector('#main .card');
    await page.click('#tabs .chip:text-is("순환")'); await page.waitForTimeout(200);
    const picked = await page.evaluate(() => ({ on: (document.querySelector('#main .sw button.on') || {}).textContent, dots: document.querySelectorAll('#main svg circle').length }));
    check(picked.on === (read('overview').provisional ? '장중' : '1일') && picked.dots >= 5, 'rotation: a saved 장중 reads as the daily period ' + JSON.stringify(picked));
    await page.click('#tabs .chip:text-is("설정")'); await page.waitForSelector('text=보관한 테마');
    const t = await page.evaluate(() => document.querySelector('#main').innerText);
    check(/미국 정규장은 한국 시각/.test(t), 'settings: the quiet hours over the US session are said');
    check(/보관한 <b>테마<\/b>/.test(t) && /종목 4개/.test(t), 'settings: the archived theme listed, its name as text');
    await page.click('#main .pill.sm >> text=다시 감시');
    const a = await asked(page);
    check(a.some(x => x[0] === 'setStatus' && x[1] === 'old_theme' && x[2] === 'active'), 'settings: 다시 감시 asks the app ' + JSON.stringify(a));
    check(await sideways(page) <= 0, 'settings: no sideways scroll with the archive');
    if (shots) await page.screenshot({ path: path.join(shots, 'radar_settings_archive.png'), fullPage: true });
    check(errors.length === 0, 'settings archive: no page errors ' + JSON.stringify(errors.slice(0, 3)));
    await page.close();
  }

  // 신규: a theme of your own goes to the app; a candidate is watched or kept.
  {
    const { page } = await open(browser, 412, 860);
    await page.click('#tabs .chip:text-is("신규")'); await page.waitForSelector('text=새 테마 후보');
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
    ], calls_per_day: 40, calls_left: 37, user_per_day: 12, user_left: 11,
      usage_today: { calls: 3, ok: 1, invalid: 1, errors: 1, paid_calls: 0, tokens_in: 5120, tokens_out: 840, tokens_partial: true },
      calls: [{ key: 'a#2', role: 'corporate', by: 'Grok · Grok 4.3', result: 'ok', ok: true, at_label: '2026-12-04 10:00 ET · 2026-12-05 00:00 KST', ms: 8200, tokens_in: 5120, tokens_out: 840, citations: 4, chars: 2100 },
        { key: 'a#1', role: 'corporate', by: 'ChatGPT · GPT-5.5', result: 'schema', ok: false, error: 'JSON의 형식이 달라 버렸어요: findings가 없어요', at_label: '2026-12-04 09:59 ET · 2026-12-04 23:59 KST', ms: 5100, tokens_in: -1, tokens_out: -1, citations: 0, chars: 900 },
        { key: 'a#0', role: 'corporate', by: 'Groq · GPT OSS 120B', result: 'error', ok: false, error: '429 Too Many Requests', at_label: '', ms: 300, tokens_in: -1, tokens_out: -1, citations: 0, chars: 0 }] });
    const { page, errors } = await open(browser, width, height, { desk });
    await page.click('#tabs .chip:text-is("AI 데스크")'); await page.waitForSelector('#main button.pick');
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
    // Requests apart from questions: today's calls by what came back, the tokens the providers reported, each call's line.
    const use = await page.evaluate(() => document.querySelector('#main').innerText);
    check(/37 \/ 40/.test(use) && /남은 AI 호출/.test(use) && /11 \/ 12/.test(use) && /남은 직접 조사/.test(use), name + ' 데스크: the calls and the user\'s looks left, apart');
    check(/호출 3 · 쓸 수 있는 답 1 · 형식이 틀린 답 1 · 오류 1/.test(use) && /5,120/.test(use) && /토큰을 알려 주지 않아/.test(use), name + ' 데스크: today\'s calls and tokens, unknown tokens said');
    await page.click('#main summary >> text=호출 기록');
    const callText = await page.evaluate(() => document.querySelector('#main details').innerText);
    check(/형식 다름/.test(callText) && /findings가 없어요/.test(callText) && /429/.test(callText) && /8\.2초/.test(callText), name + ' 데스크: each call with its result and error ' + JSON.stringify(callText.slice(0, 160)));
    check(await sideways(page) <= 0, name + ' 데스크: no sideways scroll with the calls open');
    if (shots) await page.screenshot({ path: path.join(shots, 'radar_' + name + '_desk_calls.png'), fullPage: true });
    await page.evaluate(() => document.querySelector('#main details').open = false);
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

  // 정렬 (준, 2026-12-04: "테마에 없는 급등 항목 상단 리스트를 클릭해서 정렬되는 기능이 안돼"; "히트맵에서 발화가 동점일 경우 다른
  // 가중치 높은 요소 점수에 따라 배열해야하는데 무작위로 배열되는 경향이"): a table's header sorts it (highest first, again the other
  // way, names A→Z, no value last, ties as they came), in place (the page does not jump, the tapped heading keeps the focus), kept per
  // table; themes that read the same 발화 keep the engine's order (core/radar/Radar.order: its parts by weight) on the overview, the
  // heatmap and the score table: here two that read 72, the engine's pick (71.6) before 72.4.
  const tied = read('overview');
  tied.themes = tied.themes.map(t => t.scores && t.scores.emerging && t.scores.emerging.v != null ? JSON.parse(JSON.stringify(t)) : t);
  const scored = tied.themes.filter(t => t.scores && t.scores.emerging && t.scores.emerging.v != null);
  const [hi, lo] = scored.slice(1, 3);
  check(hi && lo && hi.group === lo.group, 'sort: two scored themes of one group to tie (' + (hi && hi.name) + ', ' + (lo && lo.name) + ')');
  hi.scores.emerging.v = 71.6; lo.scores.emerging.v = 72.4;
  const unthemed = read('overview').movers.filter(x => !x.themed);
  const top30 = (key, d) => unthemed.map((x, i) => [x, i]).sort((a, b) => { const va = a[0][key], vb = b[0][key];
    if (va == null || vb == null) return (va == null) - (vb == null) || a[1] - b[1];
    return (typeof va === 'string' ? va.localeCompare(vb, 'ko') : va - vb) * d || a[1] - b[1]; }).slice(0, 30).map(x => x[0].symbol).join();
  for (const [width, height, name] of [[412, 860, 'phone'], [841, 701, 'fold']]) {
    const { page, errors } = await open(browser, width, height, { overview: () => tied });
    await page.evaluate(() => localStorage.clear());
    const firstTwo = await page.evaluate(() => { const c = [...document.querySelectorAll('#main .card')].find(x => /발화 점수 순/.test(x.querySelector('h2') ? x.querySelector('h2').textContent : ''));
      return [...c.querySelectorAll('tbody tr')].slice(1, 3).map(r => r.querySelector('td').textContent); });
    check(firstTwo.join() === [hi.name, lo.name].join(), name + ' 개요: two that read 72 in the engine\'s order ' + firstTwo.join(', '));
    await page.click('#tabs .chip:text-is("히트맵")'); await page.waitForTimeout(120);
    await page.click('#main .sw >> nth=0 >> button >> nth=0'); await page.waitForTimeout(60);
    await page.click('#main .sw >> nth=1 >> button >> nth=0'); await page.waitForTimeout(80);
    const tiles = await page.evaluate(() => [...document.querySelectorAll('#main .tile .nm')].map(x => x.textContent));
    check(tiles.indexOf(hi.name) >= 0 && tiles.indexOf(hi.name) === tiles.indexOf(lo.name) - 1, name + ' 히트맵 발화: the tie in the engine\'s order (' + tiles.slice(0, 4).join(', ') + ')');
    check(/같은 점수는 비중 큰 요소 순/.test(await page.evaluate(() => document.querySelector('#main .legend').innerText)), name + ' 히트맵: the legend says how a tie is ordered');
    await page.click('#main .sw >> nth=0 >> button >> nth=1'); await page.waitForTimeout(100);
    const table = await page.evaluate(() => ({ names: [...document.querySelectorAll('#main tbody td.name')].map(x => x.textContent),
      on: [...document.querySelectorAll('#main th[aria-sort]')].filter(x => x.getAttribute('aria-sort') !== 'none').map(x => x.innerText + ' ' + x.getAttribute('aria-sort')) }));
    check(table.names.indexOf(hi.name) === table.names.indexOf(lo.name) - 1 && table.on.length === 1 && /^발화/.test(table.on[0]) && /descending/.test(table.on[0]),
      name + ' 점수표: sorted by 발화, the tie in the engine\'s order ' + JSON.stringify(table.on));
    await page.click('#main .th-sort[data-k=name]'); await page.waitForTimeout(60);
    const byName = await page.evaluate(() => [...document.querySelectorAll('#main tbody td.name')].map(x => x.textContent));
    check(byName.join('|') === byName.slice().sort((a, b) => a.localeCompare(b, 'ko')).join('|'), name + ' 점수표: 테마 sorts by name');
    await page.click('#main .sw >> nth=0 >> button >> nth=0'); await page.waitForTimeout(60);
    // 신규 · 테마에 없는 급등
    await page.click('#tabs .chip:text-is("신규")'); await page.waitForTimeout(250);
    const mv = () => page.evaluate(() => { const c = [...document.querySelectorAll('#main .card')].find(x => x.querySelector('h2') && x.querySelector('h2').textContent === '테마에 없는 급등');
      const th = [...c.querySelectorAll('th')]; c.querySelector('thead').scrollIntoView({block: 'center'});
      return { syms: [...c.querySelectorAll('tbody tr')].map(r => r.querySelector('.sym').textContent).join(), head: c.querySelector('.head').innerText,
        sorted: th.filter(x => x.getAttribute('aria-sort') && x.getAttribute('aria-sort') !== 'none').map(x => x.innerText.replace(/\s+/g, '') + ':' + x.getAttribute('aria-sort')),
        heights: th.map(x => Math.round(x.getBoundingClientRect().height)), y: window.scrollY, focus: document.activeElement && document.activeElement.dataset ? document.activeElement.dataset.k : null }; });
    let t = await mv();
    check(t.syms === top30('dollars', -1) && t.sorted.join() === '거래대금▾:descending' && /73종목 중 30/.test(t.head),
      name + ' 급등: by 거래대금 as it came, the first 30 of ' + unthemed.length + ' ' + t.sorted.join());
    check(Math.max(...t.heights) <= 34 && Math.min(...t.heights) >= 30, name + ' 급등: compact headings ' + t.heights.join('/') + 'px');
    const tap = async k => { const y = await page.evaluate(() => window.scrollY); await page.click('#main .th-sort[data-k=' + k + ']'); await page.waitForTimeout(60); const r = await mv(); return Object.assign(r, { moved: Math.abs(r.y - y) }); };
    await mv();
    t = await tap('chg');
    check(t.syms === top30('chg', -1) && t.sorted.join() === '등락▾:descending' && t.focus === 'chg', name + ' 급등: 등락 tapped, the biggest gain first (of all ' + unthemed.length + ')');
    const yBefore = await page.evaluate(() => window.scrollY);
    await page.click('#main .th-sort[data-k=chg]'); await page.waitForTimeout(60);
    const yAfter = await page.evaluate(() => window.scrollY);
    t = await mv();
    check(t.syms === top30('chg', 1) && t.sorted.join() === '등락▴:ascending' && Math.abs(yAfter - yBefore) < 2, name + ' 급등: again, the other way, the page in place (' + yBefore + ' → ' + yAfter + ')');
    t = await tap('rel_vol');
    check(t.syms === top30('rel_vol', -1) && t.syms === top30('dollars', -1), name + ' 급등: 상대 거래량 (none known): no value stays as it came');
    t = await tap('symbol');
    check(t.syms === top30('symbol', 1) && t.sorted.join() === '종목▴:ascending', name + ' 급등: 종목 A→Z');
    t = await tap('cap');
    check(t.syms === top30('cap', -1), name + ' 급등: 시총 biggest first');
    check(await sideways(page) <= 0, name + ' 급등: no sideways scroll');
    if (shots) { await page.evaluate(() => [...document.querySelectorAll('#main .card')].find(x => x.querySelector('h2') && x.querySelector('h2').textContent === '테마에 없는 급등').scrollIntoView({block: 'start'})); await page.screenshot({ path: path.join(shots, 'radar_' + name + '_movers_sorted.png') }); }
    // kept: the same sort after leaving and coming back
    await page.reload(); await page.waitForSelector('#main .card');
    await page.click('#tabs .chip:text-is("신규")'); await page.waitForTimeout(250);
    t = await mv();
    check(t.syms === top30('cap', -1) && t.sorted.join() === '시총▾:descending', name + ' 급등: the sort kept after a reload');
    // 스캐너: each list sorts too, from its own order (급등 ↓)
    await page.click('#tabs .chip:text-is("스캐너")'); await page.waitForTimeout(250);
    const gain = read('scanner').gainers;
    const scan = () => page.evaluate(() => ({ syms: [...document.querySelectorAll('#main tbody tr')].map(r => r.querySelector('.sym').textContent).join(),
      sorted: [...document.querySelectorAll('#main th')].filter(x => x.getAttribute('aria-sort') && x.getAttribute('aria-sort') !== 'none').map(x => x.innerText.replace(/\s+/g, '') + ':' + x.getAttribute('aria-sort')).join() }));
    let sc = await scan();
    check(sc.syms === gain.map(x => x.symbol).join() && sc.sorted === '등락▾:descending', name + ' 스캐너 급등: as it came, shown sorted by 등락');
    await page.click('#main .th-sort[data-k=dollars]'); await page.waitForTimeout(60);
    sc = await scan();
    check(sc.syms === gain.map((x, i) => [x, i]).sort((a, b) => (b[0].dollars - a[0].dollars) || a[1] - b[1]).map(x => x[0].symbol).join(), name + ' 스캐너 급등: 거래대금 tapped');
    check(errors.length === 0, name + ' 정렬: no page errors ' + JSON.stringify(errors.slice(0, 3)));
    await page.close();
  }

  await browser.close();
  console.log(failures ? failures + ' failed' : 'all passed');
  process.exit(failures ? 1 : 0);
})().catch(e => { console.error(e); process.exit(1); });
