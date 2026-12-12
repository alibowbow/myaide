/*
  The LP page with 준's YouTube Music (준: "우측페이지 lp 카세트를 유튜브 뮤직과 연동시켜줘", "나의 구독중인 유튜브 뮤직을"): the piece as the
  app serves it (the live piece read into tests/browser/.cache, the app's fixes, the add-on), with a fake of the app's
  /__gyeot/ytm/… answers (PieceExtras → YtMusicLink, core/YtMusic.page) standing for YouTube Music's media session. Checked:
    - the source's pill (레코드 · 유튜브 뮤직) on the line under the title, kept for next time, its record on the platter;
    - the label, the picture, the bar and the cassette's paper label say what YouTube Music plays; the record turns only while
      it really plays, and the page follows it when it plays, pauses or changes its song by itself;
    - the keys send the right commands: ▶ Ⅱ (bar, tape) play and pause, ◀◀ ▶▶ previous and next, ■ stop, a seek (the arm set
      down, the place dragged) a seek in ms, a row of its queue that item; the VOLUME knob the phone's media volume;
    - the page plays nothing of its own then (its sound shut by the gate after the master, no file asked for, the app told
      src=ytm so it shows no notification and takes no focus), and going back to the records pauses nothing;
    - no 알림 접근: one line and one tap (/ytm/allow); no app: the Play Store; nothing playing: 틀기 ⌄ with 좋아요 표시한 음악 …;
    - the queue not shared: the track alone, said quietly; the VU needles read the levels the app sends.
  Why a file of its own: vinyl.test.js runs about eleven minutes; these run in about one, on the same harness's rules (a tap
  before sound, the 3D decks off but for the pictures). VINYL_ASSETS=<dir> serves another copy of assets/piece (the add-on
  as it was: every check here fails on it). VINYL_SHOTS=<dir> (default build/lp-ytmusic) saves ytm_turntable.png and
  ytm_cassette.png (412 px wide, the 3D decks on).
*/
const { chromium } = require('playwright');
const fs = require('fs'), path = require('path'), assert = require('assert');
const ROOT = path.join(__dirname, '../..');
const ASSETS = process.env.VINYL_ASSETS || path.join(ROOT, 'app/src/main/assets/piece');
const FIXES = JSON.parse(fs.readFileSync(path.join(ROOT, 'app/src/main/resources/dev/jun/gyeot/core/piece-057.json'), 'utf8'));
const LPH = 'https://lp.gyeot.local', PIECE = LPH + FIXES.path, KEY = 'testkey0123456789abcdef';
const COPY = path.join(__dirname, '.cache', '057-vinyl-listening-room.html');
const SHOTS = process.env.VINYL_SHOTS || path.join(ROOT, 'build/lp-ytmusic');
let failed = 0, passed = 0;
async function check(name, fn) {
  try { await fn(); passed++; console.log('PASS', name); } catch (e) { failed++; console.log('FAIL', name, '\n   ', String(e.message).split('\n').join('\n    ')); }
}
function tune(html, fixes) {
  let out = html;
  fixes.forEach((f, i) => {
    const at = out.indexOf(f.find);
    assert(at >= 0, 'fix ' + (i + 1) + ' not found: ' + f.why);
    out = out.slice(0, at) + f.put + out.slice(at + f.find.length);
  });
  return out;
}
const ADDON = /^\/__gyeot\/addon\/(vinyl\.css|vinyl\.js|deck3d\.js|tape\.js|tape3d\.js|kit3d\.js|walnut-(?:col|nor|rgh)\.jpg|cassette\/[a-z]+(?:-[a-z]+)?\.webp|sfx\/(?:eject_open|door_close)\.ogg|fonts\/pen\.css|fonts\/pen\/nanum-pen-script-(?:[0-9]{1,3}|latin)-400-normal\.woff2)$/;
const typeOf = n => ({ css: 'text/css', js: 'text/javascript', jpg: 'image/jpeg', webp: 'image/webp', ogg: 'audio/ogg', woff2: 'font/woff2' })[n.split('.').pop()];
const FRAME = '<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><style>html,body{margin:0;height:100%;background:#000;overflow:hidden}'
  + 'iframe{position:absolute;inset:0;width:100%;height:100%;border:0}</style></head><body><iframe sandbox="allow-scripts allow-same-origin allow-pointer-lock allow-forms" allow="autoplay" src="' + PIECE + '"></iframe>'
  + '<script>const f=document.querySelector("iframe");f.addEventListener("load",()=>f.contentWindow.postMessage({gyeot:"insets",top:24,bottom:24},new URL(f.src).origin));</script></body></html>';
/* An album cover as the app serves it from the session's bitmap (here a drawn one). */
const ART = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 120 120"><defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#f6b35a"/><stop offset=".55" stop-color="#d4495b"/><stop offset="1" stop-color="#3a2a7a"/></linearGradient></defs>'
  + '<rect width="120" height="120" fill="url(#g)"/><circle cx="84" cy="36" r="16" fill="#fff3c4" opacity=".9"/><path d="M0 92 Q30 70 60 88 T120 80 V120 H0z" fill="#1b1440" opacity=".85"/><text x="10" y="112" font-family="Georgia" font-size="13" fill="#fff">Palette</text></svg>';

/** YouTube Music's session as the app would tell it (core/YtMusic.page), changed by the page's keys as the app's session would be. */
function fakeYtm() {
  const Q = [{ id: 11, title: '좋은 날', artist: '아이유' }, { id: 12, title: '밤편지', artist: '아이유' }, { id: 13, title: 'Love wins all', artist: '아이유' }, { id: 14, title: 'Shopper', artist: '아이유' }];
  const y = { app: true, access: true, session: true, playing: false, at: 1, pos: 40, t: Date.now(), share: true, vol: 0.4, vu: 'level', sent: [], vols: [], allow: 0, store: 0, menus: [], starts: [], state: 0, lv: 0,
    locked: false, resumable: false, said: '', saidN: 0, fx: [], fxNow: '', tone: 'session', finds: [], ns: [] };
  y.cur = () => Q[y.at];
  y.where = () => y.pos + (y.playing ? (Date.now() - y.t) / 1000 : 0);
  y.set = o => { y.pos = y.where(); y.t = Date.now(); Object.assign(y, o); };
  y.json = lv => {
    const T = y.cur(), live = y.app && y.access && y.session;
    const line = !y.app ? '유튜브 뮤직 앱이 이 폰에 없어요' : !y.access ? '유튜브 뮤직을 이 판에 보이려면 알림 접근을 허용해 주세요' : !y.session ? '유튜브 뮤직이 쉬고 있어요 · 틀 것을 고르세요' : '';
    const fix = !y.app ? 'store' : !y.access ? 'notices' : !y.session ? 'menu' : '';
    return { app: y.app, access: y.access, session: live, state: live ? (y.playing ? 'playing' : 'paused') : 'none', playing: live && y.playing,
      id: live ? 't' + T.id : '', title: live ? T.title : '', artist: live ? T.artist : '', album: live ? 'Palette' : '', art: live ? 'art' + T.id : '',
      dur: live ? 210 : -1, pos: live ? y.where() : -1, rate: live && y.playing ? 1 : 0,
      can: { play: true, pause: true, stop: true, next: true, prev: true, seek: true, queue: y.share, search: false, uri: false },
      queue: live && y.share ? Q : [], at: live && y.share ? y.at : -1, shared: live && y.share, qtitle: live ? '좋아요 표시한 음악' : '', line, fix,
      vol: y.vol, vu: y.vu, lv: lv && y.playing ? [-14, -12, -11, -13, -15] : [], said: y.said, saidN: y.saidN,
      tone: { how: y.fxNow && y.fxNow !== 'off' ? y.tone : 'off', line: y.fxNow && y.fxNow !== 'off' && y.tone === 'refused' ? '폰이 막아 판 소리만' : '', ml: -18 } };
  };
  y.do = (c, ms, id) => {
    y.sent.push(c + (c === 'seek' ? ' ' + ms : c === 'queue' ? ' ' + id : ''));
    // no session: ▶ is a play key to the app (YtMusicLink: core/YtMusic.resumes), which resumes what it had when it can
    if (y.app && y.access && !y.session && (c === 'play' || c === 'toggle')) { if (y.resumable) { y.session = true; y.set({ playing: true }); } return 'button'; }
    if (!(y.app && y.access && y.session)) return false;
    if (c === 'play') y.set({ playing: true });
    else if (c === 'pause' || c === 'stop') y.set({ playing: false });
    else if (c === 'next') y.set({ at: Math.min(Q.length - 1, y.at + 1), pos: 0 });
    else if (c === 'previous') y.set({ at: Math.max(0, y.at - 1), pos: 0 });
    else if (c === 'seek') y.set({ pos: ms / 1000 });
    else if (c === 'queue') { const k = Q.findIndex(t => t.id === id); if (k >= 0) {
      // (gapQueue: YouTube Music skipping a song at a time, sharing no queue while it skips: 12/6 04:30 녹화)
      if (y.gapQueue) { const via = k < y.at ? y.at - 1 : y.at + 1; y.set({ share: false }); setTimeout(() => y.set({ at: via, pos: 0 }), y.gapQueue / 3); setTimeout(() => y.set({ at: k, pos: 0, playing: true, share: true }), y.gapQueue); }
      else if (y.slowQueue) setTimeout(() => y.set({ at: k, pos: 0, playing: true }), y.slowQueue); else y.set({ at: k, pos: 0, playing: true }); } }
    return true;
  };
  return y;
}

async function open(browser, html, y, o = {}) {
  const ctx = await browser.newContext({ viewport: o.viewport || { width: 412, height: 900 }, deviceScaleFactor: o.dsf || 2, hasTouch: true, isMobile: true });
  await ctx.addInitScript(d => { window.__GY_DECK = d; window.__GY_TAPE = d; }, o.deck || { off: true });
  if (o.init) await ctx.addInitScript(o.init);
  const page = await ctx.newPage();
  const errors = [], calls = { state: [], media: 0, lp: [] };
  page.on('pageerror', e => errors.push(e.message));
  page.on('console', m => { if (m.type() === 'error' && !/404|Failed to load resource/.test(m.text())) errors.push('console: ' + m.text()); });
  await page.route('**/*', async route => {
    const r = route.request(), u = new URL(r.url());
    if (u.host === 'gyeot.local' && u.pathname === '/frame.html') return route.fulfill({ body: FRAME, contentType: 'text/html' });
    if (u.origin !== LPH) return route.fulfill({ status: 404, body: '' });
    if (u.pathname === FIXES.path) return route.fulfill({ body: html, contentType: 'text/html; charset=utf-8' });
    const p = u.pathname;
    if (p === '/__gyeot/lib/three.module.js') return route.fulfill({ body: fs.readFileSync(path.join(ASSETS, 'three-0.170.0.module.min.js')), contentType: 'text/javascript' });
    const m = ADDON.exec(p);
    if (m) return route.fulfill({ body: fs.readFileSync(path.join(ASSETS, m[1])), contentType: typeOf(m[1]) });
    if (!p.startsWith('/__gyeot/') || u.searchParams.get('k') !== KEY) return route.fulfill({ status: 403, body: '' });
    const json = b => route.fulfill({ body: JSON.stringify(b), contentType: 'application/json' });
    if (p === '/__gyeot/music/list.json' && y.noHost) return route.fulfill({ status: 404, body: '' });
    if (p === '/__gyeot/ytm/state' || p === '/__gyeot/ytm/fx') y.ns.push([p.slice(14), +u.searchParams.get('n')]);
    if (p === '/__gyeot/music/list.json') return json(y.locked ? { locked: true, rev: -1, items: [], pick: '' } : { rev: 1, items: [], pick: '' });
    if (y.locked && p === '/__gyeot/ytm/state') return json({ locked: true });
    if (p === '/__gyeot/lp/state') { const st = Object.fromEntries(u.searchParams); delete st.k; calls.lp.push(st); return json({ cmd: '' }); }
    if (p === '/__gyeot/deck/stats') return route.fulfill({ status: 204, body: '' });
    if (p === '/__gyeot/ytm/state') { y.state++; if (u.searchParams.get('lv') === '1') y.lv++; if (u.searchParams.has('fx')) { y.fxNow = u.searchParams.get('fx'); y.bass = +u.searchParams.get('bass'); } return json(y.json(u.searchParams.get('lv') === '1')); }
    if (p === '/__gyeot/ytm/fx') { y.fx.push(u.searchParams.get('fx') + ' ' + u.searchParams.get('src')); y.fxNow = u.searchParams.get('src') === 'ytm' ? u.searchParams.get('fx') : 'off'; return json({ ok: true }); }
    if (p === '/__gyeot/ytm/find' && u.searchParams.get('q') === '한로로') { y.finds.push('한로로'); return json({ why: '', items: [
      { key: 'l:OLAK5uy_hanroroSongs01', title: '한로로 노래 전체', sub: '24곡 · 한로로 노래만 이어서 틀어요', mark: '≡', artist: true },
      ...['입춘', '사랑하게 될 거야', '0+0'].map((t, i) => ({ key: 'a:BBBBBBBBB0' + i + '.OLAK5uy_hanroroSongs01', title: t, sub: '한로로 · 이어서 한로로 노래', artist: true })),
      ...Array.from({ length: 44 }, (_, i) => ({ key: 'v:CCCCCCCCC' + String(i).padStart(2, '0'), title: '한로로 영상 ' + i, sub: 'HANRORO' }))] }); }
    if (p === '/__gyeot/ytm/find') { y.finds.push(u.searchParams.get('q')); return json({ why: '', items: [{ key: 'v:AAAAAAAAAA1', title: '밤편지 (Through the Night)', sub: '이지금 IU Official' }, { key: 'v:AAAAAAAAAA2', title: '밤편지 Live', sub: 'KBS Kpop' }] }); }
    if (p === '/__gyeot/ytm/do') { const r = y.do(u.searchParams.get('c'), +u.searchParams.get('ms'), +u.searchParams.get('id')); return json({ ok: !!r, how: r === 'button' ? 'button' : r ? 'session' : '', session: y.app && y.access && y.session }); }
    if (p === '/__gyeot/ytm/volume') { y.vols.push(+u.searchParams.get('v')); y.vol = +u.searchParams.get('v'); return json({ vol: y.vol }); }
    if (p === '/__gyeot/ytm/art') return route.fulfill({ body: ART, contentType: 'image/svg+xml' });
    if (p === '/__gyeot/ytm/allow') { y.allow++; return json({ via: 'app' }); }
    if (p === '/__gyeot/ytm/store') { y.store++; return json({ via: 'app' }); }
    if (p === '/__gyeot/ytm/menu') {
      y.menus.push(u.searchParams.get('in') || '');
      return json({ browse: 'refused', why: '유튜브 뮤직이 이 앱에는 둘러보기를 열어 주지 않아요', items: [], in: u.searchParams.get('in') || '', line: '유튜브 뮤직이 이 앱에는 둘러보기를 열어 주지 않아요 · 재생목록·앨범은 \'보관함의 재생목록\'을 눌러 앱에서 골라요',
        links: [{ key: 'liked', title: '좋아요 표시한 음악', sub: '유튜브 뮤직에서 좋아요를 누른 곡', plays: true }, { key: 'supermix', title: '내 슈퍼믹스', sub: '', plays: true }, { key: 'library', title: '보관함의 재생목록', sub: '', plays: false }] });
    }
    if (p === '/__gyeot/ytm/start') { y.starts.push(Object.fromEntries([...u.searchParams].filter(([k]) => k !== 'k'))); y.session = true; y.set({ at: 0, pos: 0, playing: true }); return json({ ok: true, how: u.searchParams.get('key') && u.searchParams.get('key').startsWith('v:') ? 'session' : 'app' }); }
    if (p.startsWith('/__gyeot/music/')) calls.media++;
    return route.fulfill({ status: 404, body: '' });
  });
  await page.goto('https://gyeot.local/frame.html');
  const frame = page.frames().find(f => f.url().startsWith(PIECE)) || await new Promise(res => page.on('frameattached', f => res(f)));
  await frame.waitForLoadState('load');
  return { page, ctx, frame, errors, calls };
}
const until = async (f, fn, arg, ms = 10000, what = '') => {
  try { await f.waitForFunction(fn, arg, { timeout: ms, polling: 100 }); }
  catch (e) { throw new Error('waited ' + ms + ' ms for ' + (what || fn.toString().slice(0, 140)) + ': ' + JSON.stringify(await f.evaluate(() => window.__gy && __gy.ytm && { src: __gy.ytm.source, on: __gy.ytm.on, a: __lp.albumIdx, playing: __lp.playing, busy: __lp.busy, pos: __lp.songPos, sent: __gy.ytm.sent }).catch(() => null))); }
};

(async () => {
  if (!fs.existsSync(COPY)) { console.log('SKIPPED: no copy of the piece in tests/browser/.cache (run vinyl.test.js once with a connection): nothing was checked.'); process.exit(2); }
  const html = tune(fs.readFileSync(COPY, 'utf8'), FIXES.fixes).split('__GY_KEY__').join(KEY);
  fs.mkdirSync(SHOTS, { recursive: true });
  const browser = await chromium.launch({ args: ['--autoplay-policy=user-gesture-required'] });
  try {
    await check('LP voice playback selects YouTube Music and sends the heard artist and title once', async () => {
      const player = fakeYtm();
      const deck = await open(browser, html, player);
      try {
        await until(deck.frame, () => window.__lp && __lp.ALBUMS.length === 5);
        const started = deck.page.waitForResponse(r => new URL(r.url()).pathname === '/__gyeot/ytm/start');
        await deck.page.evaluate(() => {
          const frame = document.querySelector('iframe');
          frame.contentWindow.postMessage({gyeot: 'lpSong', query: '안노로 입춘'}, 'https://lp.gyeot.local');
        });
        await started;
        await until(deck.frame, () => window.__gy.ytm.on);
        assert.deepStrictEqual(player.starts, [{q: '안노로 입춘'}]);
        assert.deepStrictEqual(deck.errors, []);
      } finally { await deck.ctx.close(); }
    });
    const y = fakeYtm();
    const { page, ctx, frame: f, errors, calls } = await open(browser, html, y);
    await check('one row of choices under the title (준: "메뉴가 … 체계가 없어"): 레코드 · 유튜브 뮤직, then 턴테이블 · 카세트; the records chosen at first', async () => {
      await until(f, () => document.querySelector('.gy-src') && window.__gy && __lp.ALBUMS.length === 5 && document.documentElement.classList.contains('gy-hassrc'), null, 10000, 'the pill and YouTube Music\'s record');
      const s = await f.evaluate(() => { const el = document.querySelector('.gy-src'), r = el.getBoundingClientRect(), b = [...el.querySelectorAll('button')], row = el.closest('.gy-ctls'), t = document.querySelector('.gy-tabs').getBoundingClientRect(),
          logo = document.querySelector('.logo').getBoundingClientRect(), shown = [...document.querySelectorAll('.gy-tabs button')].filter(x => getComputedStyle(x).display !== 'none').map(x => x.textContent);
        return { words: b.map(x => x.textContent), on: b.map(x => x.getAttribute('aria-checked')), row: !!row && row.parentNode === document.querySelector('.brand') && !!row.querySelector('.gy-tabs'), under: r.top >= logo.bottom - 1,
          sameLine: Math.abs((r.top + r.bottom) / 2 - (t.top + t.bottom) / 2) < 2, before: r.right <= t.left, tabs: shown, fxHidden: document.querySelector('.gy-fx').hidden, motto: getComputedStyle(document.querySelector('.brand > p')).display,
          h: Math.round(r.height), w: Math.round(r.width), right: Math.round(innerWidth - r.right), sw: document.scrollingElement.scrollWidth, iw: innerWidth, src: __gy.ytm.source }; });
      assert.deepStrictEqual(s.words, ['레코드', '유튜브 뮤직']);
      assert.deepStrictEqual(s.on, ['true', 'false']);
      assert(s.row && s.under && s.sameLine && s.before, 'one row under the title, the source then the machine: ' + JSON.stringify(s));
      assert.deepStrictEqual(s.tabs, ['턴테이블', '카세트'], 'the machines (no 곡목록: the bar\'s ≡ is the list)');
      assert(s.fxHidden, '효과 only while 유튜브 뮤직 is chosen');
      assert(s.sw <= s.iw, 'no sideways scroll');
      if (SHOTS) await page.screenshot({ path: path.join(SHOTS, 'menu_top_phone.png'), clip: { x: 0, y: 0, width: 412, height: 200 } });
      assert(s.h <= 34, 'as small as the machine pills: ' + s.h);
      assert(s.w < 200, 'only as wide as its words: ' + s.w);
      assert.strictEqual(s.src, 'page');
    });
    await check('유튜브 뮤직 chosen: its record on the platter, the label, the picture and the bar say what YouTube Music plays (paused: the record still)', async () => {
      await f.locator('.gy-src [data-src="ytm"]').tap();
      await until(f, () => __gy.ytm.on && !__lp.busy && document.getElementById('lab4t') && document.getElementById('lab4t').textContent === '밤편지', null, 12000, 'YouTube Music\'s record');
      await f.waitForTimeout(600);
      const s = await f.evaluate(() => ({ kept: localStorage.getItem('gy.lp.src'), t: document.getElementById('lab4t').textContent, a: document.getElementById('lab4a').textContent,
        shown: getComputedStyle(document.getElementById('lab4')).display, art: document.getElementById('lab4art').getAttribute('href'), bar: document.querySelector('#gyBar .gy-t').textContent,
        cover: document.getElementById('cover').style.backgroundImage, playing: __lp.playing, omega: __lp.omega, pos: __lp.songPos }));
      assert.strictEqual(s.kept, 'ytm', 'kept for next time');
      assert.strictEqual(s.t, '밤편지'); assert.strictEqual(s.a, '아이유');
      assert.notStrictEqual(s.shown, 'none');
      assert(/\/__gyeot\/ytm\/art\?v=art12/.test(s.art || ''), 'the album art on the record\'s label: ' + s.art);
      assert(/ytm\/art/.test(s.cover), 'and on the cover in the liner notes');
      const liner = await f.evaluate(() => { const l = document.getElementById('liner'); return l ? { t: l.textContent.trim(), shown: getComputedStyle(l).display } : null; });
      assert(!liner || (liner.t === '' && liner.shown === 'none'), '준: "이 안내 없애줘" — no explanation under the cover: ' + JSON.stringify(liner));
    const named = await f.evaluate(() => ({ h1: document.querySelector('.brand h1').textContent, title: document.title,
      walnut: [...document.querySelectorAll('h1, svg text, svg textPath, .face-foot span')].map(e => e.textContent).filter(t => /walnut/i.test(t)) }));
    assert(named.h1 === 'Deulperae Hi-Fi' && named.title === 'Deulperae Hi-Fi' && !named.walnut.length, '준: "앱이름 deulperae야" — our name, no Hi-Fi Walnut: ' + JSON.stringify(named));
      assert(/밤편지/.test(s.bar), 'the bar: ' + s.bar);
      assert.strictEqual(s.playing, false, 'YouTube Music paused: the page does not play');
      assert(s.omega < 1, 'the record still');
      assert(Math.abs(s.pos - 40) < 2, 'at YouTube Music\'s place: ' + s.pos);
    });
    await check('YouTube Music plays by itself: the record turns, the arm at its place; it pauses by itself: the record stops (nothing sent back)', async () => {
      const sent0 = y.sent.length;
      y.set({ playing: true });
      await until(f, () => __lp.playing && !__lp.busy && __lp.omega > 100, null, 8000, 'following its play');
      const p1 = await f.evaluate(() => __lp.songPos);
      await f.waitForTimeout(1200);
      const p2 = await f.evaluate(() => __lp.songPos);
      assert(p2 - p1 > 0.8 && p2 - p1 < 2.2, 'its place runs on between the app\'s words: ' + p1 + ' → ' + p2);
      assert(Math.abs(p2 - y.where()) < 1.5, 'where YouTube Music is: ' + p2 + ' / ' + y.where());
      y.set({ playing: false });
      await until(f, () => !__lp.playing && !__lp.busy, null, 8000, 'following its pause');
      assert.deepStrictEqual(y.sent.slice(sent0), [], 'following sends nothing back: ' + y.sent.slice(sent0));
    });
    await check('the keys: ▶ and Ⅱ on the bar play and pause it, ◀◀ ▶▶ on the turntable its previous and next, a seek its place', async () => {
      const sent0 = y.sent.length;
      await f.locator('#gyBar .gy-play').tap();
      await until(f, () => __lp.playing && !__lp.busy, null, 8000, 'playing from the bar');
      await f.waitForTimeout(400);
      assert(y.playing, 'YouTube Music plays');
      await f.evaluate(() => __lp.gotoTrack(__lp.trackIdx + 1));
      await until(f, () => document.getElementById('lab4t').textContent === 'Love wins all', null, 6000, 'its next song on the label');
      await f.waitForTimeout(2600);
      await f.evaluate(() => __lp.gotoTrack(-1));
      await until(f, () => document.getElementById('lab4t').textContent === '밤편지', null, 6000, 'its previous song');
      await f.waitForTimeout(2600);
      await f.evaluate(() => __lp.seekTo(0.5));
      await f.waitForTimeout(500);
      await f.locator('#gyBar .gy-play').tap();
      await until(f, () => !__lp.playing && !__lp.busy, null, 8000, 'paused from the bar');
      await f.waitForTimeout(400);
      const sent = y.sent.slice(sent0);
      assert.deepStrictEqual(sent.filter(c => !c.startsWith('seek')), ['play', 'next', 'previous', 'pause'], 'in order: ' + sent);
      const seek = sent.find(c => c.startsWith('seek'));
      assert(seek && Math.abs(+seek.split(' ')[1] - 105000) < 1500, 'the seek in ms (half of 3:30): ' + seek);
      assert(!y.playing, 'YouTube Music paused');
    });
    await check('a place set while YouTube Music is paused goes to it (not undone a moment later), and ▶ plays from there', async () => {
      await until(f, () => !__lp.playing && !__lp.busy, null, 6000, 'paused');
      await f.waitForTimeout(2700);   // (past the last key's wait)
      const sent0 = y.sent.length;
      await f.evaluate(() => __lp.seekTo(0.8));
      await f.waitForTimeout(3500);
      const pos = await f.evaluate(() => __lp.songPos);
      assert(Math.abs(pos - 168) < 2, 'the place kept where it was set, not snapped back to YouTube Music\'s: ' + pos);
      const seek = y.sent.slice(sent0).find(c => c.startsWith('seek'));
      assert(seek && Math.abs(+seek.split(' ')[1] - 168000) < 1500, 'the seek sent to its session: ' + y.sent.slice(sent0));
      assert(Math.abs(y.where() - 168) < 2, 'YouTube Music is there: ' + y.where());
      await f.locator('#gyBar .gy-play').tap();
      await until(f, () => __lp.playing && !__lp.busy, null, 8000, 'playing');
      await f.waitForTimeout(400);
      assert(y.playing && Math.abs(y.where() - 169) < 3, 'it plays from that place: ' + y.where());
      await f.locator('#gyBar .gy-play').tap();
      await until(f, () => !__lp.playing && !__lp.busy, null, 8000, 'paused again');
      await f.waitForTimeout(400);
      assert(!y.playing);
    });
    await check('the page plays nothing of its own: the gate after its master shut, no file asked for, the app told src=ytm', async () => {
      const g = await f.evaluate(() => __gy.ytm.gate);
      assert.strictEqual(g, 0, 'the gate: ' + g);
      assert.strictEqual(calls.media, 0, 'no music file of the page asked for');
      const au = await f.evaluate(() => __gy.audio.paused);
      assert.strictEqual(au, true, '내 음악\'s element silent');
      const last = calls.lp[calls.lp.length - 1];
      assert(last && last.src === 'ytm', 'the app hears src=ytm (no notification, no focus): ' + JSON.stringify(last));
      // what reaches the speaker is silence even with the page's own needle and surface noises scheduled
      const out = await f.evaluate(async () => { const c = __lp.actx; if (!c) return null; const an = c.createAnalyser(); an.fftSize = 2048; const g2 = __gy.kit.gate(); g2.connect(an);
        __lp.thump(c.currentTime + 0.01, true); const b = new Float32Array(2048); let m = 0; for (let i = 0; i < 10; i++) { an.getFloatTimeDomainData(b); for (const v of b) m = Math.max(m, Math.abs(v)); await new Promise(r => setTimeout(r, 30)); } an.disconnect(); return m; });
      assert(out === null || out < 1e-4, 'nothing past the gate: ' + out);
    });
    // what reaches the speaker round the gate (the texture's way), in dB RMS over half a second
    const texDb = g => g.evaluate(async () => { const c = __lp.actx; if (!c) return -200; const an = c.createAnalyser(); an.fftSize = 2048; __gy.ytm.texOut().connect(an);
      const b = new Float32Array(2048); let sum = 0, n = 0; for (let i = 0; i < 12; i++) { an.getFloatTimeDomainData(b); for (const v of b) { sum += v * v; n++; } await new Promise(r => setTimeout(r, 40)); }
      an.disconnect(); return Math.round(20 * Math.log10(Math.sqrt(sum / n) + 1e-12) * 10) / 10; });
    await check('준: "유튜브뮤직은 턴테이블 효과가 안돼": while YouTube Music plays, the record\'s texture over it (the needle lands, the surface), round the gate; the app told fx=lp', async () => {
      await until(f, () => !__lp.playing && !__lp.busy, null, 6000, 'paused');
      await f.waitForTimeout(2700);
      const d0 = await f.evaluate(() => [__gy.drops, __gy.lifts]);
      y.set({ playing: true });
      await until(f, () => __lp.playing && !__lp.busy && __lp.actx && __lp.actx.state === 'running', null, 8000, 'following its play');
      await f.waitForTimeout(1500);
      const s = await f.evaluate(() => ({ drops: __gy.drops, tex: __gy.ytm.tex, want: __gy.ytm.texWant, gate: __gy.ytm.gate, fx: __gy.ytm.fx, word: __gy.ytm.fxWord }));
      assert(s.drops > d0[0], 'the needle landed on YouTube Music\'s start: ' + JSON.stringify(s));
      assert(s.fx && s.word === 'lp', '효과 on by default, the turntable\'s: ' + JSON.stringify(s));
      assert(s.want > 0.5 && s.tex > 0.4, 'the texture\'s way open, at YouTube Music\'s level against the records\': ' + JSON.stringify(s));
      assert.strictEqual(s.gate, 0, 'the page\'s own music still shut');
      const on = await texDb(f);
      assert(on > -85 && on < -30, 'the surface heard over YouTube Music, well under it (a song is about −18): ' + on + ' dB');
      assert.strictEqual(y.fxNow, 'lp', 'the app asked for the turntable\'s tone on its sound: ' + y.fxNow);
      // the gate still keeps the page's music away: nothing past it
      const past = await f.evaluate(async () => { const c = __lp.actx, an = c.createAnalyser(); an.fftSize = 2048; __gy.kit.gate().connect(an); const b = new Float32Array(2048); let m = 0;
        for (let i = 0; i < 8; i++) { an.getFloatTimeDomainData(b); for (const v of b) m = Math.max(m, Math.abs(v)); await new Promise(r => setTimeout(r, 30)); } an.disconnect(); return m; });
      assert(past < 1e-4, 'nothing past the music gate: ' + past);
      y.set({ playing: false });
      await until(f, () => !__lp.playing && !__lp.busy, null, 8000, 'following its pause');
      await f.waitForTimeout(700);
      const off = await texDb(f), lifts = await f.evaluate(() => __gy.lifts);
      assert(lifts > d0[1], 'the needle lifted off as it paused');
      assert(off < -150, 'paused: the surface stops: ' + off + ' dB');
      assert(calls.lp.length && calls.lp.every(c => c.src === 'ytm' || c.playing !== '1'), 'never told as the page playing (no focus, no notification): ' + JSON.stringify(calls.lp.slice(-3)));
    });
    await check('효과 (a small chip after 유튜브 뮤직, kept): off, nothing over YouTube Music and the app lets the tone go at once; on again', async () => {
      const c0 = await f.evaluate(() => { const b = document.querySelector('.gy-fx'), r = b.getBoundingClientRect(), s = document.querySelector('.gy-src').getBoundingClientRect(), t = document.querySelector('.gy-tabs').getBoundingClientRect();
        return { hidden: b.hidden, pressed: b.getAttribute('aria-pressed'), h: Math.round(r.height), w: Math.round(r.width), after: r.left >= s.right - 1 && r.right <= t.left + 1, line: Math.abs(r.top + r.height / 2 - (s.top + s.height / 2)) < 2 }; });
      assert(!c0.hidden && c0.pressed === 'true', 'shown, on: ' + JSON.stringify(c0));
      assert(c0.h <= 30 && c0.w <= 70 && c0.after && c0.line, 'small, between the source and the machine: ' + JSON.stringify(c0));
      if (SHOTS) { const r = await page.evaluate(() => { const fr = document.querySelector('iframe').getBoundingClientRect(); return fr.top; });
        const b = await f.evaluate(() => { const r = document.querySelector('.gy-ctls').getBoundingClientRect(); return { x: r.left, y: r.top, w: r.width, h: r.height }; });
        await page.screenshot({ path: path.join(SHOTS, 'ytm_fx_chip.png'), clip: { x: 0, y: Math.max(0, b.y + r - 60), width: 412, height: b.h + 120 } }); }
      const fx0 = y.fx.length;
      await f.locator('.gy-fx').tap();
      await f.waitForTimeout(500);
      const s = await f.evaluate(() => ({ pressed: document.querySelector('.gy-fx').getAttribute('aria-pressed'), kept: localStorage.getItem('gy.lp.ytmFx'), want: __gy.ytm.texWant, word: __gy.ytm.fxWord }));
      assert.deepStrictEqual([s.pressed, s.kept, s.want, s.word], ['false', '0', 0, 'off'], JSON.stringify(s));
      assert(y.fx.slice(fx0).includes('off ytm'), 'the app told at once: ' + y.fx.slice(fx0));
      y.set({ playing: true });
      await until(f, () => __lp.playing && !__lp.busy, null, 8000, 'following its play');
      await f.waitForTimeout(900);
      assert(await texDb(f) < -150, 'nothing over YouTube Music with 효과 off');
      assert.strictEqual(y.fxNow, 'off', 'the state asks say off too');
      await f.locator('.gy-fx').tap();
      await f.waitForTimeout(1600);
      assert.strictEqual(await f.evaluate(() => localStorage.getItem('gy.lp.ytmFx')), '1');
      assert(await texDb(f) > -85, 'on again: the surface back');
      y.set({ playing: false });
      await until(f, () => !__lp.playing && !__lp.busy, null, 8000, 'paused');
    });
    await check('the cassette on YouTube Music: its hiss over it, the app told fx=tape and the BASS knob; the phone refusing the tone said once', async () => {
      await f.evaluate(() => __gy.useDeck('tape'));
      await until(f, () => window.__gyTape && __gyTape.on, null, 8000, 'the cassette');
      await f.waitForTimeout(2700);
      y.tone = 'refused';
      y.set({ playing: true });
      await until(f, () => __lp.playing && !__lp.busy, null, 8000, 'playing');
      await f.waitForTimeout(1500);
      const h = await f.evaluate(() => __gyTape.sound().hiss);
      assert(h > 0, 'the tape\'s hiss on: ' + h);
      assert(await texDb(f) > -80, 'heard over YouTube Music');
      assert.strictEqual(y.fxNow, 'tape', 'the cassette\'s tone asked for');
      assert(Math.abs(y.bass - 0.5) < 0.01, 'its BASS knob sent: ' + y.bass);
      // 준: "심플하게", "아이콘하나로 표시": the refusal is the 효과 chip's hollow icon, never a line on the bar
      await until(f, () => document.querySelector('.gy-fx').dataset.tone === 'none', null, 4000, 'the refusal shown by the chip icon');
      const said = await f.evaluate(() => document.querySelector('#gyBar .gy-t').textContent);
      assert(!/판 소리만|음색|허락|번호/.test(said), 'nothing said on the bar about the tone: ' + said);
      y.tone = 'session';
      y.set({ playing: false });
      await until(f, () => !__lp.playing && !__lp.busy, null, 8000, 'paused');
      await f.waitForTimeout(800);
      assert(await texDb(f) < -150, 'paused: the hiss stops');
      await f.evaluate(() => __gy.useDeck('lp'));
      await f.waitForTimeout(2700);
    });
    await check('BASS while the app waits for YouTube Music to play (or before its first word): nothing said of a refusal', async () => {
      y.tone = 'waiting';
      await f.waitForTimeout(1500);
      await f.evaluate(() => __gy.kit.ytm.note('bass'));
      await f.waitForTimeout(700);
      const bar = await f.evaluate(() => document.querySelector('#gyBar .gy-t').textContent);
      assert(!/허락하지|닿지 않아요/.test(bar), 'no refusal said while waiting: ' + bar);
      y.tone = 'session';
    });
    await check('the asks that say the effect are numbered, rising, so the app drops one that arrives after a later one', async () => {
      assert(y.ns.length > 5 && y.ns.every(([, n]) => n > 1.6e12), 'every /ytm/state and /ytm/fx numbered from the clock: ' + JSON.stringify(y.ns.slice(0, 4)));
      const all = y.ns.map(([, n]) => n);
      assert(all.every((n, i) => i === 0 || n > all[i - 1]), 'rising in the order sent');
    });
    await check('a row of its queue plays that item; the list says what it plays', async () => {
      await f.locator('#gyBar .gy-list').tap();
      await until(f, () => document.querySelectorAll('#gySheet .gy-row[data-q]').length === 4, null, 5000, 'the queue in the list');
      const rows = await f.evaluate(() => [...document.querySelectorAll('#gySheet .gy-row[data-q]')].map(b => [b.dataset.q, b.querySelector('b').textContent, b.getAttribute('aria-current')]));
      assert.deepStrictEqual(rows.map(r => r[1]), ['좋은 날', '밤편지', 'Love wins all', 'Shopper']);
      assert.strictEqual(rows.find(r => r[2] === 'true')[1], '밤편지', 'the playing one marked');
      const head = await f.evaluate(() => ({ views: [...document.querySelectorAll('#gySheet .gy-yview button')].map(b => [b.textContent, b.getAttribute('aria-selected')]), go: !!document.querySelector('#gySheet .gy-ytgo'),
        h: Math.round(document.querySelector('#gySheet .gy-yview').getBoundingClientRect().height) }));
      assert.deepStrictEqual(head.views, [['대기열', 'true'], ['보관함', 'false'], ['찾기', 'false']], 'one small switcher at the head\'s end');
      assert(!head.go && head.h <= 28, 'no hidden 틀기 ⌄; small: ' + JSON.stringify(head));
      if (SHOTS) await page.screenshot({ path: path.join(SHOTS, 'menu_queue_phone.png') });
      const sent0 = y.sent.length;
      await f.locator('#gySheet .gy-row[data-q="14"]').tap();
      await until(f, () => document.getElementById('lab4t').textContent === 'Shopper' && __lp.playing, null, 8000, 'that item playing');
      assert.deepStrictEqual(y.sent.slice(sent0), ['queue 14']);
      // YouTube Music slow to move: the row is on its way (not marked as playing) until the session says it plays
      y.slowQueue = 2200;
      await f.locator('#gySheet .gy-row[data-q="13"]').tap();
      await f.waitForTimeout(500);
      const going = await f.evaluate(() => ({ busy: document.querySelector('#gySheet .gy-row[data-q="13"]').classList.contains('gy-going'), cur: document.querySelector('#gySheet .gy-row[data-q="13"]').getAttribute('aria-current'),
        still: document.querySelector('#gySheet .gy-row[data-q="14"]').getAttribute('aria-current') }));
      assert.deepStrictEqual(going, { busy: true, cur: 'false', still: 'true' }, 'on its way, not marked before it plays');
      await until(f, () => document.querySelector('#gySheet .gy-row[data-q="13"]').getAttribute('aria-current') === 'true' && !document.querySelector('#gySheet .gy-going'), null, 8000, 'marked once it plays');
      y.slowQueue = 0;
      // 12/6 04:30 녹화: while YouTube Music skips toward the row it shares no queue for a moment, and the sheet folded to one
      // row and back at each step; the last queue stays up, its playing row the session's song, the row on its way marked
      y.gapQueue = 2400;
      const h0 = await f.evaluate(() => document.getElementById('gySheet').getBoundingClientRect().height);
      await f.locator('#gySheet .gy-row[data-q="11"]').tap();
      await f.waitForTimeout(1300);
      const gap = await f.evaluate(() => ({ rows: document.querySelectorAll('#gySheet .gy-row[data-q]').length, note: document.querySelector('#gySheet .gy-note').textContent,
        going: [...document.querySelectorAll('#gySheet .gy-going b')].map(b => b.textContent), cur: [...document.querySelectorAll('#gySheet .gy-row[aria-current="true"] b')].map(b => b.textContent),
        h: document.getElementById('gySheet').getBoundingClientRect().height, about: document.querySelector('#gySheet .gy-about') ? document.querySelector('#gySheet .gy-about').textContent : '' }));
      assert.strictEqual(gap.rows, 4, 'the queue stays while it skips: ' + JSON.stringify(gap));
      assert(!/대기열을 알려 주지 않아/.test(gap.note), 'no word about a queue it does not share: ' + gap.note);
      assert.deepStrictEqual(gap.going, ['좋은 날'], 'the row on its way');
      assert.deepStrictEqual(gap.cur, ['밤편지'], 'the song it skipped to, by its title');
      assert(Math.abs(gap.h - h0) < 2, 'the sheet keeps its size: ' + h0 + ' → ' + gap.h);
      await until(f, () => document.querySelector('#gySheet .gy-row[data-q="11"]').getAttribute('aria-current') === 'true' && !document.querySelector('#gySheet .gy-going'), null, 8000, 'there');
      y.gapQueue = 0;
      await f.waitForTimeout(2700);
      await f.locator('#gySheet .gy-row[data-q="14"]').tap();
      await until(f, () => document.getElementById('lab4t').textContent === 'Shopper', null, 8000, 'back to Shopper');
      await f.evaluate(() => __gy.kit.closeSheet());
    });
    await check('VOLUME is the phone\'s media volume: the knob turned sends it, the phone\'s level turns the knob', async () => {
      await until(f, () => Math.abs(__lp.vol - 0.4) < 0.03, null, 5000, 'the knob at the phone\'s volume');
      await f.evaluate(() => __lp.setVolume(0.7));
      await f.waitForTimeout(700);
      assert(y.vols.length && Math.abs(y.vols[y.vols.length - 1] - 0.7) < 0.01, 'sent: ' + y.vols);
      y.vol = 0.25;
      await f.waitForTimeout(2600);
      const v = await f.evaluate(() => __lp.vol);
      assert(Math.abs(v - 0.25) < 0.02, 'the knob follows the phone: ' + v);
    });
    await check('the VU needles read the levels the app sends (and rest when it pauses)', async () => {
      await until(f, () => __lp.playing && __gy.ytm.needle > -30, null, 8000, 'the needles up');
      assert(y.lv > 0, 'levels asked for');
      const pos = await f.evaluate(() => document.getElementById('ndL').getAttribute('transform'));
      assert(/rotate\((-?[0-9.]+)/.test(pos) && +RegExp.$1 > -30, 'the needle drawn there: ' + pos);
    });
    await check('hidden (screen off, another app): its own sound asleep, no 2-second reports; seen again it follows what YouTube Music did meanwhile', async () => {
      await until(f, () => __lp.playing && !__lp.busy && __lp.actx && __lp.actx.state === 'running', null, 8000, 'playing');
      const hide = on => f.evaluate(h => { Object.defineProperty(document, 'hidden', { configurable: true, get: () => h }); Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => h ? 'hidden' : 'visible' }); document.dispatchEvent(new Event('visibilitychange')); }, on);
      const lp0 = calls.lp.length, st0 = y.state;
      await hide(true);
      await f.waitForTimeout(6000);
      const asleep = await f.evaluate(() => __lp.actx.state);
      assert.strictEqual(asleep, 'suspended', 'its own (gated) sound asleep while hidden');
      assert(calls.lp.length - lp0 <= 2, 'only changes reported to the app, not every 2 s: ' + (calls.lp.length - lp0));
      assert(y.state - st0 <= 1, 'not asked about while hidden: ' + (y.state - st0));
      y.set({ playing: false });   // (paused meanwhile: a call, a sleep timer, his notification)
      await hide(false);
      // (review: the context woke at once and the surface ran over a song that had stopped, then the needle lifted into the
      // speaker for a pause long past; the texture stays shut until the first answer and the record's catch-up)
      const back = await texDb(f);
      assert(back < -150, 'seen again behind a pause: no texture while the page catches up: ' + back + ' dB');
      await until(f, () => !__lp.playing && !__lp.busy, null, 6000, 'following its pause once seen');
      assert(await texDb(f) < -150, 'the catch-up pause lifted no needle into the speaker');
      await until(f, () => __lp.actx.state === 'running', null, 4000, 'its sound awake again');
      y.set({ playing: true });
      await until(f, () => __lp.playing && !__lp.busy, null, 8000, 'following its play');
      await f.waitForTimeout(2500);
      assert(await texDb(f) > -85, 'playing again in sight: the surface back');
    });
    await check('the cassette: its paper label in ballpoint is the queue from the song it plays; ◀◀ ▶▶ previous and next; ■ stops it', async () => {
      await f.evaluate(() => __gy.useDeck('tape'));
      await until(f, () => window.__gyTape && __gyTape.on && __gyTape.label().head === 'YOUTUBE MUSIC', null, 8000, 'the cassette with YouTube Music\'s label');
      const lab = await f.evaluate(() => __gyTape.label());
      assert.strictEqual(lab.title, 'Shopper'); assert.deepStrictEqual(lab.lines, ['Shopper']);
      y.set({ at: 0, pos: 10 });
      await until(f, () => __gyTape.label().title === '좋은 날', null, 6000, 'its new song');
      assert.deepStrictEqual(await f.evaluate(() => __gyTape.label().lines), ['좋은 날', '밤편지', 'Love wins all', 'Shopper']);
      const sent0 = y.sent.length;
      await f.evaluate(() => __gyTape.press('ff'));
      await f.waitForTimeout(300);
      await f.evaluate(() => __gyTape.press('rew'));
      await f.waitForTimeout(2800);
      await until(f, () => __lp.playing && !__lp.busy, null, 6000, 'playing');
      await f.evaluate(() => __gyTape.press('stop'));
      await until(f, () => !__lp.playing && !__lp.busy, null, 8000, 'stopped');
      await f.waitForTimeout(500);
      assert.deepStrictEqual(y.sent.slice(sent0), ['next', 'previous', 'stop'], 'and nothing else (no pause after the stop): ' + y.sent.slice(sent0));
      await f.evaluate(() => __gyTape.press('play'));
      await f.waitForTimeout(1500);
      assert(y.playing, '▶ plays it again');
      await f.evaluate(() => __gy.useDeck('lp'));
    });
    await check('back to 레코드: YouTube Music plays on (nothing sent), the records on the platter, the page\'s own sound back', async () => {
      await until(f, () => __lp.playing && !__lp.busy, null, 8000, 'playing');
      const sent0 = y.sent.length;
      await f.locator('.gy-src [data-src="page"]').tap();
      await until(f, () => __gy.ytm.source === 'page' && __lp.albumIdx === 0 && !__lp.busy, null, 12000, 'the records');
      await f.waitForTimeout(500);
      assert.deepStrictEqual(y.sent.slice(sent0), [], 'leaving it pauses nothing: ' + y.sent.slice(sent0));
      assert(y.playing, 'YouTube Music still plays');
      assert.strictEqual(await f.evaluate(() => __gy.ytm.gate), 1, 'the page\'s own sound open again');
      assert.strictEqual(await f.evaluate(() => localStorage.getItem('gy.lp.src')), 'page');
      const s0 = y.state; await f.waitForTimeout(2500);
      assert(y.state - s0 <= 1, 'YouTube Music no longer asked about: ' + (y.state - s0));
      assert.deepStrictEqual(errors, []);
    });
    await ctx.close();

    // no 알림 접근, then no app, then nothing playing (the page opened on YouTube Music, as kept)
    const y2 = fakeYtm(); y2.access = false;
    const o2 = await open(browser, html, y2, { init: () => { try { localStorage.setItem('gy.lp.src', 'ytm'); } catch (e) {} } });
    await check('opened on YouTube Music as kept; no 알림 접근: one line on the bar, and one tap (알림 접근 허용) opens its settings', async () => {
      const g = o2.frame;
      await until(g, () => window.__gy && __gy.ytm.on && !__lp.busy, null, 12000, 'YouTube Music on at once');
      await until(g, () => /알림 접근/.test(document.querySelector('#gyBar .gy-t').textContent), null, 6000, 'the line on the bar');
      await g.locator('#gyBar .gy-title').tap();
      await until(g, () => document.querySelector('#gySheet .gy-ytfix'), null, 4000, 'the fix in the list');
      assert.strictEqual(await g.evaluate(() => document.querySelector('#gySheet .gy-ytfix').textContent), '알림 접근 허용');
      await g.locator('#gySheet .gy-ytfix').tap();
      await g.waitForTimeout(400);
      assert.strictEqual(y2.allow, 1, 'its settings asked for once');
      await g.evaluate(() => __gy.kit.closeSheet());
    });
    await check('no YouTube Music app: the line says so, the tap goes to the Play Store', async () => {
      const g = o2.frame; y2.app = false;
      await until(g, () => /앱이 이 폰에 없어요/.test(document.querySelector('#gyBar .gy-t').textContent), null, 6000, 'the line');
      await g.locator('#gyBar .gy-title').tap();
      await until(g, () => document.querySelector('#gySheet .gy-ytfix[data-fix="store"]'), null, 4000, 'the store');
      await g.locator('#gySheet .gy-ytfix').tap();
      await g.waitForTimeout(400);
      assert.strictEqual(y2.store, 1);
      await g.evaluate(() => __gy.kit.closeSheet());
    });
    await check('nothing playing yet: ▶ opens the list on 보관함 (좋아요 표시한 음악, 내 슈퍼믹스, 보관함의 재생목록; why the rest is not here said plainly); a pick starts it in his app; 찾기 finds by name', async () => {
      const g = o2.frame; Object.assign(y2, { app: true, access: true, session: false });
      await until(g, () => /쉬고 있어요/.test(document.querySelector('#gyBar .gy-t').textContent), null, 6000, 'the line');
      await g.locator('#gyBar .gy-play').tap();
      await until(g, () => !document.getElementById('gySheet').hidden && document.querySelector('#gySheet .gy-yview [data-yv="library"][aria-selected="true"]')
        && document.querySelectorAll('#gySheet .gy-row[data-start]').length === 3 && /주지 않아요/.test(document.querySelector('#gySheet .gy-note').textContent), null, 10000, 'the list on 보관함 with the app\'s answer');
      const m = await g.evaluate(() => ({ rows: [...document.querySelectorAll('#gySheet .gy-row[data-start] b')].map(b => b.textContent), note: document.querySelector('#gySheet .gy-note').textContent,
        h: Math.round(document.querySelector('#gySheet .gy-row[data-start]').getBoundingClientRect().height), card: !!document.querySelector('.gy-ytmenu'),
        inside: (() => { const sh = document.getElementById('gySheet').getBoundingClientRect(), b = document.getElementById('gyBar').getBoundingClientRect(); return sh.bottom <= b.top; })() }));
      assert.deepStrictEqual(m.rows, ['좋아요 표시한 음악', '내 슈퍼믹스', '보관함의 재생목록']);
      assert(/보관함의 재생목록/.test(m.note), 'what is missing and the one tap that opens it: ' + m.note);
      assert(m.h <= 44 && !m.card && m.inside, 'rows of the list itself, no card over it, clear of the bar: ' + JSON.stringify(m));
      await until(g, () => !__lp.playing && !__lp.busy, null, 6000, 'the record back up (nothing played)');
      assert.deepStrictEqual(y2.sent, ['play'], 'only a play key to the app first (it resumes where it can), nothing else: ' + y2.sent);
      if (SHOTS) await o2.page.screenshot({ path: path.join(SHOTS, 'menu_library_phone.png') });
      // 찾기: a name, the songs found, one tap plays it (by its address, in his YouTube Music)
      await g.locator('#gySheet .gy-yview [data-yv="find"]').tap();
      await until(g, () => document.querySelector('#gySheet .gy-ysearch input'), null, 3000, 'the name to find');
      await g.locator('#gySheet .gy-ysearch input').fill('밤편지');
      await g.locator('#gySheet .gy-ysearch button').tap();
      await until(g, () => document.querySelectorAll('#gySheet .gy-row[data-v]').length === 2, null, 6000, 'the songs found');
      assert.deepStrictEqual(y2.finds, ['밤편지']);
      if (SHOTS) await o2.page.screenshot({ path: path.join(SHOTS, 'menu_find_phone.png') });
      await g.locator('#gySheet .gy-yview [data-yv="library"]').tap();
      await until(g, () => document.querySelectorAll('#gySheet .gy-row[data-start]').length === 3, null, 6000, '보관함 again');
      await g.locator('#gySheet .gy-row[data-start="liked"]').tap();
      await until(g, () => __lp.playing && document.getElementById('lab4t').textContent === '좋은 날', null, 10000, 'liked music playing');
      assert.deepStrictEqual(y2.starts, [{ key: 'liked' }]);
      await until(g, () => document.querySelector('#gySheet .gy-yview [data-yv="queue"][aria-selected="true"]'), null, 5000, 'back on 대기열 once it plays');
      await g.locator('#gySheet .gy-yview [data-yv="find"]').tap();
      await until(g, () => document.querySelectorAll('#gySheet .gy-row[data-v]').length === 2, null, 6000, 'the found songs kept');
      await g.locator('#gySheet .gy-row[data-v="v:AAAAAAAAAA2"]').tap();
      await g.waitForTimeout(600);
      assert.deepStrictEqual(y2.starts[1], { key: 'v:AAAAAAAAAA2' }, 'a found song started by its address');
      // an artist's name (준: "한로로 노래 가져오기"): ≡ all her songs first, each of hers with her list after it, then the search's,
      // 40 rows drawn and the rest behind 더 보기; a tap starts her list, not one song and YouTube Music's radio
      await g.locator('#gySheet .gy-yview [data-yv="find"]').tap();
      await until(g, () => document.querySelector('#gySheet .gy-ysearch input'), null, 3000, 'the name to find again');
      await g.locator('#gySheet .gy-ysearch input').fill('한로로');
      await g.locator('#gySheet .gy-ysearch button').tap();
      await until(g, () => document.querySelectorAll('#gySheet .gy-row[data-artist]').length === 4, null, 6000, 'her songs found');
      const ar = await g.evaluate(() => ({ rows: [...document.querySelectorAll('#gySheet .gy-row[data-v]')].map(b => [b.dataset.v, b.querySelector('.gy-num').textContent, b.querySelector('b').textContent]),
        more: (document.querySelector('#gySheet .gy-more') || {}).textContent || '', h: Math.round(document.querySelector('#gySheet .gy-row[data-artist]').getBoundingClientRect().height) }));
      assert.deepStrictEqual(ar.rows[0], ['l:OLAK5uy_hanroroSongs01', '≡', '한로로 노래 전체'], 'all her songs first');
      assert.deepStrictEqual(ar.rows[1], ['a:BBBBBBBBB00.OLAK5uy_hanroroSongs01', '▶', '입춘'], 'then each of hers');
      assert.strictEqual(ar.rows.length, 40, 'forty rows drawn'); assert.strictEqual(ar.more, '8곡 더 보기', 'the rest behind 더 보기');
      assert(ar.h <= 44, 'rows as compact as the others: ' + ar.h);
      if (SHOTS) await o2.page.screenshot({ path: path.join(SHOTS, 'menu_find_artist_phone.png') });
      await g.locator('#gySheet .gy-more').tap();
      await until(g, () => document.querySelectorAll('#gySheet .gy-row[data-v]').length === 48, null, 3000, 'all rows after 더 보기');
      await g.evaluate(() => { document.querySelector('#gySheet .gy-tracks').scrollTop = 0; });
      await g.locator('#gySheet .gy-row[data-v="l:OLAK5uy_hanroroSongs01"]').tap();
      await g.waitForTimeout(600);
      assert.deepStrictEqual(y2.starts[y2.starts.length - 1], { key: 'l:OLAK5uy_hanroroSongs01' }, 'her list started');
      await g.evaluate(() => __gy.kit.closeSheet());
      assert.deepStrictEqual(o2.errors, []);
    });
    await check('its session gone while paused (■, the notification swiped): ▶ resumes it with a play key, the song it had, no 틀기 card', async () => {
      const g = o2.frame;
      await g.locator('#gyBar .gy-play').tap();
      await until(g, () => !__lp.playing && !__lp.busy, null, 8000, 'paused');
      await g.waitForTimeout(2700);
      Object.assign(y2, { session: false, resumable: true });
      await until(g, () => /쉬고 있어요/.test(document.querySelector('#gyBar .gy-t').textContent), null, 6000, 'no session');
      const sent0 = y2.sent.length;
      await g.locator('#gyBar .gy-play').tap();
      await until(g, () => __lp.playing && !__lp.busy && document.getElementById('lab4t').textContent === '좋은 날', null, 10000, 'resumed');
      await g.waitForTimeout(5500);
      assert.deepStrictEqual(y2.sent.slice(sent0), ['play']);
      assert(await g.evaluate(() => document.getElementById('gySheet').hidden), 'no list opened over it');
    });
    await o2.ctx.close();

    // the queue not shared: the track alone, said quietly
    const y3 = fakeYtm(); y3.share = false; y3.playing = true;
    const o3 = await open(browser, html, y3, { init: () => { try { localStorage.setItem('gy.lp.src', 'ytm'); } catch (e) {} } });
    await check('a session that shares no queue: the list shows the song it plays and says why there is no more', async () => {
      const g = o3.frame;
      await until(g, () => window.__gy && __gy.ytm.on && __lp.playing && !__lp.busy, null, 12000, 'playing');
      await g.locator('#gyBar .gy-list').tap();
      await until(g, () => document.querySelectorAll('#gySheet .gy-row[data-q]').length === 1, null, 5000, 'one row');
      const s = await g.evaluate(() => ({ row: document.querySelector('#gySheet .gy-row b').textContent, note: document.querySelector('#gySheet .gy-note').textContent }));
      assert.strictEqual(s.row, '밤편지');
      assert(/대기열을 알려 주지 않아/.test(s.note), s.note);
      // a start YouTube Music quietly ignored (YtMusicLink: his app opens it instead): said once on the page
      Object.assign(y3, { said: '유튜브 뮤직이 바로 틀지 않아 앱에서 열어요', saidN: 1 });
      await until(g, () => /바로 틀지 않아/.test(document.querySelector('#gySheet .gy-note').textContent), null, 4000, 'the word about the start');
      assert.deepStrictEqual(o3.errors, []);
    });
    await o3.ctx.close();

    // opened while locked with 유튜브 뮤직 kept: once unlocked, its record goes on; ▶ goes to YouTube Music, never a silent record that takes the focus
    const y6 = fakeYtm(); y6.locked = true;
    const o6 = await open(browser, html, y6, { init: () => { try { localStorage.setItem('gy.lp.src', 'ytm'); } catch (e) {} } });
    await check('opened while locked, 유튜브 뮤직 kept: unlocked, its record is on the platter, and ▶ plays YouTube Music (no page record, src=ytm)', async () => {
      const g = o6.frame;
      await until(g, () => window.__gy && document.querySelector('.gy-src') && __gy.ytm.source === 'ytm', null, 10000, 'the page up, locked');
      await g.waitForTimeout(1500);
      assert.strictEqual(await g.evaluate(() => __gy.ytm.on), false, 'locked: no list yet, so no record of its own');
      y6.locked = false;
      await g.locator('#gyBar .gy-t').dispatchEvent('pointerdown');   // (a tap asks the list again)
      await until(g, () => __gy.ytm.on && !__lp.busy && document.getElementById('lab4t') && document.getElementById('lab4t').textContent === '밤편지', null, 12000, 'YouTube Music\'s record once unlocked');
      await g.waitForTimeout(800);
      const sent0 = y6.sent.length;
      await g.locator('#gyBar .gy-play').tap();
      await until(g, () => __lp.playing && !__lp.busy, null, 8000, 'playing');
      await g.waitForTimeout(600);
      const s = await g.evaluate(() => ({ a: __lp.albumIdx, gate: __gy.ytm.gate }));
      assert.strictEqual(s.a, 4, 'YouTube Music\'s record');
      assert.deepStrictEqual(y6.sent.slice(sent0), ['play'], 'sent to YouTube Music');
      assert(y6.playing);
      assert(o6.calls.lp.length && o6.calls.lp.every(c => c.src !== 'page' || c.playing !== '1'), 'never a page record told as playing: ' + JSON.stringify(o6.calls.lp.filter(c => c.playing === '1')));
      assert.deepStrictEqual(o6.errors, []);
    });
    await o6.ctx.close();

    // outside the app (no answer to the list), 유튜브 뮤직 kept from before: no 효과 chip beside the machine's pills
    const y7 = fakeYtm(); y7.noHost = true;
    const o7 = await open(browser, html, y7, { init: () => { try { localStorage.setItem('gy.lp.src', 'ytm'); } catch (e) {} } });
    await check('outside the app (the list does not answer), 유튜브 뮤직 kept: no 효과 chip on its own beside 턴테이블 · 카세트', async () => {
      const g = o7.frame;
      await until(g, () => window.__gy && document.querySelector('.gy-tabs'), null, 10000, 'the page up');
      await g.waitForTimeout(2500);
      const c = await g.evaluate(() => { const x = document.querySelector('.gy-fx'); return x ? { shown: getComputedStyle(x).display !== 'none' && !!x.getClientRects().length } : { shown: false }; });
      assert(!c.shown, 'no 효과 chip without the app: ' + JSON.stringify(c));
    });
    await o7.ctx.close();

    // the unfolded Fold: one row at the brand row's end (the source, then the machine); 유튜브 뮤직 chosen with nothing playing opens 보관함
    const y5 = fakeYtm(); y5.session = false;
    const o5 = await open(browser, html, y5, { viewport: { width: 780, height: 820 } });
    await check('the unfolded Fold (780×820): one row at the brand row\'s end, 레코드 · 유튜브 뮤직 then 턴테이블 · 카세트 · 앰프 (no 곡목록); 유튜브 뮤직 chosen with nothing playing opens the list on 보관함', async () => {
      const g = o5.frame;
      await until(g, () => document.querySelector('.gy-src') && document.documentElement.classList.contains('gy-tabbed') && document.documentElement.classList.contains('gy-hassrc'), null, 10000, 'the row on a wide screen');
      await g.waitForTimeout(300);
      const r = await g.evaluate(() => { const b = document.querySelector('.brand').getBoundingClientRect(), s = document.querySelector('.gy-src').getBoundingClientRect(), t = document.querySelector('.gy-tabs').getBoundingClientRect();
        return { inRow: s.top >= b.top - 1 && s.bottom <= b.bottom + 1, before: s.right <= t.left, tabsEnd: Math.round(b.right - t.right), h: Math.round(s.height), sameLine: Math.abs(s.top + s.height / 2 - (t.top + t.height / 2)) < 2,
          tabs: [...document.querySelectorAll('.gy-tabs button')].filter(x => getComputedStyle(x).display !== 'none').map(x => x.textContent) }; });
      assert(r.inRow && r.before && r.sameLine, 'in the brand row, the source before the machine: ' + JSON.stringify(r));
      assert(r.tabsEnd <= 1, 'at the row\'s end: ' + JSON.stringify(r));
      assert(r.h <= 34, 'small: ' + r.h);
      assert.deepStrictEqual(r.tabs, ['턴테이블', '카세트', '앰프'], 'the machine and the amplifier (its own view here); the list is the bar\'s ≡');
      if (SHOTS) await o5.page.screenshot({ path: path.join(SHOTS, 'menu_top_fold.png'), clip: { x: 0, y: 0, width: 780, height: 140 } });
      await g.locator('.gy-src [data-src="ytm"]').tap();
      await until(g, () => !document.getElementById('gySheet').hidden && document.querySelector('#gySheet .gy-yview [data-yv="library"][aria-selected="true"]')
        && document.querySelectorAll('#gySheet .gy-row[data-start]').length === 3, null, 12000, 'the list on 보관함');
      const fx = await g.evaluate(() => { const c = document.querySelector('.gy-fx'), r2 = c.getBoundingClientRect(), b = document.querySelector('.brand').getBoundingClientRect(); return { hidden: c.hidden, inRow: r2.top >= b.top - 1 && r2.bottom <= b.bottom + 1 }; });
      assert(!fx.hidden && fx.inRow, '효과 in the same row: ' + JSON.stringify(fx));
      if (SHOTS) await o5.page.screenshot({ path: path.join(SHOTS, 'menu_library_fold.png') });
      await g.locator('#gySheet .gy-yview [data-yv="queue"]').tap();
      await until(g, () => document.querySelector('#gySheet .gy-yview [data-yv="queue"][aria-selected="true"]') && /아무것도 틀지 않아요/.test(document.getElementById('gySheet').textContent), null, 4000,
        '대기열 tapped with nothing playing: the tab opens and says why it is empty');
      await g.evaluate(() => __gy.kit.closeSheet());
      Object.assign(y5, { session: true }); y5.set({ playing: true, at: 2 });
      await until(g, () => __lp.playing && !__lp.busy, null, 10000, 'playing');
      await g.locator('#gyBar .gy-list').tap();
      await until(g, () => document.querySelectorAll('#gySheet .gy-row[data-q]').length === 4 && document.querySelector('#gySheet .gy-row[data-q="13"]').getAttribute('aria-current') === 'true', null, 6000, 'the queue, the playing row marked');
      if (SHOTS) await o5.page.screenshot({ path: path.join(SHOTS, 'menu_queue_fold.png') });
      await g.locator('#gySheet .gy-yview [data-yv="find"]').tap();
      await g.locator('#gySheet .gy-ysearch input').fill('아이유 밤편지');
      await g.locator('#gySheet .gy-ysearch button').tap();
      await until(g, () => document.querySelectorAll('#gySheet .gy-row[data-v]').length === 2, null, 6000, 'found');
      if (SHOTS) await o5.page.screenshot({ path: path.join(SHOTS, 'menu_find_fold.png') });
      const sz = await g.evaluate(() => { const sh = document.getElementById('gySheet').getBoundingClientRect(); return { w: Math.round(sh.width), sw: document.scrollingElement.scrollWidth, iw: innerWidth }; });
      assert(sz.w <= 440 && sz.sw <= sz.iw, 'the sheet as it was, no sideways scroll: ' + JSON.stringify(sz));
      await g.evaluate(() => __gy.kit.closeSheet());
      assert.deepStrictEqual(o5.errors, []);
    });
    await o5.ctx.close();

    // the pictures (the 3D decks on): the turntable and the cassette with a YouTube Music song and its cover
    const y4 = fakeYtm(); y4.playing = true;
    const o4 = await open(browser, html, y4, { deck: {}, init: () => { try { localStorage.setItem('gy.lp.src', 'ytm'); } catch (e) {} } });
    await check('pictures: the turntable and the radio-cassette with a YouTube Music song and its album art (412 px wide)', async () => {
      const g = o4.frame;
      await until(g, () => window.__gy && __gy.ytm.on && __lp.playing && !__lp.busy, null, 20000, 'playing');
      await g.waitForTimeout(5000);
      await o4.page.screenshot({ path: path.join(SHOTS, 'ytm_turntable.png') });
      await g.evaluate(() => __gy.useDeck('tape'));
      await until(g, () => window.__gyTape && __gyTape.on, null, 10000, 'the cassette');
      await g.waitForTimeout(6000);
      await o4.page.screenshot({ path: path.join(SHOTS, 'ytm_cassette.png') });
      for (const n of ['ytm_turntable.png', 'ytm_cassette.png']) assert(fs.statSync(path.join(SHOTS, n)).size > 50000, n);
      assert.deepStrictEqual(o4.errors, []);
    });
    await o4.ctx.close();
  } finally { await browser.close(); }
  console.log(failed ? failed + ' failed, ' + passed + ' passed' : 'all ' + passed + ' passed');
  process.exit(failed ? 1 : 0);
})();
