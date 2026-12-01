/*
  The LP page (Opus 5.5 · 057 Hi-Fi Walnut — Vinyl Listening Room) as the app serves it on a home page: the live piece with
  the app's fixes (app/src/main/resources/dev/jun/gyeot/core/piece-057.json, as core/PieceTune applies them) and the add-on
  (app/src/main/assets/piece), in a frame of a page at https://gyeot.local like the launcher's, the app's /__gyeot/… answers
  given here as PieceExtras gives them. 준이 바란 것:
    - "하방 스크롤 안하고 곡목록 보기 및 선택가능하게해줘": a small bar on the first screen (no scrolling), a list of every record's
      tracks over it, a track of another record picked from it;
    - "내 폴더에 있는 음악들도 재생가능하게 해줘", "파일 선택해서 리스트 추가 할 수 있게": + 파일 추가 asks the app's picker, the
      files then on the list play on the turntable (the audio element, not the synthesizer), the arm and the clock follow, the
      next file comes at the end, the VU meters read them at the records' level.
  The app serves the LP piece from its own address (https://lp.gyeot.local/<the piece's path>, PieceExtras.frameUrl), where no
  other piece's code runs; on the creator's site it comes with the add-on but no key (no 내 음악).
  The piece is read from its site once into tests/browser/.cache (outside git: a piece is never copied into the app or the
  repository). Without a connection the checks are SKIPPED, said so plainly, and the run does not count as passed.
  The web view asks a tap before sound (setMediaPlaybackRequiresUserGesture): Chromium runs with the same rule.
  On the Galaxy Z Fold (준: "갤폴드인데 lp페이지는 여전히 스크롤 해야해 차라리 탭으로 구분하면 어떨까", "우측 조작패널들 조작이 안돼 피치 큐",
  "mp3들은 자동인식해서 목록들을 쭉 가져오면 안될까 … 음성대화녹음파일들은 파일명 보고 자동으로 걸러", "내음악을 원음대로 재생만 돼 lp모드가
  없어"): a wide, short screen shows 턴테이블 · 앰프 · 곡목록 one at a time with no page scroll (a tall one keeps the long page, and
  folding switches it live); the PITCH fader bends a file's rate (its pitch with it) and a record's clock, platter and voices,
  the CUE lever lifts the arm and lowers it again, both drawn moving in the CSS and the 3D deck; + 휴대폰 노래 lists the songs
  the app found (asking for the permission first, one tap to the settings when refused) drawing only the rows in sight, and
  adds the chosen ones; 내 음악 plays through the LP chain or 원음, switched in its sheet.
  The three.js deck (deck3d.js; 준: "디테일한 three js로 해줘", "플스4느낌", and "Three js로 가면 휴대폰 성능저하심하려나"): it draws in
  place of the CSS deck, the record turns while playing and stops when paused, the arm is where the piece's arm is, it draws
  nothing while nothing moves and at most 30 frames a second, and with WebGL off the piece's own deck is there. Chromium draws
  WebGL here in software (SwiftShader): the frame time printed is this computer's, the draw calls and triangles the phone's.
  The cassette deck beside the turntable (tape.js; 준: "옛날 카세트 플레이어를 설계하고 구현해줘. 턴테이블 탭 옆에 메뉴를 넣고 바로 전환
  가능하게 해줘 … 오디오 재생·일시정지·정지·되감기와 재생 상태 표시", "lp와 같은 재생목록을 공유"): 턴테이블 · 카세트 pills at the end of the
  brand row on a phone (the first two tabs on the unfolded Fold), switched at once with the music going on; the cassette's
  keys play, pause, stop (then open its door and the list), wind back and on (searches while playing), its window says what
  it does, the reels and the counter follow the place; the same record, track and place as the turntable's, 내 음악 through a
  tape's sound, the notification titled 카세트, and its drawing only while seen.
  The cassette player (준, of a reference page "우리들의 카세트": "이런식으로 3d로 만들고 효과음도 넣고. 퀄리티는 이것보다 훨씬
  높이자", then "카세트플레이어는 어디있어?", "가로로 길쭉하게 만들어야지", "카세트플레이어 찾아봐 인터넷에서", and three photos of
  portable radio-cassette recorders): a radio-cassette (카세트 라디오) in the reference's tan, landscape, a handle over it, six
  piano keys on its top (● REC printed; ▶ ◀◀ ▶▶ ■▲ Ⅱ go down and latch, Ⅱ over ▶), the tuning dial whose pointer is the place
  in the side, the door with its window (the tape's label, hubs and packs), the speaker, VOLUME and BASS knobs that work;
  under it the status (an LED, 재생 중 …) and a seek line to drag; ■ on a stopped tape pops the door open (the tape tips out
  with it, the list opens), a tape with two faces turns round on its chip or two taps on the window, a finger leans the
  player; each sound of a deck at its level against the music (measured at the master), two CC0 recordings decoded; the face
  chip only on two-faced tapes; the box width × 0.68 + 62 px. The review's findings each have a check: switching machines makes no deck sounds, ■ in
  the moment after a rewind for ▶ stops it, a seek drag held still is quiet, a machine switch in a drag leaves nothing muted,
  an old stop never swallows the next run-down.
  The player in three.js (tape3d.js, kit3d.js): drawn over its flat picture when it is chosen, its camera on the page's own
  table (frame()), its parts where the table has them (seen in its pixels: the tan body and handle, the cream dial and its red
  pointer, the dark grille and its bright ring, the knobs), its keys going down and latching, its hubs turning each way at
  most 25° a picture, only the tape's window, the keys, the dial and the knobs drawn live in their scissors while the tape
  moves, the whole of it live only
  while the door or the tape moves; nothing drawn while nothing moves, while paused or while unseen, let go after a while
  unseen, the flat player back without WebGL or when it gives up (the app told once, d=tape); the 3D turntable never started
  when the page opens on the cassette. Its camera (준: "카세트는 디폴트는 정면으로 보게 해줘", "내가 카메라 뷰는 조작가능하게"): straight
  from the front at first (its two edges as far from the middle, no side in view), turned round by a finger dragged on it
  (drawn live at most 30 a second while it moves, baked where it rests), its keys pressed where the turned picture shows them,
  a drag begun on a key pressing nothing, the still picture the whole scene's from any view (nothing behind the door's frame or
  the handle drawn over them, the empty room the same colour turning and still), kept for next time, two taps or 정면 setting it
  back, the flat one always the front,
  and the page still scrolled from around it and from the strip.
  Run: node vinyl.test.js   (VINYL_SHOTS=<dir> also saves preview_list_closed.png, preview_list_open.png, scan_sheet.png,
  tabs_deck|tape|amp|list.png, tabs_deck_3d.png, tall.png, tape_phone.png, tape_play.png, tape_eject.png, tape_3d.png and tape_fold.png;
  VINYL_PLAIN=1 serves the piece with the noise fixes only, to see the checks fail without the add-on; VINYL_ASSETS=<dir> serves
  another copy of assets/piece, to see the checks fail on the add-on as it was)
*/
const { chromium, request } = require('playwright');
const fs = require('fs'), path = require('path'), assert = require('assert');
const ROOT = path.join(__dirname, '../..');
// (VINYL_ASSETS: another copy of the add-on, e.g. the one before a change, to see the checks fail on it)
const ASSETS = process.env.VINYL_ASSETS || path.join(ROOT, 'app/src/main/assets/piece');
const FIXES = JSON.parse(fs.readFileSync(path.join(ROOT, 'app/src/main/resources/dev/jun/gyeot/core/piece-057.json'), 'utf8'));
const HOST = 'https://miaai-lab.github.io', LPH = 'https://lp.gyeot.local', SITE_PIECE = HOST + FIXES.path, PIECE = LPH + FIXES.path, KEY = 'testkey0123456789abcdef';
const CACHE = path.join(__dirname, '.cache'), COPY = path.join(CACHE, '057-vinyl-listening-room.html');
const SHOTS = process.env.VINYL_SHOTS || '';
let failed = 0, passed = 0;
async function check(name, fn) {
  try { await fn(); passed++; console.log('PASS', name); } catch (e) { failed++; console.log('FAIL', name, '\n   ', e.message.split('\n').join('\n    ')); }
}

async function live() {
  try {
    const ctx = await request.newContext(process.env.HTTPS_PROXY ? { proxy: { server: process.env.HTTPS_PROXY } } : {});
    const r = await ctx.get(SITE_PIECE, { timeout: 20000 });
    if (!r.ok()) throw new Error('HTTP ' + r.status());
    const body = await r.text(); await ctx.dispose();
    fs.mkdirSync(CACHE, { recursive: true }); fs.writeFileSync(COPY, body);
    return body;
  } catch (e) {
    if (fs.existsSync(COPY)) { console.log('(the piece\'s site did not answer: ' + e.message + '; using the copy read before)'); return fs.readFileSync(COPY, 'utf8'); }
    return null;
  }
}
/** As core/PieceTune.apply: each find exactly once in the page as the fixes before it left it. */
function tune(html, fixes) {
  let out = html;
  fixes.forEach((f, i) => {
    const at = out.indexOf(f.find);
    assert(at >= 0, 'fix ' + (i + 1) + ' not found: ' + f.why);
    assert(out.indexOf(f.find, at + 1) < 0, 'fix ' + (i + 1) + ' found twice: ' + f.why);
    out = out.slice(0, at) + f.put + out.slice(at + f.find.length);
  });
  return out;
}

/* Sound files the test makes: 22.05 kHz 16-bit stereo WAV, pink noise at −14 dBFS RMS (≈ −14 LUFS) or a quiet tone. */
function wav(seconds, kind, seed) {
  const sr = 22050, n = Math.round(sr * seconds), b = Buffer.alloc(44 + n * 4);
  b.write('RIFF', 0); b.writeUInt32LE(36 + n * 4, 4); b.write('WAVEfmt ', 8); b.writeUInt32LE(16, 16); b.writeUInt16LE(1, 20); b.writeUInt16LE(2, 22);
  b.writeUInt32LE(sr, 24); b.writeUInt32LE(sr * 4, 28); b.writeUInt16LE(4, 32); b.writeUInt16LE(16, 34); b.write('data', 36); b.writeUInt32LE(n * 4, 40);
  let s = seed, x = new Float64Array(n), b0 = 0, b1 = 0, b2 = 0, b3 = 0, b4 = 0, b5 = 0, b6 = 0;
  const rnd = () => (s = (s * 16807) % 2147483647) / 2147483647 * 2 - 1;
  for (let i = 0; i < n; i++) {
    if (kind === 'pink') { const w = rnd(); b0 = 0.99886 * b0 + w * 0.0555179; b1 = 0.99332 * b1 + w * 0.0750759; b2 = 0.969 * b2 + w * 0.153852; b3 = 0.8665 * b3 + w * 0.3104856; b4 = 0.55 * b4 + w * 0.5329522; b5 = -0.7616 * b5 - w * 0.016898; x[i] = b0 + b1 + b2 + b3 + b4 + b5 + b6 + w * 0.5362; b6 = w * 0.115926; }
    else x[i] = Math.sin(2 * Math.PI * 330 * i / sr);
  }
  let e = 0; for (const v of x) e += v * v;
  const k = Math.pow(10, -14 / 20) / Math.sqrt(e / n);
  for (let i = 0; i < n; i++) { const v = Math.max(-32767, Math.min(32767, Math.round(x[i] * k * 32767))); b.writeInt16LE(v, 44 + i * 4); b.writeInt16LE(v, 46 + i * 4); }
  return b;
}
const FILES = { 'a1b2c3d4e5f6': wav(6, 'pink', 7), '0f1e2d3c4b5a': wav(5, 'tone', 9), '99aa88bb77cc': wav(4, 'pink', 11), '5050aaaa0001': wav(40, 'pink', 13) };
/* The phone's songs as the app lists them (PieceExtras /music/scan: recordings and short sounds already left out, 7 of them,
   sorted by artist): 300, one of them (A Quiet Tone) on the list already. */
const SONGS = [...Array(300)].map((_, i) => ({ id: i === 1 ? '5050aaaa0001' : i === 5 ? '0f1e2d3c4b5a' : 'c0ffee' + i.toString(16).padStart(6, '0'),
  title: i === 1 ? '좋은 날' : i === 5 ? 'A Quiet Tone' : '노래 ' + String(i).padStart(3, '0'), artist: i < 4 ? '아이유' : '가수 ' + Math.floor(i / 10), dur: 180 + i, on: false }));
// (A1's length as the phone first said it is wrong: the page corrects it when its element reads the file)
const ITEMS = [
  { id: 'a1b2c3d4e5f6', title: '분홍 소리 시험', artist: '들퍼레 시험', dur: 9, mime: 'audio/wav', size: FILES['a1b2c3d4e5f6'].length, seek: true, art: false },
  { id: '0f1e2d3c4b5a', title: 'A Quiet Tone', artist: '', dur: 5, mime: 'audio/wav', size: FILES['0f1e2d3c4b5a'].length, seek: true, art: false }];

/* The add-on's own files as PieceExtras serves them (the same names: its whitelist), and their types. */
const ADDON = /^\/__gyeot\/addon\/(vinyl\.css|vinyl\.js|deck3d\.js|tape\.js|tape3d\.js|kit3d\.js|walnut-(?:col|nor|rgh)\.jpg|cassette\/[a-z]+(?:-[a-z]+)?\.webp|sfx\/(?:eject_open|door_close)\.ogg|fonts\/pen\.css|fonts\/pen\/nanum-pen-script-(?:[0-9]{1,3}|latin)-400-normal\.woff2)$/;
const typeOf = n => ({ css: 'text/css', js: 'text/javascript', jpg: 'image/jpeg', webp: 'image/webp', ogg: 'audio/ogg', woff2: 'font/woff2' })[n.split('.').pop()];
/** The launcher's page around the piece's frame: the system bar 24 px, the page dots at bottom+10 (as launcher.html). */
const FRAME = '<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><style>html,body{margin:0;height:100%;background:#000;overflow:hidden}'
  + 'iframe{position:absolute;inset:0;width:100%;height:100%;border:0}.edge{position:absolute;top:0;bottom:0;width:22px;z-index:2}.l{left:0}.r{right:0}'
  + '.pager{position:fixed;left:0;right:0;bottom:34px;display:flex;justify-content:center;gap:7px;z-index:5;pointer-events:none}.pager i{width:6px;height:6px;border-radius:50%;background:rgba(255,255,255,.28)}.pager i.on{background:#f5f5f7}</style></head>'
  + '<body><iframe sandbox="allow-scripts allow-same-origin allow-pointer-lock allow-forms" allow="autoplay" src="' + PIECE + '"></iframe><div class="edge l"></div><div class="edge r"></div>'
  + '<div class="pager"><i></i><i></i><i class="on"></i></div><script>const f=document.querySelector("iframe");f.addEventListener("load",()=>f.contentWindow.postMessage({gyeot:"insets",top:24,bottom:24},new URL(f.src).origin));</script></body></html>';
/** Two pages side by side as the launcher's (a sideways scroller, launcher.html #pages): another page shown, the LP page next to it, out of sight. */
const PAGES = '<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><style>html,body{margin:0;height:100%;background:#000;overflow:hidden}'
  + '#pages{position:absolute;inset:0;display:flex;overflow-x:auto;overflow-y:hidden;scroll-snap-type:x mandatory;overscroll-behavior:none;scrollbar-width:none}'
  + '.page{flex:0 0 100%;height:100%;scroll-snap-align:start;position:relative;overflow:hidden}iframe{position:absolute;inset:0;width:100%;height:100%;border:0}#home{background:#223}</style></head>'
  + '<body><div id="pages"><section class="page" id="home"></section><section class="page"><iframe sandbox="allow-scripts allow-same-origin allow-pointer-lock allow-forms" allow="autoplay" src="' + PIECE + '"></iframe></section></div>'
  + '<script>window.toPage=i=>{const p=document.getElementById("pages");p.scrollTo({left:i*p.clientWidth,behavior:"instant"})};'
  + 'window.tellShown=on=>{const f=document.querySelector("iframe");f.contentWindow.postMessage({gyeot:"shown",on},new URL(f.src).origin)};'
  // (what the LP page tells the home screen: 퍼레 hears music, launcher.html lpPlaying)
  + 'window.heard=[];addEventListener("message",e=>{if(e.origin==="https://lp.gyeot.local"&&e.data&&e.data.gyeot==="playing")heard.push(e.data)});</script></body></html>';

async function open(browser, page_html, shelf, calls, deck, o = {}) {
  const ctx = await browser.newContext({ viewport: o.viewport || { width: 412, height: 900 }, deviceScaleFactor: o.dsf || 2, hasTouch: true, isMobile: true, reducedMotion: o.reduce ? 'reduce' : 'no-preference' });
  await ctx.addInitScript(o => { window.__GY_DECK = o; }, deck || {});
  // (the 3D cassette as the 3D turntable unless a check says: off with it, the same test handles with it)
  await ctx.addInitScript(o => { window.__GY_TAPE = o; }, o.tape || deck || {});
  if (o.init) await ctx.addInitScript(o.init);
  const page = await ctx.newPage();
  const errors = [];
  page.on('pageerror', e => errors.push(e.message));
  page.on('console', m => { if (m.type() === 'error' && !/404|Failed to load resource/.test(m.text())) errors.push('console: ' + m.text()); });
  await page.route('**/*', async route => {
    const r = route.request(), u = new URL(r.url());
    if (u.host === 'gyeot.local' && u.pathname === '/frame.html') return route.fulfill({ body: FRAME, contentType: 'text/html' });
    if (u.host === 'gyeot.local' && u.pathname === '/pages.html') return route.fulfill({ body: PAGES, contentType: 'text/html' });
    if (u.origin !== LPH) return route.fulfill({ status: 404, body: '' });
    if (u.pathname === FIXES.path) return route.fulfill({ body: page_html, contentType: 'text/html; charset=utf-8' });
    const p = u.pathname;
    if (p === '/__gyeot/lib/three.module.js') return route.fulfill({ body: fs.readFileSync(path.join(ASSETS, 'three-0.170.0.module.min.js')), contentType: 'text/javascript' });
    let m = ADDON.exec(p);
    if (m) return route.fulfill({ body: fs.readFileSync(path.join(ASSETS, m[1])), contentType: typeOf(m[1]) });
    if (!p.startsWith('/__gyeot/')) return route.fulfill({ status: 404, body: '' });
    if (u.searchParams.get('k') !== KEY) return route.fulfill({ status: 403, body: '' });
    const json = o => route.fulfill({ body: JSON.stringify(o), contentType: 'application/json', headers: { 'Cache-Control': 'no-store' } });
    const list = () => ({ rev: shelf.rev, items: shelf.items, pick: shelf.pick });
    const locked = { locked: true, rev: -1, items: [], pick: '' };
    if (p === '/__gyeot/music/list.json') { calls.list++; return json(shelf.locked ? locked : list()); }
    if (p === '/__gyeot/music/pick') {
      if (shelf.locked) return json(locked);
      calls.pick.push(u.searchParams.get('kind')); shelf.pick = 'open';
      if (shelf.pickNever) return json({ pending: true, rev: shelf.rev, via: 'app' }); // (the picker gone without an answer)
      // The user picks two files in Android's picker a moment later (MusicPickActivity → PieceMusicStore).
      setTimeout(() => { shelf.items = ITEMS.slice(); shelf.rev++; shelf.pick = 'done'; }, 700);
      return json({ pending: true, rev: shelf.rev, via: 'app' });
    }
    if (p === '/__gyeot/music/scan') {
      // 휴대폰 노래 (PieceExtras): without the permission, ask=1 asks (Android's question: answered after a moment), ask=0 says how it went
      if (shelf.locked) return json(locked);
      const sc = shelf.scan || { perm: 'granted', items: [], hidden: 0 }, ask = u.searchParams.get('ask') !== '0';
      (calls.scan = calls.scan || []).push(ask ? 'ask' : 'again');
      if (sc.perm !== 'granted') {
        if (ask) { sc.perm = 'asking'; setTimeout(() => { sc.perm = sc.answer || 'denied'; }, 600); }
        return json({ perm: sc.perm });
      }
      return json({ perm: 'granted', items: sc.items.map(it => Object.assign({}, it, { on: shelf.items.some(t => t.id === it.id) })), hidden: sc.hidden });
    }
    if (p === '/__gyeot/music/add-media') {
      const ids = (u.searchParams.get('ids') || '').split(',').filter(x => /^[0-9a-f]{12}$/.test(x)), sc = shelf.scan || { items: [] };
      (calls.addMedia = calls.addMedia || []).push(ids); shelf.pick = 'open';
      setTimeout(() => {
        for (const id of ids) { const it = sc.items.find(x => x.id === id); if (it && !shelf.items.some(t => t.id === id)) shelf.items.push({ id, title: it.title, artist: it.artist, dur: it.dur, mime: 'audio/wav', size: 1000, seek: true, art: false }); }
        shelf.rev++; shelf.pick = 'done';
      }, 600);
      return json({ pending: true, rev: shelf.rev, n: ids.length, via: 'app' });
    }
    if (p === '/__gyeot/music/settings') { calls.settings = (calls.settings || 0) + 1; return json({ via: 'app' }); }
    if (p === '/__gyeot/deck/stats') { (calls.stats = calls.stats || []).push(Object.fromEntries(u.searchParams)); return route.fulfill({ status: 204, body: '' }); }
    if (p === '/__gyeot/lp/state') { const st = Object.fromEntries(u.searchParams); delete st.k; (calls.state = calls.state || []).push(st); return json({ cmd: (calls.cmd || []).shift() || '' }); }
    m = p.match(/^\/__gyeot\/music\/([0-9a-f]{12})(\/art|\/remove)?$/);
    if (!m) return route.fulfill({ status: 404, body: '' });
    if (r.method() === 'DELETE' || m[2] === '/remove') { calls.del.push(m[1]); shelf.items = shelf.items.filter(t => t.id !== m[1]); shelf.rev++; return json(list()); }
    const bytes = FILES[m[1]];
    if (m[2] || !bytes || !shelf.items.some(t => t.id === m[1])) return route.fulfill({ status: 404, body: '' });
    calls.media.push(m[1]);
    const range = /bytes=(\d*)-(\d*)/.exec(r.headers()['range'] || '');
    if (!range) return route.fulfill({ status: 200, body: bytes, headers: { 'Content-Type': 'audio/wav', 'Accept-Ranges': 'bytes', 'Content-Length': String(bytes.length) } });
    const first = range[1] === '' ? bytes.length - +range[2] : +range[1], last = range[1] !== '' && range[2] !== '' ? Math.min(+range[2], bytes.length - 1) : bytes.length - 1;
    if (first >= bytes.length) return route.fulfill({ status: 416, body: '', headers: { 'Content-Range': 'bytes */' + bytes.length } });
    return route.fulfill({ status: 206, body: bytes.subarray(first, last + 1), headers: { 'Content-Type': 'audio/wav', 'Accept-Ranges': 'bytes',
      'Content-Range': 'bytes ' + first + '-' + last + '/' + bytes.length, 'Content-Length': String(last - first + 1) } });
  });
  await page.goto('https://gyeot.local/' + (o.pages ? 'pages.html' : 'frame.html'));
  const frame = page.frames().find(f => f.url().startsWith(PIECE)) || await new Promise(res => page.on('frameattached', f => res(f)));
  await frame.waitForLoadState('load');
  return { page, ctx, frame, errors };
}
const T = { test: true };
const until = async (frame, fn, arg, ms = 12000, what = '') => {
  try { await frame.waitForFunction(fn, arg, { timeout: ms, polling: 100 }); }
  catch (e) { throw new Error('waited ' + ms + ' ms for ' + (what || fn.toString().slice(0, 140)) + ': ' + JSON.stringify(await frame.evaluate(() => window.__lp && { a: __lp.albumIdx, t: __lp.trackIdx, playing: __lp.playing, busy: __lp.busy, pos: __lp.songPos }).catch(() => null))); }
};
const armAngle = f => f.evaluate(() => __lp.arm.angle);
/** A drag on a control of the deck (in the frame), by dx, dy CSS pixels, with the mouse (pointer events). */
async function drag(page, frame, sel, dx, dy, steps = 8) {
  const b = await frame.locator(sel).boundingBox(), x = b.x + b.width / 2, y = b.y + b.height / 2;
  await page.mouse.move(x, y); await page.mouse.down();
  for (let i = 1; i <= steps; i++) await page.mouse.move(x + dx * i / steps, y + dy * i / steps);
  await page.mouse.up();
}
async function doubleTap(page, frame, sel) {
  const b = await frame.locator(sel).boundingBox(), x = b.x + b.width / 2, y = b.y + b.height / 2;
  await page.mouse.click(x, y); await page.waitForTimeout(90); await page.mouse.click(x, y);
}
/** The master's level now, in dB (as the VU meters hear it). */
const level = f => f.evaluate(async () => { const an = __lp.actx.createAnalyser(); an.fftSize = 2048; __lp.master.connect(an); const b = new Float32Array(2048); let e = 0;
  for (let i = 0; i < 20; i++) { an.getFloatTimeDomainData(b); let s = 0; for (const x of b) s += x * x; e += s / b.length; await new Promise(r => setTimeout(r, 50)); } an.disconnect(); return 10 * Math.log10(e / 20); });
const knobY = f => f.evaluate(() => +(/translate\(0 ([-\d.]+)\)/.exec(document.getElementById('gyPitchKnob').getAttribute('transform') || '') || [0, 0])[1]);
/* The hand on the deck, in its own units (1000 × 780; the frame fills the page, so its pixels are the page's). */
const deckAt = f => f.evaluate(() => { const r = document.getElementById('deck').getBoundingClientRect(); return { x: r.left, y: r.top, k: r.width / 1000 }; });
/** Where a point of a side is on the record: its radius by the piece's own map (album pos → R_OUT … R_IN). */
const radiusOf = (f, k, s) => f.evaluate(([k, s]) => { const A = __lp.ALBUMS[__lp.albumIdx]; return __lp.R_OUT - (__lp.R_OUT - __lp.R_IN) * (A.starts[k] + s) / A.total; }, [k, s]);
/** The tonearm picked up 470 units along it and swung round its pivot to angle (degrees), held (ms), then let go. */
async function armTo(page, f, angle, hold = 0) {
  const d = await deckAt(f), a0 = await f.evaluate(() => __lp.arm.angle);
  const P = a => ({ x: d.x + (850 + 470 * Math.cos(a * Math.PI / 180)) * d.k, y: d.y + (150 + 470 * Math.sin(a * Math.PI / 180)) * d.k });
  let p = P(a0); await page.mouse.move(p.x, p.y); await page.mouse.down();
  for (let i = 1; i <= 10; i++) { p = P(a0 + (angle - a0) * i / 10); await page.mouse.move(p.x, p.y); await page.waitForTimeout(30); }
  if (hold) await page.waitForTimeout(hold);
  return async () => page.mouse.up();
}
/** A finger on the record at radius 200 (left of the spindle), turned round it at deg/s for ms (0: held still), then lifted. */
async function hand(page, f, degPerS, ms) {
  const d = await deckAt(f), P = a => ({ x: d.x + (400 + 200 * Math.cos(a * Math.PI / 180)) * d.k, y: d.y + (390 + 200 * Math.sin(a * Math.PI / 180)) * d.k });
  let p = P(180); await page.mouse.move(p.x, p.y); await page.mouse.down();
  const t0 = Date.now();
  while (Date.now() - t0 < ms) { p = P(180 + degPerS * (Date.now() - t0) / 1000); await page.mouse.move(p.x, p.y); await page.waitForTimeout(degPerS ? 12 : 50); }
  return async () => page.mouse.up();
}
const needle = f => f.evaluate(() => +(/rotate\(([-\d.]+)/.exec(document.getElementById('ndL').getAttribute('transform')) || [0, -50])[1]);

(async () => {
  const original = await live();
  if (!original) {
    console.log('SKIPPED: the piece\'s site (' + HOST + ') did not answer and there is no copy in tests/browser/.cache: nothing was checked.');
    process.exit(2);
  }
  await check('every fix of piece-057.json is found exactly once in the live piece, in order (else the app shows the piece as it is)', async () => {
    FIXES.fixes.forEach((f, i) => assert.strictEqual(original.split(f.find).length - 1, 1, 'fix ' + (i + 1) + ' (' + f.why + ') occurs ' + (original.split(f.find).length - 1) + ' times in the piece'));
    tune(original, FIXES.fixes);
  });
  const fixes = process.env.VINYL_PLAIN ? FIXES.fixes.filter(f => f.why.startsWith('noise:')) : FIXES.fixes;
  const html = tune(original, fixes).split('__GY_KEY__').join(KEY);
  await check('the add-on comes in order: its CSS, three\'s importmap before any module, vinyl.js then the cassette (tape.js), then the 3D turntable and the 3D cassette', async () => {
    const at = s => html.indexOf(s);
    const order = ['/__gyeot/addon/vinyl.css', '"three":"/__gyeot/lib/three.module.js"', '<script src="/__gyeot/addon/vinyl.js">', '<script src="/__gyeot/addon/tape.js">',
      '<script type="module" src="/__gyeot/addon/deck3d.js">', '<script type="module" src="/__gyeot/addon/tape3d.js">'].map(at);
    assert(order.every(i => i > 0), 'all there: ' + order);
    assert(order.every((x, i) => i === 0 || x > order[i - 1]), 'in that order: ' + order);
    assert(html.includes('tapeHooks = true'), 'the piece\'s hooks for the cassette (H1 tape)');
  });

  const browser = await chromium.launch({ args: ['--autoplay-policy=user-gesture-required'] });
  const shelf = { rev: 1, items: [], pick: '' }, calls = { list: 0, pick: [], media: [], del: [] };
  // The list and 내 음악 with the 3D deck off: software WebGL here is far slower than a phone's GPU, and its frames would slow
  // the piece (whose clock takes at most 0.1 s a frame, and whose VU needles are stepped by the frame). The deck is checked after.
  const { page, ctx, frame, errors } = await open(browser, html, shelf, calls, { off: true });
  try {
    await check('the add-on is on the page: its bar, and 내 음악\'s sleeve once the app has answered', async () => {
      await until(frame, () => !!document.getElementById('gyBar') && document.querySelector('.sleeve[data-album="3"]'), null, 10000, 'the add-on and 내 음악\'s sleeve');
      await frame.waitForTimeout(400);
      // four records in the crate, four columns, every sleeve's picture at the same height (a one-line name too)
      const c = await frame.evaluate(() => ({ cols: getComputedStyle(document.querySelector('.sleeves')).gridTemplateColumns.split(' ').length,
        tops: [...document.querySelectorAll('.sleeve .art')].map(a => Math.round(a.getBoundingClientRect().top)) }));
      assert.strictEqual(c.cols, 4);
      assert.strictEqual(new Set(c.tops).size, 1, 'the sleeves\' pictures in a line: ' + c.tops);
    });

    await check('the page opens without a script error', async () => assert.deepStrictEqual(errors, []));
    await check('on the first screen, no scrolling: a small bar (≤ 40 px high) clear of the edge strips and above the page dots', async () => {
      const b = await frame.evaluate(() => { const r = document.getElementById('gyBar').getBoundingClientRect(); const at = document.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2);
        return { top: r.top, bottom: r.bottom, left: r.left, right: r.right, h: r.height, w: r.width, vh: innerHeight, vw: innerWidth, y: scrollY, mine: !!at && !!at.closest('#gyBar') }; });
      assert.strictEqual(b.y, 0, 'not scrolled');
      assert(b.h <= 40, 'height ' + b.h);
      const brandTop = await frame.evaluate(() => document.querySelector('.brand').getBoundingClientRect().top);
      assert(brandTop >= 24 + 4, 'the brand row below the status bar (24 px here): ' + brandTop);
      assert(b.top >= 0 && b.bottom <= b.vh - 24 - 16, 'above the system bar and the dots (bottom+10…16): ' + b.bottom + ' of ' + b.vh);
      assert(b.left >= 22 && b.right <= b.vw - 22, 'clear of the 22 px edges: ' + b.left + '…' + b.right);
      assert(b.w <= 320, 'not a full-width bar: ' + b.w);
      assert(b.mine, 'the bar is what a tap there reaches');
      const t = await frame.locator('#gyBar .gy-t').textContent();
      assert.strictEqual(t, 'Lanterns on the Towpath');
      if (SHOTS) await page.screenshot({ path: path.join(SHOTS, 'preview_list_closed.png') });
    });
    await check('the list opens over the page with every record (and 내 음악), without scrolling the page', async () => {
      await frame.locator('#gyBar .gy-list').tap();
      const s = await frame.evaluate(() => { const r = document.getElementById('gySheet').getBoundingClientRect();
        return { top: r.top, bottom: r.bottom, left: r.left, right: r.right, vw: innerWidth, y: scrollY, chips: [...document.querySelectorAll('.gy-chip')].map(c => c.textContent),
          rows: [...document.querySelectorAll('.gy-row .gy-ttl b')].map(b => b.textContent), current: document.querySelector('.gy-row[aria-current="true"] b')?.textContent }; });
      assert.strictEqual(s.y, 0);
      assert(s.top >= 0 && s.bottom <= 900 - 24 - 26 - 38, 'over the bar, on screen: ' + s.top + '…' + s.bottom);
      assert(s.left >= 22 && s.right <= s.vw - 22);
      assert.deepStrictEqual(s.chips, ['Moss & Lantern', 'Tidewater', 'Brass Const.', '내 음악']);
      assert.deepStrictEqual(s.rows, ['Lanterns on the Towpath', 'Moss Keeps Time', 'The Last Ferry Home']);
      assert.strictEqual(s.current, 'Lanterns on the Towpath');
    });
    await check('a track of another record picked in the list: that record, that track, playing (the synthesizer)', async () => {
      await frame.locator('.gy-chip', { hasText: 'Tidewater' }).tap();
      await frame.locator('.gy-row', { hasText: 'Salt on the Window' }).tap();
      await until(frame, () => __lp.albumIdx === 1 && __lp.trackIdx === 1 && __lp.playing && !__lp.busy, null, 12000, 'Tidewater ii. playing');
      const st = await frame.evaluate(() => ({ piece: [...document.querySelectorAll('#tracks button')].map(b => b.getAttribute('aria-current')), sheet: document.querySelector('.gy-row[aria-current="true"] b')?.textContent,
        bar: document.querySelector('#gyBar .gy-t').textContent, session: !!__lp.session, ctx: __lp.actx && __lp.actx.state }));
      assert.deepStrictEqual(st.piece, ['false', 'true', 'false'], 'the piece\'s own list marks it');
      assert.strictEqual(st.sheet, 'Salt on the Window');
      assert.strictEqual(st.bar, 'Salt on the Window');
      assert(st.session, 'the synthesizer plays the record');
      assert.strictEqual(st.ctx, 'running', 'the tap let the sound start');
    });
    await check('+ 파일 추가 asks the app\'s picker; the picked files come onto 내 음악\'s list', async () => {
      await frame.locator('.gy-chip', { hasText: '내 음악' }).tap();
      assert.match(await frame.locator('.gy-empty').textContent(), /음악 파일을 골라/);
      await frame.locator('.gy-add', { hasText: '+ 파일 추가' }).tap();
      await until(frame, () => document.querySelectorAll('.gy-row').length === 2, null, 8000, 'two files on the list');
      assert.deepStrictEqual(calls.pick, ['files']);
      const rows = await frame.evaluate(() => [...document.querySelectorAll('.gy-row')].map(b => b.querySelector('.gy-num').textContent + ' ' + b.querySelector('b').textContent + ' ' + b.querySelector('.gy-dur').textContent));
      assert.deepStrictEqual(rows, ['A1 분홍 소리 시험 0:09', 'A2 A Quiet Tone 0:05'], 'the lengths the phone said');
      assert.match(await frame.locator('.gy-note').textContent(), /2곡을 담았어요/);
      assert.deepStrictEqual(await frame.evaluate(() => [...document.querySelectorAll('.gy-add')].map(b => b.textContent + (b.disabled ? ' (off)' : ''))), ['+ 휴대폰 노래', '+ 파일 추가', '+ 폴더'], 'ready to add more');
      if (SHOTS) await page.screenshot({ path: path.join(SHOTS, 'preview_list_mine.png') });
    });
    let synthDb = 0;
    await check('a file picked from 내 음악 plays on the turntable: the audio element, not the synthesizer; the VU meters, the arm and the clock follow it', async () => {
      // The synthesizer's level at the master, to compare (vinyl.js TRIM).
      synthDb = await frame.evaluate(async () => { const an = __lp.actx.createAnalyser(); an.fftSize = 2048; __lp.master.connect(an); const b = new Float32Array(2048); let e = 0, n = 0;
        for (let i = 0; i < 30; i++) { an.getFloatTimeDomainData(b); let s = 0; for (const x of b) s += x * x; e += s / b.length; n++; await new Promise(r => setTimeout(r, 50)); } an.disconnect(); return 10 * Math.log10(e / n); });
      await frame.locator('.gy-row', { hasText: '분홍 소리 시험' }).tap();
      await until(frame, () => __lp.albumIdx === 3 && __lp.playing && !__lp.busy && !__gy.audio.paused && __gy.audio.currentTime > 0.3, null, 15000, '내 음악 A1 playing');
      // its real length from the file: the piece's list line and the clock corrected in place (the list not built again)
      await frame.evaluate(() => { window._line = document.querySelector('#tracks button'); });
      await until(frame, () => Math.abs(__lp.ALBUMS[3].tracks[0].dur - 6) < 0.1, null, 5000, 'A1\'s real length');
      const fixed = await frame.evaluate(() => ({ same: document.querySelector('#tracks button') === window._line, dur: document.querySelector('#tracks button .dur').textContent, total: document.getElementById('tDur').textContent }));
      assert.deepStrictEqual(fixed, { same: true, dur: '0:06', total: '0:06' });
      const a0 = await armAngle(frame), t0 = await frame.locator('#tEl').textContent();
      const st = await frame.evaluate(() => ({ src: __gy.audio.src, session: __lp.session, label: getComputedStyle(document.getElementById('lab3')).display, title: document.getElementById('lab3t').textContent,
        cover: document.getElementById('cover').className, sleeve: document.querySelector('.sleeve[data-album="3"]').getAttribute('aria-pressed') }));
      assert.match(st.src, /\/__gyeot\/music\/a1b2c3d4e5f6\?k=/);
      assert.strictEqual(st.session, null, 'no synthesizer session');
      assert.strictEqual(st.label, 'inline', 'the 내 음악 label is on the record');
      assert.strictEqual(st.title, '분홍 소리 시험');
      assert.strictEqual(st.cover, 'art a3'); assert.strictEqual(st.sleeve, 'true');
      // The level: as loud as the records (±2.5 dB), and about 0 VU (the red 0 is at 20.8°).
      const mineDb = await frame.evaluate(async () => { const an = __lp.actx.createAnalyser(); an.fftSize = 2048; __lp.master.connect(an); const b = new Float32Array(2048); let e = 0, n = 0;
        for (let i = 0; i < 24; i++) { an.getFloatTimeDomainData(b); let s = 0; for (const x of b) s += x * x; e += s / b.length; n++; await new Promise(r => setTimeout(r, 50)); } an.disconnect(); return 10 * Math.log10(e / n); });
      const needles = []; for (let i = 0; i < 8; i++) { needles.push(await needle(frame)); await frame.waitForTimeout(100); }
      const mean = needles.reduce((a, b) => a + b, 0) / needles.length;
      console.log('     levels at the master: records ' + synthDb.toFixed(1) + ' dB, −14 LUFS file ' + mineDb.toFixed(1) + ' dB; needle ' + mean.toFixed(1) + '°');
      assert(Math.abs(mineDb - synthDb) <= 2.5, 'the file as loud as the records: ' + mineDb.toFixed(1) + ' vs ' + synthDb.toFixed(1) + ' dB');
      assert(mean > 8 && mean < 34, 'the VU needle near 0 VU (20.8°): ' + needles.map(x => x.toFixed(0)).join(' '));
      await frame.waitForTimeout(1500);
      const a1 = await armAngle(frame), t1 = await frame.locator('#tEl').textContent(), k1 = await frame.evaluate(() => __lp.trackIdx);
      assert(Math.abs(a1 - a0) > 0.05, 'the arm moves in with the music: ' + a0 + ' → ' + a1);
      assert(t1 !== t0 || k1 !== 0, 'the clock runs (or the file has ended and the next one begun): ' + t0 + ' → ' + t1 + ', track ' + k1);
    });
    await check('at the end of a file the next one starts (from its beginning), and ⏮ goes back', async () => {
      await until(frame, () => __lp.trackIdx === 1 && __lp.playing && !__gy.audio.paused && __gy.audio.currentTime > 0.2, null, 12000, 'A2 after A1');
      assert.match(await frame.evaluate(() => __gy.audio.src), /0f1e2d3c4b5a/);
      assert.strictEqual(await frame.locator('#gyBar .gy-t').textContent(), 'A Quiet Tone');
      assert.strictEqual(await frame.locator('#ttitle').textContent(), 'A2 A Quiet Tone');
      // The piece's own buttons, under the list: it closes first (a tap beside it only closes it).
      await frame.locator('#gyBar .gy-list').tap();
      assert.strictEqual(await frame.evaluate(() => document.getElementById('gySheet').hidden), true, 'the list closes');
      await frame.locator('#bPrev').tap();
      await until(frame, () => __lp.trackIdx === 0 && __lp.playing && !__lp.busy && !__gy.audio.paused, null, 10000, 'back to A1');
      assert.match(await frame.evaluate(() => __gy.audio.src), /a1b2c3d4e5f6/);
      await frame.locator('#bNext').tap();
      await until(frame, () => __lp.trackIdx === 1 && __lp.playing && !__lp.busy && !__gy.audio.paused, null, 10000, '⏭ to A2');
      assert(calls.media.length >= 3, 'the files were read from /__gyeot/music: ' + calls.media.join(','));
    });
    await check('the VU needles hold when frames come far apart (a busy phone): near 0 VU, never off the scale', async () => {
      // each frame made 95 ms long (the piece takes at most 0.1 s a frame): one step a frame would swing the needles off
      await frame.evaluate(() => { window._slow = __gy.onFrame(() => { const t = performance.now(); while (performance.now() - t < 95); }); });
      try {
        await frame.waitForTimeout(500);
        const n = []; for (let i = 0; i < 12; i++) { n.push(await needle(frame)); await frame.waitForTimeout(120); }
        console.log('     needle with 95 ms frames: ' + n.map(x => x.toFixed(0)).join(' ') + '°');
        assert(n.every(x => x > 8 && x < 34), 'between 8° and 34° (0 VU is 20.8°): ' + n.map(x => x.toFixed(1)).join(' '));
      } finally { await frame.evaluate(() => window._slow && window._slow()); }
    });
    await check('the bar\'s ⏯ pauses and plays, and a file taken off the list (two taps on ×) leaves it', async () => {
      await frame.evaluate(() => scrollTo(0, 0));
      await frame.locator('#gyBar .gy-play').tap();
      await until(frame, () => !__lp.playing && !__lp.busy && __gy.audio.paused, null, 6000, 'paused');
      await frame.locator('#gyBar .gy-list').tap();
      await frame.locator('.gy-chip', { hasText: '내 음악' }).tap();
      const x = frame.locator('.gy-x').nth(0);
      await x.tap(); assert.strictEqual(await x.textContent(), '빼기');
      await x.tap();
      await until(frame, () => document.querySelectorAll('.gy-row').length === 1, null, 5000, 'one file left');
      assert.deepStrictEqual(calls.del, ['a1b2c3d4e5f6']);
      assert.strictEqual(await frame.evaluate(() => __lp.ALBUMS[3].tracks[__lp.trackIdx].id), '0f1e2d3c4b5a', 'still on the file that is left');
      // Another record's list while 내 음악 is on: its own numbers, and all four records' chips on the sheet's width.
      await frame.locator('.gy-chip', { hasText: 'Moss & Lantern' }).tap(); await frame.waitForTimeout(250);
      const v = await frame.evaluate(() => { const box = document.querySelector('.gy-albums').getBoundingClientRect();
        return { nums: [...document.querySelectorAll('.gy-row .gy-num')].map(n => n.textContent),
          chips: [...document.querySelectorAll('.gy-chip')].map(c => { const r = c.getBoundingClientRect(); return r.left >= box.left - 0.5 && r.right <= box.right + 0.5; }) }; });
      assert.deepStrictEqual(v.nums, ['i.', 'ii.', 'iii.']);
      assert.deepStrictEqual(v.chips, [true, true, true, true], 'every record\'s chip in sight');
      if (SHOTS) await page.screenshot({ path: path.join(SHOTS, 'preview_list_open.png') });
      await frame.locator('#gyBar .gy-list').tap();
      assert.strictEqual(await frame.evaluate(() => document.getElementById('gySheet').hidden), true, 'the list closes');
      await frame.locator('#gyBar .gy-play').tap();
      await until(frame, () => __lp.playing && !__lp.busy && !__gy.audio.paused, null, 8000, 'playing again from the bar');
    });
    await check('+ 휴대폰 노래 refused: what is missing, a tap to the app\'s settings; allowed there, the songs come when the page is back', async () => {
      shelf.scan = { perm: 'ask', answer: 'denied', items: SONGS, hidden: 7 };
      await frame.locator('#gyBar .gy-list').tap();
      await frame.locator('.gy-chip', { hasText: '내 음악' }).tap();
      await frame.locator('.gy-add', { hasText: '+ 휴대폰 노래' }).tap();
      await until(frame, () => !!document.querySelector('#gyScan .gy-snote [data-do="settings"]'), null, 6000, 'the refusal said');
      const v = await frame.evaluate(() => ({ sheet: document.getElementById('gySheet').hidden, scan: document.getElementById('gyScan').hidden, note: document.querySelector('#gyScan .gy-snote').textContent,
        buttons: [...document.querySelectorAll('#gyScan .gy-snote [data-do]')].map(b => b.textContent) }));
      assert.deepStrictEqual([v.sheet, v.scan], [true, false], 'the checklist in the list\'s place');
      assert.match(v.note, /권한/); assert.match(v.note, /파일 추가는 그대로/);
      assert.deepStrictEqual(v.buttons, ['허용하기', '설정 열기']);
      assert.deepStrictEqual(calls.scan.slice(0, 2), ['ask', 'again'], 'asked once, then waited for the answer');
      await frame.locator('#gyScan [data-do="settings"]').tap();
      await until(frame, () => /설정/.test(document.querySelector('#gyScan .gy-snote').textContent) && !document.querySelector('#gyScan [data-do]'), null, 3000, 'the settings opened');
      assert.strictEqual(calls.settings, 1);
      // allowed in the settings, back on the page: the list comes without another tap
      shelf.scan.perm = 'granted';
      await frame.evaluate(() => document.dispatchEvent(new Event('visibilitychange')));
      await until(frame, () => document.querySelectorAll('#gyScan .gy-srow').length > 0, null, 5000, 'the songs once allowed');
    });
    await check('휴대폰 노래: the songs the app found in a checklist (only the rows in sight drawn), 모두 선택, three chosen onto 내 음악', async () => {
      const v = await frame.evaluate(() => { const s = document.getElementById('gyScan').getBoundingClientRect();
        return { title: document.querySelector('.gy-stitle').textContent, rows: document.querySelectorAll('.gy-srow').length, pad: document.querySelector('.gy-spad').style.height,
          first: [...document.querySelectorAll('.gy-srow')].slice(0, 3).map(r => r.querySelector('b').textContent + ' · ' + r.querySelector('small').textContent + ' · ' + r.querySelector('.gy-dur').textContent),
          on: [...document.querySelectorAll('.gy-srow[aria-disabled="true"]')].map(r => r.querySelector('b').textContent + ' ' + r.querySelector('.gy-dur').textContent),
          sum: document.querySelector('.gy-ssum').textContent, take: document.querySelector('.gy-take').disabled, top: s.top, bottom: s.bottom, vh: innerHeight, y: scrollY }; });
      assert.strictEqual(v.title, '휴대폰 노래 300곡');
      assert.deepStrictEqual(v.first, ['노래 000 · 아이유 · 3:00', '좋은 날 · 아이유 · 3:01', '노래 002 · 아이유 · 3:02'], 'title · artist · length, in the app\'s order');
      assert(v.rows > 4 && v.rows <= 24, 'only the rows in sight on the page: ' + v.rows + ' of 300');
      assert.strictEqual(v.pad, 300 * 40 + 'px');
      assert.deepStrictEqual(v.on, ['A Quiet Tone 담김'], 'a song on the list already: shown, not to choose');
      assert.match(v.sum, /녹음·짧은 소리 7개는 뺐어요/);
      assert.strictEqual(v.take, true, '담기 waits for a choice');
      assert(v.top >= 0 && v.bottom <= v.vh - 24 - 26 - 38 && v.y === 0, 'over the bar, on screen: ' + v.top + '…' + v.bottom);
      await frame.evaluate(() => { const l = document.querySelector('.gy-slist'); l.scrollTop = l.scrollHeight; });
      await until(frame, () => [...document.querySelectorAll('.gy-srow b')].some(b => b.textContent === '노래 299'), null, 2000, 'the last song drawn when scrolled to');
      assert(await frame.evaluate(() => document.querySelectorAll('.gy-srow').length) <= 24, 'still only the rows in sight');
      await frame.evaluate(() => { document.querySelector('.gy-slist').scrollTop = 0; });
      await frame.locator('.gy-all').tap();
      assert.deepStrictEqual(await frame.evaluate(() => [document.querySelector('.gy-all').textContent, document.querySelector('.gy-take').textContent]), ['모두 해제', '299곡 담기'], 'every song not on the list');
      await frame.locator('.gy-all').tap();
      assert.deepStrictEqual(await frame.evaluate(() => [document.querySelector('.gy-all').textContent, document.querySelector('.gy-take').disabled]), ['모두 선택', true]);
      for (const t of ['좋은 날', '노래 002', '노래 003']) await frame.locator('.gy-srow', { hasText: t }).tap();
      await frame.locator('.gy-srow', { hasText: 'A Quiet Tone' }).tap({ force: true });   // (on the list already: nothing)
      assert.strictEqual(await frame.locator('.gy-take').textContent(), '3곡 담기');
      if (SHOTS) await page.screenshot({ path: path.join(SHOTS, 'scan_sheet.png') });
      await frame.locator('.gy-take').tap();
      await until(frame, () => !document.getElementById('gySheet').hidden && document.querySelectorAll('#gySheet .gy-row').length === 4, null, 8000, 'the three on 내 음악');
      assert.deepStrictEqual(calls.addMedia, [['5050aaaa0001', 'c0ffee000002', 'c0ffee000003']], 'their ids only (the app looks each up again)');
      assert.match(await frame.locator('.gy-note').textContent(), /3곡을 담았어요/);
      assert.deepStrictEqual(await frame.evaluate(() => [...document.querySelectorAll('#gySheet .gy-row b')].map(b => b.textContent)), ['A Quiet Tone', '좋은 날', '노래 002', '노래 003']);
    });
    await check('a sleeping audio context wakes on the next tap anywhere, and a record playing in silence says so (준: "턴테이블 내음악 재생이 안돼")', async () => {
      await frame.evaluate(() => __lp.actx.suspend());
      await until(frame, () => __lp.actx.state === 'suspended', null, 3000, 'asleep');
      // a tap that reaches no control of the deck (on the title): only the wake
      await frame.evaluate(() => { const t = document.querySelector('h1, header, .title') || document.body;
        for (const type of ['pointerdown', 'pointerup', 'click']) t.dispatchEvent(new (type === 'click' ? MouseEvent : PointerEvent)(type, { bubbles: true, cancelable: true })); });
      await until(frame, () => __lp.actx.state === 'running', null, 3000, 'woken by a plain tap');
      const told = await frame.evaluate(async () => {
        const seen = []; const bar = document.getElementById('gyBar');
        const o = new MutationObserver(() => seen.push(bar.textContent)); o.observe(bar, { subtree: true, characterData: true, childList: true });
        const was = __lp.playing; if (!was) await __lp.play();
        await __lp.actx.suspend();
        await new Promise(r => setTimeout(r, 2200)); o.disconnect();
        return { seen: seen.join(' | '), state: __lp.actx.state };
      });
      assert(/소리가 잠들었어요/.test(told.seen), 'playing while asleep is said: ' + told.seen.slice(0, 200));
    });
    await check('내 음악 plays as an LP by default (wow delay, warm filters, saturation, narrower stereo); 원음 goes straight to the master; switched while playing, kept', async () => {
      await frame.locator('#gySheet .gy-row', { hasText: '좋은 날' }).tap();
      await until(frame, () => __lp.playing && !__lp.busy && !__gy.audio.paused && /5050aaaa0001/.test(__gy.audio.src) && __gy.audio.currentTime > 0.3, null, 15000, '좋은 날 playing');
      const lp = await frame.evaluate(() => ({ sound: __gy.sound, chain: __gy.chain(), liner: document.getElementById('liner').textContent, on: document.querySelector('.gy-sound [aria-checked="true"]') && document.querySelector('.gy-sound [aria-checked="true"]').textContent }));
      assert.strictEqual(lp.sound, 'lp');
      assert.deepStrictEqual(lp.chain, ['MediaElementAudioSourceNode', 'GainNode', 'GainNode', 'DelayNode', 'BiquadFilterNode', 'BiquadFilterNode', 'WaveShaperNode', 'ChannelSplitterNode', 'ChannelMergerNode', 'GainNode']);
      assert.match(lp.liner, /LP로 들어요/);
      const dbLp = await level(frame);
      await frame.locator('#gySheet .gy-sound [data-s="clean"]').tap();
      await until(frame, () => __gy.sound === 'clean' && __gy.chain().length === 2, null, 2000, '원음');
      const clean = await frame.evaluate(() => ({ chain: __gy.chain(), kept: localStorage.getItem('gy.lp.sound'), liner: document.getElementById('liner').textContent, playing: !__gy.audio.paused }));
      assert.deepStrictEqual(clean.chain, ['MediaElementAudioSourceNode', 'GainNode'], 'the file as it is');
      assert.strictEqual(clean.kept, 'clean'); assert.match(clean.liner, /원곡 그대로/); assert.strictEqual(clean.playing, true, 'it plays on');
      const dbClean = await level(frame);
      console.log('     the master with 내 음악: LP ' + dbLp.toFixed(1) + ' dB, 원음 ' + dbClean.toFixed(1) + ' dB');
      assert(dbLp > -45 && dbClean > -45 && Math.abs(dbLp - dbClean) < 3, 'sound in both, about as loud: ' + dbLp.toFixed(1) + ' / ' + dbClean.toFixed(1));
      await frame.locator('#gySheet .gy-sound [data-s="lp"]').tap();
      await until(frame, () => __gy.sound === 'lp' && __gy.chain().includes('WaveShaperNode'), null, 2000, 'LP again');
      await frame.locator('#gyBar .gy-list').tap();
      assert.strictEqual(await frame.evaluate(() => document.getElementById('gySheet').hidden), true);
    });
    await check('PITCH: dragged up, a file plays faster and higher (its rate, its pitch not kept) and the knob moves; a double tap back to 0', async () => {
      const k = await frame.evaluate(() => 780 / document.getElementById('deck').getBoundingClientRect().height);  // deck units per px
      await drag(page, frame, '.gy-pitch', 0, -42 / k);                       // half the travel: +4 %
      await until(frame, () => __gy.pitch > 3, null, 2000, 'the fader moved');
      const p = await frame.evaluate(() => ({ pitch: __gy.pitch, rate: __gy.audio.playbackRate, keep: __gy.audio.preservesPitch, speed: __lp.speed, aria: document.querySelector('.gy-pitch').getAttribute('aria-valuenow') }));
      assert(p.pitch >= 3.5 && p.pitch <= 4.5, 'about +4 %: ' + p.pitch);
      assert(Math.abs(p.rate - (1 + p.pitch / 100)) < 1e-6, 'the file\'s rate: ' + p.rate);
      assert.strictEqual(p.keep, false, 'its pitch bends with it (not a time stretch)');
      assert(Math.abs(p.speed - p.rate) < 1e-9, 'the piece\'s speed too (the arm, the platter): ' + p.speed);
      assert.strictEqual(p.aria, String(p.pitch));
      assert(Math.abs(await knobY(frame) + p.pitch / 8 * 84) < 0.05, 'the knob up by its share of the travel');
      const t0 = await frame.evaluate(() => ({ a: __gy.audio.currentTime, w: performance.now() }));
      await frame.waitForTimeout(1500);
      const t1 = await frame.evaluate(() => ({ a: __gy.audio.currentTime, w: performance.now() }));
      console.log('     at +' + p.pitch + ' %: the file ran ' + ((t1.a - t0.a) / ((t1.w - t0.w) / 1000)).toFixed(3) + '× real time');
      await doubleTap(page, frame, '.gy-pitch');
      await until(frame, () => __gy.pitch === 0, null, 2000, 'back to 0');
      assert.deepStrictEqual(await frame.evaluate(() => [__gy.audio.playbackRate, __lp.speed]), [1, 1]);
      assert.strictEqual(await knobY(frame), 0);
    });
    // 준, 2026-11-27: "볼륨 돌리는게 조작이 이상해": it went by how far the finger moved up and right, so going round it clockwise on
    // its right half turned it down. Now it turns with the finger going round its middle: clockwise up, the pointer under the finger.
    await check('the volume knob turns as the finger goes round it: clockwise up (the right half too), back the other way down; a wobble in the middle does nothing', async () => {
      await frame.locator('#knob').scrollIntoViewIfNeeded();
      await frame.focus('#knob'); await page.keyboard.press('Home');
      const turn = async (from, to, r = 0.4) => {
        const b = await frame.locator('#knob').boundingBox(), cx = b.x + b.width / 2, cy = b.y + b.height / 2, R = b.width * r;
        const at = deg => [cx + R * Math.cos(deg * Math.PI / 180), cy + R * Math.sin(deg * Math.PI / 180)];
        await page.mouse.move(...at(from)); await page.mouse.down();
        for (let i = 1; i <= 18; i++) await page.mouse.move(...at(from + (to - from) * i / 18));
        await page.mouse.up();
        return frame.evaluate(() => +document.getElementById('knob').getAttribute('aria-valuenow'));
      };
      const up = await turn(-90, 90);                          // the top, round the right, to the bottom: clockwise half a turn
      assert(up >= 64 && up <= 69, 'clockwise on the right half turns it up by 180/270: ' + up);
      const ptr = await frame.evaluate(() => getComputedStyle(document.getElementById('pointer')).transform);
      assert(ptr && ptr !== 'none', 'the pointer turned');
      const back = await turn(270, 180);                       // the top, round the left, a quarter back: down by 90/270
      assert(Math.abs(back - (up - 33)) <= 2, 'counterclockwise turns it down: ' + up + ' → ' + back);
      const still = await turn(0, 180, 0.08);                  // round the very middle (where the angle jumps): nothing
      assert.strictEqual(still, back, 'a wobble in the middle');
    });
    await check('CUE: a tap lifts the arm off the playing record (the sound stops, the platter turns on, the lever up); a tap lowers it and it plays on from there; start · stop under it stops the motor', async () => {
      await until(frame, () => __lp.playing && !__lp.busy && !__gy.audio.paused, null, 8000, 'playing');
      await frame.locator('.gy-cue').tap();
      await until(frame, () => !__lp.playing && !__lp.busy && __lp.arm.lift > 0.99 && document.querySelector('.gy-cue').getAttribute('aria-pressed') === 'true', null, 5000, 'the arm lifted (said on the lever)');
      const up = await frame.evaluate(() => ({ paused: __gy.audio.paused, motor: __lp.motorOn, omega: __lp.omega, lever: document.getElementById('cueLever').getAttribute('transform'), pressed: document.querySelector('.gy-cue').getAttribute('aria-pressed'), pos: __lp.songPos }));
      assert.deepStrictEqual([up.paused, up.motor, up.lever, up.pressed], [true, true, 'rotate(-38.0 0 4)', 'true'], 'paused, the motor on, the CSS deck\'s lever up');
      await frame.waitForTimeout(700);
      const still = await frame.evaluate(() => ({ pos: __lp.songPos, omega: __lp.omega }));
      assert.strictEqual(still.pos, up.pos, 'the clock waits');
      assert(still.omega > 150, 'the platter keeps turning: ' + still.omega);
      await frame.locator('.gy-cue').tap();
      await until(frame, () => __lp.playing && !__lp.busy && !__gy.audio.paused && __lp.arm.lift === 0, null, 6000, 'the arm down, playing');
      const down = await frame.evaluate(() => ({ t: __gy.audio.currentTime, lever: document.getElementById('cueLever').getAttribute('transform') }));
      assert(Math.abs(down.t - up.pos) < 1.5, 'on from where it was lifted: ' + up.pos.toFixed(2) + ' → ' + down.t.toFixed(2));
      assert(Math.abs(+(/rotate\(([-\d.]+) 0 4\)/.exec(down.lever) || [0, 99])[1]) < 0.3, 'the lever down: ' + down.lever);
      await frame.locator('.gy-cue').tap();
      await until(frame, () => !__lp.playing && !__lp.busy && __lp.arm.lift > 0.99, null, 5000, 'lifted again');
      await frame.locator('#deckBtn').tap();
      await until(frame, () => !__lp.motorOn, null, 2000, 'the motor stopped');
      assert.strictEqual(await frame.evaluate(() => __lp.playing), false, 'and nothing plays');
      await frame.locator('#gyBar .gy-play').tap();
      await until(frame, () => __lp.playing && !__lp.busy && !__gy.audio.paused, null, 8000, 'playing again from the bar');
    });
    await check('no script error all along', async () => assert.deepStrictEqual(errors, []));
  } finally { await ctx.close(); }
  // The unfolded Fold (a screen wide for its height): one part at a time, no page scroll; folded, the long page again.
  {
    const shelfT = { rev: 2, items: ITEMS.slice(), pick: '' }, callsT = { list: 0, pick: [], media: [], del: [] };
    const t = await open(browser, html, shelfT, callsT, { off: true }, { viewport: { width: 780, height: 820 } });
    const parts = { deck: '#deck', tape: '#gyTape', amp: '#amp', list: '.panel' };
    const fit = k => t.frame.evaluate(([k, parts]) => {
      const r = s => document.querySelector(s).getBoundingClientRect();
      return { tab: __gy.tab, sh: document.scrollingElement.scrollHeight, sw: document.scrollingElement.scrollWidth, ih: innerHeight, iw: innerWidth, y: scrollY,
        part: r(parts[k]).toJSON(), bar: r('#gyBar').top, brand: r('.brand').bottom, stage: r('.stage').toJSON(),
        others: Object.keys(parts).filter(x => x !== k).map(x => document.querySelector(parts[x]).getClientRects().length ? 'shown' : 'none'), shown: [...document.querySelectorAll('.gy-tabs [aria-selected="true"]')].map(b => b.textContent) };
    }, [k, parts]);
    try {
      await check('a wide, short screen (the unfolded Fold, 780×820): 턴테이블 · 카세트 · 앰프 · 곡목록 in the brand row; each part fits whole, clear of the bar, and nothing scrolls the page', async () => {
        await until(t.frame, () => !!window.__gy && document.querySelector('.sleeve[data-album="3"]'), null, 10000, 'the add-on');
        const g = await t.frame.evaluate(() => { const r = document.querySelector('.gy-tabs').getBoundingClientRect(), b = document.querySelector('.brand').getBoundingClientRect();
          return { tabbed: document.documentElement.classList.contains('gy-tabbed'), tab: __gy.tab, names: [...document.querySelectorAll('.gy-tabs button')].map(b => b.textContent),
            h: r.height, w: r.width, inRow: r.top >= b.top - 1 && r.bottom <= b.bottom + 1, right: b.right - r.right }; });
        assert.deepStrictEqual([g.tabbed, g.tab, g.names], [true, 'deck', ['턴테이블', '카세트', '앰프', '곡목록']]);
        assert(g.h <= 36 && g.w <= 260, 'small pills: ' + g.w + '×' + g.h);
        assert(g.inRow && g.right <= 1, 'at the end of the brand row');
        // 준, 2026-11-27: "시계 상태표시줄이 가려져": the brand row and the tabs below the status bar the home screen tells (24 px here).
        const top = await t.frame.evaluate(() => Math.min(document.querySelector('.brand').getBoundingClientRect().top, document.querySelector('.gy-tabs').getBoundingClientRect().top));
        assert(top >= 24 + 4, 'clear of the status bar: ' + top);
        for (const k of ['deck', 'tape', 'amp', 'list']) {
          await t.frame.locator('.gy-tabs [data-tab="' + k + '"]').tap();
          const m = await fit(k);
          assert.strictEqual(m.tab, k);
          assert(m.sh <= m.ih && m.sw <= m.iw && m.y === 0, k + ': the page does not scroll (' + m.sh + ' of ' + m.ih + ')');
          assert(m.part.height > 100 && m.part.top >= m.brand && m.part.bottom <= m.bar - 4, k + ': whole, between the brand row and the bar: ' + m.part.top + '…' + m.part.bottom + ' (bar ' + m.bar + ')');
          assert.deepStrictEqual(m.others, ['none', 'none', 'none'], k + ': the other parts hidden');
          if (SHOTS) await t.page.screenshot({ path: path.join(SHOTS, 'tabs_' + k + '.png') });
          if (k === 'deck') assert(Math.abs(m.part.width - Math.min(m.stage.width, m.stage.height * 1000 / 780)) < 2, 'the deck as large as fits: ' + m.part.width + ' in ' + m.stage.width + '×' + m.stage.height);
          if (k === 'tape') {
            // (the player's box: its stage w × 0.68 and its strip, 72 px from a 600 px box, as large as fits)
            const want = Math.min(m.stage.width, (m.stage.height - 72) / 0.68);
            assert(Math.abs(m.part.width - want) < 2 && Math.abs(m.part.height - (m.part.width * 0.68 + (m.part.width >= 600 ? 72 : 62))) < 2, 'the player as large as fits: ' + JSON.stringify(m.part) + ' in ' + m.stage.width + '×' + m.stage.height);
            const k2 = await t.frame.evaluate(() => [...document.querySelectorAll('#gyTape .gy-tkey')].map(b => { const q = b.getBoundingClientRect(); return [Math.round(q.width), Math.round(q.height)]; }));
            assert(k2.length === 5 && k2.every(([w, h]) => w >= 40 && h >= 44), 'the five keys\' hit boxes at least 40×44 on the Fold: ' + JSON.stringify(k2));
          }
          if (k === 'tape') assert.strictEqual(await t.frame.evaluate(() => __gy.view), 'tape', 'the cassette is the machine now');
          if (k === 'tape' && SHOTS) { await t.frame.waitForTimeout(300); await t.page.screenshot({ path: path.join(SHOTS, 'tape_fold.png') }); }
          if (k === 'list') {
            const l = await t.frame.evaluate(() => { const box = document.querySelector('.panel').getBoundingClientRect(), r = s => document.querySelector(s).getBoundingClientRect();
              return { tracks: getComputedStyle(document.getElementById('tracks')).overflowY, play: r('#bPlay').bottom <= box.bottom, crate: r('.sleeves').bottom <= box.bottom + 1, sleeves: document.querySelectorAll('.sleeve').length }; });
            assert.deepStrictEqual(l, { tracks: 'auto', play: true, crate: true, sleeves: 4 }, 'the tracks scroll in their own box; the transport and the crate in sight');
          }
        }
      });
      await check('the cassette\'s tab is remembered with its machine: the page opened again shows it', async () => {
        await t.frame.locator('.gy-tabs [data-tab="tape"]').tap();
        await t.frame.evaluate(() => { window._before = 1; setTimeout(() => location.reload(), 50); });
        await until(t.frame, () => !window._before && !!window.__gy && __gy.tab === 'tape' && __gy.view === 'tape', null, 10000, 'the 카세트 tab again, on the page opened again');
        assert.deepStrictEqual(await t.frame.evaluate(() => [getComputedStyle(document.getElementById('deck')).display, getComputedStyle(document.getElementById('gyTape')).display, __lp.tape.on]), ['none', 'flex', true]);
      });
      await check('884×1104 (unfolded, upright): still one part at a time; the four pills small at the end of the brand row; the cassette whole', async () => {
        await t.page.setViewportSize({ width: 884, height: 1104 });
        await until(t.frame, () => document.documentElement.classList.contains('gy-tabbed'), null, 3000, 'tabbed');
        const g = await t.frame.evaluate(() => { const r = document.querySelector('.gy-tabs').getBoundingClientRect(), b = document.querySelector('.brand').getBoundingClientRect();
          return { h: r.height, w: r.width, inRow: r.top >= b.top - 1 && r.bottom <= b.bottom + 1, right: b.right - r.right, names: [...document.querySelectorAll('.gy-tabs button')].map(x => x.textContent) }; });
        assert.deepStrictEqual(g.names, ['턴테이블', '카세트', '앰프', '곡목록']);
        assert(g.h <= 36 && g.w <= 260 && g.inRow && g.right <= 1, 'small pills at the end of the brand row: ' + JSON.stringify(g));
        const m = await fit('tape');
        assert(m.sh <= m.ih && m.sw <= m.iw && m.y === 0, 'no page scroll');
        assert(m.part.height > 300 && m.part.top >= m.brand && m.part.bottom <= m.bar - 4, 'whole, clear of the bar: ' + JSON.stringify(m.part));
        assert.deepStrictEqual(m.others, ['none', 'none', 'none']);
        await t.page.setViewportSize({ width: 780, height: 820 });
        await until(t.frame, () => document.documentElement.classList.contains('gy-tabbed'), null, 3000, 'tabbed');
      });
      await check('the last tab is remembered: the page opened again shows it', async () => {
        await t.frame.locator('.gy-tabs [data-tab="amp"]').tap();
        await t.frame.evaluate(() => { window._before = 1; setTimeout(() => location.reload(), 50); });
        await until(t.frame, () => !window._before && !!window.__gy && __gy.tab === 'amp', null, 10000, 'the 앰프 tab again, on the page opened again');
        assert.strictEqual(await t.frame.evaluate(() => getComputedStyle(document.getElementById('deck')).display), 'none');
      });
      // 준 (CLAUDE.md): tabs and a few choices are small pills at the end of a row that is there already, never a full-width bar.
      const pills = () => t.frame.evaluate(() => {
        const logo = document.querySelector('.logo'), room = document.querySelector('.room'), cs = getComputedStyle(room);
        const shown = [...document.querySelectorAll('.gy-tabs button')].filter(b => getComputedStyle(b).display !== 'none'), r = document.querySelector('.gy-tabs').getBoundingClientRect();
        return { inLogo: !!document.querySelector('.logo .gy-tabs'), names: shown.map(b => b.textContent), sel: shown.filter(b => b.getAttribute('aria-selected') === 'true').map(b => b.textContent),
          h: r.height, w: r.width, right: r.right, top: r.top, edge: room.getBoundingClientRect().right - parseFloat(cs.paddingRight), sw: document.scrollingElement.scrollWidth, iw: innerWidth,
          view: __gy.view, tab: __gy.tab, logoBottom: logo.getBoundingClientRect().bottom };
      });
      const shownParts = () => t.frame.evaluate(() => ['#deck', '#gyTape', '#amp', '.panel'].map(s => getComputedStyle(document.querySelector(s)).display === 'none' ? 'none' : 'shown'));
      await check('folded (412×900, the cover screen): the long page again, with 턴테이블 · 카세트 as two small pills at the end of the logo\'s row; each machine in the deck\'s place, the amplifier and the list under it as before', async () => {
        await t.page.setViewportSize({ width: 412, height: 900 });
        await until(t.frame, () => !document.documentElement.classList.contains('gy-tabbed'), null, 3000, 'the long page');
        let p = await pills();
        assert.deepStrictEqual([p.inLogo, p.names, p.sel, p.view, p.tab], [true, ['턴테이블', '카세트'], ['카세트'], 'tape', null], 'the machine kept from the tab: ' + JSON.stringify(p));
        assert(p.h <= 34 && p.w <= 160 && p.right <= p.edge + 0.5 && p.sw <= p.iw, 'small, at the row\'s end, no sideways scroll: ' + JSON.stringify(p));
        assert(p.top >= 24 + 4, 'below the status bar: ' + p.top);
        assert.deepStrictEqual(await shownParts(), ['none', 'shown', 'shown', 'shown']);
        await t.frame.locator('.gy-tabs [data-tab="deck"]').tap();
        await until(t.frame, () => __gy.view === 'lp', null, 2000, 'the turntable');
        p = await pills();
        assert.deepStrictEqual(p.sel, ['턴테이블']);
        assert.deepStrictEqual(await shownParts(), ['shown', 'none', 'shown', 'shown'], 'every part of the turntable\'s page');
        const m = await t.frame.evaluate(() => ({ sh: document.scrollingElement.scrollHeight, ih: innerHeight }));
        assert(m.sh > m.ih * 1.5, 'the long page (scrolls as before): ' + m.sh);
        if (SHOTS) await t.page.screenshot({ path: path.join(SHOTS, 'tall.png') });
      });
      await check('the narrow covers (368, 360 and 344 px wide): the two pills still small, inside the page and on the logo\'s own row (nothing under it moves: the deck where it is without them), no sideways scroll', async () => {
        await t.frame.locator('.gy-tabs [data-tab="deck"]').tap();
        for (const [w, h] of [[368, 800], [360, 800], [344, 800]]) {
          await t.page.setViewportSize({ width: w, height: h });
          await t.frame.waitForTimeout(200);
          const p = await pills();
          assert.deepStrictEqual([p.inLogo, p.names], [true, ['턴테이블', '카세트']], w + ': ' + JSON.stringify(p));
          assert(p.h <= 34 && p.right <= p.edge + 0.5 && p.sw <= p.iw && p.w < w * 0.6, w + ': small, inside, no sideways scroll: ' + JSON.stringify(p));
          // (CLAUDE.md: a few choices at the end of a row already there, never a line of their own; the turntable's page as it was)
          const row = await t.frame.evaluate(() => { const r = s => document.querySelector(s).getBoundingClientRect(), tabs = document.querySelector('.gy-tabs');
            const o = { tabs: r('.gy-tabs').top + r('.gy-tabs').height / 2, svg: r('.logo svg').top + r('.logo svg').height / 2, deck: r('#deck').top };
            tabs.style.display = 'none'; o.without = r('#deck').top; tabs.style.display = ''; return o; });
          assert(Math.abs(row.tabs - row.svg) < 3, w + ': on the logo\'s row: ' + JSON.stringify(row));
          assert(Math.abs(row.deck - row.without) < 0.5, w + ': the deck where it is without the pills: ' + JSON.stringify(row));
        }
        await t.frame.locator('.gy-tabs [data-tab="tape"]').tap();
        await until(t.frame, () => __gy.view === 'tape', null, 2000, 'the cassette on the narrow cover');
        assert.deepStrictEqual(await shownParts(), ['none', 'shown', 'shown', 'shown']);
        // (six keys on a radio's top: each box as wide as its share of the bank, never over its neighbour's, a finger tall)
        const k = await t.frame.evaluate(() => [...document.querySelectorAll('#gyTape .gy-tkey')].map(b => { const r = b.getBoundingClientRect(); return [Math.round(r.width), Math.round(r.height), r.left, r.right]; }));
        assert(k.length === 5 && k.every(([w, h]) => w >= 21 && h >= 44) && k.every((x, i) => i === 0 || x[2] >= k[i - 1][3] - 0.5), 'five keys to press, each a hit box at least 21×44, none over another: ' + JSON.stringify(k));
        // the player whole on the narrowest cover: the box w × 0.68 + 62, its keys inside it, its status word, its times and its chip in their rows
        const fit = await t.frame.evaluate(() => {
          const b = document.getElementById('gyTape').getBoundingClientRect(), r = s => document.querySelector('#gyTape ' + s).getBoundingClientRect();
          const W = document.querySelector('#gyTape .gy-tw'), was = W.textContent; W.textContent = '빨리 감는 중'; const st = r('.gy-tst'), w = r('.gy-tw'); W.textContent = was;
          const keys = [...document.querySelectorAll('#gyTape .gy-tk')].map(c => c.getBoundingClientRect());
          return { h: b.height, w: b.width, word: w.right <= st.right + 0.5, keys: keys.every(q => q.left >= b.left && q.right <= b.right), el: r('.gy-tel').left >= b.left, du: r('.gy-tdu').right <= b.right };
        });
        assert(Math.abs(fit.h - (fit.w * 0.68 + 62)) < 1.5 && fit.word && fit.keys && fit.el && fit.du, 'whole on the narrowest cover: ' + JSON.stringify(fit));
      });
      await check('unfolded with the cassette chosen on the cover: the tab kept (앰프), the machine too; folded again, 카세트 still chosen', async () => {
        await t.page.setViewportSize({ width: 780, height: 820 });
        await until(t.frame, () => document.documentElement.classList.contains('gy-tabbed') && __gy.tab === 'amp', null, 3000, 'the tabs again');
        assert.strictEqual(await t.frame.evaluate(() => __gy.view), 'tape');
        await t.page.setViewportSize({ width: 412, height: 900 });
        await until(t.frame, () => !document.documentElement.classList.contains('gy-tabbed'), null, 3000, 'folded');
        assert.deepStrictEqual((await pills()).sel, ['카세트']);
        await t.page.setViewportSize({ width: 780, height: 820 });
        await until(t.frame, () => document.documentElement.classList.contains('gy-tabbed') && __gy.tab === 'amp', null, 3000, 'the tabs again');
      });
      await check('PITCH on a record (the synthesizer): its clock, its platter and its voices at the fader\'s speed', async () => {
        await t.frame.locator('.gy-tabs [data-tab="deck"]').tap();
        await t.frame.locator('#gyBar .gy-play').tap();
        await until(t.frame, () => __lp.playing && !__lp.busy && !!__lp.session && __lp.omega > 190, null, 15000, 'the record playing, up to speed');
        const k = await t.frame.evaluate(() => 780 / document.getElementById('deck').getBoundingClientRect().height);
        await drag(t.page, t.frame, '.gy-pitch', 0, -100 / k);                  // past the top: +8 %
        await until(t.frame, () => __gy.pitch === 8 && __lp.omega > 214, null, 6000, '+8 %, the platter faster');
        const a = await t.frame.evaluate(() => ({ s: __lp.songPos, t: __lp.actx.currentTime, speed: __lp.speed }));
        await t.frame.waitForTimeout(2000);
        const b = await t.frame.evaluate(() => ({ s: __lp.songPos, t: __lp.actx.currentTime }));
        const run = (b.s - a.s) / (b.t - a.t);
        console.log('     at +8 %: the record\'s clock ran ' + run.toFixed(3) + '× the sound\'s; the platter ' + (await t.frame.evaluate(() => __lp.omega)).toFixed(1) + '°/s');
        assert.strictEqual(a.speed, 1.08);
        assert(Math.abs(run - 1.08) < 0.025, 'the song\'s time at 1.08: ' + run);
        assert(Math.abs(await knobY(t.frame) + 84) < 0.05, 'the knob at the top mark');
        await t.frame.locator('.gy-pitch').focus(); await t.frame.press('.gy-pitch', 'Home');
        await until(t.frame, () => __gy.pitch === 0 && __lp.speed === 1, null, 2000, 'back to 0 (Home)');
        await t.frame.locator('#gyBar .gy-play').tap();
        await until(t.frame, () => !__lp.playing && !__lp.busy, null, 6000, 'paused');
        assert.deepStrictEqual(t.errors, []);
      });
    } finally { await t.ctx.close(); }
  }
  // The cassette on a phone (412×900, the long page): the same transport as the turntable's, run as a tape deck's.
  {
    const MINE3 = [ITEMS[0], { id: '5050aaaa0001', title: '좋은 날', artist: '아이유', dur: 40, mime: 'audio/wav', size: FILES['5050aaaa0001'].length, seek: true, art: false }];
    const shelfC = { rev: 2, items: MINE3.slice(), pick: '' }, callsC = { list: 0, pick: [], media: [], del: [] };
    const c = await open(browser, html, shelfC, callsC, { off: true });
    const f = c.frame, page = c.page;
    const tape = () => f.evaluate(() => __gyTape.state());
    // (Ⅱ is a key of its own on the radio: pressed while it plays it pauses, pressed again it plays on)
    const key = k => f.locator('#gyTape .gy-tkey[data-k="' + k + '"]').tap();
    const pressed = () => f.evaluate(() => [...document.querySelectorAll('#gyTape .gy-tkey')].filter(b => b.getAttribute('aria-pressed') === 'true').map(b => b.dataset.k));
    const shown = () => f.evaluate(() => ['.gy-tw', '.gy-tn', '.gy-tel', '.gy-tdu'].map(s => document.querySelector('#gyTape ' + s).textContent));
    const fired = () => f.evaluate(() => __gyTape.sound().last.map(x => x.kind));
    // (where each flat key's top is drawn, CSS px: down by its travel)
    const restTops = {};
    const keyTops = () => f.evaluate(() => Object.fromEntries([...document.querySelectorAll('#gyTape .gy-tk')].map(k => [k.dataset.k, k.getBoundingClientRect().top])));
    const since = (all, n) => all.slice(n);
    // (page-side: whether the arm ever animated and how many stylus landings, every frame from now)
    const watch = () => f.evaluate(() => { window._w = { tw: false, drops: __gy.drops, slot: 0 }; window._wu && _wu();
      window._wu = __gy.onFrame(() => { if (__lp.tweening) _w.tw = true; if (document.getElementById('slot').getAnimations().length) _w.slot++; }); });
    const watched = () => f.evaluate(() => ({ tw: _w.tw, drops: __gy.drops - _w.drops, slot: _w.slot }));
    // (the master's peaks from now, in blocks of 512 samples with their times: one-shots measured where they fall)
    const listen = () => f.evaluate(() => { const ctx = __lp.actx, sp = ctx.createScriptProcessor(512, 2, 2), z = ctx.createGain(); z.gain.value = 0;
      window._pk = []; sp.onaudioprocess = e => { let m = 0; for (let c = 0; c < 2; c++) for (const v of e.inputBuffer.getChannelData(c)) m = Math.max(m, Math.abs(v)); _pk.push([e.playbackTime, m]); };
      __lp.master.connect(sp); sp.connect(z); z.connect(ctx.destination); window._sp = [sp, z]; });
    const heard = (t0, t1) => f.evaluate(([t0, t1]) => { const xs = _pk.filter(([t]) => t >= t0 && t <= t1).map(x => x[1]); return 20 * Math.log10(Math.max(1e-9, ...xs)); }, [t0, t1]);
    const unlisten = () => f.evaluate(() => { try { __lp.master.disconnect(_sp[0]); _sp[0].disconnect(); _sp[1].disconnect(); } catch (e) {} });
    // (a check that starts from a stopped tape, whatever the one before it left: the notification's stop never lets it go)
    const halted = async () => {
      await f.evaluate(() => __gyTape.command('stop'));
      await until(f, () => ['stop', 'end', 'open'].includes(__gyTape.state().mode) && !__lp.busy, null, 8000, 'stopped');
      if (await f.evaluate(() => __gyTape.state().door === 'open')) { await f.evaluate(() => { __gy.kit.closeSheet(); return __gyTape.press('door'); }); await until(f, () => __gyTape.state().door === 'shut', null, 3000, 'set back'); }
    };
    let recDb = 0;
    try {
      await check('the cassette comes with the add-on, the piece has its hooks; opened on the turntable, nothing of the cassette is shown or built', async () => {
        await until(f, () => !!window.__gyTape && document.querySelector('.sleeve[data-album="3"]'), null, 10000, 'the add-on and the cassette');
        const d = await f.evaluate(() => ({ hooks: __lp.tape.hooks, on: __lp.tape.on, view: __gy.view, box: getComputedStyle(document.getElementById('gyTape')).display, built: document.getElementById('gyTape').innerHTML.length,
          after: document.getElementById('deck').nextElementSibling.id, pen: !!document.querySelector('link[href$="fonts/pen.css"]') }));
        assert.deepStrictEqual(d, { hooks: true, on: false, view: 'lp', box: 'none', built: 0, after: 'gyTape', pen: false });
      });
      await check('카세트 at the end of the brand row: the player at once in the turntable\'s place (the amplifier and the list as they were), stopped, the status saying so; the stage and a strip under it; six keys on its top (● REC printed, five to press), VOLUME and BASS knobs; kept for next time', async () => {
        await f.locator('.gy-tabs [data-tab="tape"]').tap();
        await until(f, () => __gy.view === 'tape' && __lp.tape.on && document.querySelectorAll('#gyTape .gy-tkey').length === 5, null, 3000, 'the cassette');
        const d = await f.evaluate(() => { const r = s => document.querySelector(s).getBoundingClientRect(), T = r('#gyTape'), D = r('#gyBar'), desk = r('#gyTape .gy-tdesk'), strip = r('#gyTape .gy-tstrip');
          return { deck: getComputedStyle(document.getElementById('deck')).display, amp: getComputedStyle(document.getElementById('amp')).display, w: T.width, h: T.height, top: T.top, bar: D.top, desk: [desk.width, desk.height], strip: strip.height,
            kept: localStorage.getItem('gy.lp.deck'), keys: [...document.querySelectorAll('#gyTape .gy-tkey')].map(b => [b.dataset.k, b.getAttribute('aria-label')]),
            hits: [...document.querySelectorAll('#gyTape .gy-tkey')].map(b => { const q = b.getBoundingClientRect(); return [Math.round(q.width), Math.round(q.height), q.left, q.right]; }),
            drawn: [...document.querySelectorAll('#gyTape .gy-tk')].map(k => k.dataset.k), knobs: [...document.querySelectorAll('#gyTape .gy-tknb')].map(b => [b.dataset.k, b.getAttribute('role'), b.getAttribute('aria-label')]),
            np: document.querySelector('.panel .np span:last-child').textContent, crate: document.getElementById('crateLab').textContent, chip: document.querySelector('#gyTape .gy-tface').hidden,
            led: document.querySelector('#gyTape .gy-tled').dataset.m, px: ['.gy-tw', '.gy-tn', '.gy-tel'].map(s => parseFloat(getComputedStyle(document.querySelector('#gyTape ' + s)).fontSize)),
            pen: !!document.querySelector('link[href$="fonts/pen.css"]'), slider: document.querySelector('#gyTape .gy-tseek').getAttribute('role') }; });
        assert.deepStrictEqual([d.deck, d.amp, d.kept], ['none', 'block', 'tape']);
        // the box: the stage (width × 0.68) and the 62 px strip under it, on the first screen, at most 345 px tall at 412
        assert(Math.abs(d.h - (d.w * 0.68 + 62)) < 1.5 && d.h <= 345 && d.w > 360 && d.top >= 0 && d.top + d.h <= d.bar, 'the box: ' + JSON.stringify(d));
        assert(Math.abs(d.desk[1] - d.w * 0.68) < 1 && Math.abs(d.strip - 62) < 0.5, 'the stage 1000:680 and the strip 62 px: ' + JSON.stringify([d.desk, d.strip]));
        assert.deepStrictEqual(d.drawn, ['rec', 'play', 'rew', 'ff', 'stop', 'pause'], 'six keys drawn on its top, as the photos have them');
        assert.deepStrictEqual(d.keys, [['play', '재생'], ['rew', '되감기'], ['ff', '빨리 감기'], ['stop', '정지·꺼내기'], ['pause', '일시 정지']], 'five to press (● REC is printed)');
        assert.deepStrictEqual(d.knobs, [['vol', 'slider', '음량'], ['bass', 'slider', '저음']]);
        assert(d.hits.every(([w, h]) => w >= 25 && h >= 44) && d.hits.every((x, i) => i === 0 || x[2] >= d.hits[i - 1][3] - 0.5), 'each key a hit box a finger tall and its share of the bank wide, none over another: ' + JSON.stringify(d.hits));
        assert.deepStrictEqual([d.np, d.crate, d.chip, d.led, d.pen, d.slider], ['Side A · 1⅞ ips', 'Change the tape', true, 'stop', true, 'slider'], 'a record has no A면/B면 chip');
        assert(d.px.every(x => x >= 11.5) && d.px[0] >= 12.5, 'readable: ' + d.px);
        const s = await tape();
        assert.deepStrictEqual([s.mode, s.keys, s.door, s.face, s.tape, s.faces], ['stop', [], 'shut', 'A', 'rec0', 1]);
        Object.assign(restTops, await keyTops());
        await until(f, () => document.querySelector('#gyTape .gy-tw').textContent === '정지', null, 2000, 'the status says 정지');
        assert.deepStrictEqual(await shown(), ['정지', ' · i. Lanterns on the Towpath', '0:00', '2:48']);
        const lab = await f.evaluate(() => __gyTape.label());
        assert.deepStrictEqual([lab.head, lab.title, lab.small, lab.face, lab.date, lab.brand], ['LP 녹음 · Moss & Lantern Light', 'Moss & Lantern Light', 'LP 녹음', 'A', "'94. 8. 15", 'SUMMER MEMORIES']);
        // the flat player where the table says: 92 % of the width across, whole in the stage (the handle's top and the feet in
        // it); landscape, about twice as wide as its body is tall; each key's hit box over its drawn key, the window's over the
        // window, each knob's over its knob at the face's left of the door
        const g = await f.evaluate(() => { const b = document.getElementById('gyTape').getBoundingClientRect(), L = __gyTape.LAY, f = __gyTape.frame(b.width, b.height), B = L.BODY;
          const fl = f.P(-B.W / 2, B.y0, L.ZF), fr2 = f.P(B.W / 2, B.y0, L.ZF), tl = f.P(-B.W / 2, L.TOP, L.ZF), hd = f.P(0, L.TOP + L.HANDLE.h, L.HANDLE.z);
          const cen = r => [(r.left + r.right) / 2, (r.top + r.bottom) / 2], inside = (p, r) => p[0] >= r.left && p[0] <= r.right && p[1] >= r.top && p[1] <= r.bottom;
          const keys = [...document.querySelectorAll('#gyTape .gy-tk')].map(k => [k.dataset.k, cen(k.getBoundingClientRect())]).filter(([k]) => k !== 'rec');
          const hit = k => document.querySelector('#gyTape .gy-tkey[data-k="' + k + '"]').getBoundingClientRect(), win = document.querySelector('#gyTape .gy-thit').getBoundingClientRect();
          const knob = k => ({ hit: document.querySelector('#gyTape .gy-tknb[data-k="' + k + '"]').getBoundingClientRect(), drawn: document.querySelector('#gyTape .gy-tknob[data-k="' + k + '"]').getBoundingClientRect() });
          const v = knob('vol'), bs = knob('bass');
          return { keys: keys.map(([k, c]) => [k, inside(c, hit(k))]), wide: (fr2[0] - fl[0]) / (fl[1] - tl[1]), across: (fr2[0] - fl[0]) / b.width, top: hd[1], foot: fl[1], stage: b.width * 0.68,
            win: inside(cen(document.querySelector('#gyTape .gy-tlab').getBoundingClientRect()), win),
            knobs: inside(cen(v.drawn), v.hit) && inside(cen(bs.drawn), bs.hit) && v.hit.right <= win.left && bs.hit.right <= win.left && v.hit.bottom <= bs.hit.top + 0.5 && cen(v.drawn)[1] < cen(bs.drawn)[1] };
        });
        assert.deepStrictEqual(g.keys, [['play', true], ['rew', true], ['ff', true], ['stop', true], ['pause', true]], 'each hit box over its key: ' + JSON.stringify(g));
        assert(g.wide > 1.75 && g.wide < 2.4 && g.across > 0.8 && g.top > 4 && g.foot < g.stage - 4 && g.win && g.knobs, 'the radio in its place, about 2:1, whole, its window and knobs to touch: ' + JSON.stringify(g));
        if (SHOTS) await page.screenshot({ path: path.join(SHOTS, 'tape_phone.png') });
      });
      await check('▶ on a record: sound within 0.4 s, the arm never swung, no stylus landing, the surface noise off and the tape\'s hiss on; ▶ latched down, the LED on, 재생 중; the latch, the roller and the motor heard once each; ▶ again only goes down a little (it does not pause)', async () => {
        await watch();
        await f.evaluate(() => { window._t0 = 0; window._on = 0; document.addEventListener('pointerdown', () => { if (!_t0) _t0 = performance.now(); }, { capture: true, once: true });
          window._ou = __gy.onFrame(() => { if (!_on && __lp.playing && !__lp.busy) _on = performance.now(); }); });
        const n0 = (await fired()).length;
        await key('play');
        await until(f, () => _on > 0 && __lp.session && __lp.actx.state === 'running', null, 4000, 'playing');
        const ms = await f.evaluate(() => { _ou(); return _on - _t0; });
        await f.waitForTimeout(400);
        const d = await f.evaluate(() => ({ crackle: __lp.crackleGain.gain.value, snd: __gyTape.sound(), led: document.querySelector('#gyTape .gy-tled').dataset.m }));
        recDb = (await level(f) + await level(f)) / 2;           // (two seconds of the record: its bars are not all as loud)
        const s = await tape(), w = await watched(), shots = since(await fired(), n0);
        const hissDb = 20 * Math.log10(d.snd.hiss) - d.snd.mIn;
        console.log('     ▶ to sound ' + ms.toFixed(0) + ' ms; the master ' + recDb.toFixed(1) + ' dB, the hiss at M' + hissDb.toFixed(1) + ' dB; heard: ' + shots.join(' '));
        assert(ms <= 400, 'within 0.4 s: ' + ms);
        assert.deepStrictEqual([w.tw, w.drops], [false, 0], 'no arm swing, no landing crackle');
        assert(d.crackle < 0.001 && d.snd.hiss > 0.0005 && d.snd.flutter, 'the surface off, the hiss and the flutter on: ' + JSON.stringify(d.snd.hiss));
        assert(Math.abs(hissDb - d.snd.level.hiss) <= 4, 'the hiss within 4 dB of its level: ' + hissDb);
        assert(recDb > -45, 'heard: ' + recDb);
        assert.deepStrictEqual([s.mode, s.keys, s.word, await pressed(), d.led], ['play', ['play'], '재생 중', ['play'], 'play']);
        assert.deepStrictEqual(['latch', 'thock', 'motorUp'].map(k => shots.filter(x => x === k).length), [1, 1, 1], 'once each: ' + shots);
        // the flat player's keys as drawn: ▶ down (latched, 4.5 mm), the others up
        const tops = await keyTops(); restTops.latched = tops.play - restTops.play;
        assert(tops.play - restTops.play > 2 && Math.abs(tops.stop - restTops.stop) < 0.6 && Math.abs(tops.rew - restTops.rew) < 0.6 && Math.abs(tops.pause - restTops.pause) < 0.6, 'the ▶ key drawn down: ' + JSON.stringify([restTops, tops]));
        // (▶ again: the key's tick, nothing else; still playing)
        const n1 = (await fired()).length;
        await key('play'); await f.waitForTimeout(400);
        const again = since(await fired(), n1);
        assert.deepStrictEqual([await f.evaluate(() => __lp.playing && __gyTape.state().mode), again], ['play', ['key']], '▶ on a playing tape: ' + again);
        if (SHOTS) await page.screenshot({ path: path.join(SHOTS, 'tape_play.png') });
      });
      await check('the reels turn while it plays (counter-clockwise, the take-up faster on its empty hub), the packs follow the place, the seek line and the time too, at most 30 pictures a second', async () => {
        const a = await f.evaluate(() => ({ s: __gyTape.state(), n: __gyTape.draws, t: performance.now(), fill: document.querySelector('#gyTape .gy-tfill').style.width }));
        await f.waitForTimeout(1500);
        const b = await f.evaluate(() => ({ s: __gyTape.state(), n: __gyTape.draws, t: performance.now(), fill: document.querySelector('#gyTape .gy-tfill').style.width, el: document.querySelector('#gyTape .gy-tel').textContent }));
        const secs = (b.t - a.t) / 1000, n = b.n - a.n;
        assert(b.s.angles.sl > 0 && b.s.angles.sr > b.s.angles.sl, 'both turning counter-clockwise, the empty take-up faster: ' + JSON.stringify(b.s.angles));
        assert(b.s.packs.take > a.s.packs.take && b.s.packs.sup < a.s.packs.sup && b.s.shown.take > a.s.shown.take && b.s.counter > a.s.counter, 'the take-up pack grows, the supply shrinks');
        // (the time shown is the last picture's: a second can tick between it and this reading)
        const secOf = x => { const [m, s2] = String(x).split(':').map(Number); return m * 60 + s2; };
        assert(parseFloat(b.fill) > parseFloat(a.fill) && Math.abs(secOf(b.el) - secOf(b.s.time[0])) <= 1, 'the line and the time follow: ' + a.fill + ' → ' + b.fill + ', ' + b.el + ' (now ' + b.s.time[0] + ')');
        assert(n >= secs * 10 && n <= Math.ceil(secs * 30) + 2, 'drawn while turning, at most 30 a second: ' + n + ' in ' + secs.toFixed(2) + ' s');
      });
      await check('Ⅱ: the place holds and it is silent, Ⅱ latched down over ▶ (both pressed), the LED blinking (CSS: nothing drawn); pressed again: on from the same place within 0.3 s', async () => {
        const n0 = (await fired()).length;
        await key('pause');
        await until(f, () => !__lp.playing && !__lp.busy, null, 3000, 'paused');
        const p0 = await f.evaluate(() => __lp.songPos);
        await f.waitForTimeout(1400);                            // (the records' reverb dying away)
        const p1 = await f.evaluate(() => __lp.songPos), db = await level(f);
        const s = await tape(), shots = since(await fired(), n0);
        const led = await f.evaluate(() => { const e = document.querySelector('#gyTape .gy-tled'); return [e.dataset.m, getComputedStyle(e).animationName, ...['play', 'pause'].map(k => document.querySelector('#gyTape .gy-tkey[data-k="' + k + '"]').getAttribute('aria-pressed'))]; });
        console.log('     paused: the master ' + db.toFixed(1) + ' dB; heard: ' + shots.join(' '));
        assert.strictEqual(p1, p0, 'the place holds');
        assert(db < -60, 'silent (the records\' reverb dies away, no hiss): ' + db);
        assert.deepStrictEqual([s.mode, s.keys, s.word], ['pause', ['play', 'pause'], '일시정지']);
        assert.deepStrictEqual(led, ['pause', 'gyTblink', 'true', 'true'], 'the LED blinking by CSS, Ⅱ latched over ▶');
        assert(Math.abs(s.travel.play - 0.75) < 0.05 && Math.abs(s.travel.pause - 0.75) < 0.05, 'both latched (4.5 of 6 mm): ' + JSON.stringify(s.travel));
        const tops = await keyTops(), lat = (restTops.latched || 0);
        assert(Math.abs(tops.pause - restTops.pause - lat) < 0.6 && Math.abs(tops.play - restTops.play - lat) < 0.6, 'Ⅱ drawn down as far as ▶: ' + JSON.stringify([restTops, tops]));
        assert.deepStrictEqual(['key', 'pauseLatch', 'thock'].map(k => shots.filter(x => x === k).length), [1, 1, 1], 'the key, the lighter latch, the roller lifting: ' + shots);
        const n1 = await f.evaluate(() => __gyTape.draws); await f.waitForTimeout(2000);
        assert.strictEqual(await f.evaluate(() => __gyTape.draws), n1, 'paused: nothing drawn (the LED blinks by CSS)');
        await f.evaluate(() => { window._t0 = 0; window._on = 0; document.addEventListener('pointerdown', () => { if (!_t0) _t0 = performance.now(); }, { capture: true, once: true });
          window._ou = __gy.onFrame(() => { if (!_on && __lp.playing && !__lp.busy) _on = performance.now(); }); });
        await key('pause');
        await until(f, () => _on > 0, null, 3000, 'on again');
        const d = await f.evaluate(() => { _ou(); return { ms: _on - _t0, pos: __lp.songPos }; });
        assert(d.ms <= 300, 'within 0.3 s: ' + d.ms);
        assert(Math.abs(d.pos - p0) <= 0.25, 'from the same place: ' + p0.toFixed(2) + ' → ' + d.pos.toFixed(2));
      });
      await check('◀◀ and ▶▶ while playing are short searches, then it plays: from 0:40 the same song\'s start, from 0:02 the one before, ▶▶ the next; ⏮ ⏭ N P search too; the arm never swings; the status says 곡 찾는 중', async () => {
        await watch();
        const searchTo = async (go, what) => {
          await f.evaluate(() => { window._srch = { on: 0, off: 0, word: '', led: '' }; window._su = __gy.onFrame(() => { const s = __gyTape.searching; if (s && !_srch.on) { _srch.on = performance.now(); _srch.word = __gyTape.state().word; } if (s && document.querySelector('#gyTape .gy-tled').dataset.m === 'wind') _srch.led = 'wind'; if (_srch.on && !_srch.off && !s && __lp.playing) _srch.off = performance.now(); }); });
          await go();
          await until(f, () => _srch.off > 0 && !__lp.busy, null, 5000, what);
          return f.evaluate(() => { _su(); return { ms: _srch.off - _srch.on, word: _srch.word, led: _srch.led, k: __lp.trackIdx, pos: __lp.songPos }; });
        };
        await f.evaluate(() => __lp.seekTo(40 / __lp.trackDur(__lp.ALBUMS[0], __lp.ALBUMS[0].tracks[0])));
        await f.waitForTimeout(300);
        let r = await searchTo(() => key('rew'), 'back to the song\'s start');
        assert(r.k === 0 && r.pos < 1.5 && r.ms <= 1600 && r.word === '곡 찾는 중' && r.led === 'wind', 'the same song from its start: ' + JSON.stringify(r));
        r = await searchTo(() => key('ff'), 'the next song');
        assert(r.k === 1 && r.pos < 1.5 && r.ms <= 1600 && r.word === '곡 찾는 중', 'the next: ' + JSON.stringify(r));
        await until(f, () => __lp.songPos > 0.5 && __lp.songPos < 3, null, 6000, 'two seconds in');
        r = await searchTo(() => key('rew'), 'the song before');
        assert(r.k === 0 && r.ms <= 1600, 'the one before: ' + JSON.stringify(r));
        r = await searchTo(() => f.evaluate(() => document.getElementById('bNext').click()), '⏭');
        assert(r.k === 1 && r.ms <= 1600, '⏭: ' + JSON.stringify(r));
        r = await searchTo(() => f.evaluate(() => document.dispatchEvent(new KeyboardEvent('keydown', { key: 'n' }))), 'N');
        assert(r.k === 2 && r.ms <= 1600, 'N: ' + JSON.stringify(r));
        r = await searchTo(() => f.evaluate(() => document.dispatchEvent(new KeyboardEvent('keydown', { key: 'p' }))), 'P');
        assert(r.k === 1 && r.ms <= 1600, 'P: ' + JSON.stringify(r));
        const w = await watched();
        assert.deepStrictEqual([w.tw, w.drops], [false, 0], 'no arm swing, no landing');
      });
      await check('■ stops where it is: the keys up, the hidden turntable\'s arm home, the place kept; the latch bar\'s clunk (about M−5), the keys back, the motor running down; nothing drawn while it stands', async () => {
        const pos = await f.evaluate(() => __lp.songPos);
        await listen();
        const t0 = await f.evaluate(() => __lp.actx.currentTime), n0 = (await fired()).length;
        await key('stop');
        await until(f, () => __gyTape.state().mode === 'stop' && !__lp.busy, null, 3000, 'stopped');
        await f.waitForTimeout(500);
        const shots = since(await fired(), n0), clunk = (await f.evaluate(() => __gyTape.sound().last)).filter(x => x.kind === 'clunk').pop();
        const pk = await heard(clunk.at - 0.01, clunk.at + 0.08);
        await unlisten();
        const d = await f.evaluate(() => ({ s: __gyTape.state(), arm: [__lp.arm.angle, __lp.arm.lift], k: __lp.trackIdx, pos: __lp.songPos, motor: __lp.motorOn }));
        console.log('     ■: the clunk peaks at M' + (pk - recDb).toFixed(1) + ' dB; heard: ' + shots.join(' '));
        assert.deepStrictEqual([d.s.keys, d.arm, d.k, d.motor], [[], [90, 0], 1, false]);
        assert(Math.abs(d.pos - pos) < 0.5, 'the place kept: ' + pos + ' → ' + d.pos);
        assert.deepStrictEqual(['key', 'clunk', 'keysBack', 'motorDown'].map(k => shots.filter(x => x === k).length), [1, 1, 1, 1], 'once each: ' + shots);
        assert(pk - recDb > -10 && pk - recDb < 0, 'the clunk about M−5 (−10 … 0): ' + (pk - recDb).toFixed(1));
        assert(clunk.at >= t0, 'after the press');
        await until(f, () => document.querySelector('#gyTape .gy-tw').textContent === '정지', null, 2000, '정지');
        await f.waitForTimeout(300);
        const n1 = await f.evaluate(() => __gyTape.draws); await f.waitForTimeout(2000);
        assert.strictEqual(await f.evaluate(() => __gyTape.draws), n1, 'stopped: nothing drawn');
      });
      await check('◀◀ from a stop winds back (20× real time or more, faster toward the end; the reels clockwise, the whir about M−13 rising at the end, its buzz higher), and at the face\'s start the leader\'s thunk, then the auto-stop at least 100 ms later', async () => {
        await f.evaluate(() => { __lp.setTrack(1); __lp.setPos(150); __lp.refreshTrackUI(); });
        await key('rew');
        await until(f, () => __gyTape.state().mode === 'rew' && __gyTape.state().v > 25, null, 3000, 'winding at speed');
        const a = await f.evaluate(() => ({ s: __gyTape.state(), t: performance.now(), snd: __gyTape.sound() }));
        const whirDb = await level(f);
        const b = await f.evaluate(() => ({ s: __gyTape.state(), t: performance.now(), keys: [...document.querySelectorAll('#gyTape .gy-tkey')].filter(b => b.getAttribute('aria-pressed') === 'true').map(b => b.dataset.k), led: document.querySelector('#gyTape .gy-tled').dataset.m }));
        const rate = (a.s.x - b.s.x) / ((b.t - a.t) / 1000);
        // the last seconds: the supply pack (driven, rewinding) at its fullest, the take-up hub emptying and spinning up
        await until(f, () => __gyTape.state().mode === 'rew' && __gyTape.state().x < 12, null, 12000, 'near the start');
        const late = await f.evaluate(() => ({ s: __gyTape.state(), snd: __gyTape.sound() }));
        const n0 = (await fired()).length;
        await until(f, () => __gyTape.state().mode === 'stop' && __lp.trackIdx === 0, null, 12000, 'rewound');
        await f.waitForTimeout(400);
        const last = (await f.evaluate(() => __gyTape.sound().last)).slice(n0 - 60 < 0 ? 0 : -60), thunk = last.filter(x => x.kind === 'thunk').pop(), stop = last.filter(x => x.kind === 'autoStop').pop();
        console.log('     rewinding at ' + rate.toFixed(0) + '× real time (' + a.s.v.toFixed(0) + ' → ' + late.s.v.toFixed(0) + '×), the whir at M' + (whirDb - recDb).toFixed(1) + ' dB (' + a.snd.whirLevel + ' → ' + late.snd.whirLevel + '), its buzz ' + a.snd.buzz.toFixed(0) + ' → ' + late.snd.buzz.toFixed(0) + ' Hz');
        assert(rate >= 20, 'fast: ' + rate);
        assert(late.s.v > a.s.v * 1.1, 'faster toward the end (the driven hub at a constant rate): ' + a.s.v + ' → ' + late.s.v);
        assert(b.s.angles.sl < 0 && b.s.angles.sr < 0 && Math.abs(b.s.angles.sl) <= 25 && Math.abs(b.s.angles.sr) <= 25, 'the reels clockwise, at most 25° a picture: ' + JSON.stringify(b.s.angles));
        assert.deepStrictEqual([b.s.word, b.keys, b.led], ['되감는 중', ['rew'], 'wind']);
        assert(Math.abs(whirDb - recDb + 13) <= 5, 'the whir about M−13: M' + (whirDb - recDb).toFixed(1));
        assert(late.snd.whirLevel >= a.snd.whirLevel && late.snd.buzz > a.snd.buzz, 'louder and higher in its last seconds: ' + JSON.stringify([a.snd.whirLevel, late.snd.whirLevel, a.snd.buzz, late.snd.buzz]));
        assert(thunk && stop && stop.at - thunk.at >= 0.1, 'the thunk, then the auto-stop 100 ms or more later: ' + JSON.stringify([thunk, stop]));
        const d = await f.evaluate(() => ({ x: __gyTape.state().x, counter: __gyTape.state().counter, keys: __gyTape.state().keys }));
        assert.deepStrictEqual(d, { x: 0, counter: 0, keys: [] });
        await f.waitForTimeout(600);
        assert(await level(f) < -70, 'silent once stopped');
      });
      await check('▶▶ from a stop winds to the face\'s end: 테이프 끝, no run-out and the arm at its rest (still so 3 s later); ▶ there rewinds first and plays from the start', async () => {
        await f.evaluate(() => { __lp.setTrack(2); __lp.setPos(150); __lp.refreshTrackUI(); });
        await watch();
        await key('ff');
        await until(f, () => __gyTape.state().mode === 'end', null, 8000, 'the tape\'s end');
        await f.waitForTimeout(3000);
        const d = await f.evaluate(() => ({ s: __gyTape.state(), runout: __lp.runout, arm: [__lp.arm.angle, __lp.arm.lift], playing: __lp.playing }));
        assert.deepStrictEqual([d.s.mode, d.s.word, d.s.keys, d.runout, d.arm, d.playing], ['end', '테이프 끝', [], false, [90, 0], false]);
        assert(d.s.u > 0.998, 'at the end: ' + d.s.u);
        await key('play');
        await until(f, () => __gyTape.state().mode === 'rew', null, 2000, 'rewinding first');
        await until(f, () => __lp.playing && __lp.trackIdx === 0 && __lp.songPos < 3, null, 15000, 'playing from the start');
        assert.deepStrictEqual((await watched()).tw, false);
      });
      await check('■ on a stopped tape pops the door open: it swings down and the tape tips out with it (the eject recording, about M−6, and the door\'s pop as the latch lets go), the list opens; a record picked there: the tape out to the left and the new one in from the right by itself (not the record\'s flight), the door shut, playing; the bar, the panel and the label name it', async () => {
        await key('stop');
        await until(f, () => __gyTape.state().mode === 'stop' && !__lp.busy, null, 3000, 'stopped');
        await f.waitForTimeout(400);
        await listen();
        const n0 = (await fired()).length;
        await key('stop');
        await until(f, () => __gyTape.state().door === 'open' && !document.getElementById('gySheet').hidden, null, 3000, 'let go, the list open');
        await f.waitForTimeout(900);
        const s = await tape(), snd = await f.evaluate(() => __gyTape.sound()), ej = snd.last.filter(x => x.kind === 'eject').pop();
        const pk = await heard(ej.at - 0.01, ej.at + 0.9);
        await unlisten();
        console.log('     ⏏: the door down ' + s.hinge.toFixed(1) + '°, the recording ' + (snd.files.eject ? 'decoded' : 'NOT decoded') + ', its peak at M' + (pk - recDb).toFixed(1) + ' dB');
        assert.deepStrictEqual([s.mode, s.word, s.door, s.line], ['open', '꺼냄', 'open', '꺼냄 · 테이프를 고르세요']);
        assert(s.hinge > 22 && s.hinge < 26.5 && s.pose.tip === s.hinge && s.pose.lift > 2, 'the door down about 24°, the tape tipping out with it: ' + JSON.stringify(s.pose));
        // (the flat drawing: over the swung door the dark well behind it, not the face's tan)
        const well = await f.evaluate(() => { const w = document.querySelector('#gyTape .gy-tsvg path[fill="url(#gyT-well)"]'), d = document.querySelector('#gyTape .gy-tswing');
          if (!w) return null; const a = w.getBoundingClientRect(), b = d.getBoundingClientRect(), stop = document.querySelector('#gyT-well stop');
          return { over: +(b.top - a.top).toFixed(1), across: a.left <= b.left + 2 && a.right >= b.right - 8, under: !!(w.compareDocumentPosition(d) & Node.DOCUMENT_POSITION_FOLLOWING), top: stop && stop.getAttribute('stop-color') }; });
        assert(well && well.over > 8 && well.across && well.under && /^#[0-3]/.test(well.top), 'the dark well shows over the swung door: ' + JSON.stringify(well));
        assert.deepStrictEqual([snd.files.eject, snd.files.seat, since(await fired(), n0).filter(x => x === 'eject').length, ej.file], [true, true, 1, true], 'the recordings decoded, the eject heard once');
        const pop = snd.last.filter(x => x.kind === 'doorPop').pop();
        assert(pop && since(await fired(), n0).filter(x => x === 'doorPop').length === 1 && Math.abs(pop.at - ej.at - 0.26) < 0.03 && pop.level === snd.level.doorPop, 'the door\'s pop once, as the latch lets go: ' + JSON.stringify([ej, pop]));
        assert(pk - recDb > -11 && pk - recDb < -1, 'about M−6: ' + (pk - recDb).toFixed(1));
        if (SHOTS) await page.screenshot({ path: path.join(SHOTS, 'tape_eject.png') });
        await watch();
        const a0 = (await f.evaluate(() => __gyTape.anims)).length;
        await f.evaluate(() => { window._xs = []; window._xu = __gy.onFrame(() => { const p = __gyTape.state().pose; if (__gyTape.state().anim) _xs.push([__gyTape.state().anim, Math.round(p.x)]); }); });
        await f.locator('.gy-chip', { hasText: 'Tidewater' }).tap();
        await f.locator('.gy-row', { hasText: 'Salt on the Window' }).tap();
        await until(f, () => __lp.albumIdx === 1 && __lp.trackIdx === 1 && __lp.playing && !__lp.busy, null, 12000, 'Tidewater ii. on the cassette');
        const d = await f.evaluate(() => { _xu(); return { anims: __gyTape.anims, door: __gyTape.state().door, bar: document.querySelector('#gyBar .gy-t').textContent, t: document.getElementById('ttitle').textContent, lab: __gyTape.label(), xs: _xs, seat: __gyTape.sound().last.filter(x => x.kind === 'seat').length }; });
        assert.deepStrictEqual(d.anims.slice(a0), ['out:swap', 'in:swap'], 'the cassette\'s own out and in');
        assert(d.xs.some(([a, x]) => a === 'out:swap' && x < -60) && d.xs.some(([a, x]) => a === 'in:swap' && x > 30), 'out to the left, in from the right: ' + JSON.stringify(d.xs.filter((_, i) => i % 3 === 0)));
        assert.strictEqual((await watched()).slot, 0, 'the record never flew');
        assert(d.seat >= 1, 'set down (the recording\'s two clacks)');
        assert.strictEqual(d.door, 'shut');
        assert.deepStrictEqual([d.bar, d.t, d.lab.head, d.lab.lines[1]], ['Salt on the Window', 'ii. Salt on the Window', 'LP 녹음 · Tidewater Hours', 'Salt on the Window']);
        await f.locator('#gyBar .gy-list').tap();
      });
      await check('the turntable and back while it plays: the music never stops (the same voices), the same record, track and place; there the arm in its groove, the surface noise back, no hiss', async () => {
        await f.waitForTimeout(600);
        await f.evaluate(() => { window._sess = __lp.session; window._lv = []; const an = __lp.actx.createAnalyser(); an.fftSize = 1024; __lp.master.connect(an); window._an = an;
          window._li = setInterval(() => { const b = new Float32Array(1024); an.getFloatTimeDomainData(b); let s = 0; for (const x of b) s += x * x; _lv.push([performance.now(), 10 * Math.log10(s / 1024 + 1e-12), __lp.albumIdx, __lp.trackIdx, __lp.songPos]); }, 50); });
        await f.locator('.gy-tabs [data-tab="deck"]').tap(); await f.waitForTimeout(900);
        const lp = await f.evaluate(() => ({ view: __gy.view, follow: __lp.arm.follow, lift: __lp.arm.lift, off: Math.abs(__lp.arm.angle - __lp.angleForRadius(__lp.radiusAt(__lp.albumPos()))), crackle: __lp.crackleGain.gain.value, hiss: __gyTape.sound().hiss, speed: __lp.speed, same: __lp.session === _sess }));
        await f.locator('.gy-tabs [data-tab="tape"]').tap(); await f.waitForTimeout(900);
        await f.locator('.gy-tabs [data-tab="deck"]').tap(); await f.waitForTimeout(600);
        const d = await f.evaluate(() => { clearInterval(_li); _an.disconnect(); return { lv: _lv, same: __lp.session === _sess }; });
        let gap = 0, run = 0, prev = d.lv[0][0];
        for (const [t, db] of d.lv) { run = db < -50 ? run + (t - prev) : 0; gap = Math.max(gap, run); prev = t; }
        const moved = d.lv.slice(1).map((x, i) => x[4] - d.lv[i][4]);
        console.log('     switched three times while playing: the longest quiet ' + gap.toFixed(0) + ' ms; on the turntable the arm ' + lp.off.toFixed(2) + '° off its groove');
        assert(gap <= 80, 'never silent more than 80 ms: ' + gap);
        assert(d.same && lp.same, 'the same voices all along');
        assert(d.lv.every(x => x[2] === 1 && x[3] === 1), 'the same record and track');
        assert(moved.every(m => m > -0.05 && m < 0.3), 'the place running on, no jump: ' + Math.min(...moved).toFixed(2) + '…' + Math.max(...moved).toFixed(2));
        assert(lp.view === 'lp' && lp.follow && lp.lift === 0 && lp.off < 1, 'the arm in its groove: ' + JSON.stringify(lp));
        assert(lp.crackle > 0.05 && lp.hiss < 0.0005 && lp.speed === 1, 'the surface back, the hiss gone: ' + JSON.stringify(lp));
        await f.locator('.gy-tabs [data-tab="tape"]').tap();
        await until(f, () => __gy.view === 'tape' && __gyTape.sound().hiss > 0.0005, null, 3000, 'the cassette again, its hiss');
      });
      await check('dragging the seek line: the place moves (the reels turn with it, the whir follows the finger, 곡 찾는 중), let go it plays on from there', async () => {
        await until(f, () => __lp.playing && !__lp.busy, null, 5000, 'playing');
        const b = await f.locator('#gyTape .gy-tseek').boundingBox();
        const a = await tape();
        await page.mouse.move(b.x + b.width * 0.2, b.y + b.height / 2); await page.mouse.down();
        const mid = [];
        for (let i = 1; i <= 12; i++) { await page.mouse.move(b.x + b.width * (0.2 + 0.05 * i), b.y + b.height / 2); await f.waitForTimeout(40); if (i === 6) mid.push(await f.evaluate(() => ({ s: __gyTape.state(), snd: __gyTape.sound() }))); }
        const held = await tape();
        await page.mouse.up();
        await until(f, () => __lp.playing && !__lp.busy, null, 5000, 'playing on');
        const after = await f.evaluate(() => ({ s: __gyTape.state(), snd: __gyTape.sound(), pos: __lp.songPos, d: __lp.trackDur(__lp.ALBUMS[__lp.albumIdx], __lp.ALBUMS[__lp.albumIdx].tracks[__lp.trackIdx]) }));
        assert(mid[0].s.drag && mid[0].s.word === '곡 찾는 중' && mid[0].snd.whir > 0, 'dragging: the whir on, 곡 찾는 중: ' + JSON.stringify([mid[0].s.word, mid[0].snd.whir]));
        assert(held.angles.l !== a.angles.l && held.x > a.x, 'the place moved on, the reels turned: ' + a.x.toFixed(1) + ' → ' + held.x.toFixed(1));
        assert(Math.abs(after.pos / after.d - 0.8) < 0.08 && !after.s.drag && after.snd.whir === 0, 'played on from where it was let go: ' + (after.pos / after.d).toFixed(2));
      });
      await check('내 음악 on the cassette: a file through the tape\'s sound (원음 straight), as loud as the records; the label a mixtape\'s (MIX No.1, its date kept); ▶▶ on its last song to the end; ▶ on the bar there rewinds and plays from its first song', async () => {
        await f.locator('#gyBar .gy-list').tap();
        await f.locator('.gy-chip', { hasText: '내 음악' }).tap();
        assert.deepStrictEqual(await f.evaluate(() => [...document.querySelectorAll('.gy-sound button')].map(b => b.textContent)), ['원음', '테이프'], 'the sound\'s names for the cassette');
        await f.locator('.gy-row', { hasText: '분홍 소리 시험' }).tap();
        await until(f, () => __lp.albumIdx === 3 && __lp.playing && !__lp.busy && !__gy.audio.paused && __gy.audio.currentTime > 0.3, null, 15000, 'A1 on the cassette');
        const d = await f.evaluate(() => ({ routed: __gy.routed, chain: __gy.chain().length, lab: __gyTape.label(), s: __gyTape.state(), liner: document.getElementById('liner').textContent, kept: localStorage.getItem('gy.lp.mixDate.mix1') }));
        assert.deepStrictEqual([d.routed, d.chain, d.lab.head, d.lab.title, d.lab.lines, d.s.tape, d.s.face], ['tape', 10, 'MIX No.1 · A', 'MIX No.1', ['분홍 소리 시험', '좋은 날'], 1, 'A']);
        assert(/^'\d\d\. \d{1,2}\. \d{1,2}$/.test(d.lab.date) && d.kept === d.lab.date, 'the day it was first shown, kept: ' + d.lab.date);
        assert.match(d.liner, /카세트/);
        const db = await level(f);
        console.log('     내 음악 on the cassette: ' + db.toFixed(1) + ' dB at the master, the records ' + recDb.toFixed(1) + ' dB');
        assert(Math.abs(db - recDb) <= 2.5, 'as loud as the records: ' + db.toFixed(1) + ' vs ' + recDb.toFixed(1));
        await f.locator('#gySheet .gy-sound [data-s="clean"]').tap();
        await until(f, () => __gy.routed === 'clean' && __gy.chain().length === 2, null, 2000, '원음');
        await f.locator('#gySheet .gy-sound [data-s="lp"]').tap();
        await until(f, () => __gy.routed === 'tape', null, 2000, '테이프 again');
        await f.locator('#gyBar .gy-list').tap();
        await f.locator('#gyTape .gy-tkey[data-k="ff"]').tap();
        await until(f, () => __lp.trackIdx === 1 && __lp.playing && !__gyTape.searching, null, 6000, '좋은 날 after a search');
        await f.locator('#gyTape .gy-tkey[data-k="ff"]').tap();
        await until(f, () => __gyTape.state().mode === 'end', null, 8000, 'the end, from the last song');
        assert.strictEqual(await f.evaluate(() => __gy.audio.paused), true);
        await f.locator('#gyBar .gy-play').tap();
        await until(f, () => __lp.playing && __lp.trackIdx === 0 && !__gy.audio.paused && __gy.audio.currentTime > 0.2 && __gy.audio.currentTime < 3, null, 15000, 'rewound, A1 playing');
      });
      await check('the label\'s hand: a letter of the phone\'s own print (한글) stays on its line, a script\'s letters wander; the flat label writes the tape\'s title so; the pen\'s font read only for the label\'s letters', async () => {
        const ink = await f.evaluate(() => __gyTape.ink('분홍 Moss 기억'));
        assert(ink.filter(l => /[가-힯]/.test(l.ch)).every(l => l.dy === 0 && l.rot === 0), '한글 on its line: ' + JSON.stringify(ink));
        assert(ink.filter(l => /[A-Za-z]/.test(l.ch)).some(l => Math.abs(l.dy) > 0.02), 'the script\'s letters off their line a little: ' + JSON.stringify(ink));
        const head = await f.evaluate(() => [...document.querySelectorAll('#gyTink text')].find(t => /MIX/.test(t.textContent)).getAttribute('dy').split(' ').map(Number));
        assert(head.some(v => Math.abs(v) > 0.05), 'MIX No.1 written so: ' + head);
        // (the chunks of Nanum Pen Script read: each one for letters a label or the panel shows, never the whole font)
        const read = await f.evaluate(() => performance.getEntriesByType('resource').map(e => e.name).filter(n => /nanum-pen-script/.test(n)).map(n => n.split('/').pop()));
        assert(read.length >= 1 && read.length <= 8, 'a few chunks, not the 92: ' + JSON.stringify(read));
      });
      await check('the notification\'s buttons on the cassette: pause, play and stop (stop never lets the cassette go), no key sounds; the app told the deck (카세트) and 내 음악\'s album as before; a search still plays (file=winding)', async () => {
        const post = cmd => page.evaluate(cmd => { const fr = document.querySelector('iframe'); fr.contentWindow.postMessage({ gyeot: 'lp', cmd }, new URL(fr.src).origin); }, cmd);
        callsC.state = [];
        await f.locator('#gyTape .gy-tkey[data-k="ff"]').tap();
        await until(f, () => __lp.trackIdx === 1 && __lp.playing && !__gyTape.searching, null, 6000, 'the search done');
        await f.waitForTimeout(500);
        const during = callsC.state.slice();
        assert(during.some(x => x.file === 'winding' && x.playing === '1'), 'told it plays while it searches: ' + JSON.stringify(during.map(x => x.playing + x.file)));
        assert(during.every(x => x.playing === '1'), 'never told it stopped: ' + JSON.stringify(during.map(x => x.playing)));
        assert(during.every(x => x.deck === 'tape') && during.every(x => /^내 음악/.test(x.album)), 'the deck, 내 음악\'s album: ' + JSON.stringify(during[0]));
        const n0 = (await fired()).length;
        callsC.cmd = ['pause'];
        await until(f, () => __gyTape.state().mode === 'pause' && __gy.audio.paused, null, 8000, 'paused from the notification');
        await f.waitForTimeout(300);
        assert.strictEqual(callsC.state[callsC.state.length - 1].playing, '0');
        await post('play');
        await until(f, () => __lp.playing && !__gy.audio.paused && __gyTape.state().mode === 'play', null, 8000, 'played from the notification');
        await watch();
        await post('stop');
        await until(f, () => __gyTape.state().mode === 'stop' && __gy.audio.paused && !__lp.busy, null, 8000, 'stopped from the notification');
        await post('stop');
        await f.waitForTimeout(600);
        const d = await f.evaluate(() => ({ door: __gyTape.state().door, sheet: document.getElementById('gySheet').hidden, tw: _w.tw }));
        assert.deepStrictEqual(d, { door: 'shut', sheet: true, tw: false }, 'stop never lets it go');
        const shots = since(await fired(), n0);
        assert.deepStrictEqual(shots.filter(k => /^(key|keyUp|latch|pauseLatch|clunk|keysBack|eject|thock|motorUp|motorDown)$/.test(k)), [], 'the commands are quiet: ' + shots);
      });
      await check('the notification\'s pause or stop while a tape is swapped in or ▶ is starting is not lost: decided once the deck is idle, as the turntable\'s are', async () => {
        await f.evaluate(() => __lp.changeAlbum(0));
        await until(f, () => __lp.albumIdx === 0 && !__lp.busy, null, 8000, 'the first record');
        await key('play');
        await until(f, () => __lp.playing && !__lp.busy, null, 8000, 'playing');
        // another record while it plays (the tape out and in, about a second), the notification's pause 350 ms in
        await f.evaluate(() => { __lp.changeAlbum(1); setTimeout(() => __gyCmd('pause'), 350); });
        await f.waitForTimeout(4000);
        let d = await f.evaluate(() => ({ a: __lp.albumIdx, playing: __lp.playing, mode: __gyTape.state().mode }));
        assert.deepStrictEqual([d.a, d.playing, d.mode], [1, false, 'pause'], 'paused, not playing on: ' + JSON.stringify(d));
        // ▶ and the pause 40 ms after it (in ▶'s moment before the sound)
        await f.evaluate(() => { __gyTape.press('play'); setTimeout(() => __gyCmd('pause'), 40); });
        await f.waitForTimeout(2500);
        d = await f.evaluate(() => ({ playing: __lp.playing, mode: __gyTape.state().mode }));
        assert.deepStrictEqual([d.playing, d.mode], [false, 'pause'], 'paused after ▶: ' + JSON.stringify(d));
        // the notification's stop while another tape goes in: stopped
        await key('pause');
        await until(f, () => __lp.playing && !__lp.busy, null, 8000, 'playing again');
        await f.evaluate(() => { __lp.changeAlbum(2); setTimeout(() => __gyCmd('stop'), 350); });
        await f.waitForTimeout(4000);
        d = await f.evaluate(() => ({ a: __lp.albumIdx, playing: __lp.playing, mode: __gyTape.state().mode, door: __gyTape.state().door }));
        assert.deepStrictEqual([d.a, d.playing, d.mode, d.door], [2, false, 'stop', 'shut'], 'stopped: ' + JSON.stringify(d));
      });
      await check('a wind gives way to anything else that moves the tape: a song picked in the list during ◀◀ plays; another record\'s sleeve during ▶▶ starts at its beginning (not at the old tape\'s place)', async () => {
        await halted();
        await f.evaluate(() => __lp.changeAlbum(0));
        await until(f, () => __lp.albumIdx === 0 && !__lp.busy, null, 8000, 'the first record');
        await f.evaluate(() => { __lp.setTrack(2); __lp.setPos(60); __lp.refreshTrackUI(); });
        await key('rew');
        await until(f, () => __gyTape.state().mode === 'rew', null, 3000, 'winding back');
        await f.waitForTimeout(800);
        await f.evaluate(() => __gy.kit.openSheet(0));
        await f.locator('.gy-row', { hasText: 'Lanterns on the Towpath' }).tap();
        await until(f, () => __lp.playing && !__lp.busy, null, 8000, 'playing the song picked');
        await f.waitForTimeout(1500);
        let d = await f.evaluate(() => ({ k: __lp.trackIdx, playing: __lp.playing, mode: __gyTape.state().mode }));
        assert.deepStrictEqual(d, { k: 0, playing: true, mode: 'play' }, 'the song picked: ' + JSON.stringify(d));
        await f.evaluate(() => __gy.kit.closeSheet());
        await key('stop');
        await until(f, () => __gyTape.state().mode === 'stop' && !__lp.busy, null, 8000, 'stopped');
        await f.evaluate(() => { __lp.setTrack(0); __lp.setPos(10); __lp.refreshTrackUI(); });
        await key('ff');
        await until(f, () => __gyTape.state().mode === 'ff', null, 3000, 'winding on');
        await f.waitForTimeout(500);
        await f.evaluate(() => document.querySelector('.sleeve[data-album="1"]').click());
        await until(f, () => __lp.albumIdx === 1 && !__lp.busy, null, 8000, 'the other record');
        await f.waitForTimeout(2500);
        d = await f.evaluate(() => ({ a: __lp.albumIdx, k: __lp.trackIdx, pos: +__lp.songPos.toFixed(2), mode: __gyTape.state().mode }));
        assert.deepStrictEqual([d.a, d.k, d.mode], [1, 0, 'stop'], 'at its beginning: ' + JSON.stringify(d));
        assert(d.pos < 1, 'its first song from its start: ' + d.pos);
      });
      await check('the place moved while the cassette stands (the progress line): the seek row\'s time and the packs follow at once', async () => {
        await halted();
        await f.evaluate(() => { __gy.kit.closeSheet(); __lp.setTrack(0); __lp.setPos(0); __lp.refreshTrackUI(); });
        await f.waitForTimeout(400);
        const a = await f.evaluate(() => ({ t: document.querySelector('#gyTape .gy-tel').textContent, n: __gyTape.draws, r: document.getElementById('gyTpackR').getAttribute('r') }));
        await f.evaluate(() => __lp.seekTo(60.4 / __lp.trackDur(__lp.ALBUMS[__lp.albumIdx], __lp.ALBUMS[__lp.albumIdx].tracks[__lp.trackIdx])));
        await f.waitForTimeout(400);
        const b = await f.evaluate(() => ({ t: document.querySelector('#gyTape .gy-tel').textContent, n: __gyTape.draws, r: document.getElementById('gyTpackR').getAttribute('r'), mode: __gyTape.state().mode }));
        assert.strictEqual(b.mode, 'stop');
        assert(b.t === '1:00' && b.t !== a.t, 'the time where the line was set: ' + a.t + ' → ' + b.t);
        assert(b.n > a.n && b.r !== a.r, 'drawn: the take-up pack grown: ' + JSON.stringify([a, b]));
      });
      await check('the dial\'s red pointer is the place in the side: at the side\'s start on the scale\'s left end, moving right with the place, at its end on the right end (drawn where the table says)', async () => {
        await halted();
        const at = (k, pos) => f.evaluate(([k, pos]) => { const A = __lp.ALBUMS[__lp.albumIdx]; __lp.setTrack(k < 0 ? A.tracks.length - 1 : k); __lp.setPos(pos < 0 ? __lp.trackDur(A, A.tracks[A.tracks.length - 1]) : pos); __lp.refreshTrackUI(); }, [k, pos]);
        const read = () => f.evaluate(() => { const L = __gyTape.LAY, s = __gyTape.state(), p = document.querySelector('#gyTape .gy-tptr'), m = /translate\(([-\d.]+)/.exec(p.getAttribute('transform') || '');
          const r = p.getBoundingClientRect(); return { u: s.u, dial: s.dial, x: m ? +m[1] : NaN, want: L.dialX(s.u) - L.DIAL.cx, px: (r.left + r.right) / 2 }; });
        const out = [];
        for (const [k, pos] of [[0, 0], [1, 60], [-1, -1]]) { await at(k, pos); await f.waitForTimeout(350); out.push(await read()); }
        assert(out.every(o => Math.abs(o.dial - o.u) < 1e-6 && Math.abs(o.x - o.want) < 0.01), 'the pointer at the place: ' + JSON.stringify(out));
        assert(out[0].u < 0.001 && out[2].u > 0.99 && out[0].px < out[1].px - 10 && out[1].px < out[2].px - 10, 'left to right with the place: ' + JSON.stringify(out));
        await at(0, 0);
      });
      await check('the dial reads clean: its pointer a marker across the rail that never covers a number (from the FM ticks to over the AM numbers), each scale\'s last number clear of its unit (2 mm or more)', async () => {
        // (in the dial's own mm: the print's baselines and font size, the pointer's rect, each text's length)
        const d = await f.evaluate(() => {
          const p = document.querySelector('#gyTape .gy-tptr'), print = p.parentNode.querySelector('g[font-size]'), fs = +print.getAttribute('font-size'), r = p.querySelector('rect');
          const rows = {};
          for (const t of print.querySelectorAll('text')) { const y = +t.getAttribute('y'), x = +t.getAttribute('x'), len = t.getComputedTextLength(), a = t.getAttribute('text-anchor') || 'start';
            (rows[y] = rows[y] || []).push({ text: t.textContent, x0: a === 'middle' ? x - len / 2 : a === 'end' ? x - len : x, x1: a === 'middle' ? x + len / 2 : a === 'end' ? x : x + len }); }
          const ys = Object.keys(rows).map(Number).sort((a, b) => a - b);
          return { fs, ptr: [+r.getAttribute('y'), +r.getAttribute('y') + +r.getAttribute('height')], fm: ys[0], am: ys[1],
            gaps: ys.map(y => { const row = rows[y].sort((a, b) => a.x0 - b.x0); return +(row[row.length - 1].x0 - row[row.length - 2].x1).toFixed(2); }) };
        });
        assert(d.ptr[0] > d.fm + 0.2 && d.ptr[1] < d.am - 0.75 * d.fs, 'the pointer between the FM numbers\' foot and the AM numbers\' tops: ' + JSON.stringify(d));
        assert(d.gaps.every(g => g >= 2), 'each last number clear of its unit: ' + JSON.stringify(d.gaps));
      });
      await check('the door\'s foot line names the bands the dial has (FM, AM, SW: 3 BAND; the one line the 3D print paints too); the knobs\' caps dark satin, as the 3D ones show', async () => {
        const d = await f.evaluate(() => {
          const print = document.querySelector('#gyTape .gy-tptr').parentNode.querySelector('g[font-size]');
          const lum = c => { const n = parseInt(c.slice(1), 16); return Math.round(0.2126 * (n >> 16) + 0.7152 * (n >> 8 & 255) + 0.0722 * (n & 255)); };
          return { scales: [...print.querySelectorAll('text[font-weight="700"]')].map(t => t.textContent), lay: __gyTape.LAY.BANDS || [],
            foot: ([...document.querySelectorAll('#gyTape .gy-tswing text')].map(t => t.textContent).find(t => /BAND/.test(t)) || '').replace(/\s+/g, ' '),
            cap: [...document.querySelectorAll('#gyT-cap stop')].map(s => lum(s.getAttribute('stop-color'))) };
        });
        assert.deepStrictEqual(d.scales, ['FM', 'AM', 'SW'], 'the dial\'s scales: ' + JSON.stringify(d));
        assert(d.scales.every(n => d.foot.includes(n)) && d.foot.includes(d.scales.length + ' BAND'), 'the door names each band and how many: ' + JSON.stringify(d));
        assert.strictEqual(d.foot, d.lay.join(' ').replace(/\s+/g, ' '), 'the flat door\'s line is LAY.BANDS, the 3D print\'s');
        assert(d.cap.length === 3 && Math.max(...d.cap) < 150 && d.cap[1] < 80, 'the caps dark (luminance of their stops): ' + JSON.stringify(d.cap));
      });
      await check('a finger on the cassette leans it toward the touch (at most 2.2°) and it springs back when let go; on a record two taps do not turn it over', async () => {
        const b = await f.locator('#gyTape .gy-thit').boundingBox();
        await page.mouse.move(b.x + b.width * 0.95, b.y + b.height * 0.9); await page.mouse.down();
        await f.waitForTimeout(450);
        const held = await tape();
        await page.mouse.up();
        await page.mouse.click(b.x + b.width / 2, b.y + b.height / 2); await f.waitForTimeout(90); await page.mouse.click(b.x + b.width / 2, b.y + b.height / 2);
        await f.waitForTimeout(700);
        const back = await tape();
        assert(Math.abs(held.tilt.x) > 1 && Math.abs(held.tilt.z) > 1 && Math.hypot(held.tilt.x, held.tilt.z) <= 2.2 * Math.SQRT2 + 0.01 && Math.abs(held.tilt.x) <= 2.21 && Math.abs(held.tilt.z) <= 2.21, 'leaning: ' + JSON.stringify(held.tilt));
        assert(Math.abs(back.tilt.x) < 0.05 && Math.abs(back.tilt.z) < 0.05, 'back: ' + JSON.stringify(back.tilt));
        assert.deepStrictEqual([back.anim, back.face, (await f.evaluate(() => __gyTape.anims)).filter(a => a.endsWith('flip')).length], ['', 'A', 0], 'a record never turns over');
      });
      await check('a tape that lands at once (a frame long in coming as it goes in): set down behind it, the deck stopped, not left standing let go', async () => {
        await halted();
        if (await f.evaluate(() => __lp.albumIdx === 2)) { await f.evaluate(() => __lp.changeAlbum(1)); await until(f, () => __lp.albumIdx === 1 && !__lp.busy && !__gyTape.state().anim && __gyTape.state().door === 'shut', null, 8000, 'another record first'); }
        await f.evaluate(() => { const o = window.__gyTapeAnim; window._ta = o; window.__gyTapeAnim = ph => { if (ph === 'in') { const t = performance.now(); while (performance.now() - t < 320); } return o(ph); }; });
        await f.evaluate(() => __lp.changeAlbum(2));
        await until(f, () => __lp.albumIdx === 2 && !__lp.busy, null, 8000, 'the other record');
        await f.waitForTimeout(800);
        const d = await f.evaluate(() => { window.__gyTapeAnim = _ta; const s = __gyTape.state(); return { door: s.door, mode: s.mode, anim: s.anim, open: document.getElementById('gyTape').classList.contains('gy-open') }; });
        assert.deepStrictEqual(d, { door: 'shut', mode: 'stop', anim: '', open: false });
      });
      await check('the turntable shown again after a pause on the cassette: its arm lifted, and its shadow (the CSS deck) as soft as a lifted arm\'s', async () => {
        await halted();
        await key('play');
        await until(f, () => __lp.playing && !__lp.busy, null, 8000, 'playing');
        await key('pause');
        await until(f, () => __gyTape.state().mode === 'pause' && !__lp.busy, null, 8000, 'paused');
        await f.locator('.gy-tabs [data-tab="deck"]').tap();
        await f.waitForTimeout(400);
        const d = await f.evaluate(() => ({ lift: __lp.arm.lift, blur: document.querySelector('#armBlur feGaussianBlur').getAttribute('stdDeviation') }));
        assert.deepStrictEqual([d.lift, d.blur], [1, '11.0'], 'the lifted arm\'s soft shadow: ' + JSON.stringify(d));
        await f.locator('.gy-tabs [data-tab="tape"]').tap();
        await until(f, () => __gy.view === 'tape', null, 3000, 'the cassette again');
        await key('stop');
        await until(f, () => __gyTape.state().mode === 'stop' && !__lp.busy, null, 8000, 'stopped');
      });
      // the sounds heard since a moment of the sound's clock (not counted: the log keeps only the last 60)
      const firedSince = t0 => f.evaluate(t0 => __gyTape.sound().last.filter(x => x.at >= t0).map(x => x.kind), t0);
      const nowT = () => f.evaluate(() => __lp.actx.currentTime);
      const DECK = /^(thock|motorUp|motorDown|latch|key|keyUp|pauseLatch|clunk|keysBack|eject|seat)$/;
      await check('switching machines makes no deck sounds (review): played on the turntable, the cassette chosen: no roller, no motor; paused there, no run-down', async () => {
        await halted();
        await f.locator('.gy-tabs [data-tab="deck"]').tap();
        await f.locator('#gyBar .gy-play').tap();
        await until(f, () => __lp.playing && !__lp.busy, null, 8000, 'playing on the turntable');
        await f.waitForTimeout(500);
        let t0 = await nowT();
        await f.locator('.gy-tabs [data-tab="tape"]').tap();
        await f.waitForTimeout(700);
        let shots = await firedSince(t0);
        assert.deepStrictEqual(shots.filter(k => DECK.test(k)), [], 'nothing heard switching to the cassette while it plays: ' + shots);
        await f.locator('.gy-tabs [data-tab="deck"]').tap();
        await f.locator('#gyBar .gy-play').tap();
        await until(f, () => !__lp.playing && !__lp.busy, null, 8000, 'paused on the turntable');
        await f.waitForTimeout(500);
        t0 = await nowT();
        await f.locator('.gy-tabs [data-tab="tape"]').tap();
        await f.waitForTimeout(700);
        shots = await firedSince(t0);
        assert.deepStrictEqual(shots.filter(k => DECK.test(k)), [], 'nothing heard switching to the cassette while it is paused: ' + shots);
      });
      // ▶ on a face at its end rewinds first, then plays: what is pressed the moment the rewind has arrived
      const afterRewind = async what => {
        await halted();
        await f.evaluate(() => { const A = __lp.ALBUMS[__lp.albumIdx], n = A.tracks.length; __lp.setTrack(n - 1); __lp.setPos(__lp.trackDur(A, A.tracks[n - 1])); __lp.refreshTrackUI(); });
        await until(f, () => __gyTape.state().mode === 'end', null, 3000, 'at the end');
        await f.evaluate(what => { window._rw = 0; const u = __gy.onFrame(() => { const m = __gyTape.state().mode; if (m === 'rew') _rw = 1; else if (_rw === 1) { _rw = 2; u(); if (what === 'stop') __gyTape.press('stop'); else __gyCmd('pause'); } }); __gyTape.press('play'); }, what);
        await until(f, () => window._rw === 2, null, 25000, 'the rewind arrived');
        await f.waitForTimeout(1200);
        return f.evaluate(() => ({ playing: __lp.playing, mode: __gyTape.state().mode, door: __gyTape.state().door, sheet: !document.getElementById('gySheet').hidden }));
      };
      await check('■ the moment a rewind for ▶ arrives stops it (not the door, nothing playing after); the notification\'s pause there is not lost (review)', async () => {
        let d = await afterRewind('stop');
        assert.deepStrictEqual(d, { playing: false, mode: 'stop', door: 'shut', sheet: false }, '■: ' + JSON.stringify(d));
        d = await afterRewind('pause');
        assert.deepStrictEqual([d.playing, d.door], [false, 'shut'], 'the pause: ' + JSON.stringify(d));
      });
      await check('a finger held still on the seek line: the reels stop and so does the whir (review); let go, it plays on', async () => {
        await halted();
        await key('play');
        await until(f, () => __lp.playing && !__lp.busy, null, 8000, 'playing');
        const b = await f.locator('#gyTape .gy-tseek').boundingBox(), y = b.y + b.height / 2;
        await page.mouse.move(b.x + b.width * 0.2, y); await page.mouse.down();
        for (let i = 1; i <= 5; i++) { await page.mouse.move(b.x + b.width * (0.2 + 0.03 * i), y); await f.waitForTimeout(40); }
        await f.waitForTimeout(700);
        const held = await f.evaluate(() => __gyTape.sound()), db = await level(f);
        await page.mouse.up();
        await until(f, () => __lp.playing && !__lp.busy, null, 8000, 'playing on');
        console.log('     the finger held still: the master ' + db.toFixed(1) + ' dB');
        assert(held.whir === 0 && held.whirHeld && db < -60, 'quiet while held still: ' + JSON.stringify([held.whir, held.whirHeld, db]));
      });
      await check('the turntable chosen with a finger on the seek line (review): the music plays on there; back on the cassette Ⅱ and ▶ are heard again (nothing left muted)', async () => {
        await until(f, () => __lp.playing && !__lp.busy, null, 8000, 'playing');
        const b = await f.locator('#gyTape .gy-tseek').boundingBox(), y = b.y + b.height / 2;
        await page.mouse.move(b.x + b.width * 0.3, y); await page.mouse.down();
        await page.mouse.move(b.x + b.width * 0.35, y); await f.waitForTimeout(100);
        await f.evaluate(() => __gy.useDeck('lp'));
        await page.mouse.up();
        await until(f, () => __lp.playing && !__lp.busy, null, 8000, 'playing on, on the turntable');
        await f.evaluate(() => __gy.useDeck('tape'));
        await f.waitForTimeout(500);
        const t0 = await nowT();
        await key('pause');
        await until(f, () => __gyTape.state().mode === 'pause' && !__lp.busy, null, 8000, 'paused');
        await key('pause');
        await until(f, () => __lp.playing && !__lp.busy, null, 8000, 'playing again');
        await f.waitForTimeout(400);
        const shots = await firedSince(t0);
        assert(['thock', 'motorUp'].every(k => shots.includes(k)), 'the roller and the motor heard again: ' + shots);
      });
      await check('an old stop never swallows the next run-down (review): ▶ Ⅱ ■ ▶, then the panel\'s pause: the motor runs down', async () => {
        await halted();
        await key('play'); await until(f, () => __lp.playing && !__lp.busy, null, 8000, 'playing');
        await key('pause'); await until(f, () => __gyTape.state().mode === 'pause' && !__lp.busy, null, 8000, 'paused');
        await key('stop'); await until(f, () => __gyTape.state().mode === 'stop' && !__lp.busy, null, 8000, 'stopped');
        await key('play'); await until(f, () => __lp.playing && !__lp.busy, null, 8000, 'playing');
        await f.waitForTimeout(400);
        const t0 = await nowT();
        await f.evaluate(() => document.getElementById('bPlay').click());
        await until(f, () => !__lp.playing && !__lp.busy, null, 8000, 'paused from the panel');
        await f.waitForTimeout(400);
        const shots = await firedSince(t0);
        assert(shots.includes('motorDown'), 'the motor running down: ' + shots);
        await halted();
      });
      await check('the VOLUME knob at the face\'s left: turned up by a finger the music is louder (the amplifier\'s knob turns with it, the flat knob\'s line too); ↓ on it quieter', async () => {
        const v0 = await f.evaluate(() => __lp.vol);
        const b = await f.locator('#gyTape .gy-tvol').boundingBox(), x = b.x + b.width / 2, y = b.y + b.height / 2;
        await page.mouse.move(x, y); await page.mouse.down();
        for (let i = 1; i <= 6; i++) { await page.mouse.move(x, y - 7 * i); await f.waitForTimeout(30); }
        await page.mouse.up();
        await f.waitForTimeout(200);
        const d = await f.evaluate(() => ({ vol: __lp.vol, knob: +document.getElementById('knob').getAttribute('aria-valuenow'), aria: +document.querySelector('#gyTape .gy-tvol').getAttribute('aria-valuenow') }));
        assert(d.vol > v0 + 0.15 && Math.abs(d.knob - d.vol * 100) <= 1 && Math.abs(d.aria - d.vol * 100) <= 1, 'louder, the knob and the wheel saying so: ' + JSON.stringify([v0, d]));
        await f.locator('#gyTape .gy-tvol').focus(); await page.keyboard.press('ArrowDown');
        const v2 = await f.evaluate(() => __lp.vol);
        assert(Math.abs(v2 - (d.vol - 0.05)) < 0.011, '↓: ' + v2);
        await f.evaluate(v => __lp.setVolume(v), v0);
      });
      await check('the BASS knob: turned up, the lows come up after the master (a low shelf, the VU meters as before), kept for next time; flat on the turntable, back on the cassette; turned back to its middle, flat', async () => {
        const b = await f.locator('#gyTape .gy-tbass').boundingBox(), x = b.x + b.width / 2, y = b.y + b.height / 2;
        await page.mouse.move(x, y); await page.mouse.down();
        for (let i = 1; i <= 6; i++) { await page.mouse.move(x, y - 8 * i); await f.waitForTimeout(30); }
        await page.mouse.up();
        await f.waitForTimeout(400);
        const up = await f.evaluate(() => ({ db: __gyTape.sound().bass, b: __gyTape.state().bass, kept: localStorage.getItem('gy.lp.bass'), aria: +document.querySelector('#gyTape .gy-tbass').getAttribute('aria-valuenow') }));
        assert(up.b > 0.75 && up.db > 4 && Math.abs(up.db - (up.b - 0.5) * 18) < 0.6 && Math.abs(+up.kept - up.b) < 0.002 && Math.abs(up.aria - up.b * 100) <= 1, 'up: ' + JSON.stringify(up));
        await f.locator('.gy-tabs [data-tab="deck"]').tap(); await f.waitForTimeout(500);
        const lp = await f.evaluate(() => __gyTape.sound().bass);
        await f.locator('.gy-tabs [data-tab="tape"]').tap(); await f.waitForTimeout(500);
        const back = await f.evaluate(() => __gyTape.sound().bass);
        assert(Math.abs(lp) < 0.2 && Math.abs(back - up.db) < 0.3, 'flat on the turntable, back on the cassette: ' + JSON.stringify([lp, back]));
        await f.locator('#gyTape .gy-tbass').focus();
        for (let i = 0; i < 12 && await f.evaluate(() => __gyTape.state().bass > 0.52); i++) await page.keyboard.press('ArrowDown');
        await f.waitForTimeout(400);
        const mid = await f.evaluate(() => ({ b: __gyTape.state().bass, db: __gyTape.sound().bass }));
        assert(Math.abs(mid.b - 0.5) < 0.03 && Math.abs(mid.db) < 0.6, 'back to its middle, flat: ' + JSON.stringify(mid));
      });
      await check('muted: nothing of the cassette is heard (its keys, its eject, its whir)', async () => {
        await halted();
        await f.locator('#mute').click();
        await until(f, () => __lp.muted, null, 2000, 'muted');
        await f.waitForTimeout(300);
        await listen();
        const t0 = await f.evaluate(() => __lp.actx.currentTime);
        await key('ff'); await f.waitForTimeout(700); await key('stop'); await f.waitForTimeout(500);
        const pk = await heard(t0, t0 + 5);
        await unlisten();
        await f.locator('#mute').click();
        await until(f, () => !__lp.muted, null, 2000, 'heard again');
        assert(pk < -80, 'silent: ' + pk.toFixed(1) + ' dB');
      });
      await check('the cassette: no script error', async () => assert.deepStrictEqual(c.errors, []));
    } finally { await c.ctx.close(); }
  }
  // The cassette with reduced motion asked for (the phone's setting): its swaps and turns are short cross-fades, nothing flies.
  {
    const shelfR = { rev: 1, items: [], pick: '' }, callsR = { list: 0, pick: [], media: [], del: [] };
    const rm = await open(browser, html, shelfR, callsR, { off: true }, { reduce: true, init: () => { try { localStorage.setItem('gy.lp.deck', 'tape'); } catch (e) {} } });
    try {
      await check('reduced motion: another record on the cassette is a 150 ms cross-fade (it never flies, never bounces), and a finger does not lean it', async () => {
        await until(rm.frame, () => !!window.__gyTape && __gy.view === 'tape' && document.querySelectorAll('#gyTape .gy-tkey').length === 5, null, 10000, 'the cassette');
        await rm.frame.waitForTimeout(800);
        await rm.frame.evaluate(() => { window._po = []; window._pu = __gy.onFrame(() => { const s = __gyTape.state(); if (s.anim) _po.push([s.anim, +s.pose.o.toFixed(2), s.pose.x, s.pose.lift]); }); });
        const t0 = Date.now();
        await rm.frame.evaluate(() => __lp.changeAlbum(1));
        await until(rm.frame, () => __lp.albumIdx === 1 && !__lp.busy && !__gyTape.state().anim, null, 8000, 'the other record');
        const ms = Date.now() - t0, d = await rm.frame.evaluate(() => { _pu(); return { po: _po, anims: __gyTape.anims }; });
        assert.deepStrictEqual(d.anims.slice(-2), ['out:swap', 'in:swap']);
        assert(d.po.length && d.po.every(([, o, x, lift]) => x === 0 && lift === 0) && d.po.some(([, o]) => o < 0.9), 'faded in place: ' + JSON.stringify(d.po.slice(0, 6)));
        assert(ms < 1500, 'quick: ' + ms + ' ms');
        const b = await rm.frame.locator('#gyTape .gy-thit').boundingBox();
        await rm.page.mouse.move(b.x + b.width * 0.9, b.y + b.height * 0.9); await rm.page.mouse.down(); await rm.frame.waitForTimeout(400);
        const tl = await rm.frame.evaluate(() => __gyTape.state().tilt); await rm.page.mouse.up();
        assert.deepStrictEqual(tl, { x: 0, z: 0 }, 'no lean');
        assert.deepStrictEqual(rm.errors, []);
      });
    } finally { await rm.ctx.close(); }
  }
  // The hand on the deck (준: "톤암(바늘)을 직접 드래그해 LP 판 원하는 위치에 올리면 해당 구간의 음악이 재생되게", "LP 판을 손가락으로 터치해
  // 멈추거나(브레이크), 돌릴 때 속도에 맞춰 음정과 속도가 변하는 물리 효과", "바늘이 판에 닿는 순간 미세한 '치직'", "빛 반사(글레어)가 도는
  // 바이닐 질감과 부드러운 톤암 리프트"), on the unfolded Fold's deck tab, the CSS deck (the 3D one after).
  {
    const MINE2 = [{ id: '5050aaaa0001', title: '좋은 날', artist: '아이유', dur: 40, mime: 'audio/wav', size: FILES['5050aaaa0001'].length, seek: true, art: false },
      { id: '0f1e2d3c4b5a', title: 'A Quiet Tone', artist: '', dur: 5, mime: 'audio/wav', size: FILES['0f1e2d3c4b5a'].length, seek: true, art: false }];
    const shelfH = { rev: 2, items: MINE2.slice(), pick: '' }, callsH = { list: 0, pick: [], media: [], del: [] };
    const h = await open(browser, html, shelfH, callsH, { off: true }, { viewport: { width: 780, height: 820 } });
    const f = h.frame, page = h.page;
    try {
      await until(f, () => !!window.__gy && document.querySelector('.sleeve[data-album="3"]') && __gy.tab === 'deck', null, 10000, 'the add-on, the deck tab');
      await check('the gaps between the tracks are lighter lands on the record, where each track starts (the piece\'s dark bands gone); the glare stays still while the record turns', async () => {
        const want = await f.evaluate(() => { const A = __lp.ALBUMS[0]; return A.starts.slice(1).map(s => (__lp.R_OUT - (__lp.R_OUT - __lp.R_IN) * (s - __lp.GAP / 2) / A.total).toFixed(1)).join(','); });
        const l = await f.evaluate(() => ({ r: __gy.lands(), g1: getComputedStyle(document.getElementById('record')).getPropertyValue('--g1').trim(), bg: document.querySelector('#record .gy-lands').style.background }));
        assert.strictEqual(l.r, want, 'a land at each track\'s start');
        assert.strictEqual(l.g1, '-9%', 'the piece\'s dark bands hidden');
        assert.match(l.bg, /rgba\(236, 240, 248, 0\.22\)/, 'lighter than the vinyl');
        await f.locator('#gyBar .gy-play').tap();
        await until(f, () => __lp.playing && !__lp.busy && __lp.omega > 190, null, 15000, 'the record playing');
        const g0 = await f.evaluate(() => ({ spin: __lp.spin, rec: getComputedStyle(document.getElementById('record')).transform, glare: getComputedStyle(document.getElementById('specular')).transform, o: getComputedStyle(document.getElementById('specular')).opacity }));
        await f.waitForTimeout(400);
        const g1 = await f.evaluate(() => ({ spin: __lp.spin, rec: getComputedStyle(document.getElementById('record')).transform, glare: getComputedStyle(document.getElementById('specular')).transform }));
        assert.notStrictEqual(g1.rec, g0.rec, 'the record turned');
        assert.deepStrictEqual([g0.glare, g1.glare, g0.o], ['none', 'none', '1'], 'the glare over it stays where the light is');
      });
      await check('the arm lifts and lowers in half a second, eased (CUE), and each time the stylus lands a soft crackle, well under the music', async () => {
        const music = await level(f);
        await f.evaluate(() => { window._lift = []; window._un = __gy.onFrame(() => _lift.push([performance.now(), __lp.arm.lift])); });
        await f.locator('.gy-cue').tap();
        await until(f, () => !__lp.playing && !__lp.busy && __lp.arm.lift === 1, null, 5000, 'cued up');
        const up = await f.evaluate(() => { _un(); return _lift; });
        const t0 = up.find(x => x[1] > 0)[0], t1 = up.find(x => x[1] >= 1)[0], dur = (t1 - t0) / 1000, at = u => { const t = t0 + u * (t1 - t0); return up.find(x => x[0] >= t)[1]; };
        console.log('     the arm up in ' + dur.toFixed(2) + ' s: at a fifth ' + at(0.2).toFixed(2) + ', halfway ' + at(0.5).toFixed(2) + ', four fifths ' + at(0.8).toFixed(2));
        assert(dur >= 0.4 && dur <= 0.62, 'about half a second: ' + dur);
        assert(at(0.2) < 0.12 && Math.abs(at(0.5) - 0.5) < 0.2 && at(0.8) > 0.88, 'eased in and out');
        assert(up.every((x, i) => i === 0 || x[1] >= up[i - 1][1]), 'only up');
        const n0 = await f.evaluate(() => __gy.drops);
        // the landing's own sound (its node, alone) against the music at the master
        await f.evaluate(() => { window._peak = -200; window._an = null; window._iv = setInterval(() => { const n = __gy.dropNode; if (!n) return; if (!_an) { _an = n.context.createAnalyser(); _an.fftSize = 1024; n.connect(_an); } const b = new Float32Array(1024); _an.getFloatTimeDomainData(b); let s = 0; for (const x of b) s += x * x; _peak = Math.max(_peak, 10 * Math.log10(s / 1024 + 1e-12)); }, 10); });
        await f.locator('.gy-cue').tap();
        await until(f, () => __lp.playing && !__lp.busy && __lp.arm.lift === 0, null, 5000, 'down again, playing');
        await f.waitForTimeout(500);
        const c = await f.evaluate(() => { clearInterval(_iv); return { drops: __gy.drops, peak: _peak }; });
        console.log('     the landing\'s crackle at its loudest ' + c.peak.toFixed(1) + ' dB, the music ' + music.toFixed(1) + ' dB');
        assert.strictEqual(c.drops, n0 + 1, 'one landing, one crackle');
        assert(c.peak > music - 40 && c.peak < music - 10, 'heard, but well under the music: ' + c.peak.toFixed(1) + ' vs ' + music.toFixed(1));
      });
      await check('the arm picked up by hand rises and follows the finger; set down over a track it plays that track from that point (the piece\'s groove map), off the record it rests', async () => {
        const n0 = await f.evaluate(() => __gy.drops);
        const r = await radiusOf(f, 1, 30), a = await f.evaluate(r => __lp.angleForRadius(r), r);
        const go = await armTo(page, f, a, 600);
        const held = await f.evaluate(() => ({ lift: __lp.arm.lift, a: __lp.arm.angle, playing: __lp.playing, motor: __lp.motorOn, bar: document.querySelector('#gyBar .gy-t').textContent }));
        assert.strictEqual(held.lift, 1, 'up in the hand');
        assert(Math.abs(held.a - a) < 0.3, 'where the finger took it: ' + held.a + ' for ' + a);
        assert.deepStrictEqual([held.playing, held.motor], [false, true], 'the sound stopped, the platter turning');
        assert.strictEqual(held.bar, 'ii. Moss Keeps Time · 0:30', 'the bar says where it would play');
        if (SHOTS) await page.screenshot({ path: path.join(SHOTS, 'arm_held.png') });
        await go();
        await until(f, () => __lp.playing && !__lp.busy && __lp.arm.lift === 0, null, 8000, 'down there, playing');
        const p = await f.evaluate(() => ({ k: __lp.trackIdx, s: __lp.songPos, drops: __gy.drops }));
        assert.strictEqual(p.k, 1, 'track ii');
        assert(p.s >= 29.8 && p.s < 31.5, 'from 0:30: ' + p.s.toFixed(2));
        assert.strictEqual(p.drops, n0 + 1, 'it landed with its crackle');
        // in a gap between the tracks: the next track's start
        const gap = await f.evaluate(() => { const A = __lp.ALBUMS[0]; return __lp.R_OUT - (__lp.R_OUT - __lp.R_IN) * (A.starts[2] - __lp.GAP / 2) / A.total; });
        await (await armTo(page, f, await f.evaluate(r => __lp.angleForRadius(r), gap)))();
        await until(f, () => __lp.playing && !__lp.busy, null, 8000, 'playing from the gap');
        const q = await f.evaluate(() => ({ k: __lp.trackIdx, s: __lp.songPos }));
        assert(q.k === 2 && q.s < 1.5, 'iii. from its start: ' + JSON.stringify(q));
        // off the record: to its rest, the motor off
        await (await armTo(page, f, 93))();
        await until(f, () => !__lp.busy && !__lp.playing && !__lp.tweening, null, 8000, 'at rest');
        const rest = await f.evaluate(() => ({ a: __lp.arm.angle, lift: __lp.arm.lift, motor: __lp.motorOn, drops: __gy.drops }));
        assert.deepStrictEqual(rest, { a: 90, lift: 0, motor: false, drops: n0 + 2 }, 'on its rest (no crackle there)');
      });
      await check('a finger held on the record stops it in a fraction of a second, the music slowing, dropping and fading with it (not cut); let go, the motor brings it and the music back up', async () => {
        await f.locator('#gyBar .gy-play').tap();
        await until(f, () => __lp.playing && !__lp.busy && __lp.omega > 195, null, 15000, 'playing at speed');
        const s0 = await f.evaluate(() => ({ s: __lp.songPos, t: __lp.actx.currentTime }));
        const lift = await hand(page, f, 0, 450);
        const b = await f.evaluate(() => ({ omega: __lp.omega, speed: __lp.speed, bus: __lp.musicBus.gain.value, s: __lp.songPos, t: __lp.actx.currentTime, playing: __lp.playing }));
        console.log('     held 0.45 s: the platter ' + b.omega.toFixed(1) + '°/s, the song\'s clock ' + ((b.s - s0.s) / (b.t - s0.t)).toFixed(2) + '× (from 1), the music ×' + (b.bus / 0.85).toFixed(3));
        assert(b.omega < 5, 'stopped: ' + b.omega);
        assert(b.speed <= 0.05 && b.bus < 0.05, 'the sound slowed and quiet: ' + b.speed + ', ' + b.bus);
        assert(b.s - s0.s > 0.02 && b.s - s0.s < 0.35, 'the clock slowed (not cut): ' + (b.s - s0.s).toFixed(2) + ' s of song in ' + (b.t - s0.t).toFixed(2) + ' s');
        assert.strictEqual(b.playing, true, 'still on the record');
        await lift();
        await f.waitForTimeout(500);
        const m = await f.evaluate(() => ({ omega: __lp.omega, speed: __lp.speed, bus: __lp.musicBus.gain.value, coupled: __gy.coupled }));
        assert(m.coupled && m.omega > 60 && m.omega < 195 && Math.abs(m.speed - m.omega / 200) < 0.02, 'spinning up, the sound with it: ' + JSON.stringify(m));
        await until(f, () => !__gy.coupled, null, 6000, 'back at speed');
        const e = await f.evaluate(() => ({ omega: __lp.omega, speed: __lp.speed, bus: __lp.musicBus.gain.value, playing: __lp.playing, hand: __lp.hand }));
        assert(Math.abs(e.omega - 200) < 1.5 && e.speed === 1 && Math.abs(e.bus - 0.85) < 0.01 && e.playing && !e.hand, 'as before (and the hold was no tap: still playing): ' + JSON.stringify(e));
      });
      await check('내 음악 is one side: the arm set down on a file plays that file from that point; turned by hand it plays at the finger\'s speed (rate and pitch), backwards or still it is quiet', async () => {
        await f.locator('#gyBar .gy-play').tap();
        await until(f, () => !__lp.playing && !__lp.busy, null, 6000, 'paused');
        await f.evaluate(() => __lp.changeAlbum(3));
        await until(f, () => __lp.albumIdx === 3 && !__lp.busy, null, 15000, '내 음악 on the platter');
        assert.strictEqual(await f.evaluate(() => __gy.lands()), await f.evaluate(() => { const A = __lp.ALBUMS[3]; return (__lp.R_OUT - (__lp.R_OUT - __lp.R_IN) * (A.starts[1] - __lp.GAP / 2) / A.total).toFixed(1); }), 'a land between the two files');
        await (await armTo(page, f, await f.evaluate(r => __lp.angleForRadius(r), await radiusOf(f, 0, 20))))();
        await until(f, () => __lp.playing && !__lp.busy && !__gy.audio.paused && /5050aaaa0001/.test(__gy.audio.src), null, 15000, '좋은 날 playing');
        const t = await f.evaluate(() => __gy.audio.currentTime);
        assert(t >= 19.5 && t < 22, 'from 0:20: ' + t.toFixed(2));
        const lift = await hand(page, f, 360, 900);
        const s = await f.evaluate(() => ({ omega: __lp.omega, rate: __gy.audio.playbackRate, keep: __gy.audio.preservesPitch, w: __gy.hand && __gy.hand.w }));
        console.log('     turned at ' + (s.w || 0).toFixed(0) + '°/s: the platter ' + s.omega.toFixed(0) + '°/s, the file at ' + s.rate.toFixed(2) + '×');
        assert(s.omega > 270 && s.omega < 450, 'the record at the finger\'s speed: ' + s.omega);
        assert(Math.abs(s.rate - s.omega / 200) < 0.06 && s.keep === false, 'the file\'s rate (its pitch with it): ' + s.rate + ' for ' + s.omega);
        await lift();
        await until(f, () => !__gy.coupled, null, 6000, 'back at speed');
        assert.strictEqual(await f.evaluate(() => __gy.audio.playbackRate), 1);
        const back = await hand(page, f, -300, 600);
        const bw = await f.evaluate(() => ({ omega: __lp.omega, rate: __gy.audio.playbackRate, loud: __gy.loud }));
        assert(bw.omega < -100, 'backwards: ' + bw.omega);
        assert.deepStrictEqual([bw.rate, bw.loud], [0.0625, 0], 'an element cannot play backwards: at its slowest, silent');
        await back();
        await until(f, () => !__gy.coupled, null, 8000, 'back at speed');
        assert.deepStrictEqual(await f.evaluate(() => [__gy.audio.playbackRate, __lp.playing]), [1, true]);
      });
      await check('a short tap on the record is still the piece\'s play · pause; no script error', async () => {
        await f.locator('#recHit').tap();
        await until(f, () => !__lp.playing && !__lp.busy, null, 6000, 'paused by a tap');
        assert.deepStrictEqual(h.errors, []);
      });
    } finally { await h.ctx.close(); }
  }
  // 내 음악 in sides (준: "Lp레코드판에 5곡 이상 들어가면 노래테가 너무 좁아질 것 같은데?"): twelve files on the unfolded Fold's deck tab,
  // in the launcher's pages (out of sight there too). The list says about four minutes each; the files are 3 s long.
  {
    const DURS = [228, 251, 236, 244, 262, 219, 247, 233, 241, 226, 255, 238];
    const MANY = DURS.map((d, i) => { const id = 'ab12000000' + i.toString(16).padStart(2, '0'); FILES[id] = FILES[id] || wav(3, i % 2 ? 'tone' : 'pink', 21 + i);
      return { id, title: '곡 ' + String(i + 1).padStart(2, '0'), artist: '시험 가수', dur: d, mime: 'audio/wav', size: FILES[id].length, seek: true, art: false }; });
    const shelfS = { rev: 2, items: MANY.slice(), pick: '' }, callsS = { list: 0, pick: [], media: [], del: [] };
    const sd = await open(browser, html, shelfS, callsS, { off: true }, { viewport: { width: 780, height: 820 }, pages: true });
    const f = sd.frame, home = sd.page;
    const listOpen = async () => { if (await f.evaluate(() => document.querySelector('#gyBar .gy-list').getAttribute('aria-expanded')) !== 'true') await f.locator('#gyBar .gy-list').tap();
      await f.locator('.gy-chip', { hasText: '내 음악' }).tap(); };
    const flights = () => f.evaluate(() => { window.__flew = 0; clearInterval(window.__flewT); const slot = document.getElementById('slot'); window.__flewT = setInterval(() => { if (slot.getAnimations().length) __flew++; }, 30); });
    const flew = () => f.evaluate(() => { clearInterval(__flewT); return __flew; });
    try {
      await home.evaluate(() => { toPage(1); const fr = document.querySelector('iframe'); fr.contentWindow.postMessage({ gyeot: 'insets', top: 24, bottom: 24 }, new URL(fr.src).origin); });
      await until(f, () => !!window.__gy && document.querySelector('.sleeve[data-album="3"]') && __gy.tab === 'deck', null, 15000, 'the add-on, the deck tab');
      await check('twelve files on 내 음악: three sides of four (A면 · B면 · C면), one side on the record; each song\'s band a fingertip wide (≥ 28 px on the unfolded Fold\'s deck), not twelve thin ones', async () => {
        assert.deepStrictEqual(await f.evaluate(() => __gy.sides), [[0, 4], [4, 8], [8, 12]]);
        await f.evaluate(() => __lp.changeAlbum(3));
        await until(f, () => __lp.albumIdx === 3 && !__lp.busy, null, 15000, '내 음악 on the platter');
        const r = await f.evaluate(() => ({ n: __lp.ALBUMS[3].tracks.length, side: __gy.side, cat: __lp.ALBUMS[3].cat, lab: document.getElementById('lab3s').textContent, lands: __gy.lands(),
          px: document.getElementById('deck').getBoundingClientRect().width / 1000, R: [__lp.R_OUT, __lp.R_IN], GAP: __lp.GAP }));
        const edges = [r.R[0], ...r.lands.split(',').map(Number), r.R[1]], bands = edges.slice(1).map((e, i) => (edges[i] - e) * r.px);
        const one = (r.R[0] - r.R[1]) * r.px * Math.min(...DURS) / (DURS.reduce((x, y) => x + y) + 11 * r.GAP);
        console.log('     side A\'s bands: ' + bands.map(x => x.toFixed(1)).join(', ') + ' px (all twelve on one record: ' + one.toFixed(1) + ' px the narrowest)');
        assert.deepStrictEqual([r.n, r.side, bands.length], [4, 0, 4]);
        assert.match(r.cat, /A면 · 4곡/); assert.match(r.lab, /^SIDE A · 1 \/ 4/);
        assert(Math.min(...bands) >= 27.5, 'each band about 28 px or more: ' + bands.map(x => x.toFixed(1)));
        if (SHOTS) await home.screenshot({ path: path.join(SHOTS, 'side_a.png') });
      });
      await check('the list: each side under its header (A면 · 4곡 · m:ss, 판 위 on the record\'s), rows A1 … C4; a song of side C picked: the record turned over in the piece\'s flight to side C, that song playing, SIDE C on the label', async () => {
        await listOpen();
        const l = await f.evaluate(() => ({ heads: [...document.querySelectorAll('.gy-tracks .gy-side')].map(x => x.textContent), nums: [...document.querySelectorAll('.gy-tracks .gy-num')].map(x => x.textContent),
          about: document.querySelector('.gy-about').textContent }));
        assert.strictEqual(l.heads.length, 3, JSON.stringify(l.heads));
        assert.match(l.heads[0], /^A면 · 4곡 · 16:\d\d판 위$/); assert.match(l.heads[1], /^B면 · 4곡 · 16:\d\d$/); assert.match(l.heads[2], /^C면 · 4곡 · 16:\d\d$/);
        assert.deepStrictEqual(l.nums, ['A1', 'A2', 'A3', 'A4', 'B1', 'B2', 'B3', 'B4', 'C1', 'C2', 'C3', 'C4']);
        assert.match(l.about, /^12곡 · 3면/);
        await flights();
        await f.locator('.gy-row[data-k="9"]').tap();
        await until(f, () => __gy.side === 2 && __lp.trackIdx === 1 && __lp.playing && !__lp.busy && !__gy.audio.paused, null, 20000, 'C2 playing');
        const c = await f.evaluate(() => ({ src: __gy.audio.src, lab: document.getElementById('lab3s').textContent, album: __gy.state().album, n: __lp.ALBUMS[3].tracks.length }));
        const fl = await flew();
        assert(fl > 5, 'the record flew out and in: ' + fl);
        assert(c.src.includes(MANY[9].id), c.src);
        assert.match(c.lab, /^SIDE C · 2 \/ 4/); assert.strictEqual(c.album, '내 음악 · C면'); assert.strictEqual(c.n, 4);
        if (SHOTS) { await listOpen(); await f.waitForTimeout(200); await home.screenshot({ path: path.join(SHOTS, 'side_list.png') }); }
      });
      await check('at the end of a side the record turns over by itself (the piece\'s flight) and the next side plays from its first song', async () => {
        await listOpen();
        await f.locator('.gy-row[data-k="7"]').tap();
        await until(f, () => __gy.side === 1 && __lp.trackIdx === 3 && __lp.playing && !__lp.busy && !__gy.audio.paused, null, 20000, 'B4 playing');
        await flights();
        await until(f, () => __gy.side === 2 && __lp.trackIdx === 0 && __lp.playing && !__lp.busy && !__gy.audio.paused, null, 20000, 'side C after B4, C1 playing');
        const fl = await flew();
        assert(fl > 5, 'turned over in the piece\'s flight: ' + fl);
        assert((await f.evaluate(() => __gy.audio.src)).includes(MANY[8].id));
      });
      await check('⏮ on a side\'s first song and ⏭ on its last cross to the side before and after', async () => {
        await f.locator('#gyBar .gy-play').tap();
        await until(f, () => !__lp.playing && !__lp.busy, null, 8000, 'paused on C1');
        await f.evaluate(() => document.getElementById('bPrev').click());
        await until(f, () => __gy.side === 1 && __lp.trackIdx === 3 && !__lp.busy, null, 15000, 'B4 after ⏮');
        assert.match(await f.evaluate(() => document.getElementById('lab3s').textContent), /^SIDE B · 4 \/ 4/);
        await f.evaluate(() => document.getElementById('bNext').click());
        await until(f, () => __gy.side === 2 && __lp.trackIdx === 0 && !__lp.busy, null, 15000, 'C1 after ⏭');
        await f.evaluate(() => document.getElementById('bNext').click());
        await until(f, () => __gy.side === 2 && __lp.trackIdx === 1 && !__lp.busy, null, 8000, 'C2: within a side as before');
      });
      await check('out of sight (no frames), a side\'s end turns the record over at once and the next side plays on', async () => {
        await listOpen();
        await f.locator('.gy-row[data-k="3"]').tap();
        await until(f, () => __gy.side === 0 && __lp.trackIdx === 3 && __lp.playing && !__lp.busy && !__gy.audio.paused, null, 20000, 'A4 playing');
        await home.evaluate(() => toPage(0));
        await f.waitForTimeout(300);
        const f0 = await f.evaluate(() => __gy.frames);
        await until(f, () => __gy.side === 1 && __lp.trackIdx === 0 && __lp.playing && !__lp.busy && !__gy.audio.paused && __gy.audio.currentTime > 0.3, null, 12000, 'side B, B1 playing out of sight');
        assert((await f.evaluate(() => __gy.audio.src)).includes(MANY[4].id));
        assert.strictEqual(await f.evaluate(() => __gy.frames), f0, 'no frames all along');
        await home.evaluate(() => toPage(1));
        await until(f, n => __gy.frames > n, f0, 5000, 'frames again');
        assert.match(await f.evaluate(() => document.getElementById('lab3s').textContent), /^SIDE B/);
        await f.locator('#gyBar .gy-play').tap();
        await until(f, () => !__lp.playing && !__lp.busy, null, 8000, 'paused');
        assert.deepStrictEqual(sd.errors, []);
      });
      // 내 음악's sides as mixtapes on the cassette: side s is tape No. s/2+1, face A or B.
      await check('the cassette (its tab): at the end of face A the tape turns over by itself (its own move) and face B plays; at the end of B the next tape comes in, MIX No.2 · A', async () => {
        if (await f.evaluate(() => document.querySelector('#gyBar .gy-list').getAttribute('aria-expanded')) === 'true') await f.locator('#gyBar .gy-list').tap();
        await f.locator('.gy-tabs [data-tab="tape"]').tap();
        await until(f, () => __gy.view === 'tape' && document.querySelectorAll('#gyTape .gy-tkey').length === 5, null, 3000, 'the cassette tab');
        await listOpen();
        await f.locator('.gy-row[data-k="3"]').tap();
        await until(f, () => __gy.side === 0 && __lp.trackIdx === 3 && __lp.playing && !__lp.busy && !__gy.audio.paused, null, 20000, 'A4 on the cassette');
        assert.deepStrictEqual(await f.evaluate(() => [__gyTape.state().tape, __gyTape.state().face, __gyTape.label().head]), [1, 'A', 'MIX No.1 · A']);
        await f.locator('#gyBar .gy-list').tap();
        const a0 = (await f.evaluate(() => __gyTape.anims)).length;
        await until(f, () => __gy.side === 1 && __lp.trackIdx === 0 && __lp.playing && !__lp.busy && !__gy.audio.paused, null, 20000, 'face B after A4');
        let d = await f.evaluate(() => ({ s: __gyTape.state(), anims: __gyTape.anims, head: __gyTape.label().head, np: document.querySelector('.panel .np span:last-child').textContent }));
        assert.deepStrictEqual([d.s.tape, d.s.face, d.head, d.np], [1, 'B', 'MIX No.1 · B', 'No.1 · Side B · 1⅞ ips']);
        assert.deepStrictEqual(d.anims.slice(a0), ['out:flip', 'in:flip'], 'turned over');
        await listOpen();
        await f.locator('.gy-row[data-k="7"]').tap();
        await until(f, () => __gy.side === 1 && __lp.trackIdx === 3 && __lp.playing && !__lp.busy && !__gy.audio.paused, null, 20000, 'B4');
        await f.locator('#gyBar .gy-list').tap();
        const a1 = (await f.evaluate(() => __gyTape.anims)).length;
        await until(f, () => __gy.side === 2 && __lp.trackIdx === 0 && __lp.playing && !__lp.busy && !__gy.audio.paused, null, 20000, 'the next tape after B4');
        d = await f.evaluate(() => ({ s: __gyTape.state(), anims: __gyTape.anims, head: __gyTape.label().head }));
        assert.deepStrictEqual([d.s.tape, d.s.face, d.head], [2, 'A', 'MIX No.2 · A']);
        assert.deepStrictEqual(d.anims.slice(a1), ['out:swap', 'in:swap'], 'the next tape swapped in');
        if (SHOTS) await home.screenshot({ path: path.join(SHOTS, 'tabs_tape.png') });
      });
      await check('the cassette at the end of a face with another after it: ▶ from the bar rewinds this face, as the deck\'s ▶ and the notification\'s do (only a face played to its end turns over)', async () => {
        await listOpen();
        await f.locator('.gy-row[data-k="3"]').tap();
        await until(f, () => __gy.side === 0 && __lp.trackIdx === 3 && __lp.playing && !__lp.busy && !__gy.audio.paused, null, 20000, 'A4');
        await f.locator('#gyBar .gy-list').tap();
        await f.locator('#gyTape .gy-tkey[data-k="ff"]').tap();
        await until(f, () => __gyTape.state().mode === 'end' && __gy.side === 0, null, 10000, 'the end of face A');
        await f.locator('#gyBar .gy-play').tap();
        await until(f, () => __lp.playing && !__lp.busy && !__gy.audio.paused && __gy.audio.currentTime > 0.2, null, 20000, 'playing again');
        const d = await f.evaluate(() => ({ side: __gy.side, k: __lp.trackIdx, face: __gyTape.state().face, tape: __gyTape.state().tape }));
        assert.deepStrictEqual(d, { side: 0, k: 0, face: 'A', tape: 1 }, 'face A from its start: ' + JSON.stringify(d));
      });
      await check('a tape with two faces: its A면/B면 chip turns it over (lifted, turned on its short axis, set down: the hubs rattling, the recording\'s clacks), two taps on the cassette turn it back; the tip said once; the chip small (24 px)', async () => {
        await listOpen();
        await f.locator('.gy-row[data-k="1"]').tap();
        await until(f, () => __gy.side === 0 && __lp.trackIdx === 1 && __lp.playing && !__lp.busy && !__gy.audio.paused, null, 20000, 'A2');
        await f.locator('#gyBar .gy-list').tap();
        const chip = await f.evaluate(() => { const c = document.querySelector('#gyTape .gy-tface'), r = c.getBoundingClientRect(); return { hidden: c.hidden, text: c.textContent, h: Math.round(r.height), w: Math.round(r.width), tip: localStorage.getItem('gy.lp.flipTip') }; });
        assert(!chip.hidden && chip.text === 'A면' && chip.h === 24 && chip.w < 70 && chip.tip === '1', 'the chip and the tip once: ' + JSON.stringify(chip));
        const n0 = (await f.evaluate(() => __gyTape.sound().last)).length, a0 = (await f.evaluate(() => __gyTape.anims)).length;
        await f.evaluate(() => { window._lift = 0; window._rot = 0; window._lu = __gy.onFrame(() => { const p = __gyTape.state().pose; _lift = Math.max(_lift, p.lift); _rot = Math.max(_rot, p.rot); }); });
        await f.locator('#gyTape .gy-tface').tap();
        await until(f, () => __gy.side === 1 && __gyTape.state().face === 'B' && !__gyTape.state().anim && __lp.playing && !__lp.busy, null, 20000, 'face B');
        const d = await f.evaluate(() => { _lu(); return { lift: _lift, rot: _rot, anims: __gyTape.anims, chip: document.querySelector('#gyTape .gy-tface').textContent, lab: __gyTape.label(), last: __gyTape.sound().last.map(x => x.kind) }; });
        assert.deepStrictEqual(d.anims.slice(a0), ['out:flip', 'in:flip']);
        // (up the open door's slope and out over its top: about 65 mm up from where it sat)
        assert(d.lift > 55 && d.lift <= 72 && d.rot > 150, 'out of the door and turned round: ' + JSON.stringify([d.lift, d.rot]));
        assert.deepStrictEqual([d.chip, d.lab.face, d.lab.head], ['B면', 'B', 'MIX No.1 · B']);
        const shots = d.last.slice(n0 - d.last.length < 0 ? n0 : 0);
        assert(['rattle', 'rattle2', 'seat'].every(k => shots.includes(k)), 'the rattles and the set-down: ' + shots);
        const h = await f.locator('#gyTape .gy-thit').boundingBox();
        await home.mouse.click(h.x + h.width / 2, h.y + h.height / 2); await f.waitForTimeout(100); await home.mouse.click(h.x + h.width / 2, h.y + h.height / 2);
        await until(f, () => __gy.side === 0 && __gyTape.state().face === 'A' && !__gyTape.state().anim && !__lp.busy, null, 20000, 'face A again by two taps');
      });
      await check('the cassette out of sight (the launcher\'s next page): nothing drawn, and a face\'s end still turns the tape over at once, playing on; the home screen saying hidden: nothing drawn either', async () => {
        await listOpen();
        await f.locator('.gy-row[data-k="3"]').tap();
        await until(f, () => __gy.side === 0 && __lp.trackIdx === 3 && __lp.playing && !__lp.busy && !__gy.audio.paused, null, 20000, 'A4');
        await f.locator('#gyBar .gy-list').tap();
        await home.evaluate(() => toPage(0));
        await f.waitForTimeout(300);
        const a = await f.evaluate(() => ({ n: __gyTape.draws, fr: __gy.frames, anims: __gyTape.anims.length }));
        await until(f, () => __gy.side === 1 && __lp.trackIdx === 0 && __lp.playing && !__lp.busy && !__gy.audio.paused && __gy.audio.currentTime > 0.3, null, 12000, 'face B out of sight');
        const b = await f.evaluate(() => ({ n: __gyTape.draws, fr: __gy.frames, anims: __gyTape.anims.length, s: __gyTape.state() }));
        assert.deepStrictEqual([b.n, b.fr, b.anims], [a.n, a.fr, a.anims], 'no frames, nothing drawn, no moves (at once)');
        assert.deepStrictEqual([b.s.tape, b.s.face], [1, 'B']);
        await home.evaluate(() => toPage(1));
        await until(f, n => __gyTape.draws > n, b.n, 5000, 'drawn again in sight');
        await home.evaluate(() => tellShown(false));
        await f.waitForTimeout(300);
        const c0 = await f.evaluate(() => ({ n: __gyTape.draws, fr: __gy.frames }));
        await f.waitForTimeout(1200);
        const c1 = await f.evaluate(() => ({ n: __gyTape.draws, fr: __gy.frames }));
        await home.evaluate(() => tellShown(true));
        assert(c1.fr - c0.fr > 20 && c1.n === c0.n, 'frames come, nothing drawn: ' + JSON.stringify([c0, c1]));
        await f.locator('#gyTape .gy-tkey[data-k="stop"]').tap();
        await until(f, () => !__lp.playing && !__lp.busy && __gyTape.state().mode === 'stop', null, 8000, 'stopped');
        assert.deepStrictEqual(sd.errors, []);
      });
    } finally { await sd.ctx.close(); }
  }
  // Alone on the creator's own site (as the app serves it there: the add-on, never a key), where nothing answers 내 음악.
  const alone = await browser.newContext({ viewport: { width: 412, height: 900 }, hasTouch: true, isMobile: true });
  try {
    const page = await alone.newPage(), errs = [], asked = [];
    page.on('pageerror', e => errs.push(e.message));
    const keyless = tune(original, fixes).split('__GY_KEY__').join('');
    await page.route('**/*', route => {
      const u = new URL(route.request().url());
      if (u.pathname.startsWith('/__gyeot/music') || u.pathname.startsWith('/__gyeot/deck')) asked.push(u.pathname);
      if (u.origin === HOST && u.pathname === FIXES.path) return route.fulfill({ body: keyless, contentType: 'text/html; charset=utf-8' });
      const m = ADDON.exec(u.pathname);
      if (u.origin === HOST && m) return route.fulfill({ body: fs.readFileSync(path.join(ASSETS, m[1])), contentType: typeOf(m[1]) });
      return route.fulfill({ status: 404, body: '' });
    });
    await page.goto(SITE_PIECE);
    await check('on the creator\'s site, no key: the bar above the phone\'s dock, the three records\' lists, no 내 음악 (not even asked), no error', async () => {
      await page.waitForSelector('#gyBar');
      await page.waitForTimeout(600);
      const b = await page.evaluate(() => { const r = document.getElementById('gyBar').getBoundingClientRect(); return { bottom: r.bottom, vh: innerHeight }; });
      assert(Math.abs(b.vh - b.bottom - (120 + 26)) <= 1, 'over the dock of the phone\'s own home screen: ' + (b.vh - b.bottom));
      await page.locator('#gyBar .gy-list').tap();
      assert.deepStrictEqual(await page.evaluate(() => [...document.querySelectorAll('.gy-chip')].map(c => c.textContent)), ['Moss & Lantern', 'Tidewater', 'Brass Const.']);
      assert.strictEqual(await page.evaluate(() => document.querySelectorAll('.sleeve').length), 3);
      assert.strictEqual(await page.evaluate(() => getComputedStyle(document.querySelector('.sleeves')).gridTemplateColumns.split(' ').length), 3, 'the crate\'s own three columns');
      assert.strictEqual(await page.evaluate(() => getComputedStyle(document.documentElement).fontSynthesisStyle), 'none', 'Korean never slanted by the browser');
      assert.deepStrictEqual(asked, [], 'nothing of 내 음악 asked without a key');
      assert.deepStrictEqual(errs, []);
    });
    await check('on the creator\'s site the cassette too: 카세트 in the brand row, ▶ plays the record on it, its label the record\'s; still nothing asked', async () => {
      await page.locator('#gyBar .gy-list').tap();
      await page.locator('.gy-tabs [data-tab="tape"]').tap();
      await page.waitForFunction(() => __gy.view === 'tape' && document.querySelectorAll('#gyTape .gy-tkey').length === 5, null, { timeout: 3000 });
      await page.locator('#gyTape .gy-tkey[data-k="play"]').tap();
      await page.waitForFunction(() => __lp.playing && !__lp.busy && __gyTape.state().mode === 'play', null, { timeout: 8000 });
      assert.strictEqual(await page.evaluate(() => __gyTape.label().head), 'LP 녹음 · Moss & Lantern Light');
      assert.deepStrictEqual(asked, []);
      assert.deepStrictEqual(errs, []);
    });
  } finally { await alone.close(); }
  // Locked (a wallpaper on the lock screen): the app says so; the page asks again once it is shown unlocked. And a picker that
  // went away without an answer: its button opens it again.
  {
    const shelfL = { rev: 3, items: ITEMS.slice(), pick: '', locked: true }, callsL = { list: 0, pick: [], media: [], del: [] };
    const o = await open(browser, html, shelfL, callsL, { off: true });
    try {
      await check('opened while locked: no 내 음악 yet; shown unlocked, its list comes', async () => {
        await until(o.frame, () => !!document.getElementById('gyBar'), null, 10000, 'the add-on');
        await o.frame.waitForTimeout(800);
        assert.strictEqual(await o.frame.evaluate(() => document.querySelectorAll('.sleeve').length), 3, 'nothing of the user\'s while locked');
        const asked = callsL.list;
        shelfL.locked = false;
        await o.frame.evaluate(() => dispatchEvent(new Event('focus')));
        await until(o.frame, () => document.querySelectorAll('.sleeve').length === 4 && __lp.ALBUMS[3] && __lp.ALBUMS[3].tracks.length === 2, null, 6000, '내 음악 once unlocked');
        assert(callsL.list > asked, 'asked again');
      });
      await check('the picker gone without an answer: + 파일 추가 opens it again', async () => {
        shelfL.pickNever = true;
        await o.frame.locator('#gyBar .gy-list').tap();
        await o.frame.locator('.gy-chip', { hasText: '내 음악' }).tap();
        await o.frame.locator('.gy-add', { hasText: '+ 파일 추가' }).tap();
        await until(o.frame, () => [...document.querySelectorAll('.gy-add')].some(b => b.textContent === '고르는 중…' && !b.disabled), null, 3000, 'waiting, still pressable');
        await o.frame.locator('.gy-add', { hasText: '고르는 중…' }).tap();
        await until(o.frame, () => true, null, 500);
        await o.frame.waitForTimeout(400);
        assert.deepStrictEqual(callsL.pick, ['files', 'files'], 'asked twice');
        assert.deepStrictEqual(o.errors, []);
      });
    } finally { await o.ctx.close(); }
  }
  await browser.close();
  // The three.js deck, on its own page: drawn at one device pixel per CSS pixel and never stepping down to the CSS deck
  // here (software WebGL), as the phone draws it otherwise.
  const b3 = await chromium.launch({ args: ['--autoplay-policy=user-gesture-required'] });
  try {
    const shelf3 = { rev: 1, items: [], pick: '' }, calls3 = { list: 0, pick: [], media: [], del: [] };
    const { ctx, frame, errors } = await open(b3, html, shelf3, calls3, { test: true, adapt: false, pr: 1 });
    await until(frame, () => !!document.getElementById('gyBar'), null, 20000, 'the add-on');
    await check('the three.js deck draws in place of the CSS deck: walnut, the record, the arm; the CSS deck\'s parts hidden, its buttons still there', async () => {
      await until(frame, () => window.__gyDeck && (__gyDeck.ready || __gyDeck.css), null, 60000, 'the 3D deck');
      const d = await frame.evaluate(() => {
        const deck = document.getElementById('deck'), cv = deck.querySelector('canvas.gy-deck'), r = cv && cv.getBoundingClientRect(), b = deck.getBoundingClientRect();
        const vis = s => getComputedStyle(deck.querySelector(s)).visibility;
        // the plinth's wood (left of the platter), the vinyl (between the label and the edge), the label, the arm rest's post
        const k = b.width / 1000, at = (x, y) => [x * k, y * 780 / 780 * k];
        return { ready: __gyDeck.ready, css: __gyDeck.css, cls: deck.classList.contains('gy3d'), canvas: r && [r.width, r.height], deck: [b.width, b.height],
          plinth: vis('svg.plinth'), slot: vis('.slot'), arm: vis('svg.arm'), button: vis('.startstop'), hit: vis('.hit'),
          px: __gyDeck.probe([at(30, 390), at(200, 390), at(400, 330), at(873, 561), at(940, 700)]), stats: __gyDeck.stats() };
      });
      assert(d.ready && !d.css, 'drawn: ' + d.css);
      assert(d.cls, 'the deck shows the 3D one');
      assert.deepStrictEqual(d.canvas, d.deck, 'one canvas, the deck\'s size');
      assert.deepStrictEqual([d.plinth, d.slot, d.arm], ['hidden', 'hidden', 'hidden'], 'the CSS deck\'s parts hidden');
      assert.deepStrictEqual([d.button, d.hit], ['visible', 'visible'], 'its buttons still there to press');
      const [wood, vinyl, label, , wood2] = d.px, lum = p => 0.2126 * p[0] + 0.7152 * p[1] + 0.0722 * p[2];
      for (const w of [wood, wood2]) assert(w[0] > w[2] + 12 && lum(w) > 25 && lum(w) < 200, 'walnut (warm, lit): ' + w);
      assert(lum(vinyl) < 40, 'the vinyl black: ' + vinyl);
      assert(label[1] > label[0] && label[1] > label[2], 'the green label: ' + label);
      assert(d.px.every(p => p[3] === 255), 'opaque');
      console.log('     ready in ' + d.stats.prep.first + ' ms (pictures ' + d.stats.prep.pictures + ', light ' + (d.stats.prep.pmrem - d.stats.prep.pictures) + ', shaders ' + (d.stats.prep.shaders - d.stats.prep.pmrem) + ', bake ' + d.stats.prep.lastBake + '); ' + d.stats.w + '×' + d.stats.h + ' ×' + d.stats.pr);
    });
    await check('a still deck is not drawn again (one frame stays on the canvas)', async () => {
      const n0 = await frame.evaluate(() => __gyDeck.draws);
      await frame.waitForTimeout(1500);
      const n1 = await frame.evaluate(() => __gyDeck.draws);
      assert.strictEqual(n1, n0, 'frames drawn while nothing moved: ' + (n1 - n0));
    });
    await check('3D, playing: the record turns, the arm is where the piece\'s arm is (within 2 px), at most 30 frames a second', async () => {
      await frame.locator('#recHit').tap();                // the record pressed: it plays
      await until(frame, () => __lp.playing && __lp.omega > 150, null, 20000, 'playing, the platter up to speed');
      const k = await frame.evaluate(() => document.getElementById('deck').getBoundingClientRect().width / 1000);
      // the label's lettering (its arcs at r 73 and 84): the same points on the canvas, a quarter of a turn or so apart
      const ring = [...Array(48)].map((_, i) => { const r = i % 2 ? 73 : 84, a = i / 48 * 6.2832; return [(400 + r * Math.cos(a)) * k, (390 + r * Math.sin(a)) * k]; });
      const p0 = await frame.evaluate(r => ({ px: __gyDeck.probe(r), spin: __lp.spin, n: __gyDeck.draws, t: performance.now() }), ring);
      await until(frame, s0 => { const d = ((__lp.spin - s0) % 360 + 360) % 360; return d > 40 && d < 320; }, p0.spin, 4000, 'the record a little further round');
      const q = await frame.evaluate(r => ({ px: __gyDeck.probe(r), spin: __lp.spin }), ring);
      const moved = p0.px.reduce((s, a, i) => s + Math.abs(a[0] - q.px[i][0]) + Math.abs(a[1] - q.px[i][1]) + Math.abs(a[2] - q.px[i][2]), 0) / ring.length;
      assert(moved > 6, 'the label turned on the canvas (mean change ' + moved.toFixed(1) + ' over ' + (q.spin - p0.spin).toFixed(0) + '°)');
      await frame.waitForTimeout(2000);
      const p1 = await frame.evaluate(() => ({ n: __gyDeck.draws, t: performance.now() }));
      const n = p1.n - p0.n, s = (p1.t - p0.t) / 1000;
      assert(n >= 2, 'drawn while turning: ' + n);
      assert(n <= Math.ceil(s * 30) + 2, 'at most 30 a second: ' + n + ' in ' + s.toFixed(2) + ' s');
      const st = await frame.evaluate(() => __gyDeck.stylus());
      const off = Math.hypot(st.x - st.css.x, st.y - st.css.y);
      assert(off <= 2, 'the stylus ' + off.toFixed(2) + ' px from the piece\'s: ' + JSON.stringify(st));
      const b = await frame.evaluate(() => ({ ms: __gyDeck.bench(6), s: __gyDeck.stats() }));
      console.log('     one frame here (software WebGL): ' + b.ms.toFixed(1) + ' ms, while playing ' + b.s.fps + ' fps; ' + b.s.calls + ' draw calls, ' + b.s.triangles + ' triangles, '
        + b.s.programs + ' programs, ' + b.s.w + '×' + b.s.h + ' ×' + b.s.pr + '; drew ' + n + ' frames in ' + s.toFixed(1) + ' s');
    });
    await check('3D: the lands between the tracks lighter than the grooves beside them; the glare stays where the light is while the record turns under it', async () => {
      const k = await frame.evaluate(() => document.getElementById('deck').getBoundingClientRect().width / 1000);
      const lands = await frame.evaluate(() => __gyDeck._.rings.lands());
      assert.strictEqual(lands.length, 2, 'two lands on a three-track side');
      const pts = (r, n, from = 0, to = 6.2832) => [...Array(n)].map((_, i) => { const a = from + (to - from) * i / n; return [(400 + r * Math.cos(a)) * k, (390 + r * Math.sin(a)) * k]; });
      const lum = p => 0.2126 * p[0] + 0.7152 * p[1] + 0.0722 * p[2], mean = a => a.reduce((s, x) => s + x, 0) / a.length;
      // (the left half of the record: the arm is on the right)
      for (const [o, i] of lands) {
        const mid = (o + i) / 2, at = r => frame.evaluate(p => __gyDeck.probe(p), pts(r, 40, 1.75, 4.55));
        const land = mean((await at(mid)).map(lum)), out = mean((await at(o + 8)).map(lum)), inn = mean((await at(i - 8)).map(lum));
        console.log('     the land at ' + mid.toFixed(0) + ': ' + land.toFixed(1) + ' against the grooves ' + out.toFixed(1) + ' / ' + inn.toFixed(1));
        assert(land > out + 5 && land > inn + 5, 'lighter than the grooves on both sides: ' + [land, out, inn].map(x => x.toFixed(1)));
      }
      const ring = pts(265, 72, 1.75, 4.55), label = [...Array(72)].map((_, i) => { const r = i % 2 ? 73 : 84, a = i / 72 * 6.2832; return [(400 + r * Math.cos(a)) * k, (390 + r * Math.sin(a)) * k]; });
      const s0 = await frame.evaluate(([a, b]) => ({ v: __gyDeck.probe(a), l: __gyDeck.probe(b), spin: __lp.spin }), [ring, label]);
      await until(frame, s => { const d = ((__lp.spin - s) % 360 + 360) % 360; return d > 50 && d < 310; }, s0.spin, 5000, 'the record a little further round');
      const s1 = await frame.evaluate(([a, b]) => ({ v: __gyDeck.probe(a), l: __gyDeck.probe(b) }), [ring, label]);
      const diff = (a, b) => mean(a.map((p, i) => Math.abs(lum(p) - lum(b[i])))), v = s0.v.map(lum);
      const still = diff(s0.v, s1.v), turned = diff(s0.l, s1.l), glare = Math.max(...v) - Math.min(...v);
      console.log('     round the vinyl: the light ' + glare.toFixed(1) + ' from dark to bright, moved ' + still.toFixed(1) + ' as the record turned (its label ' + turned.toFixed(1) + ')');
      assert(glare > 8, 'a glare on the vinyl: ' + glare);
      assert(still < 2 && turned > 3 * still + 4, 'the glare stays, the label turns: ' + still.toFixed(1) + ' / ' + turned.toFixed(1));
    });
    await check('3D: the arm in the hand drawn lifted where the finger has it (its shadow farther); set down, it plays there', async () => {
      const r = await radiusOf(frame, 1, 20), a = await frame.evaluate(r => __lp.angleForRadius(r), r);
      const go = await armTo(frame.page(), frame, a, 600);
      await frame.waitForTimeout(150);
      const d = await frame.evaluate(() => ({ st: __gyDeck.stylus(), lift: __gyDeck._.B.liftG.rotation.z, tilt: __gyDeck._.D.children.find(o => o.material && o.material.uniforms && o.material.uniforms.tilt).material.uniforms.tilt.value }));
      assert(Math.hypot(d.st.x - d.st.css.x, d.st.y - d.st.css.y) <= 2, 'the 3D arm where the piece\'s is: ' + JSON.stringify(d.st));
      assert(Math.abs(d.lift - 1.2 * Math.PI / 180) < 1e-6 && d.tilt > 0.02, 'lifted, its shadow thrown farther: ' + d.lift + ', ' + d.tilt);
      await go();
      await until(frame, () => __lp.playing && !__lp.busy && __lp.trackIdx === 1, null, 10000, 'playing ii.');
      assert(Math.abs(await frame.evaluate(() => __lp.songPos) - 20) < 1.5);
    });
    await check('3D, paused: the platter runs down and the drawing stops', async () => {
      await frame.locator('#gyBar .gy-play').tap();
      await until(frame, () => !__lp.playing && !__lp.busy && __lp.omega === 0 && !__lp.tweening, null, 25000, 'the platter stopped');
      await frame.waitForTimeout(300);
      const a = await frame.evaluate(() => ({ n: __gyDeck.draws, spin: __lp.spin }));
      await frame.waitForTimeout(1500);
      const b = await frame.evaluate(() => ({ n: __gyDeck.draws, spin: __lp.spin }));
      assert.strictEqual(b.spin, a.spin, 'the record stopped');
      assert.strictEqual(b.n, a.n, 'no frames while it stands');
      const st = await frame.evaluate(() => __gyDeck.stylus());
      assert(Math.hypot(st.x - st.css.x, st.y - st.css.y) <= 2, 'the arm back on its rest with the piece\'s: ' + JSON.stringify(st));
    });
    await check('3D, another record: the record flies out and in with the piece\'s own animation, the new label and rings come home', async () => {
      frame.evaluate(() => __lp.changeAlbum(2));               // (as its sleeve in the crate does; the crate is below the fold)
      await until(frame, () => !__gyDeck.state().home, null, 15000, 'the record off the platter');
      const away = await frame.evaluate(() => __gyDeck.state());
      await until(frame, () => __lp.albumIdx === 2 && !__lp.busy && __gyDeck.state().home && __gyDeck.state().label === 'lab2' && !__gyDeck.state().needB, null, 30000, 'the new record home, its label and rings drawn');
      const k = await frame.evaluate(() => document.getElementById('deck').getBoundingClientRect().width / 1000);
      const px = await frame.evaluate(p => __gyDeck.probe(p), [...Array(16)].map((_, i) => [(400 + 30 * Math.cos(i / 16 * 6.2832)) * k, (390 + 30 * Math.sin(i / 16 * 6.2832)) * k]));
      const blue = px.map(p => p[2] - p[0]).sort((a, b) => a - b)[8];
      assert(blue > 6, 'the navy Brass Constellations label (blue over red, the median of 16 points: ' + blue + ')');
      assert.strictEqual(away.home, false);
    });
    await check('3D: the pitch fader\'s slider and the anti-skate mark move in the 3D deck too (drawn again), the CSS deck\'s own copies hidden', async () => {
      const k = await frame.evaluate(() => document.getElementById('deck').getBoundingClientRect().width / 1000);
      const n0 = await frame.evaluate(() => __gyDeck.draws);
      await drag(frame.page(), frame, '.gy-pitch', 0, -42 * k);              // +4 %
      await until(frame, () => __gy.pitch > 3 && Math.abs(__gyDeck._.B.pitch.position.z - (474 - __gy.pitch / 8 * 84)) < 0.01 && __gyDeck.draws > 0, null, 3000, 'the slider up');
      await frame.waitForTimeout(200);
      const d = await frame.evaluate(k => { const z = __gyDeck._.B.pitch.position.z; return { z, n: __gyDeck.draws, art: getComputedStyle(document.querySelector('#deck svg.gy-art')).visibility,
        at: __gyDeck.probe([[952 * k, (z + 6) * k], [952 * k, (474 + 6) * k]]) }; }, k);   // (beside its dark middle line)
      const brass = p => p[0] - p[2] > 30;                                   // (the lamp is far: a dim brass, as baked before)
      assert(d.n > n0, 'drawn again: ' + n0 + ' → ' + d.n);
      assert(brass(d.at[0]), 'brass where the slider is now: ' + d.at[0]);
      assert(!brass(d.at[1]), 'and the slot where it was: ' + d.at[1]);
      assert.strictEqual(d.art, 'hidden', 'the CSS deck\'s moving parts hidden under the 3D one');
      await drag(frame.page(), frame, '.gy-skate', 24, 0);
      await until(frame, () => Math.abs(__gyDeck._.B.skate.rotation.y) > 0.2, null, 3000, 'the anti-skate mark turned');
      await doubleTap(frame.page(), frame, '.gy-pitch');
      await until(frame, () => __gy.pitch === 0 && __gyDeck._.B.pitch.position.z === 474, null, 3000, 'the slider home');
    });
    await check('3D: no script error', async () => assert.deepStrictEqual(errors, []));
    await check('3D given up (as when too slow): the CSS deck back, the context let go, the app told why once', async () => {
      await frame.evaluate(() => __gyDeck.off('test'));
      const d = await frame.evaluate(() => { const deck = document.getElementById('deck');
        return { css: __gyDeck.css, lost: __gyDeck.lost(), canvas: !!deck.querySelector('canvas.gy-deck'), cls: deck.classList.contains('gy3d'), plinth: getComputedStyle(deck.querySelector('svg.plinth')).visibility,
          handles: ['probe', 'bench', '_'].filter(k => k in __gyDeck) }; });
      assert.deepStrictEqual(d, { css: 'test', lost: true, canvas: false, cls: false, plinth: 'visible', handles: [] });
      await frame.waitForTimeout(400);
      assert.deepStrictEqual((calls3.stats || []).filter(q => q.css).map(q => q.css), ['test']);
      const n = await frame.evaluate(() => __gyDeck.draws); await frame.waitForTimeout(800);
      assert.strictEqual(await frame.evaluate(() => __gyDeck.draws), n, 'no more frames');
      assert.deepStrictEqual(errors, []);
    });
    await ctx.close();

    // Opened straight onto the cassette (chosen last time): the 3D turntable never starts (one WebGL context, not two); the
    // cassette is drawn in three.js over its flat picture (tape3d.js): its state, its light (nothing drawn while nothing moves or
    // while paused, the window live in its scissor while the tape moves, at most 30 a second), let go when unseen a while, the
    // flat deck back when it gives up. Eight files on 내 음악: one tape with two faces.
    const EIGHT = [...Array(8)].map((_, i) => { const id = 'cd3400000' + i.toString(16).padStart(3, '0'); FILES[id] = FILES[id] || wav(3, i % 2 ? 'tone' : 'pink', 41 + i);
      return { id, title: '곡 ' + (i + 1), artist: '시험', dur: 3, mime: 'audio/wav', size: FILES[id].length, seek: true, art: false }; });
    const shelf7 = { rev: 1, items: EIGHT.slice(), pick: '' }, calls7 = { list: 0, pick: [], media: [], del: [] };
    const t7 = await open(b3, html, shelf7, calls7, { test: true, adapt: false, pr: 1 }, { tape: { test: true, adapt: false, pr: 1, releaseMs: 1500 },
      init: () => { try { localStorage.setItem('gy.lp.deck', 'tape'); } catch (e) {} } });
    const f7 = t7.frame, deck7 = () => f7.evaluate(() => __gyTapeDeck.state());
    const tap7 = k => f7.locator('#gyTape .gy-tkey[data-k="' + k + '"]').tap();
    /** The canvas's colours at points of the world (mm) or of the page's buttons (their middles). */
    const at7 = pts => f7.evaluate(p => __gyTapeDeck.probe(p.map(q => Array.isArray(q) ? __gyTapeDeck.at(...q) : (r => { const b = document.getElementById('gyTape').getBoundingClientRect(); return [(r.left + r.right) / 2 - b.left + (q.dx || 0), (r.top + r.bottom) / 2 - b.top + (q.dy || 0)]; })(document.querySelector(q.sel).getBoundingClientRect()))), pts);
    const lum = p => 0.2126 * p[0] + 0.7152 * p[1] + 0.0722 * p[2];
    // (the keys' travel in mm by name, the knobs' turns, the dial's pointer)
    const live7 = () => f7.evaluate(() => { const B = __gyTapeDeck._.B; return { keys: Object.fromEntries(B.keys.map(k => [k.userData.k, +(-k.position.y).toFixed(2)])), uR: __gyTapeDeck._.M.pack.map(m => m.userData.shader ? +m.userData.shader.uniforms.uR.value.toFixed(2) : null),
      knobs: ['vol', 'bass'].map(k => +(-B.knobs[k].rotation.z * 180 / Math.PI).toFixed(2)), ptr: B.ptr.position.x, cas: [B.cas.position.x, B.cas.position.y], door: B.doorG.rotation.x * 180 / Math.PI }; });
    // the player's own points (mm, the world): the tape's face (cassette mm, z out of it), a key's top, the dial, the knobs …
    const LY7 = () => f7.evaluate(() => { const L = __gyTape.LAY; return { CA: L.CASAT, BD: L.BODY, TOP: L.TOP, ZF: L.ZF, KY: L.KEYS, DR: L.DOOR, DI: L.DIAL, GR: L.GRILLE, KN: L.KNOBS, HD: L.HANDLE, keys: L.keys.map((k, i) => L.keyX(i)) }; });
    await check('opened onto the cassette (chosen last time): the 3D turntable never starts (no canvas of its own); the cassette is drawn in three.js over its flat picture, its keys and its status still there; a key touched while it is being built is no error', async () => {
      await until(f7, () => !!window.__gyTape && __gy.view === 'tape', null, 20000, 'the cassette');
      // (a finger on a key while three.js builds and bakes the deck: pointer events only, no click, so the tape stays as it is)
      await f7.evaluate(() => { window._built = 0; window._bt = setInterval(() => { const b = document.querySelector('#gyTape .gy-tkey[data-k="ff"]');
        if (!document.querySelector('#gyTape canvas.gy-tape3d') || __gyTapeDeck.ready) { if (__gyTapeDeck.ready) clearInterval(_bt); return; }
        for (const t of ['pointerdown', 'pointerup', 'pointerleave']) b.dispatchEvent(new PointerEvent(t, { bubbles: true })); _built++; }, 15); });
      await until(f7, () => window.__gyTapeDeck && (__gyTapeDeck.ready || __gyTapeDeck.css), null, 120000, 'the 3D cassette');
      const touched = await f7.evaluate(() => { clearInterval(_bt); return _built; });
      assert(touched > 0, 'touched while it was built: ' + touched);
      assert.deepStrictEqual(t7.errors, [], 'no error from a key touched while it was built');
      await f7.waitForTimeout(1500);
      const d = await f7.evaluate(() => {
        const box = document.getElementById('gyTape'), cv = box.querySelector('canvas.gy-tape3d'), r = cv && cv.getBoundingClientRect(), b = box.getBoundingClientRect();
        const cs = s => getComputedStyle(box.querySelector(s));
        return { ready: __gyTapeDeck.ready, css: __gyTapeDeck.css, cls: box.classList.contains('gy3d'), canvas: r && [Math.round(r.width), Math.round(r.height)], box: [Math.round(b.width), Math.round(b.height)],
          canvases: document.querySelectorAll('canvas.gy-tape3d, canvas.gy-deck').length, started: __gyDeck.started, deckCanvas: !!document.querySelector('#deck canvas.gy-deck'), deck: getComputedStyle(document.getElementById('deck')).display,
          hidden: ['.gy-tpic'].map(s => cs(s).visibility), key: [cs('.gy-tkey').visibility, cs('.gy-tkey').pointerEvents], hit: cs('.gy-thit').visibility,
          words: [cs('.gy-tw').visibility, box.querySelector('.gy-tw').textContent], under: cv && cv.previousElementSibling.className, stats: __gyTapeDeck.stats() };
      });
      assert(d.ready && !d.css, 'drawn: ' + d.css);
      assert(d.cls, 'the cassette shows the 3D one');
      assert.deepStrictEqual(d.canvas, d.box, 'one canvas, the box\'s size (the desk and the strip)');
      assert.deepStrictEqual([d.canvases, d.started, d.deckCanvas, d.deck], [1, false, false, 'none'], 'the 3D turntable never started: one WebGL context');
      assert.deepStrictEqual(d.hidden, ['hidden'], 'the flat player hidden under it');
      assert.deepStrictEqual([d.key, d.hit, d.under], [['visible', 'auto'], 'visible', 'gy-tdesk'], 'the keys and the cassette\'s hit box still there to press, over the canvas');
      assert.deepStrictEqual(d.words, ['visible', '정지'], 'the status over the 3D desk');
      // (the parts in their pixels from a three-quarter view, as before 준 asked for the front: its right side, the keys' tops; the
      // front itself is the camera's own check further on. Turned with the page's own camera: frame() is still the one source)
      await f7.evaluate(() => __gyTape.setView({ el: 17, az: 17 }, true));
      await until(f7, () => { const s = __gyTapeDeck.state(); return __gyTape.viewStill() && s.baked === s.view && s.fr.az === 17 && /^window/.test(s.pass); }, null, 60000, 'turned to a three-quarter view, baked there');
      // the warm floor, the body's tan and the door's, the label's cream paper (lighter than the tan), a hub's white nylon and a
      // pack's brown through the window (the face's start: the left pack full), the ▶ key's terracotta, a cream key, the body's
      // right side in the lamp's shade (the box seen from the right: its depth); the radio's own: the handle's tan over the top, the dial's cream paper and its red pointer (at the
      // side's start: the scale's left end), the grille's dark plate, the speaker's bright ring, a knob's dark brown
      const g7 = await LY7(), { CA, BD, TOP, ZF, KY, DR, DI, GR, KN, HD } = g7, tz = CA[2] + 6.15, hz = CA[2] + 1.9;
      const kc = i => [(g7.keys[i][0] + g7.keys[i][1]) / 2 + (g7.keys[i][1] - g7.keys[i][0]) * 0.3, TOP + KY.up, KY.cz + 2];
      const ringR = (GR.ring + GR.cone) / 2 + 1.4;
      const [floor, body, door, paper, hub, pack, play, cream, side, handle, dial, ptr, grille, ring, knob] = await at7([[-80, 0, 70], [-BD.W / 2 + 5, BD.y0 + BD.H / 2, ZF], [DR.cx - DR.w / 2 + 4, DR.cy, ZF - 0.4],
        [CA[0] - 38, CA[1] - 5, tz], [CA[0] - 21.3 + 8.4, CA[1] + 2.5 - 4.2, hz], [CA[0] - 21.3 + 17, CA[1] + 2.5 - 4.3, hz], kc(1), kc(2), [BD.W / 2, BD.y0 + BD.H / 2, 0],
        [0, TOP + HD.h - 1, HD.z + HD.d / 2], [DI.x0 + 30, DI.cy + 1.2, ZF - DI.deep], [DI.x0, DI.cy - (DI.py[0] + DI.py[1]) / 2, ZF - DI.deep + 0.7], [GR.cx + GR.w / 2 - 4, GR.cy + GR.h / 2 - 4, ZF - 2.2],
        [GR.cx + ringR * Math.cos(2.2), GR.cy + ringR * Math.sin(2.2), ZF - 2.2 + 3.55], [KN.vol[0] + KN.r - 0.6, KN.vol[1], ZF + 5]]);
      console.log('     probes: floor ' + floor + ', body ' + body + ', door ' + door + ', paper ' + paper + ', hub ' + hub + ', pack ' + pack + ', ▶ ' + play + ', key ' + cream + ', side ' + side
        + ', handle ' + handle + ', dial ' + dial + ', pointer ' + ptr + ', grille ' + grille + ', ring ' + ring + ', knob ' + knob);
      assert(floor[0] > floor[2] + 15 && lum(floor) > 130, 'the warm floor: ' + floor);
      assert(body[0] > body[2] + 25 && lum(body) > 90 && door[0] > door[2] + 25 && lum(door) > 110, 'the tan body and door: ' + [body, door]);
      assert(paper[0] > paper[2] + 10 && lum(paper) > lum(door) + 10 && lum(paper) > 170, 'the label\'s cream paper, lighter than the tan door: ' + [paper, door]);
      assert(lum(hub) > 150 && Math.abs(hub[0] - hub[2]) < 40, 'a white nylon hub through the window: ' + hub);
      assert(lum(pack) < lum(hub) - 50 && pack[0] > pack[2] + 15, 'the brown pack of tape round it: ' + pack);
      assert(play[0] > play[1] + 40 && play[0] > play[2] + 50 && play[0] > 120, 'the ▶ key terracotta: ' + play);
      assert(lum(cream) > 150 && cream[0] > cream[2] + 8, 'a cream key: ' + cream);
      assert(lum(side) < lum(body) - 40 && side[0] > side[2] + 10, 'the right side in the lamp\'s shade, darker than the face: ' + [side, body]);
      assert(handle[0] > handle[2] + 20 && lum(handle) > 110, 'the tan handle over the top: ' + handle);
      assert(dial[0] > dial[2] + 10 && lum(dial) > 170, 'the dial\'s cream paper: ' + dial);
      assert(ptr[0] > ptr[1] + 60 && ptr[0] > ptr[2] + 60, 'its red pointer at the scale\'s left end: ' + ptr);
      assert(lum(grille) < 75 && grille[0] >= grille[2], 'the grille\'s dark warm plate: ' + grille);
      assert(lum(ring) > lum(grille) + 50, 'the speaker\'s bright ring: ' + ring);
      assert(lum(knob) < 80 && lum(knob) < lum(body) - 40, 'a knob\'s dark brown on the tan face: ' + knob);
      assert([floor, body, door, paper, hub, pack, play, cream, side, handle, dial, ptr, grille, ring, knob].every(p => p[3] === 255), 'opaque');
      // the camera fitted to the page's own table: frame()'s points where the 3D puts them (1 px)
      const fit = await f7.evaluate(() => { const b = document.getElementById('gyTape').getBoundingClientRect(), f = __gyTape.frame(b.width, b.height, __gyTape.camView()), L = __gyTape.LAY, B = L.BODY;
        return [[-B.W / 2, 0, L.ZF], [B.W / 2, L.TOP, -L.ZF], [L.DOOR.cx, L.DOOR.cy, L.ZF], [0, L.TOP + L.HANDLE.h, L.HANDLE.z], [L.KNOBS.bass[0], L.KNOBS.bass[1], L.ZF + L.KNOBS.h]].map(p => { const a = f.P(...p), c = __gyTapeDeck.at(...p); return +Math.hypot(a[0] - c[0], a[1] - c[1]).toFixed(2); }); });
      assert(fit.every(x => x < 1), 'the player where the table has it: ' + fit);
      console.log('     ready in ' + d.stats.prep.first + ' ms (pictures ' + d.stats.prep.pictures + ', shaders ' + (d.stats.prep.shaders - d.stats.prep.pmrem) + ', bake A ' + d.stats.prep.bakeA + ', G ' + d.stats.prep.bakeG + '); '
        + d.stats.w + '×' + d.stats.h + ' ×' + d.stats.pr + '; ' + d.stats.calls + ' draw calls, ' + d.stats.triangles + ' triangles a picture');
      assert.deepStrictEqual(t7.errors, []);
      if (SHOTS) await t7.page.screenshot({ path: path.join(SHOTS, 'tape_3d.png') });
    });
    await check('3D: a still cassette is not drawn again (one picture stays on the canvas); its contact shadow fades out (grey levels in the map an alpha map reads, not a hard-edged band a blur wider)', async () => {
      const n0 = await f7.evaluate(() => __gyTapeDeck.draws);
      await f7.waitForTimeout(1500);
      assert.strictEqual(await f7.evaluate(() => __gyTapeDeck.draws), n0, 'pictures while nothing moved');
      assert.strictEqual((await deck7()).gValid, true, 'the shell round the window and its glass from their bake');
      // (an alpha map reads green: white on clear was 255 wherever the blur reached at all)
      const grades = await f7.evaluate(() => { const B = __gyTapeDeck._.B; return [B.contactM].map(m => { const im = m.alphaMap.image, d = im.getContext('2d').getImageData(0, im.height >> 1, im.width, 1).data, g = new Set();
        for (let i = 0; i < d.length; i += 4) if (d[i + 1] > 10 && d[i + 1] < 245) g.add(d[i + 1]); return g.size; }); });
      assert(grades.every(n => n >= 8), 'the player\'s contact shadow graded (grey levels across the middle row): ' + grades);
    });
    await check('3D, playing: ▶ down (latched), the hubs turning counter-clockwise (at most 25° a picture), the dial\'s pointer at the place, only the window, the keys, the dial and the knobs drawn live in their scissors (the window about a tenth of the canvas), at most 30 pictures a second', async () => {
      await f7.evaluate(() => { __lp.setTrack(1); __lp.setPos(60); __lp.refreshTrackUI(); });
      // (the keys seen in the picture: a point on each key's top near its back edge; latched, ▶ has gone down out of that line
      // of sight, and the tan top behind it shows there instead)
      const g7 = await LY7(), keyPts = [2, 1].map(i => { const [x0, x1] = g7.keys[i]; return [x0 + (x1 - x0) * 0.82, g7.TOP + g7.KY.up, g7.KY.cz - g7.KY.d / 2 + 0.8]; });
      const k0 = await at7(keyPts);
      await tap7('play');
      await until(f7, () => __lp.playing && !__lp.busy && __gyTape.state().mode === 'play', null, 15000, 'playing');
      await f7.waitForTimeout(600);
      const k1 = await at7(keyPts);
      console.log('     the keys\' fronts at rest ' + JSON.stringify(k0) + ', ▶ latched ' + JSON.stringify(k1));
      // (▶'s terracotta gone from that line of sight: the tan top behind it there instead)
      assert((k0[1][0] - k0[1][1]) - (k1[1][0] - k1[1][1]) > 25 && Math.abs(lum(k1[0]) - lum(k0[0])) < 4, 'in the picture ▶ has gone down, ◀◀ has not: ' + JSON.stringify([k0, k1]));
      const a = await f7.evaluate(() => ({ n: __gyTapeDeck.draws, t: performance.now(), l: __gyTape.state().angles.l, live: __gyTapeDeck.stats().passes.live || 0 }));
      const steps = [];
      for (let i = 0; i < 12; i++) { steps.push(await f7.evaluate(() => [__gyTape.state().angles.sl, __gyTape.state().angles.sr])); await f7.waitForTimeout(150); }
      const b = await f7.evaluate(() => ({ n: __gyTapeDeck.draws, t: performance.now(), l: __gyTape.state().angles.l, st: __gyTapeDeck.state(), passes: __gyTapeDeck.stats().passes }));
      const lv = await live7();
      const n = b.n - a.n, s = (b.t - a.t) / 1000, flat = steps.flat();
      console.log('     playing: ' + n + ' pictures in ' + s.toFixed(1) + ' s (' + b.st.pass + ', the window ' + (b.st.share.win * 100).toFixed(1) + ' % of the canvas), the hubs ' + flat.map(x => x.toFixed(1)).slice(0, 6).join(' ') + ' … degrees a picture');
      assert(n >= 2 && n <= Math.ceil(s * 30) + 2, 'drawn while it plays, at most 30 a second: ' + n + ' in ' + s.toFixed(2) + ' s');
      assert(flat.every(x => x >= 0 && x <= 25) && flat.some(x => x > 0.5) && b.l !== a.l, 'counter-clockwise (positive), at most 25°: ' + flat);
      assert(lv.keys.play > 4.3 && lv.keys.play < 4.7 && Object.entries(lv.keys).filter(([k]) => k !== 'play').every(([, x]) => x < 0.05), '▶ latched at 4.5 mm, the others up: ' + JSON.stringify(lv));
      const want = await f7.evaluate(() => __gyTape.LAY.dialX(__gyTape.state().dial));
      assert(Math.abs(lv.ptr - want) < 0.3 && lv.ptr > g7.DI.x0 + 3, 'the pointer at the place (track ii, a minute in): ' + JSON.stringify([lv.ptr, want]));
      assert(/^window/.test(b.st.pass) && b.st.share.win < 0.16 && b.st.share.keys < 0.1 && b.st.share.dial < 0.1 && b.st.share.knobs < 0.08 && b.st.gValid, 'the window, the keys, the dial and the knobs live in their scissors over the bake: ' + JSON.stringify([b.st.pass, b.st.share]));
      assert.strictEqual((b.passes.live || 0) - a.live, 0, 'no picture of the whole scene drawn live while only the tape moves: ' + JSON.stringify(b.passes));
    });
    await check('3D, paused: Ⅱ latched over ▶, and no canvas pictures at all (the LED blinks in the page)', async () => {
      await tap7('pause');
      await until(f7, () => !__lp.playing && !__lp.busy && __gyTape.state().mode === 'pause', null, 15000, 'paused');
      await f7.waitForTimeout(700);
      const a = await f7.evaluate(() => __gyTapeDeck.draws);
      await f7.waitForTimeout(2000);
      const b = await f7.evaluate(() => __gyTapeDeck.draws), lv = await live7();
      assert.strictEqual(b - a, 0, 'no pictures while paused');
      assert(lv.keys.play > 4.3 && lv.keys.pause > 4.3 && lv.keys.rew < 0.05, 'Ⅱ latched over ▶ (4.5 mm each): ' + JSON.stringify(lv.keys));
    });
    await check('3D: a latched key still shows its whole sign: its front\'s picture laid 1:1 on the key (never squeezed onto it), each sign within the 4.5 mm of front a latched key shows', async () => {
      const d = await f7.evaluate(() => {
        const B = __gyTapeDeck._.B, KY = __gyTape.LAY.KEYS, keys = __gyTape.LAY.keys, cv = B.keys[0].material.map.image, AH = cv.height, S = cv.width / keys.length / KY.w;
        const g = cv.getContext('2d').getImageData(0, 0, cv.width, cv.height).data, out = {};
        B.keys.forEach((m, i) => {
          // the front's vertices: their picture rows against their height on the key
          const p = m.geometry.attributes.position, n = m.geometry.attributes.normal, uv = m.geometry.attributes.uv, fr = [];
          for (let j = 0; j < p.count; j++) if (n.getZ(j) > 0.55 && Math.abs(n.getY(j)) < 0.3) fr.push([p.getY(j), (1 - uv.getY(j)) * AH]);
          fr.sort((a, b) => b[0] - a[0]);
          const [top, bot] = [fr[0], fr[fr.length - 1]], slope = (bot[1] - top[1]) / (top[0] - bot[0]), th = top[1] - (KY.up - top[0]) * S;
          // the sign: the picture's rows in the front's part, the key's middle third, unlike the key's own colour
          const col = Math.round((i + 0.5) * cv.width / keys.length), px = (x, y) => { const k = (y * cv.width + x) * 4; return [g[k], g[k + 1], g[k + 2]]; }, base = px(col - Math.round(KY.w * S * 0.42), Math.round(th + 6 * S));
          let last = -1, first = -1;
          for (let y = Math.ceil(th); y < Math.min(AH, th + (KY.up + KY.travel + 3) * S); y++) for (let x = col - Math.round(KY.w * S / 6); x <= col + Math.round(KY.w * S / 6); x++) {
            const c = px(x, y); if (Math.abs(c[0] - base[0]) + Math.abs(c[1] - base[1]) + Math.abs(c[2] - base[2]) > 120) { if (first < 0) first = y; last = y; } }
          out[keys[i]] = { slope: +(slope / S).toFixed(3), sign: [+((first - th) / S).toFixed(2), +((last - th) / S).toFixed(2)] };
        });
        return { out, shows: KY.up - KY.latch };
      });
      const keys = Object.entries(d.out);
      assert(keys.every(([, k]) => Math.abs(k.slope - 1) < 0.02), 'the front\'s picture 1:1 on the key (a mm of picture a mm of key): ' + JSON.stringify(d));
      assert(keys.every(([, k]) => k.sign[0] > 1.1 && k.sign[1] > k.sign[0] + 1.5 && k.sign[1] < d.shows - 0.3), 'each sign within the ' + d.shows + ' mm a latched key shows: ' + JSON.stringify(d));
    });
    await check('3D, winding back from a stop: ◀◀ latched, the hubs turning the other way (clockwise), never more than 25° a picture; at the start it stops', async () => {
      await tap7('stop');
      await until(f7, () => __gyTape.state().mode === 'stop' && !__lp.busy, null, 15000, 'stopped');
      await tap7('rew');
      await until(f7, () => __gyTape.state().mode === 'rew', null, 5000, 'winding back');
      await f7.waitForTimeout(400);
      // the pointer going left with the place, live in its scissor
      const p0 = (await live7()).ptr; await f7.waitForTimeout(300); const p1 = (await live7()).ptr;
      assert(p1 < p0 - 0.5, 'the pointer going left while it winds back: ' + [p0, p1]);
      const steps = [];
      for (let i = 0; i < 10; i++) { steps.push(await f7.evaluate(() => [__gyTape.state().angles.sl, __gyTape.state().angles.sr])); await f7.waitForTimeout(120); }
      const lv = await live7(), flat = steps.flat();
      assert(flat.every(x => x <= 0 && x >= -25) && flat.some(x => x < -1), 'clockwise, at most 25° a picture: ' + flat);
      assert(lv.keys.rew > 4.3 && Object.entries(lv.keys).filter(([k]) => k !== 'rew').every(([, x]) => x < 0.05), '◀◀ latched alone: ' + JSON.stringify(lv.keys));
      // a hub too fast to see: its teeth blurred grey over the spline hole, the hole and the solid ring left as they are
      const sm = await f7.evaluate(() => __gyTapeDeck._.B.smears.map(m => { const t = m.material.map, im = t && t.image, g = im && im.getContext('2d'), a = (x, y) => g.getImageData(x, y, 1, 1).data[3], k = im ? im.width / 2 / 10.9 : 0;
        return { op: +m.material.opacity.toFixed(2), on: m.visible, clear: m.material.transparent, hole: im ? a(im.width >> 1, im.width >> 1) : -1, teeth: im ? a(Math.round(im.width / 2 + 3.85 * k), im.width >> 1) : -1, ring: im ? a(Math.round(im.width / 2 + 7 * k), im.width >> 1) : -1 }; }));
      assert(sm.every(x => x.on && x.op > 0.3 && x.clear), 'both hubs blurred while winding, see-through: ' + JSON.stringify(sm));
      assert(sm.every(x => x.hole === 0 && x.ring === 0 && x.teeth > 200), 'only the teeth band blurred (the hole stays dark, the ring the hub\'s own): ' + JSON.stringify(sm));
      await until(f7, () => __gyTape.state().mode === 'stop' && __lp.albumPos() < 0.05, null, 20000, 'rewound');
    });
    await check('3D, ■ on a stopped tape: the door drawn live swinging down (24°) with the tape tipping out in it; shut, the window over the bake again', async () => {
      await tap7('stop');
      await until(f7, () => __gyTape.state().door === 'open', null, 5000, 'let go');
      // (a whole picture drawn live takes most of a second in software WebGL here: waited for until it has caught up)
      await until(f7, () => __gyTapeDeck._.B.doorG.rotation.x * 180 / Math.PI > 20, null, 15000, 'drawn open');
      const open = await f7.evaluate(() => ({ st: __gyTapeDeck.state(), lean: __gyTapeDeck._.B.doorG.rotation.x * 180 / Math.PI, tip: __gyTapeDeck._.B.carrier.rotation.x * 180 / Math.PI, passes: Object.assign({}, __gyTapeDeck.stats().passes) }));
      await f7.evaluate(() => { __gy.kit.closeSheet(); });
      await until(f7, () => __gyTape.state().door === 'shut', null, 5000, 'set back');
      await f7.waitForTimeout(900);
      const shut = await f7.evaluate(() => ({ st: __gyTapeDeck.state(), lean: __gyTapeDeck._.B.doorG.rotation.x, snd: __gyTape.sound().last.map(x => x.kind) }));
      assert(open.lean > 20 && open.lean < 26.5 && Math.abs(open.tip - open.lean) < 0.01 && open.passes.live > 0 && open.st.pass === 'live', 'open, drawn live: ' + JSON.stringify([open.lean, open.tip, open.st.pass, open.passes]));
      assert(shut.lean === 0 && /^window/.test(shut.st.pass) && shut.st.gValid, 'set back, the bake again: ' + JSON.stringify([shut.lean, shut.st.pass]));
      assert(shut.snd.includes('seat'), 'set back with a clack (the list closed without a pick)');
    });
    await check('3D, another record: the cassette swaps (up, out to the left, the new one in from the right, set down), drawn live while it moves, then baked again with the new one\'s label', async () => {
      await until(f7, () => __gy.kit.framing() && __gyTape.state().door === 'shut' && !__gyTape.state().anim, null, 10000, 'frames coming, the cassette home');
      const b0 = await f7.evaluate(() => __gyTapeDeck.bakes);
      await f7.evaluate(() => { const B = __gyTapeDeck._.B; window._sx = [0, 0, 0]; window._su = __gy.onFrame(() => { const x = B.cas.position.x; _sx[0] = Math.min(_sx[0], x); _sx[1] = Math.max(_sx[1], x); _sx[2] = Math.max(_sx[2], B.cas.position.y); }); });
      f7.evaluate(() => __lp.changeAlbum(2)).catch(() => {});   // (not waited for: the cassette is watched while it swaps)
      await until(f7, () => __lp.albumIdx === 2 && !__lp.busy && __gyTapeDeck.state().label === 'rec2' && /^window/.test(__gyTapeDeck.state().pass), null, 30000, 'the new tape home, its label baked');
      const d = await f7.evaluate(() => { _su(); return { anims: __gyTape.anims, bakes: __gyTapeDeck.bakes, sx: _sx }; });
      // (its own move, unless the frames came too far apart for one: then at once, as out of sight)
      assert(d.anims.slice(-2).includes('out:swap') || (d.sx[0] === 0 && d.sx[1] === 0), 'the cassette\'s own move: ' + d.anims.slice(-2) + ' ' + d.sx);
      assert(d.bakes > b0, 'baked again with the new label: ' + b0 + ' → ' + d.bakes);
      // (software WebGL draws a whole live picture in most of a second, so the frames are too few to catch the whole move:
      // the 3D cassette's place for the move's own numbers, from tape.js's casPose, checked as poses)
      const at = await f7.evaluate(() => { const B = __gyTapeDeck._.B, out = [];
        for (const [ph, u] of [['out:swap', 1], ['in:swap', 0], ['in:swap', 0.3]]) { __gyTapeDeck.pose({ pose: __gyTape.casPose(ph, u) }); out.push([+B.cas.position.x.toFixed(1), +B.cas.position.y.toFixed(1), __gyTapeDeck.state().pass]); }
        __gyTapeDeck.pose(null); return out; });
      const rest = await f7.evaluate(() => __gyTapeDeck._.B.casRest.y);
      assert(at[0][0] < -140 && at[1][0] > 140 && at[1][1] > rest + 5 && at[2][0] > 0 && at[0][2] === 'live', 'out to the left, in from the right, lowered into the door, drawn live: ' + JSON.stringify([at, rest]));

    });
    await check('3D, a tape turning over (its chip): out of the open door, turned round on its upright axis, drawn live, back in on face B with B\'s label baked and the packs mirrored (the full one now on the left)', async () => {
      await f7.evaluate(() => __lp.changeAlbum(3));
      await until(f7, () => __lp.albumIdx === 3 && !__lp.busy && __gyTape.state().faces === 2 && !__gyTape.state().anim && /^mix/.test(__gyTapeDeck.state().label) && __gyTapeDeck.state().gValid, null, 30000, '내 음악, tape 1, baked');
      await until(f7, () => __gy.kit.framing(), null, 10000, 'frames coming again after the bake');
      await f7.locator('#gyTape .gy-tface').tap();
      await until(f7, () => __gyTape.state().face === 'B' && !__gyTape.state().anim && !__lp.busy && __gyTapeDeck.state().face === 'B' && /^window/.test(__gyTapeDeck.state().pass), null, 30000, 'face B home');
      await f7.waitForTimeout(300);
      const d = await f7.evaluate(() => ({ st: __gyTapeDeck.state(), lab: __gyTape.label().head })), lv = await live7();
      assert.deepStrictEqual([d.st.face, d.st.gValid, d.lab], ['B', true, 'MIX No.1 · B']);
      // (inner −21.3 is on the right with face B up: there the take-up of B, empty; the full supply now on the left)
      assert(lv.uR[0] < 12 && lv.uR[1] > 24, 'the packs mirrored: ' + JSON.stringify(lv.uR));
      // (software WebGL draws a whole live picture in most of a second: the turn's own numbers checked as poses, as for the swap)
      // (where the tape's middle is in the world, against where it sits at rest)
      const at = await f7.evaluate(() => { const B = __gyTapeDeck._.B, T = __gyTapeDeck._.THREE, out = [], w = () => B.inner.getWorldPosition(new T.Vector3());
        __gyTapeDeck.pose({ pose: __gyTape.casPose('', 0) }); const rest = w();
        for (const [ph, u] of [['out:flip', 0.5], ['out:flip', 1], ['in:flip', 1]]) {
          __gyTapeDeck.pose({ pose: __gyTape.casPose(ph, u), face: ph.startsWith('in') ? 'B' : 'A' });
          const low = new T.Box3().setFromObject(B.inner, true).min.y, p = w();
          out.push({ rot: Math.round(B.inner.rotation.y * 180 / Math.PI), up: +(p.y - rest.y).toFixed(1), toward: +(p.z - rest.z).toFixed(1), low: +low.toFixed(1), pass: __gyTapeDeck.state().pass,
            sh: B.key.shadow.mapSize.x + '/' + B.key.shadow.radius });
        }
        __gyTapeDeck.pose(null); return out; });
      assert(at[1].rot === 90 && at[1].up > 55 && at[1].low > -0.5 && at[1].pass === 'live', 'edge-on mid-turn, out of the door, drawn live: ' + JSON.stringify(at));
      // (live, the lamp's map is 1024: its blur is 2 of its texels, the 4 of the still picture's 2048, the same width in mm)
      assert(at.every(x => x.sh === '1024/2'), 'the moving picture\'s shadows as soft as a still one\'s (map / blur in texels): ' + JSON.stringify(at.map(x => x.sh)));
      assert(at.every(x => x.low > -0.5) && at[0].toward > 20 && at[1].toward > 60, 'never into the floor, brought toward you: ' + JSON.stringify(at));
      assert.strictEqual(at[2].rot, 180, 'face B up at the end');
      // (the whole of every move, 41 poses each: a 2 mm net over the tape's six faces, in the world, never inside the door (its
      // plate and its pane: x across its middle, y up from its hinge, z out of its face, its back DOOR.t in) nor inside the
      // body other than the well behind the door's opening)
      const hits = await f7.evaluate(() => {
        const D = __gyTapeDeck._, B = D.B, T = D.THREE, L = __gyTape.LAY, C = L.CAS, DR = L.DOOR, BD = L.BODY, CA = L.CASAT, ZF = L.ZF;
        const g = (a, b, n) => Array.from({ length: n + 1 }, (_, i) => a + (b - a) * i / n), X = g(-C.W / 2, C.W / 2, 50), Y = g(-C.H / 2, C.H / 2, 32), Z = g(-C.T / 2, C.T / 2, 6), pts = [];
        for (const x of X) for (const y of Y) for (const z of [-C.T / 2, C.T / 2]) pts.push([x, y, z]);
        for (const x of X) for (const z of Z) for (const y of [-C.H / 2, C.H / 2]) pts.push([x, y, z]);
        for (const y of Y) for (const z of Z) for (const x of [-C.W / 2, C.W / 2]) pts.push([x, y, z]);
        const well = { x0: DR.cx - DR.w / 2 - DR.gap, x1: DR.cx + DR.w / 2 + DR.gap, y0: DR.cy - DR.h / 2 - DR.gap, y1: DR.cy + DR.h / 2 + DR.gap, z0: CA[2] - C.T / 2 - 1.6 };
        const v = new T.Vector3(), inv = new T.Matrix4(), s0 = D.sample(performance.now()), out = [], e = 0.2;
        for (const ph of ['out:flip', 'in:flip', 'out:swap', 'in:swap']) for (let i = 0; i <= 40; i++) {
          const u = i / 40, s = Object.assign({}, s0, { p: Object.assign({}, s0.p, __gyTape.casPose(ph, u)), inFlip: ph === 'in:flip', face: ph === 'in:flip' ? 'B' : 'A' });
          D.pose(s); B.player.updateMatrixWorld(true); inv.copy(B.doorG.matrixWorld).invert();
          let door = 0, body = 0;
          for (const q of pts) {
            v.set(q[0], q[1], q[2]).applyMatrix4(B.inner.matrixWorld);
            const inBody = Math.abs(v.x) < BD.W / 2 - e && v.y > BD.y0 + e && v.y < L.TOP - e && Math.abs(v.z) < ZF - e;
            const inWell = v.x > well.x0 && v.x < well.x1 && v.y > well.y0 && v.y < well.y1 && v.z > well.z0 - e;
            if (inBody && !inWell) body++;
            v.applyMatrix4(inv);
            if (Math.abs(v.x) < DR.w / 2 - e && v.y > e && v.y < DR.h - e && v.z > -DR.t + e && v.z < -e) door++;
          }
          if (door || body) out.push([ph, u, door, body]);
        }
        __gyTapeDeck.pose(null);
        return out;
      });
      assert.deepStrictEqual(hits, [], 'the tape through nothing: up the open door\'s slope behind its frame, out over its top, turned clear of the face and the door ([move, u, points in the door, points in the body])');
      assert.strictEqual(await f7.evaluate(() => { const sh = __gyTapeDeck._.B.key.shadow; return sh.mapSize.x + '/' + sh.radius; }), '2048/4', 'home again: the 2048 map, its blur 4 texels');
      await f7.evaluate(() => __lp.changeAlbum(0));
      await until(f7, () => __lp.albumIdx === 0 && !__lp.busy && !__gyTape.state().anim, null, 30000, 'a record again');
    });
    await check('3D unseen (the turntable chosen): nothing drawn; a while after, everything let go (its canvas, the context); the cassette again: made again, the same size, drawing', async () => {
      const s0 = await deck7();
      await f7.evaluate(() => __gy.useDeck('lp'));
      await f7.waitForTimeout(600);
      const n0 = await f7.evaluate(() => __gyTapeDeck.draws);
      await until(f7, () => !document.querySelector('#gyTape canvas.gy-tape3d') && __gyTapeDeck.lost && __gyTapeDeck.lost(), null, 8000, 'let go (releaseMs 1500 here)');
      const g = await f7.evaluate(() => ({ n: __gyTapeDeck.draws, s: __gyTapeDeck.stats(), cls: document.getElementById('gyTape').classList.contains('gy3d'), ready: __gyTapeDeck.ready }));
      assert.strictEqual(g.n, n0, 'nothing drawn while unseen');
      assert.deepStrictEqual([g.s.releases, g.cls, g.ready], [1, false, false]);
      await f7.evaluate(() => __gy.useDeck('tape'));
      await until(f7, () => __gyTapeDeck.ready && document.querySelector('#gyTape canvas.gy-tape3d'), null, 120000, 'made again');
      const s1 = await deck7();
      assert.deepStrictEqual(s1.size, s0.size, 'the same size');
      await tap7('play');
      await until(f7, () => __lp.playing && !__lp.busy, null, 15000, 'playing');
      const a = await f7.evaluate(() => __gyTapeDeck.draws); await f7.waitForTimeout(800);
      assert(await f7.evaluate(() => __gyTapeDeck.draws) > a, 'drawing');
      await tap7('stop');
      await until(f7, () => __gyTape.state().mode === 'stop' && !__lp.busy, null, 15000, 'stopped');
    });
    await check('3D cassette: no script error', async () => assert.deepStrictEqual(t7.errors, []));
    await check('3D cassette given up (as when too slow): the flat deck back (its cassette and its keys\' caps drawn again), the context let go, the app told why once (d=tape)', async () => {
      await f7.evaluate(() => __gy.useDeck('tape'));
      await f7.evaluate(() => __gyTapeDeck.off('test'));
      const d = await f7.evaluate(() => { const box = document.getElementById('gyTape');
        return { css: __gyTapeDeck.css, lost: __gyTapeDeck.lost(), canvas: !!box.querySelector('canvas.gy-tape3d'), cls: box.classList.contains('gy3d'), cas: getComputedStyle(box.querySelector('.gy-tpic')).visibility,
          keys: box.querySelectorAll('.gy-tk').length, handles: ['probe', 'bench', 'pose', '_'].filter(k => k in __gyTapeDeck) }; });
      assert.deepStrictEqual(d, { css: 'test', lost: true, canvas: false, cls: false, cas: 'visible', keys: 6, handles: [] });
      await f7.waitForTimeout(400);
      assert.deepStrictEqual((calls7.stats || []).filter(q => q.d === 'tape' && q.css).map(q => q.css), ['test']);
      const n = await f7.evaluate(() => __gyTapeDeck.draws); await f7.waitForTimeout(800);
      assert.strictEqual(await f7.evaluate(() => __gyTapeDeck.draws), n, 'no more pictures');
      assert.deepStrictEqual(t7.errors, []);
    });
    await t7.ctx.close();

    // The cassette chosen, in the launcher's pages, at a phone's 3 device pixels per CSS pixel (counted without drawing:
    // software WebGL here draws far fewer than 30 a second, so a slow draw cannot hide a missing limit).
    const shelf8 = { rev: 1, items: [], pick: '' }, calls8 = { list: 0, pick: [], media: [], del: [] };
    const t8 = await open(b3, html, shelf8, calls8, { test: true, adapt: false, pr: 1 }, { pages: true, dsf: 3, tape: { test: true, adapt: false, noRender: true, releaseMs: 2500 },
      init: () => { try { localStorage.setItem('gy.lp.deck', 'tape'); } catch (e) {} } });
    await check('the cassette on the page next to the one shown: nothing of its 3D made (three.js and kit3d.js not even read); a wind still runs to its end there', async () => {
      await until(t8.frame, () => !!window.__gyTape && __gy.view === 'tape', null, 20000, 'the cassette');
      await t8.frame.waitForTimeout(1500);
      const f0 = await t8.frame.evaluate(() => __gy.frames);
      await t8.frame.evaluate(() => { __lp.setTrack(1); __lp.setPos(20); __lp.refreshTrackUI(); return __gyTape.press('rew'); });
      await t8.frame.waitForTimeout(1500);
      const d = await t8.frame.evaluate(() => ({ frames: __gy.frames, started: __gyTapeDeck.started, canvas: !!document.querySelector('canvas.gy-tape3d, canvas.gy-deck'),
        read: performance.getEntriesByType('resource').filter(e => /three\.module|kit3d/.test(e.name)).length }));
      assert.deepStrictEqual(d, { frames: f0, started: false, canvas: false, read: 0 });
      await until(t8.frame, () => __gyTape.state().mode === 'stop' && __lp.albumPos() < 0.05, null, 15000, 'rewound out of sight (the add-on\'s timer)');
    });
    await check('shown, the 3D cassette begins (at most 2 device pixels per CSS pixel), at most 30 pictures a second while the tape plays; said out of sight (the wallpaper\'s board), or on the next page, nothing drawn', async () => {
      await t8.page.evaluate(() => toPage(1));
      await until(t8.frame, () => window.__gyTapeDeck && (__gyTapeDeck.ready || __gyTapeDeck.css), null, 90000, 'the 3D cassette once seen');
      const st = await t8.frame.evaluate(() => ({ s: __gyTapeDeck.stats(), w: document.getElementById('gyTape').getBoundingClientRect().width, dpr: devicePixelRatio }));
      assert.deepStrictEqual([st.s.css, st.dpr, st.s.pr], [null, 3, 2]);
      assert(Math.abs(st.s.w - Math.round(st.w * 2)) <= 1, 'the canvas at 2×: ' + st.s.w + ' for ' + st.w);
      await t8.frame.locator('#gyTape .gy-tkey[data-k="play"]').tap();
      await until(t8.frame, () => __lp.playing && !__lp.busy, null, 15000, 'playing');
      const a = await t8.frame.evaluate(() => ({ n: __gyTapeDeck.draws, f: __gy.frames, t: performance.now() }));
      await t8.frame.waitForTimeout(3000);
      const b = await t8.frame.evaluate(() => ({ n: __gyTapeDeck.draws, f: __gy.frames, t: performance.now() }));
      const s = (b.t - a.t) / 1000, n = b.n - a.n, f = b.f - a.f;
      console.log('     in ' + s.toFixed(2) + ' s: ' + f + ' frames of the piece, ' + n + ' pictures of the cassette');
      assert(f > s * 40, 'the piece\'s frames come faster than 30 a second here (' + f + ')');
      assert(n <= Math.ceil(s * 30) + 2 && n >= s * 20, 'at most 30 a second, and it draws: ' + n + ' in ' + s.toFixed(2) + ' s');
      await t8.page.evaluate(() => tellShown(false));
      await t8.frame.waitForTimeout(300);
      const h0 = await t8.frame.evaluate(() => ({ n: __gyTapeDeck.draws, f: __gy.frames }));
      await t8.frame.waitForTimeout(1200);
      const h1 = await t8.frame.evaluate(() => ({ n: __gyTapeDeck.draws, f: __gy.frames }));
      assert(h1.f - h0.f > 20 && h1.n === h0.n, 'frames come, nothing drawn: ' + JSON.stringify([h0, h1]));
      await t8.page.evaluate(() => tellShown(true));
      await t8.frame.waitForTimeout(600);
      assert(await t8.frame.evaluate(() => __gyTapeDeck.draws) > h1.n, 'drawn again once in sight');
      await t8.page.evaluate(() => toPage(0));
      await t8.frame.waitForTimeout(400);
      const p0 = await t8.frame.evaluate(() => __gyTapeDeck.draws); await t8.frame.waitForTimeout(1200);
      assert.strictEqual(await t8.frame.evaluate(() => __gyTapeDeck.draws), p0, 'nothing drawn on the next page');
      assert.deepStrictEqual(t8.errors, []);
    });
    await check('the 3D cassette let go on the launcher\'s next page too, where no frames come at all (its canvas, its context; releaseMs 2500 here); shown again, made again', async () => {
      const f0 = await t8.frame.evaluate(() => __gy.frames);
      await until(t8.frame, () => !document.querySelector('#gyTape canvas.gy-tape3d') && __gyTapeDeck.lost && __gyTapeDeck.lost(), null, 9000, 'let go out of sight');
      const d = await t8.frame.evaluate(f0 => ({ frames: __gy.frames - f0, hidden: document.hidden, releases: __gyTapeDeck.stats().releases, ready: __gyTapeDeck.ready }), f0);
      assert.deepStrictEqual([d.frames, d.hidden, d.releases, d.ready], [0, false, 1, false], 'no frames, the page not hidden, let go once: ' + JSON.stringify(d));
      await t8.page.evaluate(() => toPage(1));
      await until(t8.frame, () => __gyTapeDeck.ready && !!document.querySelector('#gyTape canvas.gy-tape3d'), null, 90000, 'made again once seen');
      assert.deepStrictEqual(t8.errors, []);
    });
    await t8.ctx.close();

    // The 3D cassette's own steps down when slow (on, as on a phone), counted without drawing: a paused tape draws nothing (its
    // LED blinks in the page), so a pause is never taken for frames too far apart (adaptEvery: looked at every 6).
    const shelf9 = { rev: 1, items: [], pick: '' }, calls9 = { list: 0, pick: [], media: [], del: [] };
    const t9 = await open(b3, html, shelf9, calls9, { test: true, adapt: false, pr: 1 }, { dsf: 3, tape: { test: true, noRender: true, adaptEvery: 6 },
      init: () => { try { localStorage.setItem('gy.lp.deck', 'tape'); } catch (e) {} } });
    await check('3D cassette paused a while (its LED blinking in the page): no pictures, and not taken for a slow phone: the same pixels, still drawn in 3D, nothing told the app', async () => {
      await until(t9.frame, () => !!window.__gyTape && __gy.view === 'tape' && window.__gyTapeDeck && (__gyTapeDeck.ready || __gyTapeDeck.css), null, 120000, 'the 3D cassette');
      await t9.frame.locator('#gyTape .gy-tkey[data-k="play"]').tap();
      await until(t9.frame, () => __lp.playing && !__lp.busy, null, 15000, 'playing');
      await t9.frame.locator('#gyTape .gy-tkey[data-k="pause"]').tap();
      await until(t9.frame, () => __gyTape.state().mode === 'pause' && !__lp.busy, null, 15000, 'paused');
      await t9.frame.waitForTimeout(500);
      const a = await t9.frame.evaluate(() => ({ s: __gyTapeDeck.stats(), n: __gyTapeDeck.draws }));
      await t9.frame.waitForTimeout(6500);
      const b = await t9.frame.evaluate(() => ({ s: __gyTapeDeck.stats(), n: __gyTapeDeck.draws, css: __gyTapeDeck.css }));
      assert.strictEqual(b.n - a.n, 0, 'nothing drawn while paused');
      assert.deepStrictEqual([b.css, b.s.pr, b.s.w], [null, a.s.pr, a.s.w], 'the same pixels, still 3D: ' + JSON.stringify([a.s.pr, b.s.pr, b.css]));
      assert.deepStrictEqual((calls9.stats || []).filter(q => q.d === 'tape' && q.css), [], 'nothing told the app');
      assert.deepStrictEqual(t9.errors, []);
    });
    await t9.ctx.close();

    // The camera (준: "카세트는 디폴트는 정면으로 보게 해줘", "내가 카메라 뷰는 조작가능하게"): the 3D player straight from the front
    // at first; a finger on it turns it round (one finger), two pinch, two taps or 정면 set it back; its keys pressed from any
    // angle; kept for next time; around it and on the strip the page scrolls as before.
    const shelf10 = { rev: 1, items: [], pick: '' }, calls10 = { list: 0, pick: [], media: [], del: [] };
    const t10 = await open(b3, html, shelf10, calls10, { test: true, adapt: false, pr: 1 }, { tape: { test: true, adapt: false, pr: 1 },
      init: () => { try { localStorage.setItem('gy.lp.deck', 'tape'); } catch (e) {} } });
    let f10 = t10.frame;
    const ready10 = () => until(f10, () => !!window.__gyTape && __gy.view === 'tape' && window.__gyTapeDeck && (__gyTapeDeck.ready || __gyTapeDeck.css), null, 120000, 'the 3D cassette');
    /** Come to rest where it was turned, and baked there (the camera still, its picture the window over a new bake). */
    const rested10 = (what = 'at rest, baked') => until(f10, () => { const s = __gyTapeDeck.state(); return __gyTape.viewStill() && s.baked === s.view && !s.orbit && /^window/.test(s.pass); }, null, 60000, what);
    const view10 = () => f10.evaluate(() => Object.assign(__gyTape.view, { fr: __gyTapeDeck.state ? __gyTapeDeck.state().fr : null, kept: localStorage.getItem('gy.lp.tapeView'), chip: !document.querySelector('#gyTape .gy-tfront').hidden }));
    /** A point of the player (mm, the world) on the page (CSS px of the top page, the frame filling it). */
    const page10 = p => f10.evaluate(p => { const b = document.getElementById('gyTape').getBoundingClientRect(), a = __gyTapeDeck.at(...p); return [b.left + a[0], b.top + a[1]]; }, p);
    /** A drag with the mouse from (x, y) by dx, dy in n steps, a frame between them. */
    const drag10 = async (x, y, dx, dy, n = 10) => { await t10.page.mouse.move(x, y); await t10.page.mouse.down(); for (let i = 1; i <= n; i++) { await t10.page.mouse.move(x + dx * i / n, y + dy * i / n); await f10.waitForTimeout(30); } await t10.page.mouse.up(); };
    await check('the 3D cassette at first straight from the front (no turn, a few degrees over the face\'s middle): its left and right edges as far from the middle, the same picture either side of it (no right side in view); no 정면 chip', async () => {
      await ready10();
      await rested10();
      const v = await view10();
      assert.deepStrictEqual([v.front, v.aim.az, v.fr.az, v.chip, v.kept], [true, 0, 0, false, null], 'the front: ' + JSON.stringify(v));
      assert(v.fr.el > 0 && v.fr.el <= 6, 'a few degrees over the face\'s middle (the keys still read as keys): ' + v.fr.el);
      const r = await f10.evaluate(() => {
        const L = __gyTape.LAY, B = L.BODY, ZF = L.ZF, w = document.getElementById('gyTape').getBoundingClientRect().width, ys = [B.y0 + B.H / 2, L.TOP - 15];
        const geo = ys.map(y => { const a = __gyTapeDeck.at(-B.W / 2, y, ZF), c = __gyTapeDeck.at(B.W / 2, y, ZF); return [w / 2 - a[0], c[0] - w / 2, a[1] - c[1]]; });
        const pts = []; for (const y of ys) for (const x of [-(B.W / 2 + 5), B.W / 2 + 5]) pts.push(__gyTapeDeck.at(x, y, ZF));
        return { geo, px: __gyTapeDeck.probe(pts).map(p => 0.2126 * p[0] + 0.7152 * p[1] + 0.0722 * p[2]), w };
      });
      console.log('     the front: the face\'s edges ' + r.geo.map(g => g.map(x => x.toFixed(1)).join('/')).join(', ') + ' px from the middle; just outside them ' + r.px.map(x => x.toFixed(0)).join(' '));
      assert(r.geo.every(([a, c, dy]) => Math.abs(a - c) < 1.5 && Math.abs(dy) < 0.5 && a > r.w * 0.4), 'the face\'s left and right edges as far from the middle, level: ' + JSON.stringify(r.geo));
      assert(Math.abs(r.px[0] - r.px[1]) < 15 && Math.abs(r.px[2] - r.px[3]) < 15, 'the same either side just outside the face (no side of the box in view on the right): ' + r.px.map(x => x.toFixed(0)));
      // (the player itself takes the finger, around it the page: its outline's box)
      const o = await f10.evaluate(() => { const q = document.querySelector('#gyTape .gy-torbit'), r = q.getBoundingClientRect(), b = document.getElementById('gyTape').getBoundingClientRect(), d = document.querySelector('#gyTape .gy-tdesk').getBoundingClientRect();
        return { ta: getComputedStyle(q).touchAction, shown: getComputedStyle(q).display, inside: r.left >= b.left - 0.5 && r.right <= b.right + 0.5 && r.top >= b.top - 0.5, below: d.bottom - r.bottom, strip: getComputedStyle(document.querySelector('#gyTape .gy-tstrip')).touchAction, desk: getComputedStyle(document.querySelector('#gyTape .gy-tdesk')).touchAction }; });
      assert.deepStrictEqual([o.ta, o.shown, o.inside, o.strip, o.desk], ['none', 'block', true, 'auto', 'auto'], 'the player takes the finger, the floor and the strip leave it to the page: ' + JSON.stringify(o));
      if (SHOTS) await t10.page.screenshot({ path: path.join(SHOTS, 'tape_front.png') });
    });
    await check('a finger dragged on the player turns it round (left: its right side comes round; down: its top into view), drawn live at most 30 a second while it moves, nothing once still, baked where it rests; 정면 shown; kept for next time', async () => {
      const [x, y] = await page10([72.5, 64.5, 34]);       // (the grille's middle)
      const n0 = await f10.evaluate(() => ({ n: __gyTapeDeck.draws, t: performance.now() }));
      await drag10(x, y, -80, 40);
      const n1 = await f10.evaluate(() => ({ n: __gyTapeDeck.draws, t: performance.now(), live: __gyTapeDeck.stats().passes.live || 0 }));
      await rested10('turned, at rest, baked');
      const v = await view10(), s = (n1.t - n0.t) / 1000;
      console.log('     dragged 80 px left, 40 down: turned to ' + v.aim.az.toFixed(1) + '° round, ' + v.aim.el.toFixed(1) + '° up; ' + (n1.n - n0.n) + ' pictures in ' + s.toFixed(2) + ' s of the drag');
      assert(v.aim.az > 30 && v.aim.az <= 60 && v.aim.el > 15 && v.aim.el <= 45 && Math.abs(v.fr.az - v.aim.az) < 0.01 && Math.abs(v.fr.el - v.aim.el) < 0.01, 'turned, the 3D camera there: ' + JSON.stringify(v));
      assert(n1.n - n0.n >= 1 && n1.n - n0.n <= Math.ceil(s * 30) + 2 && n1.live > 0, 'drawn live while it turned, at most 30 a second: ' + (n1.n - n0.n) + ' in ' + s.toFixed(2) + ' s');
      const k = JSON.parse(v.kept || 'null');
      assert(v.chip && k && Math.abs(k.az - v.aim.az) < 0.05 && Math.abs(k.el - v.aim.el) < 0.05, '정면 shown, the view kept: ' + JSON.stringify([v.chip, v.kept]));
      const a = await f10.evaluate(() => __gyTapeDeck.draws); await f10.waitForTimeout(1500);
      assert.strictEqual(await f10.evaluate(() => __gyTapeDeck.draws), a, 'nothing drawn once still');
      // (the side the drag brought round: the right one, out to the right of the face's edge; the top seen from over it)
      const side = await f10.evaluate(() => { const L = __gyTape.LAY, B = L.BODY, p = __gyTapeDeck.at(B.W / 2, B.y0 + B.H / 2, 0), q = __gyTapeDeck.at(B.W / 2, B.y0 + B.H / 2, L.ZF), r = __gyTapeDeck.at(0, L.TOP, 0), u = __gyTapeDeck.at(0, L.TOP, L.ZF); return { right: p[0] - q[0], top: u[1] - r[1] }; });
      assert(side.right > 10 && side.top > 5, 'its right side and its top in view: ' + JSON.stringify(side));
      // a pinch: nearer, never so near that any of it leaves the box
      await f10.evaluate(() => __gyTape.setView(Object.assign({}, __gyTape.view.aim, { zoom: 9 }), true));
      const z = await f10.evaluate(() => { const b = document.getElementById('gyTape').getBoundingClientRect(), f = __gyTape.frame(b.width, b.height, __gyTape.camView()); return { zoom: __gyTape.view.aim.zoom, box: f.box, w: b.width, h: b.width * 0.68 }; });
      assert(z.zoom <= 1.3 && z.box[0] >= -0.5 && z.box[2] <= z.w + 0.5 && z.box[1] >= -0.5 && z.box[3] <= z.h + 0.5, 'nearer at most a little, the whole player in the box: ' + JSON.stringify(z));
      await f10.evaluate(() => __gyTape.setView(Object.assign({}, __gyTape.view.aim, { zoom: 1 }), true));
      await rested10();
    });
    await check('from any view the still picture (the bake with the window and the keys live in their scissors) is the whole scene drawn live: the door\'s frame over the well and the tape, the handle over the top\'s print; the backdrop the same while it turns (no jump as the finger starts or lets go)', async () => {
      // (seen from steeply over it, the window's scissor drew the dark well and the tape over the door's frame, and the keys'
      // the top's print over the handle's foot: parts drawn alone in a box, nothing in front of them; and the empty room over
      // the floor, seen from the front, was the bake's clear colour through the tone curve at rest, the plain one while turning)
      const out = [];
      for (const v of [{ el: 42, az: 10 }, { el: 30, az: -45 }, { el: 45, az: 60 }, null]) {
        await f10.evaluate(v => __gyTape.setView(v, true), v);
        await until(f10, v => Math.abs(__gyTapeDeck.state().fr.el - (v ? v.el : __gyTape.LAY.FRONT.el)) < 0.01, v, 60000, 'the 3D camera there');
        await rested10();
        const r = await f10.evaluate(() => {
          const st = __gyTapeDeck.state(), [W, H] = st.css, pts = [];
          for (const k of ['win', 'keys']) { const [x, y, w, h] = st.scissor[k]; for (let px = x + 1; px < x + w - 1; px += 2) for (let py = H - y - h + 1; py < H - y - 1; py += 2) pts.push([px, py]); }
          const bg = [[4, 4], [W - 4, 4], [W / 2, 4]];
          const lum = p => 0.2126 * p[0] + 0.7152 * p[1] + 0.0722 * p[2];
          const still = __gyTapeDeck.probe(pts.concat(bg));
          __gyTapeDeck.pose({ pose: { x: 0.0001 } });
          const live = __gyTapeDeck.probe(pts.concat(bg)), pass = __gyTapeDeck.state().pass;
          __gyTapeDeck.pose(null);
          // (a patch apart, not an edge: the bake's edges are smoothed at twice the size, the live picture's are not, so a line a
          // pixel wide may differ; a point apart with its neighbours right, below and across is a part drawn where it is hidden)
          const apart = new Set(); for (let i = 0; i < pts.length; i++) if (Math.abs(lum(still[i]) - lum(live[i])) > 45) apart.add(pts[i].join());
          let off = 0; for (const k of apart) { const [x, y] = k.split(',').map(Number); if (apart.has((x + 2) + ',' + y) && apart.has(x + ',' + (y + 2)) && apart.has((x + 2) + ',' + (y + 2))) off++; }
          const b = bg.map((_, j) => +Math.abs(lum(still[pts.length + j]) - lum(live[pts.length + j])).toFixed(1));
          return { off, edge: apart.size, n: pts.length, bg: b, pass };
        });
        out.push(Object.assign({ v: v ? v.el + '/' + v.az : 'front' }, r));
      }
      console.log('     still vs live: ' + out.map(o => o.v + ' ' + o.off + ' patches (' + o.edge + ' points) of ' + o.n + ' apart, backdrop ' + o.bg.join('/')).join('; '));
      assert(out.every(o => o.pass === 'live'), 'drawn live for the comparison: ' + JSON.stringify(out));
      assert(out.every(o => o.off <= 2), 'the still picture the whole scene\'s in the window\'s and the keys\' boxes: ' + JSON.stringify(out));
      assert(out.every(o => o.bg.every(d => d < 4)), 'the backdrop the same still and turning: ' + JSON.stringify(out));
      await rested10('the front, baked');
    });
    await check('turned, a tap on ▶ where the picture shows it plays (the keys\' hit boxes follow the camera); a drag that begins on a key turns the player and presses nothing', async () => {
      const g = await f10.evaluate(() => { const L = __gyTape.LAY, [x0, x1] = L.keyX(1), b = document.getElementById('gyTape').getBoundingClientRect(), a = __gyTapeDeck.at((x0 + x1) / 2, L.TOP + L.KEYS.up - 1, L.KEYS.cz + L.KEYS.d / 2 - 1);
        const hit = document.querySelector('#gyTape .gy-tkey[data-k="play"]').getBoundingClientRect(), at = [b.left + a[0], b.top + a[1]];
        return { at, inside: at[0] >= hit.left && at[0] <= hit.right && at[1] >= hit.top && at[1] <= hit.bottom, under: document.elementFromPoint(at[0], at[1]).dataset.k }; });
      assert.deepStrictEqual([g.inside, g.under], [true, 'play'], '▶\'s hit box where the turned picture shows ▶: ' + JSON.stringify(g));
      const a0 = (await view10()).aim;
      const st = await f10.evaluate(() => __gyTape.state().mode);
      await drag10(g.at[0], g.at[1], 50, 0);
      await f10.waitForTimeout(500);
      const a1 = (await view10()).aim;
      assert(a1.az < a0.az - 10 && await f10.evaluate(() => __gyTape.state().mode) === st && !await f10.evaluate(() => __lp.playing), 'turned, nothing pressed: ' + JSON.stringify([a0, a1]));
      await rested10();
      const g2 = await f10.evaluate(() => { const L = __gyTape.LAY, [x0, x1] = L.keyX(1), b = document.getElementById('gyTape').getBoundingClientRect(), a = __gyTapeDeck.at((x0 + x1) / 2, L.TOP + L.KEYS.up - 1, L.KEYS.cz + L.KEYS.d / 2 - 1); return [b.left + a[0], b.top + a[1]]; });
      await t10.page.touchscreen.tap(g2[0], g2[1]);
      await until(f10, () => __lp.playing && !__lp.busy && __gyTape.state().mode === 'play', null, 15000, 'playing from the turned ▶');
      await f10.evaluate(() => __gyTape.press('stop'));
      await until(f10, () => __gyTape.state().mode === 'stop' && !__lp.busy, null, 15000, 'stopped');
    });
    await check('kept for next time: the page opened again, the 3D cassette from where it was turned (and the flat one still from the front under it)', async () => {
      const before = (await view10()).aim;
      await t10.page.reload();
      f10 = t10.page.frames().find(f => f.url().startsWith(PIECE));
      await f10.waitForLoadState('load');
      await ready10();
      await rested10('made again, at the kept view');
      const v = await view10();
      assert(Math.abs(v.aim.az - before.az) < 0.05 && Math.abs(v.aim.el - before.el) < 0.05 && Math.abs(v.fr.az - before.az) < 0.05 && v.chip, 'the kept view: ' + JSON.stringify([before, v]));
    });
    await check('two taps on the player (not on a key) spring it back to the front, the kept view forgotten; 정면 does the same; the flat cassette never turns', async () => {
      const [x, y] = await page10([72.5, 64.5, 34]);
      await t10.page.touchscreen.tap(x, y); await f10.waitForTimeout(120); await t10.page.touchscreen.tap(x, y);
      // (on its spring: in between at first, the front within a second)
      await f10.waitForTimeout(60);
      const mid = (await view10()).cam;
      // (the spring steps with the frames: software WebGL here draws a whole picture in most of a second, a phone 30 a second)
      await until(f10, () => __gyTape.view.front && __gyTape.viewStill(), null, 60000, 'back to the front');
      await rested10('the front, baked');
      const v = await view10();
      assert(Math.abs(mid.az) > 1, 'sprung back, not jumped: ' + JSON.stringify(mid));
      assert.deepStrictEqual([v.front, v.fr.az, v.kept, v.chip], [true, 0, null, false], 'the front, nothing kept: ' + JSON.stringify(v));
      await f10.evaluate(() => __gyTape.setView({ el: 20, az: -30 }, true));
      await rested10();
      await until(f10, () => !document.querySelector('#gyTape .gy-tfront').hidden, null, 5000, '정면 shown when turned');
      await f10.locator('#gyTape .gy-tfront').tap();
      await until(f10, () => __gyTape.view.front && __gyTape.viewStill(), null, 60000, 'back to the front by 정면');
      assert.deepStrictEqual([(await view10()).kept, (await view10()).chip], [null, false]);
      // the flat player (the 3D one given up): a drag on it does nothing
      await f10.evaluate(() => __gyTape.setView({ el: 20, az: -30 }, true));
      await f10.evaluate(() => __gyTapeDeck.off('test'));
      const before = (await view10()).aim, [x2, y2] = await f10.evaluate(() => { const r = document.querySelector('#gyTape .gy-tdesk').getBoundingClientRect(); return [r.left + r.width * 0.75, r.top + r.height * 0.5]; });
      await drag10(x2, y2, -80, 30);
      const after = await view10();
      assert.deepStrictEqual([after.aim, after.shown.az, after.chip], [before, 0, false], 'the flat one: front, nothing turned by a drag, no chip: ' + JSON.stringify(after));
    });
    await check('the page still scrolls under a finger dragged up on the strip or the floor beside the player; on the player the same drag tilts it and the page stays', async () => {
      await f10.evaluate(() => { __gyTape.setView(null, true); window.scrollTo(0, 0); });
      // (the 3D player again)
      await t10.page.reload(); f10 = t10.page.frames().find(f => f.url().startsWith(PIECE)); await f10.waitForLoadState('load');
      await ready10(); await rested10();
      const cdp = await t10.ctx.newCDPSession(t10.page);
      // (a finger as the phone's touch screen sends it, through the browser's own scrolling: up 160 px in 12 moves, then held
      // still a moment so it lets go without a fling: a fling still running would take the next finger as its stop)
      const scrollAt = async (x, y) => { await f10.evaluate(() => window.scrollTo(0, 0)); await f10.waitForTimeout(300);
        await cdp.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [{ x, y }] });
        for (let i = 1; i <= 12; i++) { await cdp.send('Input.dispatchTouchEvent', { type: 'touchMove', touchPoints: [{ x, y: y - 160 * i / 12 }] }); await f10.waitForTimeout(16); }
        for (let i = 0; i < 6; i++) { await cdp.send('Input.dispatchTouchEvent', { type: 'touchMove', touchPoints: [{ x, y: y - 160 }] }); await f10.waitForTimeout(25); }
        await cdp.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] }); await f10.waitForTimeout(700);
        return f10.evaluate(() => ({ y: window.scrollY, el: __gyTape.view.aim.el })); };
      // (the floor under the player, between its feet: the launcher's own edges take a finger at the screen's sides)
      const pts = await f10.evaluate(() => { const r = s => document.querySelector('#gyTape ' + s).getBoundingClientRect(), st = r('.gy-tstrip'), o = r('.gy-torbit'), d = r('.gy-tdesk');
        return { strip: [st.left + st.width * 0.5, st.top + 8], floor: [d.left + d.width / 2, (o.bottom + d.bottom) / 2], player: [o.left + o.width * 0.8, o.top + o.height * 0.5], room: document.scrollingElement.scrollHeight - innerHeight }; });
      assert(pts.room > 100, 'a page long enough to scroll: ' + pts.room);
      const strip = await scrollAt(...pts.strip), floor = await scrollAt(...pts.floor), on = await scrollAt(...pts.player);
      console.log('     dragged up 160 px: on the strip the page went ' + strip.y + ' px, beside the player ' + floor.y + ' px, on the player ' + on.y + ' px (tilted to ' + on.el.toFixed(1) + '°)');
      const under = await f10.evaluate(p => { const e = document.elementFromPoint(...p); return e && e.className + ':' + getComputedStyle(e).touchAction; }, pts.floor);
      assert(strip.y > 40 && floor.y > 40, 'the page scrolled from the strip and from beside the player: ' + JSON.stringify([strip, floor, pts, under]));
      assert(on.y < 5 && on.el < 0.5, 'on the player: tilted (dragged up: from lower), the page where it was: ' + JSON.stringify(on));
      await f10.evaluate(() => { __gyTape.setView(null, true); window.scrollTo(0, 0); });
      assert.deepStrictEqual(t10.errors, []);
    });
    await t10.ctx.close();

    // The unfolded Fold: the 3D deck in its tab, as large as fits; hidden with another tab, nothing drawn or baked for it.
    const shelf6 = { rev: 1, items: [], pick: '' }, calls6 = { list: 0, pick: [], media: [], del: [] };
    const t3 = await open(b3, html, shelf6, calls6, { test: true, adapt: false, pr: 1 }, { viewport: { width: 780, height: 820 } });
    await until(t3.frame, () => !!document.getElementById('gyBar'), null, 20000, 'the add-on');
    await check('3D in its tab (780×820): drawn as large as the deck; hidden with another tab it draws and bakes nothing; shown again, the same size, drawing', async () => {
      await until(t3.frame, () => window.__gyDeck && (__gyDeck.ready || __gyDeck.css), null, 90000, 'the 3D deck');
      const s0 = await t3.frame.evaluate(() => ({ s: __gyDeck.stats(), w: document.getElementById('deck').getBoundingClientRect().width, tab: __gy.tab }));
      assert.strictEqual(s0.s.css, null); assert.strictEqual(s0.tab, 'deck');
      assert(Math.abs(s0.s.w - Math.round(s0.w)) <= 1 && s0.w > 700, 'the canvas the deck\'s size: ' + s0.s.w + ' for ' + s0.w);
      if (SHOTS) await t3.page.screenshot({ path: path.join(SHOTS, 'tabs_deck_3d.png') });
      await t3.frame.locator('#gyBar .gy-play').tap();
      await until(t3.frame, () => __lp.playing && __lp.omega > 150, null, 20000, 'playing, the platter up to speed');
      const a0 = await t3.frame.evaluate(() => __gyDeck.draws); await t3.frame.waitForTimeout(800);
      assert(await t3.frame.evaluate(() => __gyDeck.draws) > a0, 'drawing while the record turns');
      await t3.frame.locator('.gy-tabs [data-tab="amp"]').tap();
      await t3.frame.waitForTimeout(500);
      const h0 = await t3.frame.evaluate(() => __gyDeck.draws); await t3.frame.waitForTimeout(1500);
      const h1 = await t3.frame.evaluate(() => ({ n: __gyDeck.draws, s: __gyDeck.stats(), playing: __lp.playing }));
      assert.strictEqual(h1.n - h0, 0, 'nothing drawn while its tab is hidden (the record still playing: ' + h1.playing + ')');
      assert.deepStrictEqual([h1.s.w, h1.s.resized], [s0.s.w, 0], 'no size of 0 and no bake for a hidden deck');
      await t3.frame.locator('.gy-tabs [data-tab="deck"]').tap();
      await t3.frame.waitForTimeout(900);
      const b1 = await t3.frame.evaluate(() => ({ n: __gyDeck.draws, s: __gyDeck.stats() }));
      assert(b1.n > h1.n, 'drawn again once shown: ' + h1.n + ' → ' + b1.n);
      assert.deepStrictEqual([b1.s.w, b1.s.resized, b1.s.css], [s0.s.w, 0, null], 'the same size, nothing baked again');
      await t3.frame.locator('#gyBar .gy-play').tap();
      assert.deepStrictEqual(t3.errors, []);
    });
    await t3.ctx.close();

    // At most 30 frames a second, counted without drawing (software WebGL here draws far fewer, so a slow draw cannot hide a
    // missing limit), at a phone's 3 device pixels per CSS pixel: drawn at 2. Then the steps down when slow, to the CSS deck.
    const shelf4 = { rev: 1, items: [], pick: '' }, calls4 = { list: 0, pick: [], media: [], del: [] };
    const q = await open(b3, html, shelf4, calls4, { test: true, adapt: false, noRender: true }, { dsf: 3 });
    await until(q.frame, () => !!document.getElementById('gyBar'), null, 20000, 'the add-on');
    await check('3D at most 30 frames a second while the record turns, at most 2 device pixels per CSS pixel', async () => {
      await until(q.frame, () => window.__gyDeck && (__gyDeck.ready || __gyDeck.css), null, 90000, 'the 3D deck');
      const st = await q.frame.evaluate(() => ({ s: __gyDeck.stats(), w: document.getElementById('deck').getBoundingClientRect().width, dpr: devicePixelRatio }));
      assert.strictEqual(st.dpr, 3);
      assert.strictEqual(st.s.pr, 2, 'pixel ratio ' + st.s.pr);
      assert(Math.abs(st.s.w - Math.round(st.w * 2)) <= 1, 'the canvas at 2×: ' + st.s.w + ' for ' + st.w);
      await q.frame.locator('#recHit').tap();
      await until(q.frame, () => __lp.playing && __lp.omega > 150, null, 20000, 'playing, the platter up to speed');
      const a = await q.frame.evaluate(() => ({ n: __gyDeck.draws, f: __gy.frames, t: performance.now() }));
      await q.frame.waitForTimeout(3000);
      const b = await q.frame.evaluate(() => ({ n: __gyDeck.draws, f: __gy.frames, t: performance.now() }));
      const s = (b.t - a.t) / 1000, n = b.n - a.n, f = b.f - a.f;
      console.log('     in ' + s.toFixed(2) + ' s: ' + f + ' frames of the piece, ' + n + ' drawn');
      assert(f > s * 40, 'the piece\'s frames come faster than 30 a second here (' + f + '), so the limit is what holds the deck');
      assert(n <= Math.ceil(s * 30) + 2, 'at most 30 a second: ' + n + ' in ' + s.toFixed(2) + ' s');
      assert(n >= s * 20, 'and it does draw while turning: ' + n);
    });
    await check('3D too slow: fewer pixels (2 → 1.6 → 1.3), then the CSS deck and the context let go', async () => {
      const seen = [];
      await q.frame.evaluate(() => { __gyDeck.opt.slow = [0, 0]; __gyDeck.opt.adapt = true; });
      for (let i = 0; i < 400; i++) {
        const st = await q.frame.evaluate(() => ({ pr: __gyDeck.stats().pr, css: __gyDeck.css }));
        if (seen[seen.length - 1] !== st.pr) seen.push(st.pr);
        if (st.css) break;
        await q.frame.waitForTimeout(100);
      }
      const d = await q.frame.evaluate(() => ({ css: __gyDeck.css, lost: __gyDeck.lost && __gyDeck.lost(), canvas: !!document.querySelector('#deck canvas.gy-deck'), cls: document.getElementById('deck').classList.contains('gy3d') }));
      assert.deepStrictEqual(seen, [2, 1.6, 1.3], 'the steps: ' + seen);
      assert.match(String(d.css), /^slow \d+ms$/);
      assert.deepStrictEqual([d.lost, d.canvas, d.cls], [true, false, false]);
      await q.frame.waitForTimeout(300);
      assert.deepStrictEqual((calls4.stats || []).filter(x => x.css).map(x => x.css.replace(/\d+/, 'N')), ['slow Nms'], 'the app told why');
      assert.deepStrictEqual(q.errors, []);
    });
    await q.ctx.close();

    // Out of sight in the launcher (the page next to the one shown): the piece gets no frames, though its page is not hidden.
    const shelf5 = { rev: 2, items: ITEMS.slice(), pick: '' }, calls5 = { list: 0, pick: [], media: [], del: [] };
    const w = await open(b3, html, shelf5, calls5, { test: true, adapt: false, pr: 1 }, { pages: true });
    const lp = w.frame, home = w.page;
    await check('the page next to the one shown: no frames, and nothing of the 3D deck made (three.js not even read)', async () => {
      await until(lp, () => !!document.getElementById('gyBar') && document.querySelector('.sleeve[data-album="3"]'), null, 20000, 'the add-on');
      // (a few frames come as it loads, before the browser sees it is out of sight; then none)
      await lp.waitForTimeout(1500);
      const f0 = await lp.evaluate(() => __gy.frames);
      await lp.waitForTimeout(1500);
      const d = await lp.evaluate(() => ({ frames: __gy.frames, started: __gyDeck.started, canvas: !!document.querySelector('#deck canvas'), hidden: document.hidden,
        three: performance.getEntriesByType('resource').some(e => /three\.module/.test(e.name)) }));
      console.log('     frames as it loaded out of sight: ' + f0);
      assert.deepStrictEqual(d, { frames: f0, started: false, canvas: false, hidden: false, three: false });
    });
    await check('shown, the deck begins; out of sight again, it draws nothing', async () => {
      await home.evaluate(() => toPage(1));
      await until(lp, () => window.__gyDeck && (__gyDeck.ready || __gyDeck.css), null, 90000, 'the 3D deck once seen');
      assert.strictEqual(await lp.evaluate(() => __gyDeck.css), null);
      await lp.locator('#gyBar .gy-list').tap();
      await lp.locator('.gy-chip', { hasText: '내 음악' }).tap();
      await lp.locator('.gy-row', { hasText: '분홍 소리 시험' }).tap();
      await until(lp, () => __lp.albumIdx === 3 && __lp.playing && !__lp.busy && !__gy.audio.paused && __gy.audio.currentTime > 0.2, null, 20000, 'A1 playing');
      await home.evaluate(() => toPage(0));
      await lp.waitForTimeout(400);
      const a = await lp.evaluate(() => ({ n: __gyDeck.draws, f: __gy.frames }));
      await lp.waitForTimeout(1500);
      const b = await lp.evaluate(() => ({ n: __gyDeck.draws, f: __gy.frames }));
      assert.deepStrictEqual([b.f - a.f, b.n - a.n], [0, 0], 'frames and draws out of sight');
    });
    await check('out of sight, a file\'s end starts the next one, and after the last the side ends', async () => {
      await until(lp, () => __lp.trackIdx === 1 && !__gy.audio.paused && /0f1e2d3c4b5a/.test(__gy.audio.src) && __gy.audio.currentTime > 0.3, null, 12000, 'A2 after A1, out of sight');
      assert.strictEqual(await lp.evaluate(() => document.querySelector('#gyBar .gy-t').textContent), 'A Quiet Tone');
      await until(lp, () => !__lp.playing && __lp.runout && __gy.audio.ended, null, 12000, 'the side ended after A2');
      const f = await lp.evaluate(() => __gy.frames); await lp.waitForTimeout(300);
      assert.strictEqual(await lp.evaluate(() => __gy.frames), f, 'still no frames');
    });
    // 준: "Lp가 다른창 열면 재생이 끊겨": another app opened or the screen off, the LP plays on behind them, with the app's media
    // notification (LpMedia, LpService); its 일시 정지 · 재생 · 끄기 reach the page; paused, the notification goes.
    await check('hidden (another app, the screen off), a file plays on, the app told so (its media notification up) and the home screen too (퍼레 hears music); the notification\'s pause, play and stop reach the page; paused, the app told to drop it', async () => {
      await home.evaluate(() => { toPage(1); heard.length = 0; });
      await until(lp, () => !__lp.busy && !__lp.runout, null, 20000, 'the arm home');
      await lp.locator('#gyBar .gy-play').tap();
      await until(lp, () => __lp.playing && !__lp.busy && !__gy.audio.paused, null, 15000, 'playing');
      calls5.state = [];
      await lp.evaluate(() => { Object.defineProperty(document, 'hidden', { configurable: true, get: () => true }); document.dispatchEvent(new Event('visibilitychange')); });
      const t0 = await lp.evaluate(() => __gy.audio.currentTime);
      await lp.waitForTimeout(1200);
      const h = await lp.evaluate(() => ({ paused: __gy.audio.paused, playing: __lp.playing, t: __gy.audio.currentTime }));
      assert.deepStrictEqual([h.paused, h.playing], [false, true], 'still playing hidden');
      assert(h.t - t0 > 0.8, 'its clock goes on: ' + (h.t - t0).toFixed(2) + ' s');
      const told = calls5.state.filter(x => x.hidden === '1');
      assert(told.length >= 1 && told.every(x => x.playing === '1'), 'the app told it plays out of sight: ' + JSON.stringify(calls5.state));
      assert.match(told[0].album, /^내 음악/); assert(told[0].title.length > 0, 'with its title');
      // 일시 정지 on the notification: the app's answer to the page's next word (every 2 s while it plays)
      calls5.cmd = ['pause'];
      await until(lp, () => !__lp.playing && !__lp.busy && __gy.audio.paused, null, 8000, 'paused from the notification');
      await lp.waitForTimeout(300);
      assert.strictEqual(calls5.state[calls5.state.length - 1].playing, '0', 'the app told it stopped (nothing left running)');
      // 재생: through the home screen around it (LpMedia.js → launcher.lp → {gyeot: 'lp'}), at once
      await home.evaluate(() => { const f = document.querySelector('iframe'); f.contentWindow.postMessage({ gyeot: 'lp', cmd: 'play' }, new URL(f.src).origin); });
      await until(lp, () => __lp.playing && !__lp.busy && !__gy.audio.paused, null, 8000, 'played from the notification');
      await lp.waitForTimeout(300);
      assert.strictEqual(calls5.state[calls5.state.length - 1].playing, '1', 'the app told it plays again');
      // 끄기: paused, the arm to its rest, the motor off
      await home.evaluate(() => { const f = document.querySelector('iframe'); f.contentWindow.postMessage({ gyeot: 'lp', cmd: 'stop' }, new URL(f.src).origin); });
      await until(lp, () => !__lp.playing && !__lp.busy && !__lp.motorOn && __gy.audio.paused, null, 10000, 'stopped from the notification');
      await lp.evaluate(() => { delete document.hidden; document.dispatchEvent(new Event('visibilitychange')); });
      await lp.waitForTimeout(800);
      assert.strictEqual(await lp.evaluate(() => __gy.audio.paused), true, 'not by itself when shown again');
      const said = await home.evaluate(() => heard.map(x => x.on));
      assert.deepStrictEqual(said, [true, false, true, false], 'the home screen heard it play and stop: ' + JSON.stringify(await home.evaluate(() => heard)));
      assert(await home.evaluate(() => heard[0].title.length > 0), 'with its title');
      await lp.locator('#gyBar .gy-play').tap();
      await until(lp, () => __lp.playing && !__gy.audio.paused, null, 15000, 'a tap plays it');
      assert.deepStrictEqual(w.errors, []);
    });
    await check('out of sight (no frames come), a record plays on (the synthesizer): its clock with the time, its notes set ahead (none late), and at a track\'s end the next track', async () => {
      await lp.locator('#gyBar .gy-play').tap();
      await until(lp, () => !__lp.playing && !__lp.busy, null, 8000, 'paused');
      await lp.evaluate(() => __lp.changeAlbum(0));
      await until(lp, () => __lp.albumIdx === 0 && !__lp.busy, null, 15000, 'the first record');
      // its first track 4 s before its end; every note's start heard (late: asked for a time already gone)
      await lp.evaluate(() => {
        __lp.setTrack(0); __lp.setPos(__lp.trackDur(__lp.ALBUMS[0], __lp.ALBUMS[0].tracks[0]) - 4); __lp.refreshTrackUI();
        const P = AudioScheduledSourceNode.prototype, start = P.start; window.__notes = 0; window.__late = [];
        P.start = function (when, ...r) { if (when > 0 && this.context.state === 'running') { __notes++; const d = when - this.context.currentTime; if (d < -0.03) __late.push(+d.toFixed(3)); } return start.call(this, when, ...r); };
      });
      await lp.locator('#gyBar .gy-play').tap();
      await until(lp, () => __lp.playing && !__lp.busy, null, 15000, 'the record playing');
      await home.evaluate(() => toPage(0));
      await lp.waitForTimeout(600);
      const a = await lp.evaluate(() => ({ f: __gy.frames, n: __notes, k: __lp.trackIdx, t: performance.now() }));
      // (the track's last bars, the 2.4 s between the tracks, then the next one's)
      await until(lp, () => __lp.trackIdx === 1 && __lp.songPos > 0, null, 12000, 'the next track out of sight');
      const m = await lp.evaluate(() => ({ n: __notes, pos: __lp.songPos }));
      await lp.waitForTimeout(4000);
      const b = await lp.evaluate(() => ({ f: __gy.frames, n: __notes, k: __lp.trackIdx, late: __late, playing: __lp.playing, pos: __lp.songPos, t: performance.now() }));
      console.log('     out of sight ' + ((b.t - a.t) / 1000).toFixed(1) + ' s: ' + (b.n - a.n) + ' notes (' + (b.n - m.n) + ' in the next track\'s first 4 s), ' + b.late.length + ' late, track ' + (a.k + 1) + ' → ' + (b.k + 1));
      assert.strictEqual(b.f, a.f, 'no frames out of sight');
      assert.deepStrictEqual([b.playing, b.k], [true, 1], 'playing, the next track');
      assert(Math.abs(b.pos - m.pos - 4) < 0.5, 'its clock with the time: ' + (b.pos - m.pos).toFixed(2) + ' s in 4 s');
      assert(b.n - m.n >= 8, 'the next track\'s notes keep coming: ' + (b.n - m.n));
      assert.deepStrictEqual(b.late, [], 'none late');
      await home.evaluate(() => toPage(1));
      await until(lp, n => __gy.frames > n, b.f, 5000, 'frames again');
      assert.deepStrictEqual(w.errors, []);   // (playing on, in sight, for the next check)
    });
    await check('where the home screen says a page is out of sight (the wallpaper\'s board), the deck draws nothing though frames come', async () => {
      await home.evaluate(() => toPage(1));
      await until(lp, () => __gy.frames > 0 && __lp.playing, null, 5000, 'in sight, playing');
      await home.evaluate(() => tellShown(false));
      await lp.waitForTimeout(300);
      const a = await lp.evaluate(() => ({ n: __gyDeck.draws, f: __gy.frames, shown: __gy.shown }));
      await lp.waitForTimeout(1200);
      const b = await lp.evaluate(() => ({ n: __gyDeck.draws, f: __gy.frames }));
      await home.evaluate(() => tellShown(true));
      await lp.waitForTimeout(600);
      const c = await lp.evaluate(() => __gyDeck.draws);
      assert.strictEqual(a.shown, false);
      assert(b.f - a.f > 20, 'frames still come: ' + (b.f - a.f));
      assert.strictEqual(b.n - a.n, 0, 'nothing drawn while said out of sight');
      assert(c > b.n, 'drawn again once in sight: ' + b.n + ' → ' + c);
    });
    await w.ctx.close();
  } finally { await b3.close(); }
  // WebGL off: the piece's own CSS deck, as before.
  const plain = await chromium.launch({ args: ['--disable-webgl', '--disable-3d-apis'] });
  try {
    const shelf2 = { rev: 1, items: [], pick: '' }, calls2 = { list: 0, pick: [], media: [], del: [] };
    const o = await open(plain, html, shelf2, calls2);
    await check('without WebGL the piece\'s own deck shows (the 3D one says why, the app hears it once)', async () => {
      await until(o.frame, () => window.__gyDeck && window.__gyDeck.css, null, 15000, 'the deck giving up');
      const d = await o.frame.evaluate(() => { const deck = document.getElementById('deck');
        return { css: __gyDeck.css, cls: deck.classList.contains('gy3d'), canvas: !!deck.querySelector('canvas.gy-deck'), plinth: getComputedStyle(deck.querySelector('svg.plinth')).visibility,
          arm: getComputedStyle(deck.querySelector('svg.arm')).visibility }; });
      assert.strictEqual(d.css, 'no webgl2'); assert.strictEqual(d.cls, false); assert.strictEqual(d.canvas, false);
      assert.deepStrictEqual([d.plinth, d.arm], ['visible', 'visible']);
      assert.deepStrictEqual(o.errors, []);
      await until(o.frame, () => true, null, 1000);
      await o.frame.waitForTimeout(800);
      assert.deepStrictEqual((calls2.stats || []).map(q => q.css), ['no webgl2'], 'the app is told once why');
    });
    await o.ctx.close();
    const shelf9 = { rev: 1, items: [], pick: '' }, calls9 = { list: 0, pick: [], media: [], del: [] };
    const o9 = await open(plain, html, shelf9, calls9, {}, { init: () => { try { localStorage.setItem('gy.lp.deck', 'tape'); } catch (e) {} } });
    await check('without WebGL the cassette\'s 2D deck shows and works (the 3D one says why, the app hears it once, d=tape)', async () => {
      await until(o9.frame, () => window.__gyTapeDeck && __gyTapeDeck.css, null, 15000, 'the 3D cassette giving up');
      const d = await o9.frame.evaluate(() => { const box = document.getElementById('gyTape');
        return { css: __gyTapeDeck.css, cls: box.classList.contains('gy3d'), canvas: !!box.querySelector('canvas'), cas: getComputedStyle(box.querySelector('.gy-tpic')).visibility,
          parts: ['.gy-tk', '.gy-tswing', '.gy-tknob', '.gy-tptr', '#gyThubL', '#gyTpackR', '.gy-tlab'].map(q => box.querySelectorAll(q).length) }; });
      assert.deepStrictEqual(d, { css: 'no webgl2', cls: false, canvas: false, cas: 'visible', parts: [6, 1, 2, 1, 1, 1, 1] }, 'the same radio flat: its six keys, its door, its two knobs, the dial\'s pointer, the tape\'s hubs, packs and label');
      await o9.frame.locator('#gyTape .gy-tkey[data-k="play"]').tap();
      await until(o9.frame, () => __lp.playing && !__lp.busy && __gyTape.state().mode === 'play', null, 15000, 'playing on the 2D deck');
      const a0 = await o9.frame.evaluate(() => __gyTape.state().angles.l);
      await o9.frame.waitForTimeout(800);
      assert.notStrictEqual(await o9.frame.evaluate(() => __gyTape.state().angles.l), a0, 'its 2D hubs turning');
      await o9.frame.waitForTimeout(400);
      assert.deepStrictEqual((calls9.stats || []).map(q => [q.d, q.css]), [['tape', 'no webgl2']], 'the app is told once why, for the cassette');
      assert.deepStrictEqual(o9.errors, []);
    });
    await o9.ctx.close();
  } finally { await plain.close(); }
  console.log(failed ? failed + ' failed, ' + passed + ' passed' : 'all ' + passed + ' passed');
  process.exit(failed ? 1 : 0);
})();
