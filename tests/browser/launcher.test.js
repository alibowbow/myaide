/*
  The home screen (app/src/main/assets/decor/launcher.html with board.js and talk.js) in Chromium, as the phone's WebView
  shows it, with the app's bridge left out (the page then shows sample apps). Each check is a thing that went wrong on the
  phone once (준이 찾은 것), so it is caught here before a release:
    - on a page of the user's own (LP turntable), the hidden dock took the touches at the bottom ('카메라'·'갤러리')
    - 퍼레 dragged its heart button along as it walked
    - 퍼레 playing alone says small words now and then (talk.js), never words of a pool that is missing
    - in the evening 퍼레 stayed in glasses with a book (a lasting outfit that looks like doing something)
  Run: npm test (CI), or node launcher.test.js where Playwright and its Chromium are installed.
*/
const { chromium } = require('playwright');
const fs = require('fs'), path = require('path'), assert = require('assert');
const DECOR = path.join(__dirname, '../../app/src/main/assets/decor');
const KNOB = '<html><body style="margin:0;height:100vh;background:#3a2a1a"><div id="k" style="position:absolute;left:0;right:0;bottom:0;height:320px;touch-action:none"></div>'
  + '<script>k.addEventListener("pointerdown",()=>parent.postMessage("knob","*"));'
  + 'addEventListener("message",e=>{if(e.data&&e.data.gyeot==="insets")parent.postMessage({heard:e.data,from:e.origin},"*")})</script></body></html>';
/* The LP page as the app frames it (https://lp.gyeot.local, PieceExtras.frameUrl): it tells the home screen when it plays (vinyl.js
   report), and keeps what the home screen asks of it (the media notification's buttons, launcher.lp). */
const LP = '<html><body style="margin:0;height:100vh;background:#2a1a10"><script>window.asked=[];window.say=(on,title)=>parent.postMessage({gyeot:"playing",on,title},"https://gyeot.local");'
  + 'window.songs=[];window.ready=()=>parent.postMessage({gyeot:"lpReady",ready:true},"https://gyeot.local");'
  + 'addEventListener("message",e=>{if(e.origin==="https://gyeot.local"&&e.data?.gyeot==="lpSong")songs.push(e.data.query)});'
  + 'addEventListener("message",e=>{if(e.origin==="https://gyeot.local"&&e.data&&e.data.gyeot==="lp")asked.push(e.data.cmd)})</script></body></html>';
let failed = 0;
/** ONLY=<part of a name> node launcher.test.js runs the checks whose names hold it, several parts apart with | (while working on one; CI runs them all). */
const ONLY = process.env.ONLY || '', ONLY_PARTS = ONLY.split('|').filter(Boolean);
/*
  SEED=<n> and FONT=<a font family> (while working on a check; CI sets neither): another run of chance, and other text sizes
  as another machine's fonts give (the build machine lays the page out a little differently, so chance takes another path
  there). A check about what 퍼레 does on its own must hold on them too, not only on the one path this machine takes: the
  walk-in-a-talk check passed here and failed in the build, where a talk picked a place at the screen's edge.
*/
const SEED = +process.env.SEED || 20261126, FONT = process.env.FONT || '';
async function check(name, fn) {
  if (ONLY && !ONLY_PARTS.some(part => name.includes(part))) return;
  try { await fn(); console.log('PASS', name); } catch (e) { failed++; console.log('FAIL', name, '\n   ', e.message); }
}

/** bridge: the app's bridge played by the page itself, each call kept in window._calls as [name, args] (otherwise none). */
async function open(browser, at, bridge, pages, scale, config) {
  const ctx = await browser.newContext({ viewport: { width: 412, height: 900 }, hasTouch: true, deviceScaleFactor: scale || 1, timezoneId: 'Asia/Seoul' });
  const page = await ctx.newPage();
  const errors = [];
  page.on('pageerror', e => errors.push(e.message));
  await page.clock.install({ time: new Date(at) });
  // The same run every time: chance from a fixed seed, and no CSS easing (it runs on real time, not the test's clock).
  await ctx.addInitScript(([first, font]) => {
    let seed = first; Math.random = () => (seed = (seed * 16807) % 2147483647) / 2147483647;
    addEventListener('DOMContentLoaded', () => { const st = document.createElement('style'); st.textContent = '*,*::before,*::after{transition:none!important' + (font ? ';font-family:' + font + '!important' : '') + '}'; document.head.appendChild(st); });
  }, [SEED, FONT]);
  if (bridge) await ctx.addInitScript(() => { window._calls = []; window.Gyeot = { call: (token, name, args) => window._calls.push([name, args]) }; });
  await page.route('**/*', route => {
    const u = new URL(route.request().url());
    if (u.host === 'gyeot.local') {
      if (u.pathname === '/') {
        const html = fs.readFileSync(path.join(DECOR, 'launcher.html'), 'utf8')
          .replace('/*GYEOT*/', 'window.GYEOT=' + JSON.stringify(Object.assign({ launcher: true, pages: pages || [{ src: 'https://piece.test/lp.html', frame: 'https://lp.piece.test/lp.html', title: 'LP' }], bg: 'aurora', token: bridge ? 'test' : undefined }, config || {})) + ';');
        return route.fulfill({ body: html, contentType: 'text/html' });
      }
      const f = path.join(DECOR, path.basename(u.pathname));
      if (fs.existsSync(f)) return route.fulfill({ body: fs.readFileSync(f), contentType: f.endsWith('.js') ? 'text/javascript' : f.endsWith('.css') ? 'text/css' : 'application/octet-stream' });
    }
    if (u.host === 'piece.test' || u.host === 'lp.piece.test') return route.fulfill({ body: KNOB, contentType: 'text/html' });
    if (u.host === 'lp.gyeot.local') return route.fulfill({ body: LP, contentType: 'text/html' });
    return route.fulfill({ status: 404, body: '' });
  });
  await page.goto('https://gyeot.local/');
  await page.clock.runFor(1500);
  await page.evaluate(() => {
    launcher.apps({ stacks: [{ id: 'photo', name: '사진' }], apps: [{ id: 'cam', label: '카메라', pkg: 'a.cam', stack: 'photo' }, { id: 'gal', label: '갤러리', pkg: 'a.gal', stack: 'photo' }], dock: ['cam', 'gal'], recent: [] });
    launcher.board({ weather: { code: 2, temp: 12, day: false }, env: { battery: 80 }, life: { heart: 60 } });
    window._solo = []; window.boardThink = why => window._solo.push(why);
  });
  await page.clock.runFor(800);
  return { page, ctx, errors };
}

(async () => {
  const browser = await chromium.launch();

  await check('talk.js has words for every play and every feeling a play shows', async () => {
    global.localStorage = { getItem: () => null, setItem() {} };
    const TALK = new Function(fs.readFileSync(path.join(DECOR, 'talk.js'), 'utf8') + '; return TALK;')();
    const board = fs.readFileSync(path.join(DECOR, 'board.js'), 'utf8');
    const plays = board.slice(board.indexOf('const PLAYS = {'), board.indexOf('// A few motions in a row'));
    const kinds = [...plays.matchAll(/^\s{4}(\w+): end =>/mg)].map(m => m[1]);
    assert(kinds.length >= 100, 'plays: ' + kinds.length);
    const thin = kinds.filter(k => TALK.lines('play:' + k).length < 4);
    assert.deepStrictEqual(thin, [], 'plays with fewer than four lines');
    const groups = new Set([...board.matchAll(/: "(joy|laugh|surprise|proud|calm|dizzy|sleepy|shy|curious|sad|cold|hot|love|sneaky|food|ouch|fume|sing)"/g)].map(m => m[1]));
    const missing = [...groups].filter(g => TALK.lines('feel:' + g).length === 0).concat(['solo', 'done', 'roam'].filter(p => TALK.lines(p).length === 0));
    assert.deepStrictEqual(missing, [], 'pools with no words');
    // Coming back, opening the screen or returning from an app: 퍼레 says its own thing, it does not quiz the user about what it cannot know.
    const asks = TALK.pools().filter(k => k === 'hi' || k === 'back' || k.startsWith('app:')).flatMap(k => TALK.lines(k).filter(l => /\?\s*[~!]*$/.test(l)).map(l => k + ': ' + l));
    assert.deepStrictEqual(asks, [], 'questions in the greetings and the app pools');
  });

  const day = await open(browser, '2026-11-26T14:00:00+09:00');
  await check('the home screen opens without a script error', async () => assert.deepStrictEqual(day.errors, []));
  // 준: "우측 lp페이지 전환도 못알아들어": 퍼레's home_page tool turns to a page by its name.
  await check('퍼레 turns the home screen to a page by name: LP, 홈, 오른쪽, 오늘', async () => {
    const p = day.page, at = () => p.evaluate(() => pageAt);
    assert.strictEqual(await p.evaluate(() => launcher.goPage('LP')), true); assert.strictEqual(await at(), 2, 'LP');
    await p.evaluate(() => launcher.goPage('홈')); assert.strictEqual(await at(), 1, '홈');
    await p.evaluate(() => launcher.goPage('오른쪽 페이지')); assert.strictEqual(await at(), 2, '오른쪽');
    await p.evaluate(() => launcher.goPage('오늘')); assert.strictEqual(await at(), 0, '오늘');
    assert.strictEqual(await p.evaluate(() => launcher.goPage('없는 페이지')), false);
    await p.evaluate(() => launcher.goPage('홈')); await p.clock.runFor(600);
  });
  await check('on the LP page the bottom of the screen belongs to the page, not the hidden dock', async () => {
    const p = day.page;
    await p.evaluate(() => { window._knob = 0; addEventListener('message', e => { if (e.data === 'knob') window._knob++; }); });
    const r = await p.evaluate(() => { const s = document.getElementById('shelf').getBoundingClientRect(); return { x: s.left + s.width / 2, y: s.top + s.height / 2 }; });
    await p.evaluate(() => toPage(2, false));
    try {
      await p.clock.runFor(1500);
      // The page in its frame loads on real time (a slow machine takes a while).
      await p.frameLocator('iframe').locator('#k').waitFor({ timeout: 15000 });
      assert.strictEqual(await p.evaluate(([x, y]) => document.elementFromPoint(x, y).tagName, [r.x, r.y]), 'IFRAME');
      await p.touchscreen.tap(r.x, r.y);
      for (let i = 0; i < 20 && !(await p.evaluate(() => window._knob)); i++) { await p.clock.runFor(100); await p.waitForTimeout(50); }
      assert.strictEqual(await p.evaluate(() => window._knob), 1, 'the page got the touch');
      assert.strictEqual(await p.evaluate(() => document.getElementById('tip').classList.contains('on')), false, 'no dock name over the page');
    } finally { await p.evaluate(() => toPage(1, false)); await p.clock.runFor(300); }
  });
  await check('퍼레 plays alone with small words, and its heart stays in the corner', async () => {
    const p = day.page;
    await p.evaluate(() => {
      window._bubbles = []; window._moved = false; window._heartMoved = false;
      const b = document.querySelector('.bubble'), buddy = document.querySelector('.buddy'), heart = document.querySelector('.care-btn');
      new MutationObserver(() => { if (b.classList.contains('on') && b.classList.contains('sfx') && b.textContent) window._bubbles.push(b.textContent); }).observe(b, { attributes: true, childList: true, subtree: true, characterData: true });
      setInterval(() => { if (/translate\((?!0px, 0px)/.test(buddy.style.transform)) window._moved = true; if (heart.style.transform || getComputedStyle(heart).transform !== 'none') window._heartMoved = true; }, 200);
    });
    for (let i = 0; i < 180; i++) await p.clock.runFor(500);
    const got = await p.evaluate(() => ({ bubbles: window._bubbles, moved: window._moved, heart: window._heartMoved }));
    assert(got.bubbles.length >= 2, 'words in 90 s of play: ' + got.bubbles.length);
    assert(got.moved, '퍼레 walked');
    assert(!got.heart, 'the heart stayed');
    assert.deepStrictEqual(day.errors, []);
  });
  await check('a question in 퍼레\'s bubble comes with choices; a tap answers it', async () => {
    const p = day.page;
    await p.evaluate(() => { window._solo = []; launcher.thought('오늘 저녁은 뭐 먹을 거야?\n고르기: 치킨 / 라면 / 아직 몰라'); });
    await p.clock.runFor(2500);
    const picks = await p.evaluate(() => Array.from(document.querySelectorAll('.bubble .pick')).map(x => x.textContent));
    assert.deepStrictEqual(picks, ['치킨', '라면', '아직 몰라']);
    // Laid out as a bubble (준: "말풍선 배치가 엉망이야"): the words in lines of several, the chips under them inside it, on screen.
    const lay = await p.evaluate(() => {
      const b = document.querySelector('.buddy .bubble'), r = b.getBoundingClientRect(), chips = Array.from(b.querySelectorAll('.pick')).map(x => x.getBoundingClientRect());
      return { left: r.left, right: r.right, width: r.width, vw: document.documentElement.clientWidth, inside: chips.every(c => c.left >= r.left && c.right <= r.right && c.bottom <= r.bottom + 1), below: chips.every(c => c.top > r.top + 18) };
    });
    assert(lay.width >= 180, 'a bubble wide enough for words: ' + lay.width);
    assert(lay.left >= 0 && lay.right <= lay.vw, 'on screen: ' + lay.left + '..' + lay.right);
    assert(lay.inside && lay.below, 'the chips under the words, inside the bubble');
    // Over the toys (준: "말풍선이 장난감아래로 가서 가려져"): a toy lying where the bubble is stays under it.
    const over = await p.evaluate(() => { const c = document.querySelector('.bubble .pick').getBoundingClientRect(), tb = document.querySelector('.toybox'), w = tb.getBoundingClientRect(), t = document.createElement('div');
      t.className = 'tb dice'; t.style.cssText = 'width:44px;height:44px;background:#000;transform:translate(' + (c.left - w.left - 12) + 'px,' + (c.top - w.top - 12) + 'px)'; tb.appendChild(t);
      const at = document.elementFromPoint(c.left + c.width / 2, c.top + c.height / 2); t.remove(); return at ? (at.closest('.bubble') ? 'bubble' : at.className) : 'nothing'; });
    assert.strictEqual(over, 'bubble', 'the bubble above a toy lying under it');
    const box = await p.evaluate(() => { const r = document.querySelector('.bubble .pick').getBoundingClientRect(); return { x: r.left + r.width / 2, y: r.top + r.height / 2, h: r.height }; });
    assert(box.h <= 30, 'small chips: ' + box.h);
    await p.touchscreen.tap(box.x, box.y);
    await p.clock.runFor(1000);
    const asked = await p.evaluate(() => window._solo.find(w => w.startsWith('answer:')) || '');
    assert(asked.startsWith('answer:오늘 저녁은 뭐 먹을 거야?') && asked.endsWith('치킨'), asked);
    // A question of its own words (no AI choices) gets choices that fit it; a sound does not.
    await p.evaluate(() => { launcher.thought('오늘 기분 점수는 몇 점이야?'); });
    await p.clock.runFor(2500);
    assert.deepStrictEqual(await p.evaluate(() => Array.from(document.querySelectorAll('.bubble .pick')).map(x => x.textContent)), ['100점!', '70점쯤', '별로…']);
    await p.evaluate(() => { launcher.thought('오잉?'); });
    await p.clock.runFor(1500);
    assert.strictEqual(await p.evaluate(() => document.querySelectorAll('.bubble .pick').length), 0);
    // 퍼레's own ready words never wait for an answer (준: "맥락과 무관한 무의미한 질문들이 반복돼": "새로운 거 알게 됐어?" + 응!/아니/글쎄~).
    await p.evaluate(() => { speak(boards[0], {text: '오늘은 어떤 하루였어?'}, 3000); });
    await p.clock.runFor(500);
    assert.strictEqual(await p.evaluate(() => document.querySelectorAll('.bubble .pick').length), 0, 'no choices under a ready-made line');
  });
  await check('퍼레\'s toys fall and rest on the board; the dice says its number; the puzzle cube can be solved', async () => {
    const p = day.page;
    await p.evaluate(() => { document.querySelector('.bubble').classList.remove('on', 'asking'); const T = boards[0]._toys; ['ball', 'dice', 'cube'].forEach((k, i) => { const it = T.out(k); it.x = 80 + i * 110; it.vx = 0; }); T.wake(); });
    for (let i = 0; i < 20; i++) await p.clock.runFor(100);
    // Each rests on something: App Library's heading, or a widget, 퍼레 or another toy it fell on.
    const rest = await p.evaluate(() => { const f = document.querySelector('.lib-head').getBoundingClientRect().top; return Array.from(document.querySelectorAll('.tb.ball, .tb.dice, .tb.cube')).map(e => { const r = e.getBoundingClientRect(), on = document.elementsFromPoint(r.left + r.width / 2, r.bottom + 3).find(x => x !== e && x.closest && (x.closest('.when') || x.closest('.card') || x.closest('.lib-head') || x.closest('.buddy') || x.closest('.tb'))), it = boards[0]._toys.find(e.className.split(' ')[1]); return {k: e.className, gap: Math.round(f - r.bottom), on: !!on && !!it && it.rest > 0}; }); });
    assert.strictEqual(rest.length, 3);
    for (const t of rest) assert((t.gap >= -2 && t.gap < 120) || t.on, t.k + ' rests on something: ' + JSON.stringify(t));
    const dice = await p.evaluate(() => { const r = document.querySelector('.tb.dice').getBoundingClientRect(); return {x: r.left + 8, y: r.top + 8}; });
    await p.evaluate(() => { window._said = []; const b = document.querySelector('.bubble'); new MutationObserver(() => window._said.push(b.textContent)).observe(b, {childList: true, characterData: true, subtree: true}); });
    await p.touchscreen.tap(dice.x, dice.y);
    // Until it lands (it rolls longer when it bounces off 퍼레's head: "헤딩!" first, then the number).
    for (let i = 0; i < 80; i++) { await p.clock.runFor(100); if (i >= 29 && await p.evaluate(() => !document.querySelector('.tb.dice').classList.contains('rolling') && window._said.some(t => /^\d/.test(t)))) break; }
    const pips = await p.evaluate(() => document.querySelectorAll('.tb.dice i.on').length), said = await p.evaluate(() => window._said);
    assert(pips >= 1 && pips <= 6, 'pips ' + pips);
    assert(said.some(t => t.startsWith(String(pips))), 'said ' + said.join(' / ') + ' for ' + pips);
    // The dice's number may still be in 퍼레's bubble (it lifts the top of the board): let it go, then tap a point of the cube that
    // is the cube on screen (not 퍼레 or a widget it rests on).
    await p.evaluate(() => document.querySelector('.bubble').classList.remove('on')); await p.clock.runFor(100);
    const cube = await p.evaluate(() => { const e = document.querySelector('.tb.cube'), r = e.getBoundingClientRect();
      for (const fy of [.5, .3, .7, .15, .85]) for (const fx of [.5, .3, .7, .15, .85]) { const x = r.left + r.width * fx, y = r.top + r.height * fy, at = document.elementFromPoint(x, y); if (at && e.contains(at)) return {x, y}; }
      return {x: r.left + r.width / 2, y: r.top + r.height / 2, blocked: (document.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2) || {}).className}; });
    assert(!cube.blocked, 'the cube can be touched: ' + JSON.stringify(cube));
    await p.touchscreen.tap(cube.x, cube.y);
    await p.clock.runFor(200);
    const lights = await p.evaluate(() => Array.from(document.querySelectorAll('.tpanel .tg button')).map(b => b.classList.contains('on')));
    assert.strictEqual(lights.length, 9); assert(lights.some(Boolean));
    let solution = -1;
    for (let m = 0; m < 512 && solution < 0; m++) { const L = lights.slice(); for (let i = 0; i < 9; i++) if (m >> i & 1) { const r = Math.floor(i / 3), c = i % 3; [[r, c], [r - 1, c], [r + 1, c], [r, c - 1], [r, c + 1]].forEach(([y, x]) => { if (y >= 0 && y < 3 && x >= 0 && x < 3) L[y * 3 + x] = !L[y * 3 + x]; }); } if (L.every(v => !v)) solution = m; }
    assert(solution >= 0, 'solvable');
    for (let i = 0; i < 9; i++) if (solution >> i & 1) await p.evaluate(i => document.querySelector('.tpanel .tg button[data-i="' + i + '"]').click(), i);
    await p.clock.runFor(300);
    assert(/다 껐다/.test(await p.evaluate(() => document.querySelector('.tpanel .tn').textContent)));
    assert(/풀었/.test(await p.evaluate(() => document.querySelector('.bubble').textContent)));
    assert.deepStrictEqual(day.errors, []);
  });
  await check('a talk that ended while the screen was away does not leave 퍼레 talking in place', async () => {
    const p = day.page, talking = () => p.evaluate(() => document.querySelector('.bot').classList.contains('talking'));
    await p.evaluate(() => launcher.voice('speaking', '하이~ 오늘도 준비됐어?'));
    await p.clock.runFor(500);
    assert.strictEqual(await talking(), true);
    await p.evaluate(() => launcher.voice('idle', ''));   // the app tells it on coming back (BuddyVoice.attach)
    assert.strictEqual(await talking(), false, 'told it ended');
    await p.evaluate(() => launcher.voice('speaking', '하이~'));
    for (let i = 0; i < 26; i++) await p.clock.runFor(5000);  // never told: over by itself after two minutes
    assert.strictEqual(await talking(), false, 'ended by itself');
  });
  // 준: "음성대화 너무 느려" — the words typed along with their sound (BuddyVoice tells how long it lasts), the mouth resting
  // between two sentences while nothing sounds.
  // 준, 2026-12-10: "타입캐스트 소진시에는 퍼레가 그걸 알리고 음성이 아닌 말풍선으로 답하는걸로" — BuddyVoice's "notice" shows in
  // 퍼레's bubble the way a sentence does, and is not kept as its words in the talk (only the answer is).
  await check('a notice that Typecast is spent shows in the bubble and is not kept as its words', async () => {
    const p = day.page;
    await p.evaluate(() => { thread.splice(0, thread.length); launcher.voice('thinking', '안녕'); });
    const why = '타입캐스트 크레딧을 다 써서 목소리 대신 말풍선으로 답할게! 12월 26일에 다시 채워져.';
    await p.evaluate(w => launcher.voice('notice', w, 3000), why);
    await p.clock.runFor(3500);
    assert.strictEqual(await p.evaluate(() => document.querySelector('.bubble').textContent), why, 'shown whole in the bubble');
    await p.evaluate(() => launcher.voice('speaking', '안녕! 오늘 기분 어때?', 1200));
    await p.clock.runFor(1500);
    const kept = await p.evaluate(() => thread.slice(-2).map(t => t.who + ':' + t.text));
    assert.deepStrictEqual(kept, ['me:안녕', 'ai:안녕! 오늘 기분 어때?'], 'the notice is not one of its words: ' + JSON.stringify(kept));
    await p.evaluate(() => { launcher.voice('idle', ''); thread.splice(0, thread.length); saveChats(); });
    assert.deepStrictEqual(day.errors, []);
  });
  await check('the mouth moves only while it sounds: words typed over the sound, still between two sentences', async () => {
    const p = day.page, look = () => p.evaluate(() => ({ text: document.querySelector('.bubble').textContent, on: document.querySelector('.bubble').classList.contains('on'), talking: document.querySelector('.bot').classList.contains('talking') }));
    const line = '안녕 반가워 오늘 뭐 했어';
    await p.evaluate(l => launcher.voice('speaking', l, 1600), line);
    await p.clock.runFor(1200);
    let now = await look();
    assert(now.text.length < line.length && now.talking, 'still saying it at 1.2 s of 1.6: ' + JSON.stringify(now));
    await p.clock.runFor(500);
    now = await look();
    assert.strictEqual(now.text, line, 'all typed as its sound ends');
    await p.evaluate(() => launcher.voice('gap', ''));
    now = await look();
    assert(!now.talking && now.on && now.text === line, 'the mouth rests, the words stay: ' + JSON.stringify(now));
    // A sound that ended before the words were typed: they show whole at once.
    await p.evaluate(() => launcher.voice('speaking', '산책하기 딱 좋은 날이야', 3000));
    await p.clock.runFor(400);
    await p.evaluate(() => launcher.voice('gap', ''));
    now = await look();
    assert(!now.talking && now.text === '산책하기 딱 좋은 날이야', 'whole at the gap: ' + JSON.stringify(now));
    await p.evaluate(() => launcher.voice('listening', '')); await p.evaluate(() => launcher.voice('idle', ''));
    assert.deepStrictEqual(day.errors, []);
  });
  // 준: "퍼레의 사용자 상호작용" — the face from the words themselves (board.js feelOf), not the same happy face for every line;
  // its motion once the words are out, never while it plays on its own.
  await check('퍼레\'s face follows its words: teary for ㅠㅠ, surprised for 헉, a giggle as it says 히히', async () => {
    const p = day.page, has = c => p.evaluate(c => document.querySelector('.bot').classList.contains(c), c);
    const moving = c => p.evaluate(c => document.querySelector('.buddy').classList.contains(c), c);
    // Free to move first: 퍼레 plays on its own every few seconds (then its words move nothing, below; a play's own faces
    // would come over the words' too). None starts while this check runs (its care card counts as busy), and the one going
    // on (its walk there too) ends.
    await p.evaluate(() => { boards[0]._careOn = true; });
    for (let pass = 0; pass < 2; pass++) {
      for (let i = 0; i < 40 && await p.evaluate(() => boards[0]._inPlay()); i++) await p.clock.runFor(500);
      if (pass === 0) await p.clock.runFor(5000);
    }
    await p.evaluate(() => launcher.thought('흐잉… 우산이 젖었어 ㅠㅠ'));
    await p.clock.runFor(300);
    assert(await has('teary'), 'teary for ㅠㅠ');
    await p.clock.runFor(800);
    assert(await moving('droop'), 'its motion once the words are out');
    await p.clock.runFor(8000);
    await p.evaluate(() => launcher.thought('헉, 진짜?'));
    await p.clock.runFor(200);
    assert(await has('surprised'), 'surprised for 헉');
    await p.clock.runFor(8000);
    await p.evaluate(() => launcher.voice('speaking', '히히 좋아', 800));
    await p.clock.runFor(200);
    assert(await has('giggle'), 'a giggle as it says 히히');
    await p.evaluate(() => { launcher.voice('gap', ''); launcher.voice('idle', ''); });
    await p.clock.runFor(4000);
    await p.evaluate(() => launcher.thought('저녁엔 조금 걸어야지.'));
    await p.clock.runFor(200);
    assert(await has('happy'), 'words that call for nothing keep the plain happy face');
    await p.clock.runFor(8000);
    // A question with no feeling of its own: the plain face, or a curious brow some of the times (faceOf).
    await p.evaluate(() => launcher.thought('오늘 뭐 하고 놀까?'));
    await p.clock.runFor(200);
    assert(await has('happy') || await has('nosy'), 'a question keeps the plain face or raises a curious brow');
    await p.clock.runFor(8000);
    // Playing on its own: the face only.
    await p.evaluate(() => { window._wasInPlay = boards[0]._inPlay; boards[0]._inPlay = () => true; launcher.thought('히히 재밌다'); });
    await p.clock.runFor(700);
    assert(await has('giggle') && !(await moving('giggleshake')), 'no motion while it plays');
    await p.evaluate(() => { boards[0]._inPlay = window._wasInPlay; });
    await p.clock.runFor(8000);
    // 퍼레와 대화's 퍼레 too, as an answer comes.
    const pal = await p.evaluate(() => { pal.show(); pal.done(true, '헉, 그게 진짜야?'); const bot = document.querySelector('.chatpal .bot'); return bot && bot.classList.contains('surprised'); });
    assert(pal, 'the talk\'s 퍼레 is surprised for 헉');
    // Every face it may make is one of its faces, every motion one of its motions.
    const unknown = await p.evaluate(() => FEEL_OF.filter(([re, face, motion]) => !FACES[face] || motion && !MOTIONS.some(m => m[0] === motion)).map(x => x[1] + '/' + x[2]));
    assert.deepStrictEqual(unknown, []);
    await p.evaluate(() => { boards[0]._careOn = false; });
    assert.deepStrictEqual(day.errors, []);
  });
  await check('퍼레 is plain by default and dresses up now and then, never one outfit for long', async () => {
    const p = day.page, looks = [];
    // A play's own outfit (a headband for karate) is that play's, not the day's: the one going on ends first.
    for (let i = 0; i < 80 && await p.evaluate(() => !!boards[0]._dressed); i++) await p.clock.runFor(500);
    // Forty-minute turns through the daytime of a few days (its night things while it sleeps are left out).
    for (let k = 0; looks.length < 60; k++) {
      const t = Date.parse('2026-11-27T07:00:00+09:00') + k * 40 * 60000;
      if ((new Date(t).getUTCHours() + 9) % 24 < 7) continue;
      await p.clock.setSystemTime(new Date(t));
      looks.push(await p.evaluate(() => { launcher.env({battery: 80}); return Array.from(document.querySelector('.bot').classList).filter(c => c.startsWith('w-')).sort().join(' '); }));
    }
    const daytime = looks;
    const plain = daytime.filter(l => l === '').length, outfits = new Set(daytime.filter(Boolean));
    assert(plain >= daytime.length * .5, 'plain ' + plain + ' of ' + daytime.length);
    assert(plain < daytime.length, 'dressed up now and then');
    assert(outfits.size >= 3, 'outfits: ' + [...outfits].join(' | '));
    let run = 0, longest = 0; for (let k = 1; k < looks.length; k++) { run = looks[k] && looks[k] === looks[k - 1] ? run + 1 : 0; longest = Math.max(longest, run); }
    assert(longest <= 3, 'the same outfit ' + (longest + 1) + ' turns in a row');
  });
  await day.ctx.close();

  // The talk on a page of its own: what earlier checks left playing on the board does not reach it.
  const talk = await open(browser, '2026-11-26T14:00:00+09:00');
  await check('퍼레와 대화: 퍼레 lives on its strip, KakaoTalk dates and times, the box at the bottom, circling 퍼레 makes it dizzy', async () => {
    const p = talk.page;
    await p.evaluate(() => { boardChat(); });
    await p.clock.runFor(600);
    const look = await p.evaluate(() => ({pal: !!document.querySelector('.chatpal .buddy'), day: (document.querySelector('.kday') || {}).textContent, hello: (document.querySelector('.kb.ai') || {}).textContent,
      boxBelow: document.querySelector('.pad-top').getBoundingClientRect().top > document.querySelector('#padBody').getBoundingClientRect().top}));
    assert(look.pal, '퍼레 on the chat screen');
    assert(/^\d{4}년 \d+월 \d+일 .요일$/.test(look.day || ''), 'date pill: ' + look.day);
    assert(look.hello && !/세요|드릴게요|습니다/.test(look.hello), '퍼레\'s own words: ' + look.hello);
    assert(look.boxBelow, 'the box at the bottom');
    const times = await p.evaluate(() => { const now = Date.now(); thread.splice(0, thread.length, {who: 'me', text: '어제 일', at: now - 86400000}, {who: 'ai', text: '응!', at: now - 86400000 + 1000}, {who: 'me', text: '오늘 일', at: now}, {who: 'ai', text: '좋아!', at: now + 1000}); saveChats(); drawChat();
      return {days: document.querySelectorAll('.kday').length, times: Array.from(document.querySelectorAll('.krow time')).map(t => t.textContent), kept: JSON.parse(localStorage.getItem('gyeotChats')).list.some(c => c.turns.length === 4)}; });
    assert.strictEqual(times.days, 2, 'a pill for each day');
    assert(times.times.length === 4 && times.times.every(t => /^오[전후] \d{1,2}:\d\d$/.test(t)), 'times: ' + times.times.join(','));
    assert(times.kept, 'the talk is kept');
    // 퍼레 steps off the words drawn just now (pal.away after the next frame): circle it where it stands after that.
    await p.clock.runFor(400); await p.evaluate(() => new Promise(r => requestAnimationFrame(() => requestAnimationFrame(r)))); await p.clock.runFor(100);
    const c = await p.evaluate(() => { const r = document.querySelector('.chatpal .buddy').getBoundingClientRect(); return {x: r.left + r.width / 2, y: r.top + r.height / 2}; });
    await p.mouse.move(c.x + 34, c.y); await p.mouse.down();
    for (let i = 1; i <= 64; i++) { const a = i / 64 * Math.PI * 2 * 2.4; await p.mouse.move(c.x + 34 * Math.cos(a), c.y + 34 * Math.sin(a)); }
    await p.mouse.up(); await p.clock.runFor(200);
    assert(/dizzy/.test(await p.evaluate(() => document.querySelector('.chatpal .bot').getAttribute('class'))), 'dizzy after two turns round it');
    // The whole talk is 퍼레's room (준: "윗공간을 퍼레영역으로 한정짓지말고", "채팅창 전체를 자유롭게"): no strip on top, and it
    // goes up and down as well as across.
    const room = await p.evaluate(() => { const s = el("stage").getBoundingClientRect(), b = el("padBody").getBoundingClientRect(); return {stageH: s.height, bodyTop: b.top, stageTop: s.top}; });
    assert(room.stageH > 300, 'the room is the whole talk: ' + room.stageH);
    assert(room.bodyTop <= room.stageTop + 2, 'the talk starts right under the bar');
    let ys = new Set();
    // (up to 90 s: after being made dizzy it may rest a while first; once it has moved up or down, enough)
    for (let i = 0; i < 90 && ys.size < 2; i++) { await p.clock.runFor(1000); ys.add(await p.evaluate(() => Math.round(document.querySelector('.chatpal').getBoundingClientRect().top / 20))); }
    assert(ys.size >= 2, '퍼레 goes up and down');
    // The voice talk from the box (준: "아래 입력창 우측에 버튼으로"): heard and said come into the talk.
    const mic = await p.evaluate(() => { const r = el("padMic").getBoundingClientRect(), s = el("padSend").getBoundingClientRect(); return {w: r.width, beside: Math.abs(r.top - s.top) < 4}; });
    assert(mic.w > 0 && mic.beside, 'the mic beside the send button');
    // The app's voice talk icon, and the talk on plain to see (준: "음성대화 아이콘(다른창에서 쓰는거)으로 해줘", "마이크를 눌러도 변화가
    // 없어 대화모드인지 알 수가 없어"): the app first answers "idle" as the talk is joined (BuddyVoice.attach), then starts it.
    assert.strictEqual(await p.evaluate(() => el("padMic").querySelectorAll("svg path").length), 5, 'the five bars of ic_wave');
    await p.evaluate(() => { el("padMic").click(); launcher.voice("idle", ""); });
    const on = await p.evaluate(() => ({on: el("padMic").classList.contains("on"), ring: el("padMic").closest(".pad-top").classList.contains("voicing"), hint: el("q").placeholder, moving: el("padMic").querySelector("svg path").getAnimations().length, ear: document.querySelector(".chatpal .buddy").classList.contains("listening")}));
    assert.deepStrictEqual(on, {on: true, ring: true, hint: '듣고 있어… 말해 봐', moving: 1, ear: true}, 'on at once, and still on after the joining idle');
    await p.evaluate(() => launcher.voice("listening", "오늘 날"));
    assert.strictEqual(await p.evaluate(() => el("q").value), '오늘 날', 'what it hears so far shows in the box');
    // Over music only words with 퍼레's name are taken, shown as a note (BuddyVoice.idle): the note is not words heard.
    await p.evaluate(() => launcher.voice("listening", "♪"));
    assert.strictEqual(await p.evaluate(() => el("q").value), '', 'the music note is not put in the box');
    await p.evaluate(() => launcher.voice("listening", "오늘 날"));
    await p.evaluate(() => { launcher.voice("thinking", "오늘 날씨 어때"); launcher.voice("speaking", "맑고 따뜻해!", 900); launcher.voice("gap", ""); launcher.voice("speaking", "산책하기 딱 좋아 ☀️", 1100); launcher.voice("done", ""); });
    const said = await p.evaluate(() => thread.slice(-2).map(t => t.who + ':' + t.text));
    assert.deepStrictEqual(said, ['me:오늘 날씨 어때', 'ai:맑고 따뜻해! 산책하기 딱 좋아 ☀️']);
    assert.strictEqual(await p.evaluate(() => el("padMic").classList.contains("on")), false, 'the mic is off when the talk ends');
    assert.strictEqual(await p.evaluate(() => el("q").placeholder), '퍼레에게 말하기');
    // 퍼레's bubble in the talk at a size to read (준: "대화창에서 퍼레 말풍선이 작아 글자도 작고"), on screen wherever 퍼레 is.
    for (const side of [0.1, 0.9]) {
      const read = await p.evaluate(x => { const c = document.querySelector('.chatpal'), s = el('stage').clientWidth; c.style.transition = 'none'; c.style.transform = 'translate(' + Math.round(s / .72 * x) + 'px,40px)'; document.querySelector('.chatpal .buddy').classList.toggle('flip', x > .5);
        speak(c, {text: '오늘 산책 어땠어? 날씨 좋더라'}, 4000); const b = c.querySelector('.bubble'), r = document.createRange(); r.selectNodeContents(b); const t = r.getClientRects()[0], br = b.getBoundingClientRect();
        return {line: Math.round(t.height), left: Math.round(br.left), right: Math.round(br.right), vw: document.documentElement.clientWidth}; }, side);
      assert(read.line >= 16, 'words of a readable size (old: 12): ' + JSON.stringify(read));
      assert(read.left >= 0 && read.right <= read.vw + 1, 'the bubble on screen: ' + JSON.stringify(read));
    }
    // Not over the talk (준: "대화를 안 가리게 해줘"): with a screen of words, 퍼레 and its bubble keep off them as it walks and talks.
    await p.evaluate(() => { const now = Date.now(); const lines = []; for (let i = 0; i < 9; i++) lines.push({who: 'me', text: '오늘 뭐 할까 ' + i, at: now + i * 120000}, {who: 'ai', text: '산책 어때? 날씨가 좋아서 걷기 딱이야 ' + i, at: now + i * 120000 + 1000});
      thread.splice(0, thread.length, ...lines); drawChat(); document.querySelector('.chatpal .bubble').classList.remove('on'); const c = document.querySelector('.chatpal'); c.style.transform = 'translate(40px,60px)'; });
    const over = [];
    for (let i = 0; i < 30; i++) {
      await p.clock.runFor(1000);
      over.push(...await p.evaluate(() => { const ink = Array.from(document.querySelectorAll('#padBody .kb, #padBody .kday')).map(e => e.getBoundingClientRect()), hit = r => ink.some(k => r.left < k.right && r.right > k.left && r.top < k.bottom && r.bottom > k.top);
        const c = document.querySelector('.chatpal'), m = c.style.transform.match(/translate\(([-\d.]+)px,\s*([-\d.]+)px\)/); if (!m) return ['no place'];
        const s = el('stage').getBoundingClientRect(), b = c.querySelector('.buddy'), box = {left: s.left + m[1] * .72, top: s.top + m[2] * .72, right: s.left + m[1] * .72 + b.offsetWidth * .72, bottom: s.top + m[2] * .72 + b.offsetHeight * .72};
        const out = []; if (!c.querySelector('.buddy').classList.contains('walking') && hit(box)) out.push('퍼레 at ' + m[1] + ',' + m[2]);
        const bub = c.querySelector('.bubble'); if (bub.classList.contains('on') && hit(bub.getBoundingClientRect())) out.push('bubble: ' + bub.textContent); return out; }));
    }
    assert.deepStrictEqual(over, [], 'nothing said under 퍼레 or its bubble');
    await p.evaluate(() => closePad()); await p.clock.runFor(400);
    assert.deepStrictEqual(talk.errors, []);
  });
  // 준: "음성상호작용을 더 강화해줘" — the voice talk from the box goes on from what was typed (BuddyVoice.start(seed)).
  const bridged = await open(browser, '2026-11-26T14:00:00+09:00', true);
  await check('퍼레와 대화: the voice talk goes on from the typed turns; 퍼레 held starts afresh', async () => {
    const p = bridged.page;
    await p.evaluate(() => boardChat()); await p.clock.runFor(600);
    await p.evaluate(() => { el("q").value = "내일 부산 가"; el("padSend").click(); });
    assert.deepStrictEqual(await p.evaluate(() => window._calls.filter(c => c[0] === "chat").map(c => JSON.parse(c[1])[0])), ['내일 부산 가'], 'typed');
    await p.evaluate(() => launcher.reply("좋겠다! 조심히 다녀와"));
    await p.evaluate(() => { window._calls.length = 0; el("padMic").click(); });
    const voice = await p.evaluate(() => window._calls.filter(c => c[0] === "voice").map(c => { const a = JSON.parse(c[1]); return a.length ? JSON.parse(a[0]) : 'nothing'; }));
    assert.deepStrictEqual(voice, [[['user', '내일 부산 가'], ['assistant', '좋겠다! 조심히 다녀와']]], 'the two typed turns go with it');
    await p.evaluate(() => { launcher.voice("done", ""); window._calls.length = 0; boardVoice(); });
    assert.deepStrictEqual(await p.evaluate(() => window._calls.filter(c => c[0] === "voice").map(c => JSON.parse(c[1]))), [['[]']], '퍼레 held: nothing typed');
    // The voice talk on the home screen is kept in the talk too (준: "퍼레와 대화 기록이 안돼"), and the talks go to the app's file.
    await p.evaluate(() => { window._calls.length = 0; launcher.voice("listening", "지금 몇"); launcher.voice("thinking", "지금 몇 시야"); launcher.voice("speaking", "세 시야!", 800); launcher.voice("gap", "세 시야!"); launcher.voice("speaking", "간식 먹을래?", 800); launcher.voice("done", ""); });
    const kept = await p.evaluate(() => thread.slice(-2).map(t => [t.who, t.text]));
    assert.deepStrictEqual(kept, [['me', '지금 몇 시야'], ['ai', '세 시야! 간식 먹을래?']], 'heard and said, in the talk: ' + JSON.stringify(kept));
    assert.strictEqual(await p.evaluate(() => JSON.parse(localStorage.getItem('gyeotChats')).list.find(c => c.id === chats.cur).turns.slice(-1)[0].text), '세 시야! 간식 먹을래?', 'kept on the page');
    assert.deepStrictEqual(await p.evaluate(() => window._calls.filter(c => c[0] === 'chatsSave').length), 0, 'the file waits for the changes to stop');
    await p.clock.runFor(900);
    const file = await p.evaluate(() => window._calls.filter(c => c[0] === 'chatsSave').map(c => JSON.parse(JSON.parse(c[1])[0])));
    assert(file.length === 1 && file[0].saved > 0 && file[0].list.some(c => c.turns.some(t => t.text === '세 시야! 간식 먹을래?')) && !JSON.stringify(file[0]).includes('"pending"'), 'once, whole, to the app: ' + JSON.stringify(file).slice(0, 200));
    // 퍼레와 대화's own mic is not kept twice.
    await p.evaluate(() => { window._calls.length = 0; el("padMic").click(); launcher.voice("thinking", "고마워"); launcher.voice("speaking", "천만에!", 500); launcher.voice("done", ""); });
    assert.deepStrictEqual(await p.evaluate(() => thread.slice(-2).map(t => t.text)), ['고마워', '천만에!'], 'once each');
    assert.deepStrictEqual(bridged.errors, []);
  });
  // The talks from the app's file when the page's own storage is older or gone (a WebView cleared).
  const fromFile = await open(browser, '2026-11-26T14:00:00+09:00', true, null, 1, { chats: { list: [{ id: 'c1', title: '부산', at: 1, turns: [{ who: 'me', text: '내일 부산 가', at: 1 }, { who: 'ai', text: '좋겠다!', at: 2 }] }], cur: 'c1', saved: 5 } });
  await check('퍼레와 대화: the talks come back from the app\'s file when the page has none', async () => {
    const p = fromFile.page;
    assert.deepStrictEqual(await p.evaluate(() => [chats.cur, thread.map(t => t.text), JSON.parse(localStorage.getItem('gyeotChats')).saved]), ['c1', ['내일 부산 가', '좋겠다!'], 5]);
    assert.deepStrictEqual(fromFile.errors, []);
  });
  await fromFile.ctx.close();
  // 준: "퍼레대화창 이미지 첨부가 안돼" — the talk took words only. A photo picked in the app goes with the words (core/BuddyPicture).
  await check('퍼레와 대화: a photo picked goes with the words, or alone; the bubble shows it; only the app\'s JPEG thumbnail', async () => {
    const p = bridged.page;
    await p.evaluate(() => boardChat()); await p.clock.runFor(600);
    const box = await p.evaluate(() => { const b = el("padPic").getBoundingClientRect(); return { w: Math.round(b.width), h: Math.round(b.height), shown: getComputedStyle(el("padPic")).display !== "none" }; });
    assert.ok(box.shown && box.w <= 40 && box.h <= 40, 'a small button beside send: ' + JSON.stringify(box));
    await p.evaluate(() => { window._calls.length = 0; el("padPic").click(); });
    assert.deepStrictEqual(await p.evaluate(() => window._calls.map(c => c[0])), ['pickPicture'], 'the app opens its picker');
    const thumb = 'data:image/jpeg;base64,/9j/4AAQSkZJRgABAQ==';
    await p.evaluate(t => launcher.picked({ id: 'p1', thumb: t }), thumb);
    assert.ok(await p.evaluate(() => !el("picChip").hidden && el("picChip").querySelector("img").getAttribute("src").startsWith("data:image/jpeg")), 'the thumbnail above the box');
    await p.evaluate(() => { window._calls.length = 0; el("q").value = "이거 뭐야?"; el("padSend").click(); });
    const sent = await p.evaluate(() => window._calls.filter(c => c[0] === "chatPicture" || c[0] === "chat").map(c => { const a = JSON.parse(c[1]); return [c[0], a[0], a[3]]; }));
    assert.deepStrictEqual(sent, [['chatPicture', '이거 뭐야?', 'p1']], 'the words with the photo\'s id');
    assert.ok(await p.evaluate(() => el("picChip").hidden), 'the chip goes once sent');
    assert.ok(await p.evaluate(() => !!document.querySelector('#padBody .kb.me .kpic')), 'the bubble shows the photo');
    await p.evaluate(() => launcher.reply("고양이 같아!"));
    await p.evaluate(() => launcher.picked({ id: 'p2', thumb: 'javascript:alert(1)' }));
    assert.ok(await p.evaluate(() => el("picChip").hidden), 'anything but a JPEG thumbnail is ignored');
    await p.evaluate(t => { launcher.picked({ id: 'p2', thumb: t }); window._calls.length = 0; el("q").value = ""; el("padSend").click(); }, thumb);
    assert.deepStrictEqual(await p.evaluate(() => window._calls.filter(c => c[0] === "chatPicture").map(c => { const a = JSON.parse(c[1]); return [a[0], a[3]]; })), [['', 'p2']], 'a photo alone goes too');
    assert.ok(await p.evaluate(() => !!document.querySelector('#padBody .kb.me.only-pic .kpic')), 'a photo-only bubble');
    await p.evaluate(() => launcher.reply("예쁘다"));
    await p.evaluate(() => { window._calls.length = 0; el("q").value = "고마워"; el("padSend").click(); });
    const told = await p.evaluate(() => JSON.parse(JSON.parse(window._calls.find(c => c[0] === "chat")[1])[1]).filter(t => t.who === "me").map(t => t.text));
    assert.ok(told.includes("[사진] 이거 뭐야?") && told.includes("[사진] "), 'the talk so far marks the photo turns: ' + JSON.stringify(told));
    await p.evaluate(() => launcher.reply("천만에!"));
    await p.evaluate(() => launcher.picked({ error: "이 사진을 읽지 못했어요." }));
    assert.strictEqual(await p.evaluate(() => el("picChip").hidden ? "" : el("picChip").querySelector(".pic-err").textContent), "이 사진을 읽지 못했어요.", 'a picker error is said by the box');
    await p.clock.runFor(4500);
    assert.ok(await p.evaluate(() => el("picChip").hidden), 'and then goes');
    assert.deepStrictEqual(bridged.errors, []);
  });
  // 준: "퍼레의 판단력 … 강화해줘" — an app 퍼레 opened that did not come up is said once, and those words open the way through.
  // 준, 2026-11-27: "이 둘 중에 바로가기도 만들어줘", "일단 마이튜브 바로가기", "앱내 아이콘처럼 축약된 것 말고 좀더 홈 아이콘처럼".
  const shortsPage = await open(browser, '2026-11-27T22:33:00+09:00', true);
  await check('마이튜브, 업데이트 and 화면 꾸미기 as small home icons without names in the empty space above the dots; a tap opens each', async () => {
    const p = shortsPage.page;
    const s = await p.evaluate(() => [...document.querySelectorAll('#shorts [data-short]')].map(b => {
      const ic = b.querySelector('.ic').getBoundingClientRect(), dots = el('dots').getBoundingClientRect(), lib = el('stacks').getBoundingClientRect();
      return { id: b.dataset.short, w: ic.width, h: ic.height, text: b.textContent.trim(), name: b.getAttribute('aria-label'), bottom: b.getBoundingClientRect().bottom, dots: dots.top, below: ic.top >= lib.bottom - 1 };
    }));
    assert.deepStrictEqual(s.map(x => x.id), ['mytube', 'update', 'decor', 'rec', 'agent', 'school', 'radar', 'work', 'settings', 'browser']);
    for (const x of s) {
      assert(x.w <= 44 && x.h <= 44 && x.w >= 36, 'small, smaller than an app icon: ' + JSON.stringify(x));
      assert.strictEqual(x.text, '', 'no name under it');
      assert(/마이튜브|화면 꾸미기|업데이트|녹화·녹음|에이전트|나의학교|메타 레이더|작업창|들퍼레 설정|AI 브라우저/.test(x.name), 'its name for the screen reader: ' + x.name);
      assert(x.below && x.bottom <= x.dots, 'under App Library, above the dots: ' + JSON.stringify(x));
    }
    // In one row, inside the screen, also on a narrow phone (nine of them now).
    const row = await p.evaluate(() => { const r = [...document.querySelectorAll('#shorts [data-short]')].map(b => b.getBoundingClientRect()); return { tops: new Set(r.map(x => Math.round(x.top))).size, left: Math.min(...r.map(x => x.left)), right: Math.max(...r.map(x => x.right)) }; });
    assert(row.tops === 1 && row.left >= 0 && row.right <= 412, 'one row on screen: ' + JSON.stringify(row));
    await p.setViewportSize({ width: 360, height: 800 });
    const narrow = await p.evaluate(() => { const r = [...document.querySelectorAll('#shorts [data-short]')].map(b => b.getBoundingClientRect()); return { tops: new Set(r.map(x => Math.round(x.top))).size, left: Math.min(...r.map(x => x.left)), right: Math.max(...r.map(x => x.right)), wide: document.documentElement.scrollWidth }; });
    assert(narrow.tops === 1 && narrow.left >= 0 && narrow.right <= 360 && narrow.wide <= 360, 'one row on a 360 px phone too: ' + JSON.stringify(narrow));
    await p.setViewportSize({ width: 412, height: 900 });
    await p.evaluate(() => { window._calls.length = 0; ['mytube', 'update', 'decor', 'school', 'radar', 'work', 'settings', 'browser'].forEach(id => document.querySelector('#shorts [data-short="' + id + '"]').click()); });
    assert.deepStrictEqual(await p.evaluate(() => window._calls.filter(c => c[0] === 'open' || c[0] === 'settings').map(c => c[0] + ':' + JSON.parse(c[1])[0])), ['open:mytube', 'open:update', 'settings:decor', 'open:school', 'open:radar', 'open:work', 'open:settings', 'open:browser']);
    // 업데이트 (준: "업데이트 바로가기 버튼"): a red dot when the app found a newer build, gone when there is none.
    assert.strictEqual(await p.evaluate(() => document.querySelectorAll('#shorts .dot').length), 0, 'no dot when up to date');
    await p.evaluate(() => launcher.board({ weather: { code: 0, temp: 15, day: false }, env: { battery: 80 }, life: { heart: 60 }, update: '0.4.700' }));
    const dot = await p.evaluate(() => { const b = document.querySelector('#shorts [data-short="update"]'); return { dots: b.querySelectorAll('.dot').length, name: b.getAttribute('aria-label') }; });
    assert(dot.dots === 1 && /0\.4\.700/.test(dot.name), 'a newer build: a dot, and it says so: ' + JSON.stringify(dot));
    await p.evaluate(() => launcher.board({ weather: { code: 0, temp: 15, day: false }, env: { battery: 80 }, life: { heart: 60 } }));
    assert.strictEqual(await p.evaluate(() => document.querySelectorAll('#shorts .dot').length), 0, 'gone once updated');
    // 준: "홈화면 왼쪽 상단부 날짜를 누르면 구글캘린더가 켜지게", "날짜폰트 조금만 더 키우고 시간 표시는 약간 줄이고", "하단 독에 돋보기 버튼 없애줘".
    const when = await p.evaluate(() => { const d = document.querySelector('.hero .date'), c = document.querySelector('.hero .clock');
      return { go: d && d.dataset.go, tap: d && d.classList.contains('tap'), date: d && parseFloat(getComputedStyle(d).fontSize), clock: c && parseFloat(getComputedStyle(c).fontSize), find: document.querySelectorAll('#shelf .find-btn').length, pad: document.querySelectorAll('#shelf .pad-btn').length }; });
    assert(when.go === 'gcalendar' && when.tap, 'the date is a tap to Google Calendar: ' + JSON.stringify(when));
    assert(when.date >= 13.5 && when.clock <= 76, 'the date a little bigger, the time a little smaller: ' + JSON.stringify(when));
    assert(when.find === 0 && when.pad === 1, 'no 🔍 in the dock, Launchpad still there: ' + JSON.stringify(when));
    await p.evaluate(() => { window._calls.length = 0; document.querySelector('.hero .date').click(); });
    await p.waitForTimeout(300);
    assert.deepStrictEqual(await p.evaluate(() => window._calls.filter(c => c[0] === 'open').map(c => JSON.parse(c[1])[0])), ['gcalendar'], 'a tap on the date opens it');
    // 1층 AI 앱 (준, 2026-12-11: "바로가기 아이콘들 2단으로구성하고 1층은 ai앱들 바로가기", "바로가기 2층에 들퍼레 설정 바로가기 추가"):
    // 깔린 앱은 그 앱으로, 안 깔린 앱은 흐리게·스토어에서 찾기, 들퍼레는 앱 첫 화면; 두 층이 각각 한 줄, 2층(기존) 아래가 1층.
    await p.evaluate(() => launcher.apps({stacks: [{id: "ai", name: "AI"}], apps: [
      {id: "a1", label: "ChatGPT", pkg: "com.openai.chatgpt", v: 1, stack: "ai"},
      {id: "a2", label: "Claude", pkg: "com.anthropic.claude", v: 1, stack: "ai"},
      {id: "a3", label: "그록봇", pkg: "com.example.grokbot", v: 1, stack: "ai"},
      {id: "a4", label: "Grok", pkg: "ai.x.grok", v: 1, stack: "ai"}], dock: []}));
    const ai = await p.evaluate(() => [...document.querySelectorAll('#aishorts [data-ai]')].map(b => ({ id: b.dataset.ai, missing: b.classList.contains('missing'), img: !!b.querySelector('img'), top: Math.round(b.getBoundingClientRect().top), right: b.getBoundingClientRect().right, name: b.getAttribute('aria-label') })));
    assert.deepStrictEqual(ai.map(x => x.id), ['gpt', 'gemini', 'claude', 'grok', 'grokbot', 'pickle', 'muse', 'duet', 'threads', 'mine']);
    assert.deepStrictEqual(ai.filter(x => x.img).map(x => x.id), ['gpt', 'claude', 'grok', 'grokbot'], 'the installed ones show their own icons: ' + JSON.stringify(ai));
    assert.deepStrictEqual(ai.filter(x => x.missing).map(x => x.id), ['gemini', 'pickle', 'muse', 'duet', 'threads']);
    assert(new Set(ai.map(x => x.top)).size === 1 && Math.max(...ai.map(x => x.right)) <= 412, 'one row: ' + JSON.stringify(ai));
    const upper = await p.evaluate(() => el('shorts').getBoundingClientRect().bottom);
    assert(ai[0].top >= upper - 1, 'the AI floor is under the old one');
    await p.evaluate(() => { window._calls.length = 0; ['gpt', 'grok', 'grokbot', 'gemini', 'mine'].forEach(id => document.querySelector('#aishorts [data-ai="' + id + '"]').click()); });
    assert.deepStrictEqual(await p.evaluate(() => window._calls.filter(c => c[0] === 'open' || c[0] === 'launch').map(c => c[0] + ':' + JSON.parse(c[1])[0])), ['launch:a1', 'launch:a4', 'launch:a3', 'open:store:Gemini', 'open:home']);
    await p.setViewportSize({ width: 360, height: 800 });
    const narrowAi = await p.evaluate(() => { const r = [...document.querySelectorAll('#aishorts [data-ai],#shorts [data-short]')].map(b => b.getBoundingClientRect()); return { tops: new Set(r.map(x => Math.round(x.top))).size, right: Math.max(...r.map(x => x.right)), wide: document.documentElement.scrollWidth }; });
    assert(narrowAi.tops === 2 && narrowAi.right <= 360 && narrowAi.wide <= 360, 'two rows on a 360 px phone: ' + JSON.stringify(narrowAi));
    await p.setViewportSize({ width: 412, height: 900 });
    assert.deepStrictEqual(shortsPage.errors, []);
    await p.screenshot({ path: '/tmp/claude-0/s/394554366168/scratchpad/shorts_home.png' });
    await shortsPage.ctx.close();
  });
  await check('Today Brief opens the Home calendar even when no events are shown', async () => {
    const brief = await open(browser, '2026-12-07T09:00:00+09:00', true);
    const p = brief.page;
    const data = { weather: { code: 0, temp: 15, day: true }, env: { battery: 80 }, life: { heart: 60 } };
    const opens = () => p.evaluate(() => window._calls.filter(c => c[0] === 'open').map(c => JSON.parse(c[1])[0]));
    try {
      await p.setViewportSize({ width: 360, height: 800 });
      await p.evaluate(k => { launcher.board({ ...k, calendarOn: false }); launcher.goPage('오늘'); }, data);
      await p.clock.runFor(400);
      const link = p.getByRole('button', { name: '캘린더 열기', exact: true });
      await link.tap();
      assert.deepStrictEqual(await opens(), ['gcalendar'], 'the visible shortcut opens the same calendar as the Home date');
      await p.evaluate(k => {
        window._calls.length = 0;
        launcher.board({ ...k, next: { title: '테스트 일정', allDay: true }, eventsLeft: 1 });
      }, data);
      await p.locator('#today [data-go="calendar"]').tap();
      await link.tap();
      assert.deepStrictEqual(await opens(), ['calendar', 'gcalendar'], 'the event and the calendar shortcut keep their own destinations');
      await p.evaluate(k => launcher.board({ ...k, locked: true }), data);
      assert.strictEqual(await link.count(), 0, 'no Today Brief shortcut while locked');
      assert.deepStrictEqual(brief.errors, []);
    } finally { await brief.ctx.close(); }
  });
  const quietHome = await open(browser, '2026-12-07T04:50:00+09:00', true);
  await check('lower Home touches leave 퍼레 quiet without swallowing shortcuts or upper-scene taps', async () => {
    const p = quietHome.page;
    const result = await p.evaluate(() => {
      const b = boards[0], home = el('home'), library = home.querySelector('.lib-head');
      toPage(1, false); b._mood(''); b._following = false; b._awakeAt = Date.now() - 1000;
      const before = b._awakeAt;
      let called = 0; b._call = () => { called++; };
      function touch(target, x, y) {
        const args = {bubbles: true, cancelable: true, clientX: x, clientY: y};
        target.dispatchEvent(new PointerEvent('pointerdown', args));
        return target.dispatchEvent(new MouseEvent('click', args));
      }
      const shortcut = home.querySelector('[data-short=browser]');
      const s = shortcut.getBoundingClientRect(), x = Math.round(s.left + s.width / 2), y = Math.round(s.top + s.height / 2);
      b._lastTap = {t: Date.now(), x, y}; b._taps = [Date.now()];
      window._calls.length = 0;
      const accepted = touch(shortcut, x, y);
      const retained = window._calls.some(([name, args]) => name === 'open' && JSON.parse(args)[0] === 'browser');
      // Empty space beside controls is quiet too, not a call or a wake-up.
      const threshold = library.getBoundingClientRect().top;
      touch(home, 6, Math.round(threshold + 25));
      const dock = el('shelf').getBoundingClientRect();
      touch(document.querySelector('.dock'), Math.round(dock.left + 4), Math.round(dock.top + 5));
      const lower = [b._following, b._awakeAt === before, called, accepted, retained];
      b._lastTap = null; b._taps = [];
      touch(home, 6, Math.round(threshold - 18));
      return {lower, upper: [b._following, b._awakeAt > before, called]};
    });
    assert.deepStrictEqual(result, {lower: [false, true, 0, true, true], upper: [true, true, 1]});
    assert.deepStrictEqual(quietHome.errors, []);
  });
  await quietHome.ctx.close();

  // 준, 2026-11-28: "녹화하기가 너무 번거로워. 홈에 바로가기를 만들자 그걸 누르면 위성처럼 여러가지 팝업아이콘이 뜨고 그중 하나가
  // 녹화하기야", "팝업아이콘 구성은 녹화하기 녹음하기 …", then "화면캡쳐는 굳이 안 만들어도 되겠다".
  // At a phone's pixel density, so the preview for 준 is sharp.
  const satPage = await open(browser, '2026-11-28T10:00:00+09:00', true, null, 2.625);
  // 준, 2026-12-10: "녹화하기 녹음하기 바로가기 카메라모양 아이콘에 내 휴대폰 앱 카메라와 무음카메라도 팝업아이콘으로 뜨게 추가해줘".
  await check('녹화·녹음: a tap springs out 녹화하기 · 녹음하기 · 카메라 · 무음카메라 in an arc with tiny names, inside the screen at the row\'s edges; a tap outside or on it again folds them; each asks the app; a red dot and 정지 while one records', async () => {
    const p = satPage.page, SHOTS = '/tmp/claude-0/-home-user/138b3987-18a5-5339-9471-114de8ffce30/scratchpad/satellite';
    fs.mkdirSync(SHOTS, { recursive: true });
    const recAt = () => p.evaluate(() => { const r = document.querySelector('#shorts [data-short="rec"] .ic').getBoundingClientRect(); return { x: r.left + r.width / 2, y: r.top + r.height / 2, top: r.top, w: r.width }; });
    const sat = () => p.evaluate(() => [...document.querySelectorAll('#sat .sat-b')].map(b => {
      const r = b.getBoundingClientRect(), o = b.querySelector('.o').getBoundingClientRect(), l = b.querySelector('.l').getBoundingClientRect();
      return { act: b.dataset.act, label: b.querySelector('.l').textContent, stop: b.classList.contains('stop'), left: Math.min(r.left, l.left), right: Math.max(r.right, l.right), top: o.top, bottom: l.bottom, d: o.width, x: o.left + o.width / 2, y: o.top + o.height / 2 };
    }));
    const isOpen = () => p.evaluate(() => el('sat').classList.contains('on'));
    const tapRec = async () => { const r = await recAt(); await p.touchscreen.tap(r.x, r.y); await p.clock.runFor(400); };
    const inside = (items, why) => { const W = 412; for (const x of items) assert(x.left >= 0 && x.right <= W && x.top >= 0, why + ': ' + JSON.stringify(x)); };

    const r = await recAt();
    assert(r.w <= 44 && r.w >= 36, 'the shortcut is as small as the others: ' + r.w);
    await tapRec();
    assert(await isOpen(), 'a tap opens the satellite');
    let items = await sat();
    assert.deepStrictEqual(items.map(x => x.label), ['녹화하기', '녹음하기', '카메라', '무음카메라']);
    assert.deepStrictEqual(items.map(x => x.act), ['screen', 'audio', 'camera', 'silent']);
    for (const x of items) assert(x.d >= 36 && x.d <= 42, 'small round icons: ' + x.d);
    for (const x of items) assert(x.bottom <= r.top - 6, 'above the shortcut, names clear of the row: ' + JSON.stringify(x));
    for (const x of items) assert(x.right - x.left <= 66, 'each name fits under its icon: ' + JSON.stringify(x));
    for (let i = 1; i < items.length; i++) assert(Math.hypot(items[i].x - items[i - 1].x, items[i].y - items[i - 1].y) >= 64, 'apart, the names clear of each other: ' + JSON.stringify(items));
    assert(Math.abs(items[0].y - items[3].y) < 1 && Math.abs(items[1].y - items[2].y) < 1 && items[1].y < items[0].y, 'an arc above it: ' + JSON.stringify(items));
    assert(items[0].x < items[1].x && items[1].x < r.x && items[2].x > r.x && items[2].x < items[3].x, 'two on each side, left to right: ' + JSON.stringify(items));
    const dist = items.map(x => Math.round(Math.hypot(x.x - r.x, x.y - r.y)));
    assert(dist.every(v => Math.abs(v - dist[0]) <= 2), 'on one circle around it: ' + dist);
    inside(items, 'inside the screen');
    await p.screenshot({ path: SHOTS + '/satellite_open.png' });
    // A tap outside folds them; so does a tap on the shortcut again.
    await p.touchscreen.tap(40, 260); await p.clock.runFor(400);
    assert(!(await isOpen()), 'a tap outside folds them');
    await tapRec(); assert(await isOpen());
    await tapRec(); assert(!(await isOpen()), 'a tap on the shortcut again folds them');
    // Back folds them first.
    await tapRec(); assert.strictEqual(await p.evaluate(() => launcher.back()), true); await p.clock.runFor(400); assert(!(await isOpen()));
    // Each asks the app; the satellite folds at once. 카메라 and 무음카메라 ask for a camera, nothing recorded.
    for (const [act, call, arg] of [['screen', 'record', 'screen'], ['audio', 'record', 'audio'], ['camera', 'camera', 'phone'], ['silent', 'camera', 'silent']]) {
      await tapRec();
      await p.evaluate(() => { window._calls.length = 0; });
      const b = (await sat()).find(x => x.act === act);
      await p.touchscreen.tap(b.x, b.y);
      assert.deepStrictEqual(await p.evaluate(() => window._calls.filter(c => c[0] === 'record' || c[0] === 'camera').map(c => [c[0], JSON.parse(c[1])[0]])), [[call, arg]]);
      assert(!(await isOpen()), 'folded at once after ' + act + ' (before the sheet, the microphone question or the camera comes up)');
    }
    // At the row's edges the arc turns away from the edge and every icon with its name stays on screen.
    for (const side of ['flex-end', 'flex-start']) {
      await p.evaluate(s => { const box = el('shorts'), b = box.querySelector('[data-short="rec"]'); box.style.justifyContent = s; box.style.padding = '6px 2px';
        if (s === 'flex-start') box.prepend(b); else box.append(b); }, side);
      await tapRec();
      items = await sat();
      inside(items, 'at the ' + side + ' edge');
      const here = await recAt();
      assert(items.every(x => x.bottom <= here.top - 6), 'still above the row, clear of the other icons: ' + JSON.stringify(items));
      if (side === 'flex-end') await p.screenshot({ path: SHOTS + '/satellite_edge.png' });
      await tapRec();
    }
    await p.evaluate(() => { el('shorts').style.cssText = ''; drawShorts(); });
    // While 화면 녹화 is on: a red dot on the shortcut, and 녹화 정지 in its place.
    assert.strictEqual(await p.evaluate(() => document.querySelectorAll('#shorts [data-short="rec"] .dot').length), 0, 'no dot when nothing records');
    await p.evaluate(() => launcher.record({ screen: 'on', audio: '' }));
    const dot = await p.evaluate(() => { const b = document.querySelector('#shorts [data-short="rec"]'); return { dots: b.querySelectorAll('.dot.live').length, name: b.getAttribute('aria-label') }; });
    assert(dot.dots === 1 && /화면 녹화 중/.test(dot.name), 'a red dot, and it says so: ' + JSON.stringify(dot));
    await tapRec();
    items = await sat();
    assert.deepStrictEqual(items.map(x => x.label), ['녹화 정지', '녹음하기', '카메라', '무음카메라']);
    assert(items[0].stop, '정지 in red');
    assert.strictEqual(await p.evaluate(() => getComputedStyle(el('satVeil')).opacity), '1', 'the rest of the screen dims under it');
    await p.screenshot({ path: SHOTS + '/satellite_recording.png' });
    await p.evaluate(() => { window._calls.length = 0; });
    await p.touchscreen.tap(items[0].x, items[0].y);
    assert.deepStrictEqual(await p.evaluate(() => window._calls.filter(c => c[0] === 'record').map(c => JSON.parse(c[1])[0])), ['screenStop']);
    // 녹음 paused: still the dot, 녹음 정지 in its place; the open satellite follows the app's word at once.
    await tapRec();
    await p.evaluate(() => launcher.record({ screen: '', audio: 'paused' }));
    assert.deepStrictEqual((await sat()).map(x => x.label), ['녹화하기', '녹음 정지', '카메라', '무음카메라']);
    assert(/녹음 일시정지/.test(await p.evaluate(() => document.querySelector('#shorts [data-short="rec"]').getAttribute('aria-label'))));
    await tapRec();
    await p.evaluate(() => launcher.record({ screen: '', audio: '' }));
    assert.strictEqual(await p.evaluate(() => document.querySelectorAll('#shorts .dot').length), 0, 'gone when nothing records');
    assert.deepStrictEqual(satPage.errors, []);
    await satPage.ctx.close();
  });
  // 준, 2026-11-29: "홈에 에이전트 실행 바로가기 버튼 만들어줘. 그 버튼을 누르면 정해둔 기능 버튼이 위성 팝업 버튼으로 뜨고, 그 중 하나는
  // grok으로 x포함해서 최신 증시 관련 뉴스만 알려주기. 최신일수록 좋고 12시간 이내 뉴스로만."
  const agentPage = await open(browser, '2026-11-29T15:04:00+09:00', true, null, 2.625);
  await check('에이전트: a tap springs out the presets the user set (증시 뉴스) and 편집 in an arc inside the screen; a tap outside folds them; a preset asks the app with its id, 편집 for the sheet; more presets take a wider arc, still on screen and clear of the row; its run shows as a job line', async () => {
    const p = agentPage.page, SHOTS = '/tmp/claude-0/-home-user/138b3987-18a5-5339-9471-114de8ffce30/scratchpad/agent';
    fs.mkdirSync(SHOTS, { recursive: true });
    const at = () => p.evaluate(() => { const b = document.querySelector('#shorts [data-short="agent"]'), r = b.querySelector('.ic').getBoundingClientRect(); return { x: r.left + r.width / 2, y: r.top + r.height / 2, top: r.top, w: r.width, h: r.height, name: b.getAttribute('aria-label') }; });
    const sat = () => p.evaluate(() => [...document.querySelectorAll('#sat .sat-b')].map(b => {
      const r = b.getBoundingClientRect(), o = b.querySelector('.o').getBoundingClientRect(), l = b.querySelector('.l').getBoundingClientRect();
      return { act: b.dataset.act, id: b.dataset.id || '', label: b.querySelector('.l').textContent, left: Math.min(r.left, l.left), right: Math.max(r.right, l.right), top: o.top, bottom: l.bottom, lw: l.width, d: o.width, x: o.left + o.width / 2, y: o.top + o.height / 2 };
    }));
    const isOpen = () => p.evaluate(() => el('sat').classList.contains('on'));
    const tap = async () => { const r = await at(); await p.touchscreen.tap(r.x, r.y); await p.clock.runFor(400); };
    const inside = (items, why) => { for (const x of items) assert(x.left >= 0 && x.right <= 412 && x.top >= 0, why + ': ' + JSON.stringify(x)); };
    const clear = (items, r, why) => { for (const x of items) assert(x.bottom <= r.top - 6, why + ', names clear of the row: ' + JSON.stringify(x)); };
    // On one circle around it (slid in from the screen's edge as a whole: around the point above it, then).
    const round = (items, r) => { const cx = (Math.min(...items.map(x => x.x)) + Math.max(...items.map(x => x.x))) / 2, d = items.map(x => Math.round(Math.hypot(x.x - cx, x.y - r.y)));
      assert(Math.abs(cx - r.x) <= 60 && d.every(v => Math.abs(v - d[0]) <= 2), 'on one circle around it: ' + d + ' (' + Math.round(cx - r.x) + ' px aside)'); };
    const r = await at();
    assert(r.w <= 44 && r.w >= 36 && r.h <= 44, 'as small as the other home buttons: ' + JSON.stringify(r));
    assert.strictEqual(r.name, '에이전트 열기');
    await tap();
    assert(await isOpen(), 'a tap opens its satellite');
    assert.strictEqual(await p.evaluate(() => el('sat').getAttribute('aria-label')), '에이전트');
    let items = await sat();
    assert.deepStrictEqual(items.map(x => x.label), ['증시 뉴스', '편집'], 'the preset there is first (before the app says its list), then 편집');
    assert.deepStrictEqual(items.map(x => x.act), ['run', 'edit']);
    for (const x of items) assert(x.d >= 36 && x.d <= 42, 'small round icons: ' + x.d);
    clear(items, r, 'above the shortcut');
    assert(Math.abs(items[0].y - items[1].y) < 1 && items[0].x < r.x && items[1].x > r.x, 'an arc above it, one on each side: ' + JSON.stringify(items));
    round(items, r);
    inside(items, 'inside the screen');
    assert.strictEqual(await p.evaluate(() => getComputedStyle(el('satVeil')).opacity), '1', 'the rest of the screen dims under it');
    await p.screenshot({ path: SHOTS + '/agent_open.png' });
    // A tap outside folds them; back does too.
    await p.touchscreen.tap(40, 260); await p.clock.runFor(400);
    assert(!(await isOpen()), 'a tap outside folds them');
    await tap(); assert.strictEqual(await p.evaluate(() => launcher.back()), true); await p.clock.runFor(400); assert(!(await isOpen()), 'back folds them');
    // 증시 뉴스: the app is asked with its id, the satellite folded at once; 편집 asks for the presets' sheet.
    await tap();
    await p.evaluate(() => { window._calls.length = 0; });
    let b = (await sat()).find(x => x.label === '증시 뉴스');
    await p.touchscreen.tap(b.x, b.y);
    assert.deepStrictEqual(await p.evaluate(() => window._calls.filter(c => c[0] === 'agent').map(c => JSON.parse(c[1]))), [['stocknews']], 'the preset\'s id');
    assert(!(await isOpen()), 'folded at once');
    await tap();
    await p.evaluate(() => { window._calls.length = 0; });
    b = (await sat()).find(x => x.act === 'edit');
    await p.touchscreen.tap(b.x, b.y);
    assert.deepStrictEqual(await p.evaluate(() => window._calls.filter(c => c[0] === 'agentEdit' || c[0] === 'agent').map(c => c[0])), ['agentEdit']);
    assert(!(await isOpen()));
    // The app's list: three presets (one with a long name) and 편집, on one wider arc, apart, clear of the row and on screen.
    await p.evaluate(() => launcher.agents([{ id: 'stocknews', name: '증시 뉴스' }, { id: 'a1b2', name: '코인 시세' }, { id: 'a3c4', name: '오늘 서울 날씨와 미세먼지 알려줘' }, { id: '', name: 'no id' }, null]));
    await tap();
    items = await sat();
    assert.deepStrictEqual(items.map(x => x.label), ['증시 뉴스', '코인 시세', '오늘 서울 날씨와 미세먼지 알려줘', '편집'], 'the app\'s presets, the broken ones left out');
    assert.deepStrictEqual(items.map(x => x.id), ['stocknews', 'a1b2', 'a3c4', '']);
    clear(items, r, 'four above the shortcut'); inside(items, 'four inside the screen'); round(items, r);
    for (let i = 1; i < items.length; i++) assert(Math.hypot(items[i].x - items[i - 1].x, items[i].y - items[i - 1].y) >= 62, 'apart: ' + JSON.stringify([items[i - 1], items[i]]));
    assert(items.every(x => x.lw <= 64.5), 'a long name cut to its icon\'s width: ' + items.map(x => x.lw));
    await p.screenshot({ path: SHOTS + '/agent_many.png' });
    await p.evaluate(() => { window._calls.length = 0; });
    b = items.find(x => x.id === 'a1b2'); await p.touchscreen.tap(b.x, b.y);
    assert.deepStrictEqual(await p.evaluate(() => window._calls.filter(c => c[0] === 'agent').map(c => JSON.parse(c[1])[0])), ['a1b2']);
    // Nine presets: more circles around the first, everything still on screen, above the row, none on another.
    await p.evaluate(() => launcher.agents([1, 2, 3, 4, 5, 6, 7, 8, 9].map(i => ({ id: 'a' + i, name: '할 일 ' + i }))));
    await tap();
    items = await sat();
    assert.strictEqual(items.length, 10);
    clear(items, r, 'ten above the shortcut'); inside(items, 'ten inside the screen');
    for (let i = 0; i < items.length; i++) for (let j = i + 1; j < items.length; j++) assert(Math.hypot(items[i].x - items[j].x, items[i].y - items[j].y) >= 56, 'none on another: ' + JSON.stringify([items[i], items[j]]));
    await p.screenshot({ path: SHOTS + '/agent_ten.png' });
    await tap();
    // At the row's edges the arc slides in.
    await p.evaluate(() => launcher.agents([{ id: 'stocknews', name: '증시 뉴스' }]));
    for (const side of ['flex-end', 'flex-start']) {
      await p.evaluate(s => { const box = el('shorts'), b = box.querySelector('[data-short="agent"]'); box.style.justifyContent = s; box.style.padding = '6px 2px';
        if (s === 'flex-start') box.prepend(b); else box.append(b); }, side);
      await tap();
      items = await sat();
      inside(items, 'at the ' + side + ' edge'); clear(items, await at(), 'at the ' + side + ' edge');
      await tap();
    }
    await p.evaluate(() => { el('shorts').style.cssText = ''; drawShorts(); });
    // Open, a recording's word changes nothing in it; 녹화·녹음's satellite still has its own two.
    await tap();
    await p.evaluate(() => launcher.record({ screen: 'on', audio: '' }));
    assert.deepStrictEqual((await sat()).map(x => x.label), ['증시 뉴스', '편집']);
    await tap();
    await p.evaluate(() => { const r = document.querySelector('#shorts [data-short="rec"] .ic').getBoundingClientRect(); window._rec = { x: r.left + r.width / 2, y: r.top + r.height / 2 }; });
    const rec = await p.evaluate(() => window._rec); await p.touchscreen.tap(rec.x, rec.y); await p.clock.runFor(400);
    assert.deepStrictEqual((await sat()).map(x => x.label), ['녹화 정지', '녹음하기', '카메라', '무음카메라']);
    await p.touchscreen.tap(40, 260); await p.clock.runFor(400);
    await p.evaluate(() => launcher.record({ screen: '', audio: '' }));
    // Its run is one of 퍼레's jobs: "● 증시 뉴스 찾는 중" with 중지 under the search, then a word a tap opens (AgentRunner, BuddyJobs.AGENT).
    await p.clock.runFor(60000);
    await p.evaluate(() => launcher.jobs([{ id: 'j9', kind: 'agent', line: '증시 뉴스 찾는 중', state: 'running', stop: true, open: false }]));
    const line = await p.evaluate(() => { const l = document.querySelector('#jobs .job-line'), r = l.getBoundingClientRect(); return { text: l.textContent.replace(/\s+/g, ' ').trim(), h: r.height, right: r.right }; });
    assert(line.text === '증시 뉴스 찾는 중중지' && line.h <= 34 && line.right <= 412 - 16, 'its line: ' + JSON.stringify(line));
    await p.screenshot({ path: SHOTS + '/agent_running.png' });
    // 준, 2026-11-30: "에이전트 눌러도 검색중이라고만 뜨고 뉴스는 안 떠". As Grok works its line says what it does and counts its
    // time (since: when it started), still one short line; a tap opens its sheet while it runs.
    await p.evaluate(() => launcher.jobs([{ id: 'j9', kind: 'agent', line: '증시 뉴스 · 웹 2번 · X 3번 검색', state: 'running', stop: true, open: true, since: Date.now() - 42000 }]));
    const timed = () => p.evaluate(() => { const l = document.querySelector('#jobs .job-line'), r = l.getBoundingClientRect(); return { text: l.textContent.replace(/\s+/g, ' ').trim(), h: r.height, right: r.right, time: l.querySelector('b').textContent }; });
    let live = await timed();
    assert(live.text === '증시 뉴스 · 웹 2번 · X 3번 검색0:42중지' && live.h <= 34 && live.right <= 412 - 16, 'its line with its time: ' + JSON.stringify(live));
    await p.clock.runFor(1000);
    assert.strictEqual((await timed()).time, '0:43', 'its time goes on by itself');
    await p.clock.runFor(60000);
    assert.strictEqual((await timed()).time, '1:43');
    await p.screenshot({ path: SHOTS + '/agent_running_live.png' });
    await p.evaluate(() => { window._calls.length = 0; document.querySelector('#jobs .job').click(); });
    assert.deepStrictEqual(await p.evaluate(() => window._calls.filter(c => c[0] === 'open').map(c => JSON.parse(c[1])[0])), ['job:j9'], 'its line opens its sheet while it runs');
    await p.evaluate(() => { launcher.jobs([{ id: 'j9', kind: 'agent', line: '증시 뉴스 · 끝났어', state: 'done', stop: false, open: true }]); launcher.jobDone({ id: 'j9', text: '증시 뉴스 찾았어! 눌러 봐', go: 'job:j9' }); });
    assert.strictEqual(await p.evaluate(() => document.querySelector('#jobs b')), null, 'an ended one has no time');
    await p.clock.runFor(300);
    assert((await p.evaluate(() => document.querySelector('.bubble').textContent)).startsWith('증시 뉴스 찾았어! 눌러 봐'));
    await p.evaluate(() => { window._calls.length = 0; document.querySelector('.bubble').click(); });
    assert.deepStrictEqual(await p.evaluate(() => window._calls.filter(c => c[0] === 'open').map(c => JSON.parse(c[1])[0])), ['job:j9'], 'the word opens its result');
    await p.evaluate(() => { window._calls.length = 0; document.querySelector('#jobs .job').click(); });
    assert.deepStrictEqual(await p.evaluate(() => window._calls.filter(c => c[0] === 'open').map(c => JSON.parse(c[1])[0])), ['job:j9'], 'so does its line');
    assert.deepStrictEqual(agentPage.errors, []);
    await agentPage.ctx.close();
  });
  // 준, 2026-12-02: "에이전트 바로가기를 터치만 해도 팝업이 뜨고 그 상태에서 드래그해서 화살표가 드래그 하는 방향으로 가고 해당 에이전트가
  // 열리게 해줘", "기존의 터치 => 위성버튼 터치 방식도 그대로 쓰고". The finger as the phone sends it (touch through the browser, so the
  // page's own paging and scroll would take a drag they are allowed to).
  const dragPage = await open(browser, '2026-12-02T09:30:00+09:00', true, null, 2.625);
  await check('위성 끌기: a press opens the satellite before release; dragging aims an arrow and the satellite that way; let go opens it once; let go with none aimed leaves it open for a tap; the page neither turns nor scrolls; a cancelled touch folds it; 녹화·녹음 the same', async () => {
    const p = dragPage.page, cdp = await dragPage.ctx.newCDPSession(p), SHOTS = path.join(__dirname, '../../build/sat-drag');
    fs.mkdirSync(SHOTS, { recursive: true });
    const touch = (type, x, y) => cdp.send('Input.dispatchTouchEvent', { type, touchPoints: type === 'touchEnd' || type === 'touchCancel' ? [] : [{ x, y, id: 1 }] });
    const settle = async () => { await new Promise(r => setTimeout(r, 400)); await p.clock.runFor(400); };
    const at = id => p.evaluate(id => { const r = document.querySelector('#shorts [data-short="' + id + '"] .ic').getBoundingClientRect(); return { x: r.left + r.width / 2, y: r.top + r.height / 2 }; }, id);
    const sat = () => p.evaluate(() => [...document.querySelectorAll('#sat .sat-b')].map(b => { const o = b.querySelector('.o').getBoundingClientRect();
      return { act: b.dataset.act, id: b.dataset.id || '', label: b.querySelector('.l').textContent, aim: b.classList.contains('aim'), x: o.left + o.width / 2, y: o.top + o.height / 2, bold: getComputedStyle(b.querySelector('.l')).fontWeight }; }));
    const isOpen = () => p.evaluate(() => el('sat').classList.contains('on'));
    const arrow = () => p.evaluate(() => { const a = el('satAim'), m = /rotate\(([-\d.]+)rad\)/.exec(a.style.transform || ''); return { on: a.classList.contains('on') && getComputedStyle(a).opacity === '1', ang: m ? +m[1] : null }; });
    const calls = name => p.evaluate(n => window._calls.filter(c => c[0] === n).map(c => JSON.parse(c[1])), name);
    const where = () => p.evaluate(() => ({ left: el('pages').scrollLeft, page: pageAt, top: el('home').scrollTop, inner: el('home').querySelector('.inner').scrollTop }));
    // Step by step, as a finger moves.
    const drag = async (from, to, n = 8) => { for (let i = 1; i <= n; i++) { await touch('touchMove', from.x + (to.x - from.x) * i / n, from.y + (to.y - from.y) * i / n); } await new Promise(r => setTimeout(r, 30)); };
    await p.evaluate(() => launcher.agents([{ id: 'stocknews', name: '증시 뉴스' }, { id: 'a1b2', name: '코인 시세' }, { id: 'a3c4', name: '환율' }]));
    const c = await at('agent'), before = await where();
    // Press: open at once, before the finger lifts.
    await touch('touchStart', c.x, c.y); await new Promise(r => setTimeout(r, 30));
    assert(await isOpen(), 'a press opens the satellite before release');
    await p.clock.runFor(100); // (the spring out starts on the next frames: the test's clock runs them)
    let items = await sat();
    assert.deepStrictEqual(items.map(x => x.label), ['증시 뉴스', '코인 시세', '환율', '편집']);
    assert(items.every(x => !x.aim) && !(await arrow()).on, 'nothing aimed, no arrow, while the finger stays put');
    // Drag toward the 2nd preset: it grows, its name bolder, the arrow points at it; the others stay as they were.
    const t = items[1], toward = { x: c.x + (t.x - c.x) * 0.6, y: c.y + (t.y - c.y) * 0.6 };
    await p.evaluate(() => { window._calls.length = 0; });
    await drag(c, toward);
    items = await sat();
    assert.deepStrictEqual(items.map(x => x.aim), [false, true, false, false], 'the 2nd preset aimed: ' + JSON.stringify(items));
    assert(+items[1].bold > +items[0].bold, 'its name bolder: ' + items.map(x => x.bold));
    const ar = await arrow(), want = Math.atan2(t.y - c.y, t.x - c.x);
    assert(ar.on && Math.abs(ar.ang - want) < 0.12, 'the arrow points at it: ' + JSON.stringify(ar) + ' want ' + want.toFixed(3));
    await p.screenshot({ path: SHOTS + '/aim.png' });
    assert.deepStrictEqual(await calls('agent'), [], 'nothing opened while held');
    // Let go: that preset's sheet, once; folded.
    await touch('touchEnd'); await settle();
    assert.deepStrictEqual(await calls('agent'), [['a1b2']], 'let go opens the aimed preset once');
    assert.deepStrictEqual(await calls('agentEdit'), []);
    assert(!(await isOpen()), 'folded after it opens');
    assert.deepStrictEqual(await where(), before, 'the page neither turned nor scrolled under the drag');
    // A drag sends no click to let go of: a later keyboard or screen reader click on the shortcut still opens it, and folds it.
    await p.clock.runFor(1000);
    await p.evaluate(() => document.querySelector('#shorts [data-short="agent"]').click()); await settle();
    assert(await isOpen(), 'a keyboard click after a drag still opens it');
    await p.evaluate(() => document.querySelector('#shorts [data-short="agent"]').click()); await settle();
    assert(!(await isOpen()), 'and folds it');
    // The arrow turns to the satellite it aims at, not along the finger: straight right aims one up and to the right.
    await touch('touchStart', c.x, c.y); await p.clock.runFor(100);
    await drag(c, { x: c.x + 60, y: c.y }, 6);
    items = await sat();
    const side = items.findIndex(x => x.aim), sar = await arrow();
    assert(side >= 0, 'straight right aims one: ' + JSON.stringify(items));
    const sideWant = Math.atan2(items[side].y - c.y, items[side].x - c.x);
    assert(Math.abs(sideWant) > 0.3 && sar.on && Math.abs(sar.ang - sideWant) < 0.05, 'the arrow points at the one that grew: ' + JSON.stringify(sar) + ' want ' + sideWant.toFixed(3));
    await touch('touchCancel'); await settle();
    await p.evaluate(() => { window._calls.length = 0; });
    // Let go fires the one that grew, even when the finger lifts somewhere else (no last move to there).
    await p.evaluate(() => { addEventListener('pointerdown', e => { window._pid = e.pointerId; }, true); });
    await touch('touchStart', c.x, c.y); await p.clock.runFor(100);
    items = await sat();
    await drag(c, toward);
    assert.deepStrictEqual((await sat()).map(x => x.aim), [false, true, false, false]);
    await p.evaluate(e => document.body.dispatchEvent(new PointerEvent('pointerup', { pointerId: window._pid, isPrimary: true, pointerType: 'touch', clientX: e.x, clientY: e.y, bubbles: true })), items[3]);
    await touch('touchEnd'); await settle();
    assert.deepStrictEqual([await calls('agent'), await calls('agentEdit')], [[['a1b2']], []], 'the one that grew opens, not the one under the lift');
    assert(!(await isOpen()));
    // A sideways drag (where the pages would turn) aims and keeps the page: to 편집 on the right, then let go there.
    await touch('touchStart', c.x, c.y); await p.clock.runFor(100);
    items = await sat();
    const e = items[3];
    await drag(c, { x: c.x + (e.x - c.x) * 1.0, y: c.y + (e.y - c.y) * 1.0 }, 10);
    assert.deepStrictEqual((await sat()).map(x => x.aim), [false, false, false, true], 'dragged onto 편집, it is aimed');
    await touch('touchEnd'); await settle();
    assert.deepStrictEqual(await calls('agentEdit'), [[]], '편집 opens the presets\' sheet once');
    assert.deepStrictEqual(await where(), before, 'still the same page');
    // A plain tap: open, and it stays open; then a tap on a satellite fires it (the old way).
    await p.evaluate(() => { window._calls.length = 0; });
    await touch('touchStart', c.x, c.y); await touch('touchEnd'); await settle();
    assert(await isOpen(), 'a plain tap leaves it open (the click after the press does not fold it)');
    items = await sat();
    await p.touchscreen.tap(items[0].x, items[0].y); await settle();
    assert.deepStrictEqual(await calls('agent'), [['stocknews']], 'then a tap on a satellite opens it');
    assert(!(await isOpen()));
    // Let go near the middle, or dragged away from all of them (down): nothing opens, it stays open; a tap on the shortcut folds it.
    for (const off of [{ x: 7, y: -6 }, { x: 0, y: 90 }]) {
      await touch('touchStart', c.x, c.y); await drag(c, { x: c.x + off.x, y: c.y + off.y }, 5);
      assert((await sat()).every(x => !x.aim), 'nothing aimed at ' + JSON.stringify(off));
      await touch('touchEnd'); await settle();
      assert(await isOpen(), 'still open after letting go at ' + JSON.stringify(off));
      assert.deepStrictEqual((await calls('agent')).length + (await calls('agentEdit')).length, 1, 'nothing more opened');
      await p.touchscreen.tap(c.x, c.y); await settle();
      assert(!(await isOpen()), 'a tap on the shortcut (under the veil) folds it as before');
    }
    // Open after a tap, a press on the shortcut (under the veil) is held again: dragged to a satellite and let go, it opens it.
    await p.evaluate(() => { window._calls.length = 0; });
    await p.touchscreen.tap(c.x, c.y); await settle();
    assert(await isOpen());
    await touch('touchStart', c.x, c.y); await drag(c, toward);
    assert.deepStrictEqual((await sat()).map(x => x.aim), [false, true, false, false], 'held again over the veil, the drag aims');
    await touch('touchEnd'); await settle();
    assert.deepStrictEqual(await calls('agent'), [['a1b2']], 'and let go opens it');
    assert(!(await isOpen()));
    assert.deepStrictEqual(await where(), before, 'the page stayed');
    // A cancelled touch folds it cleanly.
    await touch('touchStart', c.x, c.y); await drag(c, toward, 4);
    await touch('touchCancel'); await settle();
    assert(!(await isOpen()), 'a cancelled touch folds it');
    assert(!(await arrow()).on);
    assert.deepStrictEqual((await calls('agent')).length, 1, 'nothing opened by the cancel');
    // 녹화·녹음 the same: held, dragged to 녹음하기, let go.
    const r = await at('rec');
    await p.evaluate(() => { window._calls.length = 0; });
    await touch('touchStart', r.x, r.y);
    assert(await isOpen(), 'a press opens 녹화·녹음 too');
    await p.clock.runFor(100);
    items = await sat();
    assert.deepStrictEqual(items.map(x => x.act), ['screen', 'audio', 'camera', 'silent']);
    await drag(r, { x: r.x + (items[1].x - r.x) * 0.5, y: r.y + (items[1].y - r.y) * 0.5 });
    assert.deepStrictEqual((await sat()).map(x => x.aim), [false, true, false, false]);
    await touch('touchEnd'); await settle();
    assert.deepStrictEqual(await calls('record'), [['audio']], '녹음하기, once');
    assert(!(await isOpen()));
    // and 무음카메라 the same way: dragged toward it, let go.
    await p.evaluate(() => { window._calls.length = 0; });
    await touch('touchStart', r.x, r.y); await p.clock.runFor(100);
    items = await sat();
    await drag(r, { x: r.x + (items[3].x - r.x) * 0.5, y: r.y + (items[3].y - r.y) * 0.5 });
    assert.deepStrictEqual((await sat()).map(x => x.aim), [false, false, false, true]);
    await touch('touchEnd'); await settle();
    assert.deepStrictEqual(await calls('camera'), [['silent']], '무음카메라, once');
    assert.deepStrictEqual(await calls('record'), [], 'nothing recorded');
    assert(!(await isOpen()));
    assert.deepStrictEqual(await where(), before, 'the page stayed');
    assert.deepStrictEqual(dragPage.errors, []);
    await dragPage.ctx.close();
  });
  // 준, 2026-11-27: "배민에서 배달한걸 못알아채네" (the status bar said 조리완료, 퍼레 said "휴, 땀 났다").
  const food = await open(browser, '2026-11-27T17:55:00+09:00', true);
  await check('food on its way (배민 조리완료): the small pill says when it comes (a tap opens 배민); 퍼레 says it in passing, once as it sets off and once as it comes, each gone in a few seconds', async () => {
    const p = food.page;
    const board = (stage, line, min) => p.evaluate(([stage, line, min]) => { const at = Date.now(); launcher.board({ weather: { code: 0, temp: 15, day: false }, env: { battery: 80 }, life: { heart: 60 },
      delivery: { app: 'com.sampleapp', name: '배민', stage, eta: at + min * 60000, when: '6:40', at, line } }); }, [stage, line, min]);
    const bubble = () => p.evaluate(() => { const b = document.querySelector('.bubble'); return b.classList.contains('on') ? b.textContent : ''; });
    await p.clock.runFor(60000);                       // the opening greeting well past (one word in 45 s)
    await board('ready', '음식 다 됐대, 라이더님 기다리는 중', 45);
    await p.clock.runFor(1500);
    assert(!(await bubble()).includes('음식 다 됐대'), 'the stages before it sets off are not said');
    const pill = await p.evaluate(() => { const b = document.querySelector('.mini-pill.deliv'); if (!b) return null; const r = b.getBoundingClientRect(); return {text: b.textContent.trim(), h: Math.round(r.height)}; });
    assert(pill && pill.text === '배민 6:40 도착', 'the pill: ' + JSON.stringify(pill));
    assert(pill.h <= 40, 'a small pill: ' + pill.h);
    await p.evaluate(() => { window._calls.length = 0; document.querySelector('.mini-pill.deliv').click(); });
    assert.deepStrictEqual(await p.evaluate(() => window._calls.filter(c => c[0] === 'open').map(c => JSON.parse(c[1])[0])), ['delivery:com.sampleapp']);
    await p.clock.runFor(50000);
    await board('onway', '배달 출발했대, 6:40쯤 온대 🛵', 20);
    await p.clock.runFor(1200);
    assert((await bubble()).includes('출발했대'), 'said as it sets off');
    await p.clock.runFor(3000);
    assert.strictEqual(await bubble(), '', 'gone in a few seconds');
    await p.clock.runFor(50000);
    await board('near', '배달 곧 온대!', 3);
    await p.clock.runFor(1500);
    assert(!(await bubble()).includes('곧 온대'), 'close by: not said again');
    await p.clock.runFor(50000);
    await board('done', '배달 왔대, 맛있게 먹어 🍚', 0);
    await p.clock.runFor(1200);
    assert((await bubble()).includes('배달 왔대'), 'said as it comes');
    assert.strictEqual(await p.evaluate(() => document.querySelector('.mini-pill.deliv').textContent.trim()), '배민 배달 완료');
    await food.ctx.close();
  });
  // 준's plan, 알림을 행동으로 (stage 1): a parcel out today, a booking made, a plan set in a messenger, read from the phone's
  // notices (core/NoticeActions) and each one tap of action; said in passing as the food is.
  const acts = await open(browser, '2026-11-27T13:05:00+09:00', true);
  await check('알림을 행동으로: at most two small pills, the most useful first, each one tap; every event said once in passing and gone in a few seconds', async () => {
    const p = acts.page;
    const plan = { kind: 'plan', stage: 'set', key: 'm1a2b', line: '민수랑 내일 19:00 약속 생겼네', lineKey: 'act:plan:m1a2b:set', go: 'act:calendar:m1a2b', rank: 88,
      pills: [{ label: '약속', word: '일정에 넣기', go: 'act:calendar:m1a2b', rank: 72, icon: 'calendar' }, { label: '민수', word: '답장', go: 'act:reply:m1a2b', rank: 88, icon: 'reply' }] };
    const out = { kind: 'parcel', stage: 'out', key: 'p3c4d', line: '‘무선 이어폰’ 오늘 2~4시쯤 온대 📦', lineKey: 'act:parcel:p3c4d:out', go: 'act:open:p3c4d', rank: 78,
      pills: [{ label: '택배', word: '오늘 도착', go: 'act:open:p3c4d', rank: 78, icon: 'parcel' }] };
    const booked = { kind: 'booking', stage: 'booked', key: 'b5e6f', line: '', lineKey: 'act:booking:b5e6f:booked', go: 'act:calendar:b5e6f', rank: 70,
      pills: [{ label: 'KTX', word: '일정에 넣기', go: 'act:calendar:b5e6f', rank: 70, icon: 'calendar' }] };
    const board = list => p.evaluate(list => { const at = Date.now(); launcher.board({ weather: { code: 0, temp: 12, day: true }, env: { battery: 80 }, life: { heart: 60 }, noticeCount: 3,
      acts: list.map(a => Object.assign({ at }, a)) }); }, list);
    const bubble = () => p.evaluate(() => { const b = document.querySelector('.bubble'); return b.classList.contains('on') ? b.textContent : ''; });
    const pills = () => p.evaluate(() => [...document.querySelectorAll('#minis .mini-pill.act')].map(b => { const r = b.getBoundingClientRect(); return { text: b.textContent.trim(), go: b.dataset.go, h: Math.round(r.height), right: Math.round(r.right) }; }));
    await p.clock.runFor(60000);                       // the opening greeting well past (one word in 45 s)
    await board([out, booked, plan]);
    await p.clock.runFor(1200);
    let shown = await pills();
    assert.deepStrictEqual(shown.map(x => x.text), ['민수 답장', '택배 오늘 도착'], 'the two most useful: ' + JSON.stringify(shown));
    for (const x of shown) assert(x.h <= 40, 'a small pill: ' + JSON.stringify(x));
    assert(await p.evaluate(() => !!document.querySelector('#minis [data-mini="notices"]')), '알림 stays beside them');
    assert(await p.evaluate(() => Math.max(...[...document.querySelectorAll('#minis .mini-pill')].map(b => b.getBoundingClientRect().right)) <= innerWidth), 'nothing past the screen');
    assert(await p.evaluate(() => document.documentElement.scrollWidth <= innerWidth), 'no page wider than the screen');
    assert.strictEqual(await bubble(), '민수랑 내일 19:00 약속 생겼네 ›', 'the plan said in passing (a tap on it fills the calendar)');
    await p.clock.runFor(3600);
    assert(!(await bubble()).includes('약속 생겼네'), 'gone in a few seconds');
    await p.evaluate(() => { window._calls.length = 0; [...document.querySelectorAll('#minis .mini-pill.act')].find(b => b.textContent.includes('택배')).click(); });
    assert.deepStrictEqual(await p.evaluate(() => window._calls.filter(c => c[0] === 'open').map(c => JSON.parse(c[1])[0])), ['act:open:p3c4d'], 'one tap opens the parcel');
    await p.evaluate(() => { window._calls.length = 0; [...document.querySelectorAll('#minis .mini-pill.act')].find(b => b.textContent.includes('답장')).click(); });
    assert.deepStrictEqual(await p.evaluate(() => window._calls.filter(c => c[0] === 'open').map(c => JSON.parse(c[1])[0])), ['act:reply:m1a2b'], 'one tap opens the reply');
    await p.clock.runFor(46000);
    await board([out, booked, plan]);
    await p.clock.runFor(1200);
    assert((await bubble()).startsWith('‘무선 이어폰’ 오늘'), 'the parcel next, once: ' + await bubble());
    await p.clock.runFor(3600);
    assert(!(await bubble()).includes('무선 이어폰'), 'gone again');
    await p.clock.runFor(46000);
    await board([out, booked, plan]);
    await p.clock.runFor(1200);
    assert(!/약속 생겼네|무선 이어폰/.test(await bubble()), 'each said only once: ' + await bubble());
    // It came: a new stage, said once; the booking's pill comes up when the plan has been put in the calendar.
    const came = Object.assign({}, out, { stage: 'done', line: '택배 문 앞에 왔대 📦', lineKey: 'act:parcel:p3c4d:done', rank: 60, pills: [{ label: '택배', word: '도착', go: 'act:open:p3c4d', rank: 60, icon: 'parcel' }] });
    const inCalendar = Object.assign({}, plan, { pills: [plan.pills[1]], line: '' });
    await p.clock.runFor(46000);
    await board([came, booked, inCalendar]);
    await p.clock.runFor(1200);
    assert.strictEqual(await bubble(), '택배 문 앞에 왔대 📦 ›', 'said as it comes');
    shown = await pills();
    assert.deepStrictEqual(shown.map(x => x.text), ['민수 답장', 'KTX 일정에 넣기'], 'the booking now second: ' + JSON.stringify(shown));
    const shots = process.env.SHOTS || require('os').tmpdir();
    await p.screenshot({ path: path.join(shots, 'launcher-acts-line.png') });
    await p.clock.runFor(3600);
    assert(!(await bubble()).includes('문 앞에 왔대'), 'gone in a few seconds');
    await p.screenshot({ path: path.join(shots, 'launcher-acts.png') });
    // Locked: none of it.
    await p.evaluate(() => launcher.board({ locked: true, weather: { code: 0, temp: 12, day: true }, env: { battery: 80 }, life: { heart: 60 }, acts: [{ kind: 'parcel', key: 'p1', line: '택배 오늘 온대', lineKey: 'x', pills: [{ label: '택배', word: '오늘 도착', go: 'act:open:p1', rank: 78 }] }] }));
    assert.strictEqual((await pills()).length, 0, 'nothing on the lock screen');
    assert.deepStrictEqual(acts.errors, []);
    await acts.ctx.close();
  });
  // 문 하나 (준): the jobs 퍼레 took on (BuddyJobs), whichever engine runs them, have one look on the home screen.
  const jobs = await open(browser, '2026-11-27T15:00:00+09:00', true);
  await check('퍼레\'s jobs: a small line under the search ("● 배민 담는 중 · 3단계" with 중지; a tap opens its result); when one ends, one word in passing that a tap opens, gone in a few seconds', async () => {
    const p = jobs.page;
    const line = () => p.evaluate(() => [...document.querySelectorAll('#jobs .job-line')].map(l => { const r = l.getBoundingClientRect(); return {text: l.textContent.replace(/\s+/g, ' ').trim(), cls: l.className, h: Math.round(r.height), w: Math.round(r.width), right: Math.round(r.right)}; }));
    const bubble = () => p.evaluate(() => { const b = document.querySelector('.bubble'); return b.classList.contains('on') ? {text: b.textContent, go: b.dataset.go} : null; });
    await p.clock.runFor(60000);                       // the opening greeting well past
    assert.deepStrictEqual(await line(), [], 'no job, no line');
    assert.strictEqual(await p.evaluate(() => getComputedStyle(document.getElementById('jobs')).display), 'none');
    await p.evaluate(() => launcher.jobs([{ id: 'j1', kind: 'phone', line: '배민 담는 중 · 3단계', state: 'running', stop: true, open: true }]));
    let now = await line();
    assert.strictEqual(now.length, 1); assert.strictEqual(now[0].text, '배민 담는 중 · 3단계중지');
    assert(now[0].cls.includes('running'), now[0].cls);
    assert(now[0].h <= 34, 'as small as a mini pill: ' + now[0].h);
    assert(now[0].right <= 412 - 16, 'inside the screen: ' + now[0].right);
    await p.evaluate(() => { window._calls.length = 0; document.querySelector('#jobs .stop').click(); });
    assert.deepStrictEqual(await p.evaluate(() => window._calls.filter(c => c[0] === 'jobStop').map(c => JSON.parse(c[1])[0])), ['j1'], '중지: that job, at once');
    assert.strictEqual(await p.evaluate(() => document.querySelector('#jobs .stop').textContent), '멈추는 중');
    await p.evaluate(() => { window._calls.length = 0; document.querySelector('#jobs .job').click(); });
    assert.deepStrictEqual(await p.evaluate(() => window._calls.filter(c => c[0] === 'open').map(c => JSON.parse(c[1])[0])), ['job:j1'], 'its result');
    // Two at once: one line each, the newest last; a long one is cut, never wider than the screen.
    await p.evaluate(() => launcher.jobs([{ id: 'j1', line: '배민 담는 중 · 5단계', state: 'running', stop: true, open: true },
      { id: 'j2', line: '작업창 · 이번 달 카드 지출을 분석해서 보고서로 정리하는 중', state: 'running', stop: true, open: true }]));
    now = await line();
    assert.strictEqual(now.length, 2); assert(now.every(l => l.right <= 412 - 16), JSON.stringify(now));
    // It ends: the line says how (no 중지), and 퍼레 says it once in passing; a tap on the words opens its result.
    await p.evaluate(() => { launcher.jobs([{ id: 'j1', line: '배민 · 끝났어', state: 'done', stop: false, open: true }]); launcher.jobDone({ id: 'j1', text: '배민 일 끝났어! 눌러 봐', go: 'job:j1' }); });
    now = await line();
    assert.strictEqual(now[0].text, '배민 · 끝났어'); assert(now[0].cls.includes('done'));
    await p.clock.runFor(300);
    const said = await bubble();
    assert(said && said.text.startsWith('배민 일 끝났어! 눌러 봐') && said.go === 'job:j1', 'said in passing: ' + JSON.stringify(said));
    await p.evaluate(() => { window._calls.length = 0; document.querySelector('.bubble').click(); });
    assert.deepStrictEqual(await p.evaluate(() => window._calls.filter(c => c[0] === 'open').map(c => JSON.parse(c[1])[0])), ['job:j1'], 'the words open its result');
    await p.evaluate(() => launcher.jobDone({ id: 'j3', text: '연구실 연구 끝났어! 눌러 봐', go: 'job:j3' }));
    await p.clock.runFor(4800);
    assert.strictEqual(await bubble(), null, 'gone in a few seconds');
    // Away when it ends: said when the screen is seen again, once.
    await p.evaluate(() => { launcher.hidden(); launcher.jobDone({ id: 'j4', text: '작업창 일 끝났어! 눌러 봐', go: 'job:j4' }); });
    await p.clock.runFor(1000);
    // (퍼레's own little words may come and go meanwhile — CI once caught '부글부글~ 😤' — but not the job's word)
    assert(!(((await bubble()) || {}).text || '').startsWith('작업창 일 끝났어'), 'not while away');
    await p.evaluate(() => launcher.shown()); await p.clock.runFor(1200);
    assert(((await bubble()) || {}).text?.startsWith('작업창 일 끝났어'), 'said when seen again');
    await p.clock.runFor(6000); await p.evaluate(() => { launcher.hidden(); launcher.shown(); }); await p.clock.runFor(1500);
    assert(!(((await bubble()) || {}).text || '').startsWith('작업창 일 끝났어'), 'once');
    await p.evaluate(() => launcher.jobs([]));
    assert.deepStrictEqual(await line(), []);
    assert.deepStrictEqual(jobs.errors, []);
  });
  await jobs.ctx.close();
  // 퍼레's routine suggestion (BuddyHabits, core/Habits): a habit said once in passing with two small choices, gone in seconds.
  const habit = await open(browser, '2026-11-27T20:00:00+09:00', true);
  await check('a routine suggestion: said once in passing with two small choices (열어 줘 / 괜찮아), gone in seconds unless tapped; a tap tells the app; never twice, never while away or locked', async () => {
    const p = habit.page;
    const look = () => p.evaluate(() => { const b = document.querySelector('.buddy .bubble'), r = b.getBoundingClientRect();
      return { on: b.classList.contains('on'), asking: b.classList.contains('asking'), mine: b.classList.contains('mine'), text: b.childNodes[0] ? b.childNodes[0].textContent : '',
        picks: [...b.querySelectorAll('.pick')].map(c => { const x = c.getBoundingClientRect(); return { word: c.textContent, h: Math.round(x.height), inside: x.left >= r.left && x.right <= r.right && x.bottom <= r.bottom + 1 }; }),
        left: Math.round(r.left), right: Math.round(r.right), vw: document.documentElement.clientWidth }; });
    const heard = () => p.evaluate(() => window._calls.filter(c => c[0] === 'routine').map(c => JSON.parse(c[1])));
    await p.clock.runFor(60000);                       // the opening greeting well past
    const car = { key: 'car|com.nhn.android.nmap', text: '차 타면 네이버 지도 자주 켜더라. 다음부터 차 타면 바로 열어 줄까?', yes: '열어 줘', no: '괜찮아' };
    assert.strictEqual(await p.evaluate(o => launcher.routine(o), car), true);
    await p.clock.runFor(1500);
    let now = await look();
    assert(now.on && now.asking, 'said: ' + JSON.stringify(now));
    assert.strictEqual(now.text, car.text);
    assert.deepStrictEqual(now.picks.map(x => x.word), ['열어 줘', '괜찮아']);
    assert(now.picks.every(x => x.h <= 30 && x.inside), 'two small chips inside the bubble: ' + JSON.stringify(now.picks));
    assert(now.left >= 0 && now.right <= now.vw, 'on screen: ' + now.left + '..' + now.right);
    assert.deepStrictEqual(await heard(), [[car.key, 'shown']], 'the app hears it was shown, once');
    if (process.env.GYEOT_PREVIEW) await p.screenshot({ path: path.join(process.env.GYEOT_PREVIEW, 'routine-bubble.png') });
    // Not tapped: gone in a few seconds (준: "오랫동안 풍선띄우는건 자제"), and never said again.
    const showing = async text => { const x = await look(); return x.on && x.text === text; };
    await p.clock.runFor(8200);
    assert(!(await showing(car.text)), 'gone in seconds');
    assert.strictEqual(await p.evaluate(o => launcher.routine(o), car), false, 'once only');
    for (let i = 0; i < 16; i++) { await p.clock.runFor(500); assert(!(await showing(car.text)), 'not said again'); }
    assert.strictEqual((await heard()).length, 1);
    // Another, tapped: the tap goes to the app, the choice shows as the user's, and the app's one line follows.
    const charge = { key: 'charge|com.google.android.youtube', text: '충전기 꽂으면 YouTube 자주 켜더라. 다음부터 충전기 꽂으면 바로 열어 줄까?', yes: '열어 줘', no: '괜찮아' };
    await p.evaluate(o => launcher.routine(o), charge);
    await p.clock.runFor(1500);
    const chip = await p.evaluate(() => { const r = document.querySelector('.bubble .pick').getBoundingClientRect(); return { x: r.left + r.width / 2, y: r.top + r.height / 2 }; });
    await p.touchscreen.tap(chip.x, chip.y);
    await p.clock.runFor(200);
    assert.deepStrictEqual((await heard()).slice(-2), [[charge.key, 'shown'], [charge.key, 'yes']], 'the tap tells the app');
    now = await look();
    assert(now.mine && now.text === '열어 줘' && !now.asking, 'the choice as the user\'s: ' + JSON.stringify(now));
    await p.evaluate(() => launcher.jobDone({ id: 'routine', text: '좋아! 충전기를 꽂으면 YouTube 열게. 매번.', go: '' }));
    await p.clock.runFor(300);
    now = await look();
    assert(now.on && now.text.startsWith('좋아! 충전기를 꽂으면 YouTube 열게'), 'said back in one line: ' + JSON.stringify(now));
    assert(!now.mine, '퍼레\'s own words, not in the user\'s colour');
    if (process.env.GYEOT_PREVIEW) await p.screenshot({ path: path.join(process.env.GYEOT_PREVIEW, 'routine-yes.png') });
    await p.clock.runFor(5000);
    assert(!((await look()).on && (await look()).text.startsWith('좋아!')), 'gone in a few seconds');
    // Away: kept until the screen is seen again; locked: not said (nothing of the user's day then).
    const home = { key: 'visit:집|com.netflix.mediaclient', text: '집에 오면 넷플릭스 자주 켜더라. 다음부터 집에 오면 바로 열어 줄까?', yes: '열어 줘', no: '괜찮아' };
    await p.evaluate(o => { launcher.hidden(); launcher.routine(o); }, home);
    await p.clock.runFor(3000);
    assert(!(await showing(home.text)), 'not while away');
    await p.evaluate(() => launcher.board({ weather: { code: 2, temp: 12, day: false }, env: { battery: 80 }, life: { heart: 60 }, locked: true }));
    await p.evaluate(() => launcher.shown());
    await p.clock.runFor(9000);
    assert(!((await look()).text || '').startsWith('집에 오면'), 'not while locked');
    // Under 퍼레와 대화 (퍼레 out of sight): it waits until the talk is closed.
    await p.evaluate(() => { launcher.board({ weather: { code: 2, temp: 12, day: false }, env: { battery: 80 }, life: { heart: 60 } }); window.boardChat(); launcher.hidden(); launcher.shown(); });
    await p.clock.runFor(9000);
    assert.strictEqual((await heard()).filter(h => h[0] === home.key).length, 0, 'not said under the talk');
    await p.evaluate(() => closePad());
    for (let i = 0; i < 40 && !((await look()).text || '').startsWith('집에 오면'); i++) await p.clock.runFor(500);
    assert(((await look()).text || '').startsWith('집에 오면'), 'said once seen again, unlocked');
    const no = await p.evaluate(() => { const r = document.querySelectorAll('.bubble .pick')[1].getBoundingClientRect(); return { x: r.left + r.width / 2, y: r.top + r.height / 2 }; });
    await p.touchscreen.tap(no.x, no.y);
    await p.clock.runFor(200);
    assert.deepStrictEqual((await heard()).slice(-1), [[home.key, 'no']], '괜찮아 tells the app');
    assert.deepStrictEqual(habit.errors, []);
  });
  await habit.ctx.close();
  await check('an app that did not open: its words stay while 퍼레 listens, one tap opens the way through', async () => {
    const p = bridged.page, look = () => p.evaluate(() => { const b = document.querySelector('.bubble'); return { text: b.textContent, go: b.dataset.go, act: b.classList.contains('act'), on: b.classList.contains('on') }; });
    await p.evaluate(() => closePad()); await p.clock.runFor(400);
    const line = '어, ‘카카오톡’ 안 열렸어.';
    await p.evaluate(l => launcher.voice('speaking', l, 1200, 'fix:overlay'), line);
    await p.clock.runFor(1400);
    await p.evaluate(() => { launcher.voice('gap', ''); launcher.voice('listening', ''); });
    let now = await look();
    assert(now.on && now.act && now.go === 'fix:overlay' && now.text.startsWith(line), 'kept while it listens: ' + JSON.stringify(now));
    await p.evaluate(() => { window._calls.length = 0; document.querySelector('.bubble').click(); });
    assert.deepStrictEqual(await p.evaluate(() => window._calls.filter(c => c[0] === 'open').map(c => JSON.parse(c[1])[0])), ['fix:overlay'], 'the way through');
    // Words heard let them go; an answer of its own is not tappable.
    await p.evaluate(l => { launcher.voice('speaking', l, 1200, 'fix:overlay'); }, line); await p.clock.runFor(1400);
    await p.evaluate(() => launcher.voice('listening', '근데'));
    now = await look();
    assert(!now.act && now.go === '' && now.text === '근데', 'heard words replace them: ' + JSON.stringify(now));
    await p.evaluate(() => launcher.voice('speaking', '좋아, 그럼 멜론으로 틀어 줄게', 900)); await p.clock.runFor(1200);
    now = await look();
    assert(!now.act && now.go === '', 'an answer is not tappable: ' + JSON.stringify(now));
    await p.evaluate(() => launcher.voice('idle', ''));
    assert.deepStrictEqual(bridged.errors, []);
  });
  await bridged.ctx.close();

  // 준: "음성 대화로 주사위 꺼내봐 해도 안된다고해", "의상바꿔도 안되고", "음성대화로 퍼레의 상호작용이 안돼"
  await check('asked by voice or in the talk, 퍼레 takes out a toy, changes clothes and keeps them, plays what it is asked', async () => {
    const p = talk.page;
    await p.evaluate(() => { if (el('pad').classList.contains('on')) closePad(); }); await p.clock.runFor(500);
    await p.evaluate(() => launcher.self({toy: 'dice'}));
    for (let i = 0; i < 16; i++) await p.clock.runFor(500);
    assert(await p.evaluate(() => !!document.querySelector('.toy.dice, .dice')), 'a die on the board');
    await p.evaluate(() => launcher.self({toy: 'away'}));
    // Put away within a few seconds (a die still rolling on a slow machine is let land first: CI once counted 1 at 1.5 s).
    let left = 1; for (let i = 0; i < 12 && left; i++) { await p.clock.runFor(500); left = await p.evaluate(() => boards[0]._toys.count()); }
    assert.strictEqual(left, 0, 'all put away');
    // and left away a while: 퍼레 does not take one out again on its own right after
    for (let i = 0; i < 40; i++) await p.clock.runFor(500);
    assert.strictEqual(await p.evaluate(() => boards[0]._toys.count()), 0, 'still put away 20 s later');
    // Asked for a toy while 퍼레 is in a play (the ask waits its turn), then to put them away: the toy does not come out afterwards.
    await p.evaluate(() => launcher.self({play: 'yoga'})); await p.clock.runFor(300);
    await p.evaluate(() => launcher.self({toy: 'ball'})); await p.clock.runFor(100);
    await p.evaluate(() => launcher.self({toy: 'away'}));
    for (let i = 0; i < 24; i++) await p.clock.runFor(500);
    assert.strictEqual(await p.evaluate(() => boards[0]._toys.count()), 0, 'a toy asked before "away" stays away');
    await p.evaluate(() => launcher.self({wear: ['catears', 'scarf']}));
    await p.clock.runFor(30000);
    // Through a play it keeps them on (the play's things on top) …
    const during = await p.evaluate(() => Array.from(document.querySelector('.bot').classList).filter(c => c.startsWith('w-')));
    assert(during.includes('w-catears') && during.includes('w-scarf'), 'kept on: ' + during.join(' '));
    for (let i = 0; i < 80 && await p.evaluate(() => !!boards[0]._dressed); i++) await p.clock.runFor(500);
    // … and after the next turn of clothes.
    await p.clock.setSystemTime(new Date('2026-11-26T15:10:00+09:00'));
    const worn = await p.evaluate(() => { launcher.env({battery: 80}); return Array.from(document.querySelector('.bot').classList).filter(c => c.startsWith('w-')).sort().join(' '); });
    assert.strictEqual(worn, 'w-catears w-scarf', 'still worn after a turn of clothes: ' + worn);
    await p.evaluate(() => launcher.self({wear: [], any: true}));
    const any = await p.evaluate(() => Array.from(document.querySelector('.bot').classList).filter(c => c.startsWith('w-')));
    assert.strictEqual(any.length, 1, 'one cute thing of its own: ' + any.join(' '));
    await p.evaluate(() => launcher.self({wear: []}));
    assert.strictEqual(await p.evaluate(() => Array.from(document.querySelector('.bot').classList).filter(c => c.startsWith('w-')).length), 0, 'plain');
    // "주사위 던져 봐": the die the app rolled is thrown on the board and lands on that number (준: "말풍선으로 말로만 주사위 던져").
    for (const n of [4, 1, 6]) {
      assert.strictEqual(await p.evaluate(n => launcher.self({dice: [n]}), n), true, 'thrown');
      let face = 0; for (let i = 0; i < 16 && face !== n; i++) { await p.clock.runFor(500); face = await p.evaluate(() => { const d = boards[0]._toys.find('dice'); return d && !d.rolling ? d.face : 0; }); }
      const pips = await p.evaluate(() => document.querySelectorAll('.tb.dice i.on').length);
      assert.deepStrictEqual([face, pips], [n, n], 'landed on ' + n);
    }
    await p.evaluate(() => { launcher.self({toy: 'away'}); });
    for (let i = 0; i < 8; i++) await p.clock.runFor(500);
    // Not under 퍼레와 대화 (nobody would see it; the talk writes the number): kept, and thrown on that number when the talk
    // closes, after a hat asked in the same words (BuddyReact: "마녀 모자 쓰고 주사위 던져봐"). Never a number that is not a die's.
    await p.evaluate(() => launcher.self({toy: 'away'})); for (let i = 0; i < 4; i++) await p.clock.runFor(500);
    await p.evaluate(() => boardChat()); await p.clock.runFor(600);
    assert.strictEqual(await p.evaluate(() => launcher.self({dice: [3]})), true, 'kept under the talk');
    assert.strictEqual(await p.evaluate(() => launcher.self({toy: 'ball'})), true, 'a toy kept too');
    await p.clock.runFor(1200);
    assert.ok(await p.evaluate(() => !boards[0]._toys.find('dice')), 'not thrown under the talk');
    await p.evaluate(() => closePad());
    { let face = 0; for (let i = 0; i < 20 && face !== 3; i++) { await p.clock.runFor(500); face = await p.evaluate(() => { const d = boards[0]._toys.find('dice'); return d && !d.rolling ? d.face : 0; }); }
      assert.strictEqual(face, 3, 'thrown on its number once the talk closed'); }
    { let ball = false; for (let i = 0; i < 12 && !ball; i++) { ball = await p.evaluate(() => !!boards[0]._toys.find('ball')); if (!ball) await p.clock.runFor(500); }
      assert.ok(ball, 'and the other thing asked meanwhile, too'); }
    await p.evaluate(() => { launcher.self({toy: 'away'}); }); for (let i = 0; i < 4; i++) await p.clock.runFor(500);
    assert.strictEqual(await p.evaluate(() => launcher.self({dice: [9]})), false);
    // A play asked for in the talk waits for the talk to close.
    await p.evaluate(() => { boardChat(); launcher.self({play: 'dance'}); });
    await p.clock.runFor(600);
    await p.evaluate(() => closePad());
    let danced = false;
    // (after the play going on, if any: b._ask waits up to eight seconds for it)
    for (let i = 0; i < 22 && !danced; i++) { await p.clock.runFor(500); danced = await p.evaluate(() => document.querySelector('.buddy').classList.contains('dance')); }
    assert(danced, 'dancing once the talk closed');
    assert.deepStrictEqual(talk.errors, []);
  });
  await talk.ctx.close();

  const dawn = await open(browser, '2026-11-27T03:10:00+09:00');
  await check('at dawn 퍼레 sleeps, wakes a moment after the screen comes on, and dozes off again when left alone', async () => {
    const p = dawn.page, asleep = () => p.evaluate(() => document.querySelector('.buddy').classList.contains('asleep'));
    await p.clock.runFor(1000);
    assert.strictEqual(await asleep(), true, 'asleep as the screen opens');
    for (let i = 0; i < 12; i++) await p.clock.runFor(500);
    assert.strictEqual(await asleep(), false, 'awake a few seconds later');
    assert((await p.evaluate(() => document.querySelector('.bubble').textContent)).length > 0, 'a sleepy word');
    for (let i = 0; i < 30; i++) await p.clock.runFor(5000);
    assert.strictEqual(await asleep(), true, 'asleep again after two quiet minutes');
    await p.evaluate(() => { launcher.hidden(); }); await p.clock.runFor(60000); await p.evaluate(() => { launcher.shown(); });
    await p.clock.runFor(800);
    assert.strictEqual(await asleep(), true, 'the screen on again: still asleep for a moment');
    for (let i = 0; i < 12; i++) await p.clock.runFor(500);
    assert.strictEqual(await asleep(), false, 'and awake');
    assert.deepStrictEqual(dawn.errors, []);
  });
  await dawn.ctx.close();

  // December (준: "크리스마스 트리도 만들어줘 퍼레가 장식하거나 감상하면서 놀게", "루돌프랑 루돌프 썰매도", "장난감 … 아직 부족").
  const xmas = await open(browser, '2026-12-10T15:00:00+09:00');
  await check('in December the tree stands on the board; 퍼레 hangs ornaments then the star, rides Rudolph\'s sleigh; the new toys come out', async () => {
    const p = xmas.page;
    for (let i = 0; i < 6; i++) await p.clock.runFor(500);
    assert(await p.evaluate(() => !!document.querySelector('.xtree')), 'a tree in December');
    const hung = await p.evaluate(() => { const T = boards[0]._toys, got = []; for (let i = 0; i < 10; i++) got.push(T.treeHang()); return got; });
    assert.strictEqual(hung[8], '별', 'the star after eight ornaments: ' + hung.join(','));
    assert.strictEqual(hung[9], '', 'then nothing more');
    assert.strictEqual(await p.evaluate(() => document.querySelectorAll('.xtree .orn.on').length), 8);
    await p.evaluate(() => boards[0]._toys.sleigh());
    await p.clock.runFor(1000);
    assert(await p.evaluate(() => !!document.querySelector('.sleighride .rider .bot')), '퍼레 rides the sleigh');
    for (let i = 0; i < 12; i++) await p.clock.runFor(500);
    assert.strictEqual(await p.evaluate(() => !!document.querySelector('.sleighride')), false, 'and is back');
    const out = await p.evaluate(() => ['duck', 'car', 'rocket', 'drum', 'musicbox', 'beachball', 'marbles', 'blocks'].map(k => !!boards[0]._toys.out(k)));
    assert(out.every(Boolean), 'every new toy: ' + out);
    await p.evaluate(() => launcher.self({toy: 'tree'}));
    for (let i = 0; i < 8; i++) await p.clock.runFor(500);
    assert.deepStrictEqual(xmas.errors, []);
  });
  await xmas.ctx.close();

  // More to play (준: "퍼레에게 놀거리들을 더 많이 제공해줘 다양한 소품들도 갖춰주고").
  const more = await open(browser, '2026-11-26T15:00:00+09:00');
  // 준, 2026-12-11: "모자를 안썼는데.썼다그러네" — the brain could not know what 퍼레 had on. The page now tells the app (boardLooks).
  await check('what 퍼레 looks like is told to the app: its hat, the toys out, its play; once per change', async () => {
    const seen = await open(browser, '2026-12-11T13:07:00+09:00', true);
    const p = seen.page;
    const looks = async () => p.evaluate(() => window._calls.filter(c => c[0] === 'looks').map(c => JSON.parse(JSON.parse(c[1])[0])));
    for (let i = 0; i < 8; i++) await p.clock.runFor(500);
    let all = await looks();
    assert(all.length >= 1, 'told once the board is up');
    let last = all[all.length - 1];
    assert(last.toys.includes('tree'), 'December: the tree out: ' + JSON.stringify(last));
    assert(!last.wear.includes('witch'), 'no witch hat yet: ' + JSON.stringify(last));
    await p.evaluate(() => launcher.self({wear: ['witch']})); await p.clock.runFor(200);
    all = await looks(); last = all[all.length - 1];
    assert.deepStrictEqual(last.wear, ['witch'], 'the hat, at once: ' + JSON.stringify(last));
    const count = all.length;
    for (let i = 0; i < 6; i++) await p.clock.runFor(500);
    assert.strictEqual((await looks()).length, count, 'nothing changed: not told again');
    await p.evaluate(() => launcher.self({play: 'painting'})); for (let i = 0; i < 4; i++) await p.clock.runFor(500);
    all = await looks(); last = all[all.length - 1];
    assert(last.play === 'painting' && last.wear.includes('witch') && last.wear.includes('brush'), 'in its play, the hat kept and the brush in hand: ' + JSON.stringify(last));
    for (let i = 0; i < 40 && (await looks()).slice(-1)[0].play; i++) await p.clock.runFor(500);
    last = (await looks()).slice(-1)[0];
    assert(last.play === '' && last.wear.includes('witch') && !last.wear.includes('brush'), 'the play over: ' + JSON.stringify(last));
    await p.evaluate(() => launcher.self({wear: []})); await p.clock.runFor(200);
    assert.deepStrictEqual((await looks()).slice(-1)[0].wear.filter(w => w === 'witch'), [], 'taken off');
    assert.deepStrictEqual(seen.errors, []);
    await seen.ctx.close();
  });

  await check('the toys that came later: each comes out on the floor; 윷 lands on 도~모; the pins stand on the free floor and fall; 농구 scores; one panel at a time (틱택토, 짝 맞추기, 그림판); the pot grows with time; each new play runs, dressed for it', async () => {
    const p = more.page;
    await p.evaluate(() => document.querySelector('.bubble').classList.remove('on', 'asking'));
    const kinds = ['jegi', 'shuttle', 'yut', 'ddakji', 'bowling', 'hoop', 'robot', 'jackbox', 'gacha', 'xylo', 'dominoes', 'bubblewrap', 'ttt', 'cards', 'easel', 'fortune', 'tramp', 'pot'];
    const out = await p.evaluate(ks => ks.filter(k => { boards[0]._toys.clear(); return !boards[0]._toys.out(k); }), kinds);
    assert.deepStrictEqual(out, [], 'toys that did not come out');
    await p.evaluate(() => boards[0]._toys.clear()); await p.clock.runFor(600);
    // 윷: the sticks land and read as one of 도·개·걸·윷·모·빽도
    const got = [];
    for (let n = 0; n < 6; n++) {
      await p.evaluate(() => { const T = boards[0]._toys, k = T.out('yut'); k.result = ''; T.throwYut(k); });
      for (let i = 0; i < 12 && !(await p.evaluate(() => boards[0]._toys.find('yut').result)); i++) await p.clock.runFor(250);
      got.push(await p.evaluate(() => boards[0]._toys.find('yut').result));
    }
    assert(got.every(r => ['도', '개', '걸', '윷', '모', '빽도'].includes(r)), '윷 results: ' + got.join(','));
    // 볼링: the pins stand on the floor itself (not on the pill beside it), the ball rolls into them
    await p.evaluate(() => { boards[0]._toys.clear(); }); await p.clock.runFor(600);
    await p.evaluate(() => { const T = boards[0]._toys, ball = T.out('bowling'); T.setPins(ball); T.fetch(ball); });
    await p.clock.runFor(1500);
    const gaps = await p.evaluate(() => { const f = document.querySelector('.lib-head').getBoundingClientRect().top; return Array.from(document.querySelectorAll('.tb.pin')).map(e => Math.round(f - e.getBoundingClientRect().bottom)); });
    assert(gaps.length === 3 && gaps.every(g => g >= 0 && g <= 4), 'the pins on the floor: ' + gaps);
    await p.evaluate(() => { const T = boards[0]._toys; T.rollBowl(T.find('bowling')); });
    for (let i = 0; i < 14; i++) await p.clock.runFor(250);
    assert(await p.evaluate(() => document.querySelectorAll('.tb.pin.down').length) >= 1, 'a pin down');
    // 농구: the hoop stands clear of the clock and the cards; 퍼레's shots go in
    await p.evaluate(() => { boards[0]._toys.clear(); }); await p.clock.runFor(600);
    await p.evaluate(() => boards[0]._toys.out('hoop')); await p.clock.runFor(300);
    const clear = await p.evaluate(() => { const h = document.querySelector('.tb.hoop').getBoundingClientRect(); return Array.from(document.querySelectorAll('.when > *, .grid > .card, .mini-pill')).filter(e => e.offsetParent).map(reachRect).every(r => r.right <= h.left || r.left >= h.right || r.bottom <= h.top || r.top >= h.bottom); });
    assert(clear, 'the hoop over a widget');
    for (let n = 0; n < 3; n++) {
      await p.evaluate(() => { const T = boards[0]._toys; T.fetch(T.hoopBall()); }); await p.clock.runFor(260);
      await p.evaluate(() => { const T = boards[0]._toys; T.shoot(T.hoopBall(), false); });
      for (let i = 0; i < 10; i++) await p.clock.runFor(200);
    }
    assert(await p.evaluate(() => boards[0]._toys.find('hoop').score) >= 2, 'goals: ' + await p.evaluate(() => boards[0]._toys.find('hoop').score));
    // the games: a panel beside the toy for the user, one at a time
    await p.evaluate(() => { boards[0]._toys.clear(); }); await p.clock.runFor(600);
    await p.evaluate(() => { const T = boards[0]._toys; T.open(T.out('ttt')); });
    assert.strictEqual(await p.evaluate(() => document.querySelectorAll('.tpanel .tt button').length), 9);
    await p.evaluate(() => document.querySelectorAll('.tpanel .tt button')[4].click());
    await p.clock.runFor(900);
    assert.deepStrictEqual(await p.evaluate(() => Array.from(document.querySelectorAll('.tpanel .tt button')).map(x => x.textContent).filter(Boolean).sort()), ['○', '✕'], '퍼레 answers the user\'s ✕');
    const box = await p.evaluate(() => { const r = document.querySelector('.tpanel').getBoundingClientRect(); return [r.width, r.height, r.bottom]; });
    assert(box[0] <= 130 && box[1] <= 175, 'a small panel: ' + box);
    await p.evaluate(() => { const T = boards[0]._toys; T.open(T.out('cards')); });
    assert.strictEqual(await p.evaluate(() => document.querySelectorAll('.tpanel').length), 1, 'one panel at a time');
    assert.strictEqual(await p.evaluate(() => document.querySelectorAll('.tpanel .tm button').length), 12);
    await p.evaluate(() => { const bs = document.querySelectorAll('.tpanel .tm button'); bs[0].click(); bs[1].click(); });
    assert(await p.evaluate(() => document.querySelectorAll('.tpanel .tm button.up').length) === 2, 'two cards turned');
    await p.evaluate(() => { const T = boards[0]._toys; T.open(T.out('easel')); });
    const drew = await p.evaluate(() => {
      const cv = document.querySelector('.tpanel canvas'), r = cv.getBoundingClientRect(), at = (t, x, y) => cv.dispatchEvent(new PointerEvent(t, {clientX: r.left + x, clientY: r.top + y, pointerId: 1, bubbles: true}));
      at('pointerdown', 20, 20); at('pointermove', 60, 50); at('pointermove', 100, 30); at('pointerup', 100, 30);
      document.querySelector('.tpanel .tx').click();
      return !!document.querySelector('.tb.easel b img') && !document.querySelector('.tpanel');
    });
    assert(drew, 'the drawing stays on the easel');
    // the pot: a sprout at the first water, the next stage only after an hour and a half
    await p.evaluate(() => localStorage.removeItem('gyeotPot'));
    const stage = () => p.evaluate(() => JSON.parse(localStorage.getItem('gyeotPot') || '{}').stage);
    await p.evaluate(() => { const T = boards[0]._toys; T.water(T.out('pot')); });
    assert.strictEqual(await stage(), 1, 'a sprout');
    await p.evaluate(() => { const T = boards[0]._toys; T.water(T.find('pot')); });
    assert.strictEqual(await stage(), 1, 'not again at once');
    await p.clock.setSystemTime(new Date('2026-11-26T16:35:00+09:00'));
    await p.evaluate(() => { const T = boards[0]._toys; T.water(T.out('pot')); });
    assert.strictEqual(await stage(), 2, 'leaves after an hour and a half');
    assert(await p.evaluate(() => !!document.querySelector('.tb.pot i svg')), 'the plant shows');
    // every new play, asked: it runs to its end without an error; the plays with things in its hands wear them
    await p.evaluate(() => { boards[0]._toys.clear(); document.querySelectorAll('.tpanel .tx').forEach(x => x.click()); }); await p.clock.runFor(600);
    const wears = {painting: 'brush', stargaze: 'telescope', ukulele: 'ukulele', badminton: 'racket', gardening: 'wateringcan', bugcatch: 'bugnet', fishing: 'fishingrod', recorder: 'recorder'};
    const unworn = [];
    for (const k of ['jegichagi', 'badminton', 'yutnori', 'ddakjichigi', 'bowling', 'basketball', 'windup', 'jackinthebox', 'gacha', 'xylophone', 'dominoes', 'bubblepop', 'tictactoe', 'memorygame', 'painting', 'fortune', 'trampoline', 'gardening', 'stargaze', 'ukulele', 'recorder', 'bugcatch', 'fishing']) {
      for (let i = 0; i < 40 && await p.evaluate(() => boards[0]._inPlay()); i++) await p.clock.runFor(500);
      await p.evaluate(k => boards[0]._ask(k), k); await p.clock.runFor(300);
      // (a play 퍼레 began on its own goes first: the ask waits its turn)
      let worn = !wears[k];
      for (let i = 0; i < 40 && !worn; i++) { worn = await p.evaluate(w => document.querySelector('.bot').classList.contains('w-' + w), wears[k]); if (!worn) await p.clock.runFor(250); }
      if (!worn) unworn.push(k);
      for (let i = 0; i < 26 && await p.evaluate(() => boards[0]._inPlay()); i++) await p.clock.runFor(500);
      await p.evaluate(() => document.querySelectorAll('.tpanel .tx').forEach(x => x.click()));
    }
    assert.deepStrictEqual(unworn, [], 'plays without their things');
    assert.deepStrictEqual(more.errors, []);
  });
  await more.ctx.close();

  const evening = await open(browser, '2026-11-26T20:30:00+09:00');
  await check('in the evening 퍼레 wears nothing that looks like doing something for hours', async () => {
    const wear = await evening.page.evaluate(() => Array.from(document.querySelector('.bot').classList).filter(c => c.startsWith('w-')));
    for (const thing of ['w-roundglasses', 'w-book', 'w-heartglasses', 'w-cape', 'w-nerdglasses', 'w-mustache']) assert(!wear.includes(thing), thing + ' in ' + wear.join(' '));
  });
  await evening.ctx.close();

  // A page of its own (the day page's run is seeded: its toys and plays must not be moved by this one).
  const own = await open(browser, '2026-11-26T14:00:00+09:00');
  await check('a page of the user\'s own hears where the system bar is (the LP page\'s list bar sits above it and the dots)', async () => {
    const p = own.page;
    await p.evaluate(() => { window._heard = []; addEventListener('message', e => { if (e.data && e.data.heard) window._heard.push(e.data); }); });
    await p.evaluate(() => toPage(0, false)); await p.clock.runFor(300); // far away: the frame is emptied, and loads again
    assert.strictEqual(await p.evaluate(() => document.querySelector('.page.custom iframe').getAttribute('src')), null);
    await p.evaluate(() => toPage(2, false));
    // a page whose piece the app serves from its own address (the LP piece: PieceExtras.frameUrl) is framed from there
    assert.strictEqual(await p.evaluate(() => document.querySelector('.page.custom iframe').getAttribute('src')), 'https://lp.piece.test/lp.html');
    try {
      await p.frameLocator('iframe').locator('#k').waitFor({ timeout: 15000 });
      for (let i = 0; i < 20 && !(await p.evaluate(() => window._heard.length)); i++) { await p.clock.runFor(100); await p.waitForTimeout(50); }
      await p.evaluate(() => launcher.insets(30, 26, 0));
      for (let i = 0; i < 20 && (await p.evaluate(() => window._heard.length)) < 2; i++) { await p.clock.runFor(100); await p.waitForTimeout(50); }
      const heard = await p.evaluate(() => window._heard);
      assert(heard.length >= 2, 'told when it loaded and when the bars changed: ' + JSON.stringify(heard));
      assert.strictEqual(heard[0].from, 'https://gyeot.local');
      assert.deepStrictEqual(heard[heard.length - 1], { heard: { gyeot: 'insets', top: 30, bottom: 26 }, from: 'https://gyeot.local' });
    } finally { await p.evaluate(() => toPage(1, false)); await p.clock.runFor(300); }
  });
  await own.ctx.close();

  // Old launcher config must not resurrect a browser page; Today remains beside Home.
  const SHOTS = process.env.LAUNCHER_SHOTS || path.join(require('os').tmpdir(), 'leftpage');
  const left = await open(browser, '2026-11-28T11:00:00+09:00', true, null, 2, { claude: true, brain: 'GPT-6 Luna · Light' });
  await check('the left page stays Today and the browser shortcut is still present', async () => {
    const p = left.page;
    const initial = await p.evaluate(() => ({ browserPage: !!el('claudePage'), first: el('pages').firstElementChild.id, dots: el('dots').children.length }));
    assert.deepStrictEqual(initial, { browserPage: false, first: 'todayPage', dots: 3 });
    await p.evaluate(() => { window._calls.length = 0; toPage(0, false); });
    assert.strictEqual(await p.evaluate(() => pageAt), 0);
    assert(!(await p.evaluate(() => window._calls)).some(([name]) => name === 'open'), 'the left page does not open an activity');
    assert.strictEqual(await p.evaluate(() => launcher.goPage('Claude Code')), false);
    await p.evaluate(() => launcher.goPage('홈'));
    const shortcut = p.locator('#shorts [data-short=browser]');
    assert(await shortcut.isVisible(), 'the browser shortcut remains on Home');
    await shortcut.evaluate(button => button.click());
    assert((await p.evaluate(() => window._calls)).some(([name, args]) => name === 'open' && JSON.parse(args)[0] === 'browser'), 'the shortcut still asks the app to open its browser');
  });
  await check('Today and Home stay aligned, edge swipes and custom pages still work', async () => {
    const p = left.page; fs.mkdirSync(SHOTS, { recursive: true });
    const reports = () => p.evaluate(() => window._calls.filter(c => c[0] === 'left').map(c => JSON.parse(c[1])));
    const settle = async () => { for (let i = 0; i < 6; i++) { await p.waitForTimeout(40); await p.clock.runFor(100); } };
    // Left a few pixels short of 홈 (the pages still moving when the browser came over and the home screen stopped drawing; 준:
    // "왼쪽으로 갔다 다시 홈으로 돌아오면 왼쪽에 줄이 생겨"): put right when the home screen is in front again.
    await p.evaluate(() => { pagesBox.style.scrollSnapType = 'none'; pagesBox.scrollLeft = pagesBox.getBoundingClientRect().width - 6; launcher.shown(); });
    await settle();
    const gap = await p.evaluate(() => [pagesBox.scrollLeft, pagesBox.getBoundingClientRect().width, pageAt]);
    assert(Math.abs(gap[0] - gap[1]) <= 1 && gap[2] === 1, 'at 홈 exactly again: ' + JSON.stringify(gap));
    await p.evaluate(() => { pagesBox.style.scrollSnapType = ''; });
    // The pages' own width changing (the window a little narrower while the AI 브라우저 was in front; 준: "전환할때 애니메는 없는데
    // 한번 덜컹거리는건 왜지?"): at 홈 exactly again in the next frame, with no window resize event to wait for.
    await p.evaluate(() => { toPage(1, false); pagesBox.style.scrollSnapType = 'none'; pagesBox.style.width = (innerWidth - 24) + 'px'; });
    await p.screenshot();
    const narrow = await p.evaluate(() => [pagesBox.scrollLeft, pagesBox.getBoundingClientRect().width]);
    assert(Math.abs(narrow[0] - narrow[1]) <= 1, 'at 홈 exactly in the narrower pages: ' + JSON.stringify(narrow));
    await p.evaluate(() => { pagesBox.style.width = ''; });
    await p.screenshot();
    const wide = await p.evaluate(() => [pagesBox.scrollLeft, pagesBox.getBoundingClientRect().width]);
    assert(Math.abs(wide[0] - wide[1]) <= 1, 'and again at the full width: ' + JSON.stringify(wide));
    // Shrunk to nothing while hidden, its scroll falling to 0 (the left page), then its width again (준: "심각한데": 0.4.685 came
    // back on the left page and turned to 홈 in sight): on 홈 at once, the app never told of the left page.
    await p.evaluate(() => { toPage(1, false); window._calls.length = 0; pagesBox.style.width = '0px'; });
    await p.screenshot();
    await p.evaluate(() => { pagesBox.style.width = ''; });
    await settle();
    const back = await p.evaluate(() => [pagesBox.scrollLeft, pagesBox.getBoundingClientRect().width, pageAt]);
    assert(Math.abs(back[0] - back[1]) <= 1 && back[2] === 1, 'on 홈 again, not the left page: ' + JSON.stringify(back));
    assert(!(await reports()).some(r => r[0] < 0.9), 'the app never told of the left page: ' + JSON.stringify(await reports()));
    await p.evaluate(() => { pagesBox.style.scrollSnapType = ''; });
    // The pages turn only for a drag from a side (준: "홈화면에서 드래그는 양 가장자리에서 드래그할 때만 페이지가 넘어가게 해줘", "퍼레랑
    // 놀다가 자꾸 페이지가 넘어가서 그래"): a finger put down within EDGE of the left or right side moves them, anywhere else not.
    const drag = (x0, dx, steps = 6) => p.evaluate(async ([x0, dx, steps]) => {
      toPage(1, false); pagesBox.classList.remove('swiping');
      const touch = (cx) => new Touch({ identifier: 1, target: pagesBox, clientX: cx, clientY: 400 });
      pagesBox.dispatchEvent(new TouchEvent('touchstart', { touches: [touch(x0)], changedTouches: [touch(x0)], bubbles: true }));
      for (let i = 1; i <= steps; i++) pagesBox.dispatchEvent(new TouchEvent('touchmove', { touches: [touch(x0 + dx * i / steps)], changedTouches: [touch(x0 + dx * i / steps)], bubbles: true }));
      pagesBox.dispatchEvent(new TouchEvent('touchend', { touches: [], changedTouches: [touch(x0 + dx)], bubbles: true }));
    }, [x0, dx, steps]).then(settle).then(() => p.waitForTimeout(500)).then(() => p.evaluate(() => Math.round(pagesBox.scrollLeft / pagesBox.getBoundingClientRect().width * 100) / 100));
    const width = await p.evaluate(() => pagesBox.getBoundingClientRect().width);
    const mid = await p.evaluate(async (w) => {
      toPage(1, false);
      const touch = (cx) => new Touch({ identifier: 1, target: pagesBox, clientX: cx, clientY: 400 });
      pagesBox.dispatchEvent(new TouchEvent('touchstart', { touches: [touch(w / 2)], changedTouches: [touch(w / 2)], bubbles: true }));
      pagesBox.dispatchEvent(new TouchEvent('touchmove', { touches: [touch(w / 2 - w * 0.4)], changedTouches: [touch(w / 2 - w * 0.4)], bubbles: true }));
      const during = pagesBox.scrollLeft;
      pagesBox.dispatchEvent(new TouchEvent('touchend', { touches: [], changedTouches: [touch(w / 2 - w * 0.4)], bubbles: true }));
      return [during / w, getComputedStyle(pagesBox).overflowX];
    }, width);
    assert(Math.abs(mid[0] - 1) < 0.01 && mid[1] === 'hidden', 'a drag in the middle of 홈 (퍼레, a toy) never moves the pages, which never scroll sideways by themselves: ' + JSON.stringify(mid));
    assert.strictEqual(await drag(width / 2, -width * 0.6), 1, 'and never turns the page');
    const next = await p.evaluate(() => Math.min(2, 1 + PAGES.length));
    assert.strictEqual(await drag(width - 10, -width * 0.35), next, 'a drag from the right side turns to the next page (when there is one)');
    await p.evaluate(() => { toPage(1, false); }); await settle();
    assert.strictEqual(await drag(10, width * 0.45), 0, 'from Home to Today');
    assert.strictEqual(await p.evaluate(() => document.elementFromPoint(innerWidth / 2, innerHeight / 3)?.closest('.page')?.id), 'todayPage');
    assert(!(await p.evaluate(() => window._calls)).some(([name, args]) => name === 'open' && /claude/i.test(args)), 'a swipe never requests the old browser page');
    await p.evaluate(() => { toPage(1, false); pagesBox.style.scrollSnapType = ''; }); await settle();
    // The phone's back gesture from a side turns the page (준: "왼쪽 페이지 넘기기가 잘 안돼": the phone keeps most of each side for
    // its back gesture, so a swipe from the left edge seldom reached the page): HomeActivity hands its side and progress over.
    const at = () => p.evaluate(() => Math.round(pagesBox.scrollLeft / pagesBox.getBoundingClientRect().width * 100) / 100);
    await p.evaluate(() => { launcher.backStart(-1); launcher.backMove(0.5); });
    const mid2 = await at();
    assert(mid2 > 0.6 && mid2 < 0.8, 'the pages follow the gesture toward the left page: ' + mid2);
    await p.evaluate(() => launcher.backEnd(false)); await settle(); await p.waitForTimeout(500);
    assert.strictEqual(await at(), 1, 'let go of: back to 홈');
    await p.evaluate(() => { launcher.backStart(-1); launcher.backMove(0.2); launcher.backEnd(true); }); await settle(); await p.waitForTimeout(500);
    assert.strictEqual(await at(), 0, 'a back from the left side that goes through: the left page');
    await p.evaluate(() => { toPage(1, false); }); await settle();
    const right = await p.evaluate(() => Math.min(2, 1 + PAGES.length));
    await p.evaluate(() => { launcher.backStart(1); launcher.backEnd(true); }); await settle(); await p.waitForTimeout(500);
    assert.strictEqual(await at(), right, 'from the right side: the next page');
    await p.evaluate(() => { toPage(1, false); openPad(false); }); await settle();
    await p.evaluate(() => { launcher.backStart(-1); launcher.backMove(0.6); launcher.backEnd(true); }); await settle(); await p.waitForTimeout(500);
    assert.deepStrictEqual([await at(), await p.evaluate(() => el('pad').classList.contains('on'))], [1, false], 'with Launchpad open, back closes it and the page stays');
    await p.evaluate(() => { openPad(false); launcher.backEnd(true); }); await settle();
    assert.strictEqual(await p.evaluate(() => el('pad').classList.contains('on')), false, 'a back with no side (three buttons) is back()');
    await p.evaluate(() => { toPage(1, false); }); await settle();
    // 퍼레와 대화's model, chosen right in the talk (준: "대화모델 설정가능하게 해줘", "대화창에서", "모델선택을 왜 거기에둬? 안하던 행동을
    // 하네"): as 메인 대화 has it, a line under the box, the model in bold and its thinking level quiet beside it.
    await p.evaluate(() => openChat()); await settle();
    const line = await p.evaluate(() => { const b = el('chatModel'), r = b.getBoundingClientRect(), box = document.querySelector('.pad-top .field').getBoundingClientRect();
      return { shown: !b.hidden && r.height > 0, model: b.querySelector('b').textContent, level: (b.querySelector('i') || {}).textContent, bold: getComputedStyle(b.querySelector('b')).fontWeight,
        label: b.getAttribute('aria-label'), h: r.height, under: r.top >= box.bottom - 1, left: r.right >= document.querySelector('.pad-top').getBoundingClientRect().right - 24, w: r.width, whole: b.scrollWidth <= b.clientWidth + 1,
        inBar: !!document.querySelector('#chatBar .brain'), x: r.left + r.width / 2, y: r.top + r.height / 2 }; });
    assert(line.shown && line.model === 'GPT-6 Luna' && line.level === 'Light' && +line.bold >= 600, 'the model in bold, its level beside: ' + JSON.stringify(line));
    assert(line.under && line.left && line.h <= 26 && line.w < 300 && line.whole && !line.inBar, 'a small line under the box at its end (as every chat), not by the title: ' + JSON.stringify(line));
    assert(line.label.includes('대화 모델'), line.label);
    await p.screenshot({ path: path.join(SHOTS, 'chat-model-line.png'), clip: { x: 0, y: 900 - 160, width: 412, height: 160 } });
    await p.evaluate(() => { window._calls.length = 0; }); await p.touchscreen.tap(line.x, line.y); await settle();
    const asked = await p.evaluate(() => { const c = window._calls.find(c => c[0] === 'brain'); return c ? JSON.parse(c[1]) : null; });
    assert(Array.isArray(asked) && asked.length === 4 && asked.every(n => typeof n === 'number') && asked[2] > 0 && asked[3] > 0 && Math.abs(asked[0] + asked[2] / 2 - line.x) < 2 && Math.abs(asked[1] + asked[3] / 2 - line.y) < 2,
      'a tap asks the app for the model menu at the chip (its box): ' + JSON.stringify(asked));
    await p.evaluate(() => launcher.brain('Qwen'));
    assert.deepStrictEqual(await p.evaluate(() => [el('chatModel').querySelector('b').textContent, !!el('chatModel').querySelector('i')]), ['Qwen', false], 'the new choice shows at once');
    await p.evaluate(() => drawList());
    assert(await p.evaluate(() => el('chatModel').hidden), 'not on the list of talks');
    await p.evaluate(() => closePad()); await settle();
    await p.evaluate(() => launcher.goPage('홈')); assert.strictEqual(await p.evaluate(() => pageAt), 1);
    assert.strictEqual(await p.evaluate(() => launcher.goPage('Claude Code')), false);
    assert.strictEqual(await p.evaluate(() => launcher.goPage('오늘')), true);
    assert.strictEqual(await p.evaluate(() => pageAt), 0);
    await p.evaluate(() => launcher.goPage('홈')); await settle();
    assert.deepStrictEqual(left.errors, []);
  });
  await left.ctx.close();

  // 준: "퍼레가 lp에서 노래 나오는 걸 인식못하네": the LP page on a page of the home screen says it plays → 퍼레 hears music at once (its notes,
  // a dance), not a quarter minute later from the app's word; stopped → off at once, unless other apps' music plays (the app's musicApps).
  const lp = await open(browser, '2026-11-26T15:00:00+09:00', false, [{ src: 'https://piece.test/lp.html', frame: 'https://lp.gyeot.local/lp.html', title: 'LP' }]);
  await check('the LP page says it plays: 퍼레 hears music at once (notes, it dances), its page stays though far; stopped: off at once, unless other music plays; the notification\'s asks reach it', async () => {
    const p = lp.page, f = () => p.frames().find(x => x.url().startsWith('https://lp.gyeot.local/'));
    for (let i = 0; i < 40 && !(f() && await f().evaluate(() => !!window.say).catch(() => false)); i++) { await p.clock.runFor(100); await p.waitForTimeout(50); }
    const hears = () => p.evaluate(() => ({ music: !!boards[0]._env.music, notes: document.querySelector('.bot').classList.contains('w-notes'), dance: document.querySelector('.buddy').classList.contains('dance') }));
    const settle = async () => { for (let i = 0; i < 4; i++) { await p.waitForTimeout(40); await p.clock.runFor(100); } };
    assert.deepStrictEqual(await hears(), { music: false, notes: false, dance: false }, 'no music at first');
    await f().evaluate(() => say(true, '좋은 날'));
    await settle();
    const on = await hears();
    assert.deepStrictEqual([on.music, on.notes], [true, true], 'music at once: ' + JSON.stringify(on));
    let danced = on.dance;
    for (let i = 0; i < 10 && !danced; i++) { await p.clock.runFor(300); danced = (await hears()).dance; }
    assert(danced, 'it dances to it');
    // the app's quarter-minute word (no music of other apps; the LP it heard too) keeps it on
    await p.evaluate(() => launcher.env({ battery: 80, music: true, musicApps: false, lp: true }));
    assert.strictEqual((await hears()).music, true);
    // far away (the home screen's other side): a page playing is not let go
    await p.evaluate(() => toPage(0, false)); await p.clock.runFor(300);
    assert.strictEqual(await p.evaluate(() => document.querySelector('.page.custom iframe').getAttribute('src')), 'https://lp.gyeot.local/lp.html', 'still there, playing');
    // the media notification's 일시 정지 (LpMedia.js → launcher.lp)
    await p.evaluate(() => launcher.lp('pause')); await settle();
    assert.deepStrictEqual(await f().evaluate(() => asked), ['pause']);
    await f().evaluate(() => say(false, '좋은 날'));
    await settle();
    // the app's word still says music (from before): the LP page's own word wins, other apps play none
    assert.deepStrictEqual(await hears().then(h => [h.music, h.notes]), [false, false], 'off at once');
    assert.strictEqual(await p.evaluate(() => document.querySelector('.page.custom iframe').getAttribute('src')), null, 'far, stopped: let go as any page');
    // other apps' music: on, whatever the LP page says
    await p.evaluate(() => launcher.env({ battery: 80, music: true, musicApps: true, lp: false }));
    assert.strictEqual((await hears()).music, true, 'other music heard');
    await p.evaluate(() => launcher.env({ battery: 80, music: false, musicApps: false, lp: false }));
    assert.strictEqual((await hears()).music, false);
    // a word from anywhere else is not taken
    await p.evaluate(() => toPage(2, false)); await p.clock.runFor(300);
    for (let i = 0; i < 40 && !(f() && await f().evaluate(() => !!window.say).catch(() => false)); i++) { await p.clock.runFor(100); await p.waitForTimeout(50); }
    await p.evaluate(() => window.postMessage({ gyeot: 'playing', on: true }, '*')); await settle();
    assert.strictEqual((await hears()).music, false, 'only the LP page\'s own word');
    assert.deepStrictEqual(lp.errors, []);
  });
  await check('voice LP song waits for the selected LP frame, once per request', async () => {
    const p = lp.page;
    const frame = p.frames().find(x => x.url().startsWith('https://lp.gyeot.local/'));
    await p.evaluate(() => launcher.lpSong('첫 곡'));
    await p.evaluate(() => launcher.lpSong('안노로 입춘'));
    assert.deepStrictEqual(await frame.evaluate(() => songs), []);
    await frame.evaluate(() => { ready(); ready(); });
    await frame.waitForFunction(() => songs.length === 1);
    assert.deepStrictEqual(await frame.evaluate(() => songs), ['안노로 입춘']);
    await p.evaluate(() => launcher.lpSong('한로로 입춘'));
    await frame.waitForFunction(() => songs.length === 2);
    assert.deepStrictEqual(await frame.evaluate(() => songs), ['안노로 입춘', '한로로 입춘']);
    assert.deepStrictEqual(lp.errors, []);
  });
  await lp.ctx.close();

  // 대사 공장's lines come as "pool|tags|text" under their own key (madeLines): talk.js takes them into its pools, and the older
  // paths that say k.lines as finished words (a tap, the greeting) never show the record itself.
  const made = await open(browser, '2026-11-26T14:00:00+09:00');
  await check('lines the app made go into talk.js pools, never shown as their raw record', async () => {
    const p = made.page;
    await p.evaluate(() => launcher.board({ weather: { code: 2, temp: 12, day: false }, env: { battery: 80 }, life: { heart: 60 },
      madeLines: ['tap||손끝이 간질간질해', 'back||돌아왔네, 뭐 하고 왔어?', 'tap|night|밤이라 눈이 감겨'] }));
    const r = await p.evaluate(() => ({ tap: TALK.lines('tap'), back: TALK.lines('back'), said: [0, 1, 2, 3, 4, 5].map(() => say(boards[0])) }));
    assert(r.tap.includes('손끝이 간질간질해'), 'a made tap line');
    assert(r.tap.includes('밤이라 눈이 감겨'), 'a made line with a condition');
    assert(!r.back.includes('돌아왔네, 뭐 하고 왔어?'), 'no questions when the user comes back');
    assert.deepStrictEqual(r.said.filter(t => /\|/.test(String(t || ''))), [], 'raw records said');
    assert.deepStrictEqual(made.errors, []);
  });
  await made.ctx.close();

  // 준: "퍼레가 대화할때 평소처럼 자연스럽게 움직이면서 대화하게 해줘" — it stood still from the long press to the end of a talk: its
  // strolls waited on voiceOn and on its bubble (roam's busy), the long press sent it back to its corner, and its blinks and
  // glances waited on the words' face. Now a small move every few seconds through listening, thinking and speaking.
  const CALM = ['nod', 'tilt', 'leanin', 'perk', 'antwiggle', 'swaying', 'bobbing', 'wiggle', 'walking'];
  /** What 퍼레 on the board shows now: where it stands, its motions, its eyes, the talk on it. */
  const seen = p => p.evaluate(calm => {
    const bd = document.querySelector('.buddy'), bot = document.querySelector('.bot'), bub = document.querySelector('.bubble'), br = bub.getBoundingClientRect();
    const m = (bd.style.transform || '').match(/translate\(([-\d.]+)px,\s*([-\d.]+)px\)/);
    return {x: m ? +m[1] : 0, y: m ? +m[2] : 0, moves: calm.filter(c => bd.classList.contains(c)), all: Array.from(bd.classList), look: document.querySelector('.b-look').style.transform,
      blink: bot.classList.contains('blink'), talking: bot.classList.contains('talking'), listening: bd.classList.contains('listening'), dots: !!bub.querySelector('.typing'),
      text: bub.textContent, on: bub.classList.contains('on'), inPlay: boards[0]._inPlay(), bubbleIn: !bub.classList.contains('on') || (br.left >= 0 && br.right <= document.documentElement.clientWidth + 1),
      onPage: (r => r.left >= 0 && r.right <= document.documentElement.clientWidth && r.top >= 0)(bd.querySelector('.body').getBoundingClientRect())};
  }, CALM);
  const moving = await open(browser, '2026-11-26T14:10:00+09:00');
  await check('퍼레 moves as it talks: steps, nods and sways, blinks and glances while it listens, thinks and speaks; no new play mid-talk; the long press leaves it where it stands', async () => {
    const p = moving.page;
    // Out of any play of its own first (one going on goes on through a talk: the next check).
    await p.evaluate(() => { boards[0]._careOn = true; });
    for (let i = 0; i < 40 && await p.evaluate(() => boards[0]._inPlay() || document.querySelector('.buddy').classList.contains('walking')); i++) await p.clock.runFor(500);
    // Off its corner, then held: the voice talk starts there (it used to jump back to its corner).
    await p.evaluate(() => { boards[0]._careOn = false; boards[0]._walk(-90, 30); }); await p.clock.runFor(1400);
    const r = await p.evaluate(() => { const r = document.querySelector('.buddy').getBoundingClientRect(); return {x: r.left + r.width / 2, y: r.top + r.height / 2}; });
    await p.evaluate(r => document.querySelector('.buddy').dispatchEvent(new PointerEvent('pointerdown', {clientX: r.x, clientY: r.y, pointerId: 7, bubbles: true})), r);
    await p.clock.runFor(600);
    let now = await seen(p);
    assert(now.x === -90 && now.y === 30 && now.all.includes('squish'), 'held where it stood, not sent to its corner: ' + JSON.stringify(now));
    await p.evaluate(r => document.querySelector('.buddy').dispatchEvent(new PointerEvent('pointerup', {clientX: r.x, clientY: r.y, pointerId: 7, bubbles: true})), r);
    await p.clock.runFor(1200);
    const watch = async (ms, state) => {
      const got = {xs: new Set(), moves: new Set(), looks: new Set(), blinks: 0, inPlay: false, offScreen: 0, shown: 0, n: 0, beyond: 0};
      for (let t = 0; t < ms; t += 100) {
        await p.clock.runFor(100); const s = await seen(p); got.n++;
        got.xs.add(s.x + ',' + s.y); s.moves.forEach(m => got.moves.add(m)); got.looks.add(s.look); if (s.blink) got.blinks++; if (s.inPlay) got.inPlay = true; if (!s.bubbleIn) got.offScreen++;
        if (!s.onPage) got.beyond++;
        if (state === 'listening' ? s.listening && s.on : state === 'thinking' ? s.dots : s.on && s.text) got.shown++;
      }
      return got;
    };
    // Listening: what it hears in its bubble, its ear ring on, and it nods, tilts, leans or steps meanwhile.
    await p.evaluate(() => launcher.voice('listening', '오늘 저녁에'));
    const listen = await watch(12000, 'listening');
    // Thinking: the dots, its eyes up to one side, a slow pace or a sway.
    await p.evaluate(() => launcher.voice('thinking', '오늘 저녁에 뭐 먹을까'));
    const think = await watch(10000, 'thinking');
    const up = await p.evaluate(() => document.querySelector('.b-look').style.transform);
    // Speaking: two sentences with a pause between them, the words typed with their sound and kept through the pause.
    await p.evaluate(() => launcher.voice('speaking', '음, 따뜻한 국수는 어때? 오늘 좀 쌀쌀하잖아', 6000));
    const speak1 = await watch(6200, 'speaking');
    await p.evaluate(() => launcher.voice('gap', ''));
    const gap = await watch(1500, 'speaking');
    await p.evaluate(() => launcher.voice('speaking', '아니면 김밥 한 줄도 좋고! 히히', 6000));
    const speak2 = await watch(6200, 'speaking');
    const talk = [listen, think, speak1, gap, speak2];
    for (const [name, g] of [['listening', listen], ['thinking', think], ['speaking', speak1], ['speaking again', speak2]]) {
      assert(g.xs.size + g.moves.size >= 3, name + ': moving (places ' + g.xs.size + ', motions ' + [...g.moves].join(' ') + ')');
      assert(g.looks.size >= 2, name + ': its eyes move: ' + [...g.looks].join(' | '));
      assert(g.shown >= g.n * .9, name + ': the talk is shown the whole time (' + g.shown + ' of ' + g.n + ')');
    }
    const places = new Set(talk.flatMap(g => [...g.xs]));
    assert(places.size >= 4, 'it steps about through the talk: ' + [...places].join(' '));
    assert(talk.reduce((n, g) => n + g.blinks, 0) >= 2, 'it blinks while it talks');
    assert(speak1.blinks + speak2.blinks + gap.blinks >= 1, 'it blinks through its own words too');
    assert(/translate\([\d.]+px,\s*-[\d.]+px\)/.test(up), 'eyes up to one side while thinking: ' + up);
    assert(!talk.some(g => g.inPlay), 'no play of its own starts mid-talk');
    assert(!talk.some(g => g.beyond), 'never off the page (it strolls out of its playground too as it talks)');
    assert.strictEqual(talk.reduce((n, g) => n + g.offScreen, 0), 0, 'its bubble stays on the screen as it walks');
    const big = [...new Set(talk.flatMap(g => [...g.moves]))].filter(m => !CALM.includes(m));
    assert.deepStrictEqual(big, [], 'calm moves only');
    // The talk over: the words stay a moment, then its life goes on as before (strolls and plays again).
    await p.evaluate(() => launcher.voice('done', ''));
    assert.strictEqual(await p.evaluate(() => boards[0]._talkState), '');
    await p.evaluate(() => { boards[0]._home(); });   // (out on the page it would walk back on its own a few seconds later)
    assert.deepStrictEqual(moving.errors, []);
  });
  // 준: "장난감 보여달라하면 장난감 보여주고", "장난감 가지고 놀면서 대화할 수도 있고": a toy asked for mid-talk comes out where 퍼레
  // is, and a play goes on through listening, thinking and speaking; a toy lying near gets a light touch as it talks.
  await check('a toy asked for mid-talk comes out where 퍼레 stands, and it keeps playing through the talk; a toy near it gets a touch as it talks', async () => {
    const p = moving.page;
    await p.clock.runFor(4000);
    for (let i = 0; i < 40 && await p.evaluate(() => boards[0]._inPlay() || document.querySelector('.buddy').classList.contains('walking')); i++) await p.clock.runFor(500);
    // off its corner first (a toy asked for mid-talk used to send it back there); again if a stroll of its own took it elsewhere meanwhile
    for (let i = 0; i < 4; i++) {
      await p.evaluate(() => { boards[0]._toys.clear(); boards[0]._walk(-70, 24); }); await p.clock.runFor(1400);
      const s = await seen(p); if (s.x === -70 && s.y === 24 && !s.all.includes('walking')) break;
    }
    await p.evaluate(() => launcher.voice('speaking', '제기차기 보여 줄게!', 1800));
    const at = await seen(p);
    await p.evaluate(() => launcher.self({toy: 'jegi'}));
    await p.clock.runFor(300);
    let now = await seen(p);
    assert(at.x === -70 && now.x === at.x && now.y === at.y, 'not sent to its corner: ' + JSON.stringify([at, now]));
    assert(now.inPlay && await p.evaluate(() => !!document.querySelector('.tb.jegi')), 'the 제기 is out and it plays');
    assert(now.talking && now.text.length > 0, 'the talk is still shown');
    const kicks = [];
    const states = [['gap', ''], ['listening', '와 잘한다'], ['thinking', '와 잘한다'], ['speaking', '히히 고마워! 몇 번 찼게?']];
    for (const [s, t] of states) {
      await p.evaluate(([s, t]) => launcher.voice(s, t, 2000), [s, t]);
      await p.clock.runFor(1800);
      kicks.push(await p.evaluate(() => ({inPlay: boards[0]._inPlay(), count: (boards[0]._toys.find('jegi') || {}).count || 0})));
    }
    assert(kicks.every(k => k.inPlay), 'the play goes on through the talk: ' + JSON.stringify(kicks));
    assert(kicks[kicks.length - 1].count > kicks[0].count, '퍼레 keeps kicking the 제기 as it talks: ' + JSON.stringify(kicks));
    // the play ends by itself; the talk goes on, and a ball lying by 퍼레 gets a light touch now and then
    for (let i = 0; i < 30 && await p.evaluate(() => boards[0]._inPlay()); i++) await p.clock.runFor(500);
    await p.evaluate(() => { const T = boards[0]._toys; T.clear(); const ball = T.out('ball'); T.fetch(ball); window._touched = 0; const tap = ball.tap; ball.tap = it => { window._touched++; tap(it); }; });
    let touched = 0;
    for (let i = 0; i < 14 && !touched; i++) {
      await p.evaluate(i => launcher.voice('speaking', ['공 굴러간다~', '이 공 좋아', '통통 튄다!', '한 번 더 해 볼까?'][i % 4], 4000), i);
      await p.clock.runFor(4500); touched = await p.evaluate(() => window._touched);
    }
    assert(touched > 0, 'a ball lying by it gets a touch as it talks');
    await p.evaluate(() => launcher.voice('done', ''));
    assert.deepStrictEqual(moving.errors, []);
  });
  await moving.ctx.close();

  // 준: "예를들어 내가 장난감을 멀리 던져버리면 그런것도 반응하게하고": a toy flung away (let go fast) — 퍼레 starts and watches it fly,
  // says so (talk.js "toy:thrown"), walks over once it lies still and brings it back by its hand ("toy:fetched"); mid-talk the
  // look, the face and the fetch, never words over the talk's.
  const flingPage = await open(browser, '2026-11-26T14:20:00+09:00');
  await check('a toy flung away: 퍼레 starts, watches it fly, walks over and brings it back; mid-talk without a word over the talk', async () => {
    const p = flingPage.page;
    const TALK_LINES = await p.evaluate(() => ({thrown: TALK.lines('toy:thrown'), fetched: TALK.lines('toy:fetched'), far: TALK.lines('toy:far')}));
    // (no play of its own meanwhile: in one it only looks at the toy, the play goes on)
    await p.evaluate(() => { LIFE.wantsPlay = () => false; });
    const settle = async () => { await p.evaluate(() => { boards[0]._careOn = true; }); for (let i = 0; i < 40 && await p.evaluate(() => boards[0]._inPlay() || boards[0]._fetching || document.querySelector('.buddy').classList.contains('walking')); i++) await p.clock.runFor(500); await p.evaluate(() => { boards[0]._careOn = false; document.querySelector('.bubble').classList.remove('on'); }); };
    /** The user drags the ball and lets it go fast to the left, down to the floor. */
    // (one quick stroke in the page: the toy measures the throw on performance.now, which the test's clock leaves running)
    const fling = () => p.evaluate(() => {
      const el = document.querySelector('.tb.ball'), r = el.getBoundingClientRect(), x = r.left + r.width / 2, y = r.top + r.height / 2;
      const at = (t, dx, dy) => el.dispatchEvent(new PointerEvent(t, {clientX: x + dx, clientY: y + dy, pointerId: 9, bubbles: true}));
      at('pointerdown', 0, 0); for (let i = 1; i <= 6; i++) at('pointermove', -i * 26, i * 6); at('pointerup', -156, 36);
    });
    /*
      Where a flung ball lands (the floor under the widgets, a widget's top, the floor by 퍼레) the physics on the page's own
      clock decides, so the test lands it on the floor below 퍼레 while it still flies: within its reach. The balloon below
      is the one out of reach.
    */
    const land = () => p.evaluate(() => { const ball = boards[0]._toys.find('ball'), w = document.querySelector('.wrap').getBoundingClientRect(), b = document.querySelector('.buddy').getBoundingClientRect();
      ball.x = b.left - w.left + b.width / 2 - 30; ball.y = document.querySelector('.lib-head').getBoundingClientRect().top - w.top - 2 - ball.r; ball.vx = ball.vy = 0; boards[0]._toys.wake(); });
    for (const talking of [false, true]) {
      await settle();
      await p.evaluate(() => { boards[0]._home(); const T = boards[0]._toys; T.clear(); T.fetch(T.out('ball')); });
      await p.clock.runFor(800);
      const before = await seen(p);
      if (talking) await p.evaluate(() => launcher.voice('speaking', '오늘은 바람이 시원하다, 산책 가고 싶어', 9000));
      await p.clock.runFor(talking ? 300 : 0);
      const said0 = await seen(p);
      await fling();
      const v = await p.evaluate(() => { const b = boards[0]._toys.find('ball'); return Math.hypot(b.vx, b.vy); });
      await p.clock.runFor(120);
      const fly = await p.evaluate(v => ({v, face: Array.from(document.querySelector('.bot').classList), perk: document.querySelector('.buddy').classList.contains('perk'), look: document.querySelector('.b-look').style.transform, text: document.querySelector('.bubble').textContent}), v);
      assert(fly.v > 900, 'flung fast: ' + fly.v);
      assert(fly.face.includes('surprised') || fly.face.includes('amazed'), 'it starts: ' + fly.face.join(' '));
      assert(fly.perk, 'its antenna perks up');
      assert(/translate\(-[\d.]+px/.test(fly.look), 'its eyes go after the ball (to the left): ' + fly.look);
      if (talking) assert(fly.text.startsWith(said0.text.slice(0, 3)) && !TALK_LINES.thrown.includes(fly.text), 'the talk\'s words stay: ' + fly.text);
      else assert(TALK_LINES.thrown.includes(fly.text), 'it says the ball flew: ' + fly.text);
      await land();
      // it walks over once the ball lies still and brings it back by its hand
      let end = null;
      for (let i = 0; i < 40 && !end; i++) { await p.clock.runFor(250); end = await p.evaluate(() => { const b = boards[0]._toys.find('ball'); return b && b.reached != null ? {reached: b.reached, text: document.querySelector('.bubble').textContent, talking: document.querySelector('.bot').classList.contains('talking')} : null; }); }
      const after = await seen(p);
      assert(end, 'it went for the ball');
      assert(Math.hypot(after.x - before.x, after.y - before.y) > 30, 'it walked over to where the ball lay: ' + [before.x, before.y] + ' → ' + [after.x, after.y]);
      assert.strictEqual(end.reached, true, 'the ball lay within its reach on the floor');
      const ball = await p.evaluate(() => { const b = boards[0]._toys.find('ball'), r = document.querySelector('.buddy').getBoundingClientRect(), w = document.querySelector('.wrap').getBoundingClientRect(); return {d: Math.hypot(w.left + b.x - (r.left + r.width / 2), w.top + b.y - (r.top + r.height / 2))}; });
      assert(ball.d < 90, 'the ball is back by its hand: ' + ball.d);
      if (talking) assert(!TALK_LINES.fetched.includes(end.text) && end.text.length > 0, 'still its talk in the bubble: ' + end.text);
      else assert(TALK_LINES.fetched.includes(end.text), 'it says it brought it back: ' + end.text);
      if (talking) await p.evaluate(() => launcher.voice('done', ''));
    }
    // A balloon flung away floats up out of its reach: 퍼레 goes as near as it may, looks up at it and says it is too far.
    await settle();
    await p.evaluate(() => { const T = boards[0]._toys; T.clear(); T.fetch(T.out('balloon')); });
    await p.clock.runFor(300);
    await p.evaluate(() => {
      const el = document.querySelector('.tb.balloon'), r = el.getBoundingClientRect(), x = r.left + r.width / 2, y = r.top + r.height / 2;
      const at = (t, dx, dy) => el.dispatchEvent(new PointerEvent(t, {clientX: x + dx, clientY: y + dy, pointerId: 9, bubbles: true}));
      at('pointerdown', 0, 0); for (let i = 1; i <= 6; i++) at('pointermove', -i * 22, -i * 14); at('pointerup', -132, -84);
    });
    let far = null;
    for (let i = 0; i < 40 && !far; i++) { await p.clock.runFor(250); far = await p.evaluate(() => { const b = boards[0]._toys.find('balloon'); return b && b.reached != null ? {reached: b.reached, text: document.querySelector('.bubble').textContent} : null; }); }
    assert(far && far.reached === false, 'the balloon up in the sky is beyond its reach: ' + JSON.stringify(far));
    assert(TALK_LINES.far.includes(far.text), 'it says it is too far: ' + far.text);
    assert.deepStrictEqual(flingPage.errors, []);
  });
  await flingPage.ctx.close();

  // 퍼레와 대화 (its strip): it stood still from the first word of an answer to its end (pal loop: p.talking); now small moves.
  const padTalk = await open(browser, '2026-11-26T14:30:00+09:00');
  await check('퍼레와 대화: 퍼레 moves on its strip while it thinks and answers, calmly, with no sound bubbles over the talk', async () => {
    const p = padTalk.page;
    await p.evaluate(() => { boardChat(); }); await p.clock.runFor(3000);
    const pal = () => p.evaluate(calm => { const c = document.querySelector('.chatpal'), bd = c.querySelector('.buddy'); return {t: c.style.transform, moves: calm.filter(m => bd.classList.contains(m)), bubble: c.querySelector('.bubble').classList.contains('on'), look: c.querySelector('.b-look').style.transform, talking: c.querySelector('.bot').classList.contains('talking')}; }, CALM);
    await p.evaluate(() => { el('padMic').click(); launcher.voice('listening', ''); launcher.voice('thinking', '오늘 뭐 할까'); launcher.voice('speaking', '산책 어때? 바람이 좋대', 9000); });
    const got = {t: new Set(), moves: new Set(), looks: new Set(), bubble: 0, talking: 0, n: 0};
    for (let i = 0; i < 160; i++) { await p.clock.runFor(100); const s = await pal(); got.n++; got.t.add(s.t); s.moves.forEach(m => got.moves.add(m)); got.looks.add(s.look); if (s.bubble) got.bubble++; if (s.talking) got.talking++; if (i % 40 === 39) await p.evaluate(i => launcher.voice('speaking', ['그리고 저녁엔 국수!', '히히 좋지?', '바람이 시원해'][i % 3], 4000), i); }
    assert(got.t.size + got.moves.size >= 4, 'it moves while it talks: places ' + got.t.size + ', motions ' + [...got.moves].join(' '));
    assert(got.looks.size >= 2, 'its eyes move');
    assert(got.talking >= got.n * .8, 'its mouth goes with the talk');
    assert.strictEqual(got.bubble, 0, 'no sound bubble over the talk');
    const big = [...got.moves].filter(m => !CALM.includes(m));
    assert.deepStrictEqual(big, [], 'calm moves only');
    await p.evaluate(() => launcher.voice('done', ''));
    assert.deepStrictEqual(padTalk.errors, []);
  });
  await padTalk.ctx.close();

  // 준, 2026-12-05: "더블클릭으로 대화 들어가는게 잘 안 먹혀", "대화하다가 중간에 대화와 무방하게 엉뚱한 프리셋 말풍선을 꺼내기도 해".
  const taps = await open(browser, '2026-11-26T14:30:00+09:00');
  await check('two taps open the talk: after a single tap a moment before, and with the second just off 퍼레', async () => {
    const p = taps.page;
    const box = () => p.evaluate(() => { const r = document.querySelector('.buddy').getBoundingClientRect(); return {x: r.left + r.width / 2, y: r.top + r.height / 2, right: r.right}; });
    const talking = () => p.evaluate(() => chatting && el('pad').classList.contains('on'));
    let r = await box();
    await p.touchscreen.tap(r.x, r.y); await p.clock.runFor(1000);
    assert.strictEqual(await talking(), false, 'one tap is not the talk');
    r = await box();
    await p.touchscreen.tap(r.x, r.y); await p.clock.runFor(200); await p.touchscreen.tap(r.x, r.y); await p.clock.runFor(600);
    assert.strictEqual(await talking(), true, 'a tap a second before does not make the pair a poke');
    await p.evaluate(() => launcher.back()); await p.clock.runFor(2500);
    assert.strictEqual(await talking(), false, 'back closes the talk');
    // The second tap lands just past its edge (it hopped, or walked off under the finger).
    r = await box();
    await p.touchscreen.tap(r.right - 6, r.y); await p.clock.runFor(180); await p.touchscreen.tap(r.right + 24, r.y); await p.clock.runFor(600);
    assert.strictEqual(await talking(), true, 'the second tap just off 퍼레 counts');
    await p.evaluate(() => launcher.back()); await p.clock.runFor(2500);
    assert.strictEqual(await talking(), false, 'back closes the talk again');
    // Three quick taps are still a poke, not the talk.
    r = await box();
    for (let i = 0; i < 3; i++) { await p.touchscreen.tap(r.x, r.y); await p.clock.runFor(120); }
    await p.clock.runFor(600);
    assert.strictEqual(await talking(), false, 'three quick taps: poked');
    assert.deepStrictEqual(taps.errors, []);
  });
  await check('no words of its own over the voice talk: a late answer to a tap and its news wait for the talk to end', async () => {
    const p = taps.page;
    await p.clock.runFor(60000);
    const text = () => p.evaluate(() => document.querySelector('.bubble').textContent);
    await p.evaluate(() => boardVoiceState('listening', ''));
    await p.evaluate(() => { launcher.thought('그런데 말이야, 아까 그 노래 좋더라!'); launcher.thoughtFail(); });
    await p.clock.runFor(1500);
    assert.strictEqual(await text(), '듣고 있어…', 'a late line is not said over the talk');
    const soon = { weather: { code: 2, temp: 12, day: false }, env: { battery: 80 }, life: { heart: 60 }, next: { title: '팀 회의', begin: Date.now() + 10 * 60000 } };
    await p.evaluate(k => { k.next.begin = Date.now() + 10 * 60000; launcher.board(k); }, soon);
    await p.clock.runFor(1500);
    assert.strictEqual(await text(), '듣고 있어…', 'its news waits');
    await p.evaluate(() => boardVoiceState('speaking', '응, 듣고 있어!', 1200)); await p.clock.runFor(2000);
    assert.strictEqual(await text(), '응, 듣고 있어!');
    await p.evaluate(() => boardVoiceState('idle', '')); await p.clock.runFor(500);
    await p.evaluate(k => { k.next.begin = Date.now() + 9 * 60000; launcher.board(k); }, soon); await p.clock.runFor(1500);
    assert((await text()).includes('팀 회의'), 'said once the talk ended: ' + await text());
    assert.deepStrictEqual(taps.errors, []);
  });
  await taps.ctx.close();
  const padHush = await open(browser, '2026-11-26T14:30:00+09:00');
  await check('퍼레와 대화: none of its own sound bubbles for a while after a word is said, as before after that', async () => {
    const p = padHush.page;
    await p.evaluate(() => { boardChat(); }); await p.clock.runFor(3000);
    const sound = () => p.evaluate(() => { const b = document.querySelector('.chatpal .bubble'); return b.classList.contains('on') && b.classList.contains('sfx'); });
    await p.evaluate(() => { talkedAt = Date.now(); });
    let during = 0, after = 0;
    for (let i = 0; i < 160; i++) { await p.clock.runFor(500); if (await sound()) during++; }
    // Its own sounds come at random times: wait up to six minutes for the first (0.4.840's CI saw none in two).
    for (let i = 0; i < 720 && !after; i++) { await p.clock.runFor(500); if (await sound()) after++; }
    assert.strictEqual(during, 0, 'no sound bubble within 80 s of a word');
    assert(after > 0, 'its own sounds come back after a quiet while');
    assert.deepStrictEqual(padHush.errors, []);
  });
  await padHush.ctx.close();

  // 준, 2026-12-06: "퍼레 말할 때 입이 어색하게 움직여", "입모양 귀엽게 표정도 귀엽게": the smile line squashed and stretched at
  // one beat. Now a small mouth open to the vowel being said, closed at a mark, and the face talks along.
  const lips = await open(browser, '2026-11-26T14:10:00+09:00');
  await check('its mouth talks: open to the vowel being typed, narrowed between words, closed at a mark and in a pause; a sad face keeps its frown; its eyes smile; the pad\'s 퍼레 too', async () => {
    const p = lips.page;
    const of = await p.evaluate(() => ['아', '야', '어', '에', '이', '으', '오', '우', '의', '와', ' ', ',', '!', 'k', 'a', 'o', '3', 'ㅋ', '\u{1F600}'].map(sayOf));
    assert.deepStrictEqual(of, ['a', 'a', 'eo', 'e', 'i', 'eu', 'o', 'u', 'i', 'a', 'eu', '', '', null, 'a', 'o', 'eo', 'e', ''], 'the mouth of each letter');
    await p.evaluate(() => { LIFE.wantsPlay = () => false; boards[0]._careOn = true; });
    for (let i = 0; i < 40 && await p.evaluate(() => boards[0]._inPlay() || document.querySelector('.buddy').classList.contains('walking')); i++) await p.clock.runFor(500);
    await p.evaluate(() => { boards[0]._careOn = false; });
    const mouth = () => p.evaluate(() => {
      const svg = document.querySelector('.buddy .bot'), talk = svg.querySelector('.m-talk'), inn = svg.querySelector('.tk-in'), smile = svg.querySelector('.b-mouth'), frown = svg.querySelector('.m-frown'), bb = inn.getBBox();
      return {say: svg.dataset.say || '', talking: svg.classList.contains('talking'), open: +getComputedStyle(talk).opacity, smile: +getComputedStyle(smile).opacity, frown: getComputedStyle(frown).display !== 'none',
        w: bb.width, h: bb.height, eye: svg.dataset.eye || '', text: document.querySelector('.buddy .bubble').textContent, tongue: +getComputedStyle(svg.querySelector('.tk-tg')).opacity};
    });
    // Each letter as it is typed over its sound: its vowel's mouth a moment later.
    const said = '아오이 우,어으에';
    await p.evaluate(s => launcher.voice('speaking', s, 9 * 140), said);
    const chars = Array.from(said), got = [], shape = {};
    let typed = 0;
    for (let t = 0; t < 9 * 140 + 200 && typed < chars.length; t += 20) {
      await p.clock.runFor(20);
      const now = await mouth();
      if (Array.from(now.text).length > typed) {
        typed = Array.from(now.text).length; await p.clock.runFor(100); const m = await mouth(); got.push(m.say); shape[m.say] = m;
        assert(m.talking, 'talking');
        if (m.say) assert(m.open === 1 && m.smile === 0, 'an open mouth in place of the smile at "' + chars[typed - 1] + '": ' + JSON.stringify(m));
        else assert(m.open === 0 && m.smile === 1, 'closed to its smile at "' + chars[typed - 1] + '": ' + JSON.stringify(m));
      }
    }
    assert.deepStrictEqual(got, ['a', 'o', 'i', 'eu', 'u', '', 'eo', 'eu', 'e'], 'the mouths follow the letters');
    assert(shape.a.h > shape.e.h && shape.e.h > shape.i.h && shape.i.h > shape.eu.h, '아 opens most, then 에, 이, 으: ' + ['a', 'e', 'i', 'eu'].map(k => shape[k].h.toFixed(1)).join(' '));
    assert(shape.o.w < shape.a.w && shape.u.w < shape.o.w && shape.i.w > shape.a.w, '오 and 우 are round and small, 이 wide: ' + ['a', 'o', 'u', 'i'].map(k => shape[k].w.toFixed(1)).join(' '));
    assert(shape.a.w <= 10 && shape.a.h <= 8, 'a small mouth, not a gaping one: ' + shape.a.w.toFixed(1) + '×' + shape.a.h.toFixed(1));
    assert(shape.a.tongue === 1 && shape.i.tongue === 0, 'a tongue in the open mouth, none in the flat one');
    // The letters all typed, the sound still going: the mouth goes on at its own uneven pace, with a breath now and then.
    await p.evaluate(() => launcher.voice('speaking', '아', 4000));
    await p.clock.runFor(600);
    const own = [], changes = [], seq = [];
    let last = null, lastAt = -1;   // the first shape seen began before the watching did: its length is not known
    for (let t = 0; t < 3200; t += 20) { await p.clock.runFor(20); const m = await mouth(); own.push(m.say); if (m.say !== last) { if (last != null && lastAt >= 0) changes.push(t - lastAt); if (last != null) lastAt = t; last = m.say; seq.push(t + ':' + (m.say || '-')); } }
    assert(new Set(own).size >= 4, 'several shapes on its own: ' + [...new Set(own)].join(' '));
    assert(own.includes(''), 'a breath now and then');
    assert(Math.min(...changes) >= 80, 'no shape shorter than 80 ms: ' + Math.min(...changes) + ' in ' + seq.join(' '));
    assert(new Set(changes).size >= 3, 'an uneven pace: ' + changes.slice(0, 12).join(' '));
    // A pause between two sentences: the mouth rests (the face's own), nothing left of the talking mouth.
    await p.evaluate(() => launcher.voice('gap', ''));
    await p.clock.runFor(100);
    let m = await mouth();
    assert(!m.talking && m.say === '' && m.open === 0, 'at rest in the pause: ' + JSON.stringify(m));
    // A sorry face keeps its frown between its words (a smile there read as glad to be sorry).
    await p.evaluate(() => launcher.voice('speaking', '미안, 그건 잘 몰라', 9 * 140));
    await p.clock.runFor(60 + 100);
    m = await mouth();
    assert(m.say === 'i' && !m.frown && m.smile === 0, 'saying 미: its mouth, no frown under it: ' + JSON.stringify(m));
    for (let t = 0; t < 600 && !(m = await mouth(), m.text.endsWith(',') && m.say === ''); t += 20) await p.clock.runFor(20);
    assert(m.say === '' && m.frown && m.smile === 0, 'at the comma the frown, not a smile: ' + JSON.stringify(m));
    await p.evaluate(() => launcher.voice('idle', '')); await p.clock.runFor(300);
    // Its eyes smile for a moment at "~" or "!" over its plain eyes; a face with eyes of its own keeps them.
    await p.evaluate(() => { const svg = document.querySelector('.buddy .bot'); delete svg.dataset.eye; svg._gleeAt = 0; lipsGlee(svg, 400); });
    assert.strictEqual((await mouth()).eye, 'beam', 'a smile of the eyes');
    await p.clock.runFor(450);
    assert.strictEqual((await mouth()).eye, '', 'for a moment only');
    await p.evaluate(() => { const svg = document.querySelector('.buddy .bot'); applyFace(svg, 'love'); svg._gleeAt = 0; lipsGlee(svg, 400); });
    assert.notStrictEqual((await mouth()).eye, 'beam', 'heart eyes stay heart eyes');
    await p.evaluate(() => applyFace(document.querySelector('.buddy .bot'), ''));
    await p.clock.runFor(1500);
    await p.evaluate(() => { document.querySelector('.buddy .bot')._gleeAt = 0; launcher.voice('speaking', '그래~ 알겠어.', 8 * 140); });
    let glee = false;
    for (let t = 0; t < 900; t += 20) { await p.clock.runFor(20); if ((await mouth()).eye === 'beam') glee = true; }
    assert(glee, 'its eyes smile at "~" as it says it');
    await p.evaluate(() => launcher.voice('idle', '')); await p.clock.runFor(300);
    // The faces its words call for: cute ones for thanks, a hello and something good; "안 좋아" is not something good.
    const faces = await p.evaluate(() => ['고마워!', '안녕, 반가워', '짜잔!', '오늘 날씨 좋다', '기분이 안 좋아?', '그건 좋지 않아', '미안해', '사랑해'].map(t => { const f = feelOf(t); return f ? f[0] : ''; }));
    assert.deepStrictEqual(faces, ['aww', 'delighted', 'sparkly', 'sparkly', '', '', 'sorry', 'love']);
    const ends = await p.evaluate(() => { const got = {bang: new Set(), ask: new Set(), plain: new Set()}; for (let i = 0; i < 40; i++) { got.bang.add(faceOf('그렇구나!', null)); got.ask.add(faceOf('그랬어?', null)); got.plain.add(faceOf('그렇구나.', null)); } return {bang: [...got.bang].sort(), ask: [...got.ask].sort(), plain: [...got.plain]}; });
    assert.deepStrictEqual(ends, {bang: ['happy', 'sparkly'], ask: ['happy', 'nosy'], plain: ['happy']}, 'bright eyes at "!", a curious brow at "?", some of the times');
    // 퍼레와 대화: the same mouth while an answer comes, at its own pace; still once it is done.
    await p.evaluate(() => { boardChat(); }); await p.clock.runFor(3000);
    await p.evaluate(() => pal.talking());
    const padSay = new Set();
    for (let t = 0; t < 3000; t += 40) { await p.clock.runFor(40); padSay.add(await p.evaluate(() => { const svg = document.querySelector('.chatpal .bot'); return svg.classList.contains('talking') ? svg.dataset.say || '' : 'off'; })); }
    assert(padSay.size >= 4 && !padSay.has('off'), 'the pad\'s 퍼레 talks with it: ' + [...padSay].join(' '));
    await p.evaluate(() => pal.done(true, '응!')); await p.clock.runFor(100);
    assert.deepStrictEqual(await p.evaluate(() => { const svg = document.querySelector('.chatpal .bot'); return [svg.classList.contains('talking'), svg.dataset.say || '']; }), [false, '']);
    assert.deepStrictEqual(lips.errors, []);
  });
  await lips.ctx.close();

  // 준, 2026-12-06: "대화할때 아직도 위치고정이 적용되는듯", "터치로 이리로 와봐하면 퍼레가 오기도 하고 안 가기도 하고 이런 상호작용 필요해".
  const calling = await open(browser, '2026-11-26T14:10:00+09:00', true);
  // From here only the test's clock moves this page's time. (Installed, the clock still runs on real time as well: 1.5 s of
  // waiting moved it 1.5 s. So a slower machine's page lived longer between two looks, and 퍼레's walks, which chance and
  // the time decide, took another path in the build than here.)
  await calling.page.clock.pauseAt(await calling.page.evaluate(() => Date.now()) + 1000);
  // The board's coming-in (a scale that eases to 1 on real time, not the test's clock) would skew a long walk's place by a few percent.
  await calling.page.addStyleTag({content: '.hero,.wrap,.board{animation:none!important;transform:none!important}'});
  await calling.page.clock.runFor(300);
  const at = p => p.evaluate(() => {
    const bd = document.querySelector('.buddy'), r = bd.getBoundingClientRect(), m = (bd.style.transform || '').match(/translate\(([-\d.]+)px,\s*([-\d.]+)px\)/), bub = bd.querySelector('.bubble');
    return {x: m ? +m[1] : 0, y: m ? +m[2] : 0, cx: r.left + r.width / 2, cy: r.top + r.height / 2, left: r.left, top: r.top, right: r.right, bottom: r.bottom, all: Array.from(bd.classList), on: bub.classList.contains('on'), sfx: bub.classList.contains('sfx'), text: bub.textContent};
  });
  /**
    The free place of its playground farthest from 퍼레, where a finger would tap and where 퍼레 would stand for it; d: how
    far the finger is from 퍼레's middle, as the call measures it (a tap nearer than 64 px is "here already", near).
    (It took the first place 60 px from where 퍼레 stands, a little less than that as the call measures: once chance picked
    one between 60 and 64 px off, the call was "near", not "come".)
  */
  const freePoint = p => p.evaluate(() => {
    const b = boards[0], bd = document.querySelector('.buddy'), pr = bd.offsetParent.getBoundingClientRect(), m = (bd.style.transform || '').match(/translate\(([-\d.]+)px,\s*([-\d.]+)px\)/), x = m ? +m[1] : 0, y = m ? +m[2] : 0;
    const left = pr.left + bd.offsetLeft, top = pr.top + bd.offsetTop, solid = 'button, a, input, [data-go], .tap, .card, .mini-pill, .toy, .care, .bubble, .lib-head';
    const cx = left + x + bd.offsetWidth / 2, cy = top + y + bd.offsetHeight / 2, chance = Math.random;
    let best = {d: 0, at: [x, y], free: 0, inWay: {}}, own = 11;
    Math.random = () => (own = (own * 16807) % 2147483647) / 2147483647;   // chance of its own: the page's run goes on as it was
    try {
      for (let i = 0; i < 400; i++) {
        const s = b._spot(), vx = left + s.x + bd.offsetWidth / 2, vy = top + s.y + bd.offsetHeight / 2 + 8, el = document.elementFromPoint(vx, vy), d = Math.hypot(vx - cx, vy - cy);
        const on = !el ? 'nothing' : el.closest(solid) ? String(el.closest(solid).className || el.closest(solid).tagName) : document.getElementById('home').contains(el) ? '' : 'not the home page';
        if (on) { best.inWay[on] = (best.inWay[on] || 0) + 1; continue; }
        best.free++;
        if (d > best.d) best = Object.assign(best, {x: vx, y: vy, sx: s.x, sy: s.y, d});
      }
    } finally { Math.random = chance; }
    return best;
  });
  const calmDown = async p => {
    await p.evaluate(() => { LIFE.wantsPlay = () => false; boards[0]._careOn = true; });
    for (let i = 0; i < 40 && await p.evaluate(() => boards[0]._inPlay() || document.querySelector('.buddy').classList.contains('walking')); i++) await p.clock.runFor(500);
    await p.evaluate(() => { boards[0]._careOn = false; });
  };
  await check('through a talk 퍼레 walks about its playground, up and down too, and beside it in its zone at the top: never down the page under App Library\'s line, never standing over a widget, its bubble on the screen; where the page is full of folders it stays above them', async () => {
    const p = calling.page;
    await calmDown(p);
    // Its playground here (the free floor right of the widgets): a hand wide on a phone, which is why it goes out of it too.
    const ground = await p.evaluate(() => { const xs = [], ys = []; for (let i = 0; i < 300; i++) { const s = boards[0]._spot(); xs.push(s.x); ys.push(s.y); } return {w: Math.max(...xs) - Math.min(...xs), h: Math.max(...ys) - Math.min(...ys)}; });
    assert(ground.w >= 60 && ground.h >= 20, 'a playground to walk: ' + JSON.stringify(ground));
    // Wherever it may stand, on a stroll of its own or called, it is in its zone at the top (준, 2026-12-06: "퍼레 윗구역에만
    // 있게 해줘 아래로 안 내려오게"): no place lies under its playground's floor, the line above App Library's name. (The
    // build before brought it down the page among the folders, to right above the shortcuts.) And its drawn body is on
    // the page: room at the screen's sides for its moves (a wiggle or a skip goes 11 px past its body at rest). Asked of
    // every place there is, with chance of its own (the talk below runs as the page's seed has it): a talk picks a dozen,
    // and in the build one of them was 2 px over the screen's right edge, which no run here had come by. (Its place was
    // reckoned from a box 4 px narrower than its body on each side, 2 px off the screen's edge.)
    const room = await p.evaluate(() => {
      const b = boards[0], bd = document.querySelector('.buddy'), still = document.createElement('style'), chance = Math.random;
      still.textContent = '.buddy,.buddy *{animation:none!important}'; document.head.appendChild(still);   // its body at rest, whatever move is on
      const m = (bd.style.transform || '').match(/translate\(([-\d.]+)px,\s*([-\d.]+)px\)/), x = m ? +m[1] : 0, y = m ? +m[2] : 0, r = bd.querySelector('.body').getBoundingClientRect(), box = bd.getBoundingClientRect();
      still.remove();
      const vw = document.documentElement.clientWidth, low = Math.min(...Array.from(document.querySelectorAll('#shorts, .dock, .pager')).filter(e => e.offsetHeight > 0 && e.children.length).map(e => e.getBoundingClientRect().top).concat([document.documentElement.clientHeight]));
      const line = document.querySelector('.lib-head').getBoundingClientRect().top;
      const got = {strolls: 0, calls: 0, beside: 0, left: 1e9, right: 1e9, above: 1e9, asked: 0};
      // above: how far its box (as the layout has it) ends over App Library's line at that place
      const see = s => { got.left = Math.min(got.left, r.left - x + s.x); got.right = Math.min(got.right, vw - (r.right - x + s.x)); got.above = Math.min(got.above, line - (box.bottom - y + s.y)); if (s.out) got.beside++; };
      let own = 7; Math.random = () => (own = (own * 16807) % 2147483647) / 2147483647;
      try {
        for (let i = 0; i < 2000; i++) { const s = b._pagePlace(0, 3000); if (s) { got.strolls++; see(s); } }
        // called from everywhere on the page, down to under the shortcuts
        for (let vy = 60; vy < low + 40; vy += 9) for (let vx = 0; vx <= vw; vx += 4) { got.asked++; const s = b._standFor(vx, vy); if (s) { got.calls++; see(s); } }
      } finally { Math.random = chance; }
      return got;
    });
    assert(room.strolls >= 500 && room.calls >= 200 && room.asked >= 5000, 'places to look at, asked for all over the page: ' + JSON.stringify(room));
    assert(room.above >= 0, 'in its zone at the top, wherever it stands: never under App Library\'s line: ' + JSON.stringify(room));
    assert(room.left >= 14 && room.right >= 14, 'room at the screen\'s sides for its moves, wherever it stands: ' + JSON.stringify(room));
    const look = () => p.evaluate(() => {
      const bd = document.querySelector('.buddy'), r = bd.querySelector('.body').getBoundingClientRect(), m = (bd.style.transform || '').match(/translate\(([-\d.]+)px,\s*([-\d.]+)px\)/), bub = bd.querySelector('.bubble'), br = bub.getBoundingClientRect();
      const x = m ? +m[1] : 0, y = m ? +m[2] : 0, lib = document.querySelector('.lib-head').getBoundingClientRect(), all = bd.getBoundingClientRect(), going = bd.classList.contains('walking') || bd.classList.contains('skipping');
      const things = Array.from(document.querySelectorAll('#home .when > *, #home .grid > .card, #home .mini-pill, #home .stack, #home .short, #home .lib-head > *')).filter(el => el.offsetParent && el.offsetWidth > 0).map(reachRect);
      const low = Math.min(...Array.from(document.querySelectorAll('#shorts, .dock, .pager')).filter(e => e.offsetHeight > 0 && e.children.length).map(e => e.getBoundingClientRect().top).concat([document.documentElement.clientHeight]));
      return {x, y, going, bottom: r.bottom, home: x <= 0 && y >= -10 && all.bottom <= lib.top + 8, low: all.bottom > lib.top + 8,
        hit: !going && things.some(o => r.left < o.right - 6 && r.right > o.left + 6 && r.top < o.bottom - 14 && r.bottom > o.top + 14),
        off: bub.classList.contains('on') && !going && (br.left < 0 || br.right > document.documentElement.clientWidth + 1 || br.top < 0 || br.bottom > low + 6),
        edge: r.left < 0 || r.right > document.documentElement.clientWidth || r.bottom > low};
    });
    const states = [['listening', '오늘은'], ['thinking', '오늘은 뭐 하지'], ['speaking', '음, 산책은 어때? 바람이 좋대.', 5000], ['listening', ''], ['speaking', '아니면 집에서 영화도 좋고!', 5000], ['listening', '그럼']];
    /** A talk of rounds times half a minute, looked at five times a second. */
    const talk = async rounds => {
      const got = {places: new Set(), xs: [], ys: [], over: 0, off: 0, right: 0, edge: 0, outs: 0, trips: 0, low: 0};
      let wasHome = true;
      for (let round = 0; round < rounds; round++) for (const [st, text, ms] of states) {
        await p.evaluate(([st, text, ms]) => launcher.voice(st, text, ms || 0), [st, text, ms]);
        for (let t = 0; t < 5200; t += 200) {
          await p.clock.runFor(200);
          const s = await look();
          got.places.add(s.x + ',' + s.y); if (s.hit) got.over++; if (s.off) got.off++; if (s.edge) got.edge++; if (s.low) got.low++;
          if (s.home) { got.xs.push(s.x); got.ys.push(s.y); if (s.x > 0) got.right++; } else if (!s.going) got.outs++;
          if (!s.going) { if (wasHome && !s.home) got.trips++; wasHome = s.home; }
        }
      }
      return got;
    };
    // Its walks in its playground alone first (kept in): all over it, up and down too.
    await p.evaluate(() => { boards[0]._keepIn = true; });
    const inside = await talk(4);
    await p.evaluate(() => { boards[0]._keepIn = false; launcher.voice('done', ''); }); await p.clock.runFor(3000);
    const spanY = Math.max(...inside.ys) - Math.min(...inside.ys), spanX = Math.max(...inside.xs) - Math.min(...inside.xs);
    assert(inside.places.size >= 12, 'many places through a two-minute talk: ' + inside.places.size);
    assert.strictEqual(inside.outs + inside.trips, 0, 'kept in, it stays in its playground');
    assert(spanY >= ground.h * .8, 'up and down too, not one height: ' + spanY + ' of ' + ground.h + 'px');
    assert(spanX >= ground.w * .8, 'across its playground: ' + spanX + ' of ' + ground.w + 'px');
    assert.strictEqual(inside.over, 0, 'never standing over the clock, a card or a button');
    assert.strictEqual(inside.off, 0, 'its bubble on the screen as it goes');
    assert.strictEqual(inside.right, 0, 'never right of its corner');
    assert.strictEqual(inside.low, 0, 'never under App Library\'s line');
    // As it is (not kept in): the same walks, beside its playground too where its zone has a free place; never down the page.
    const roam = await talk(4);
    assert(roam.places.size >= 12, 'many places through a two-minute talk, as it is: ' + roam.places.size);
    assert.strictEqual(roam.low, 0, 'never down the page: it keeps to its zone at the top through the talk');
    assert.strictEqual(roam.over, 0, 'never standing over the clock, a card, a folder or a shortcut');
    assert.strictEqual(roam.off, 0, 'its bubble on the screen where it stands');
    assert.strictEqual(roam.edge, 0, 'itself on the page');
    assert.strictEqual(roam.right, 0, 'in its playground never right of its corner');
    // The talk ends: it is in its playground soon (at once, when it never left it).
    await p.evaluate(() => launcher.voice('done', ''));
    let back = 0;
    for (let t = 0; t < 14000 && !back; t += 500) { await p.clock.runFor(500); const s = await look(); if (s.home && !s.going) back = t + 500; }
    assert(back > 0 && back <= 12000, 'in its playground soon after the talk: ' + back);
    // A page full of folders has no free place: it keeps to its playground through the talk.
    await p.evaluate(() => {
      const stacks = [], apps = [];
      for (let i = 0; i < 20; i++) { stacks.push({id: 's' + i, name: '묶음 ' + (i + 1)}); for (let j = 0; j < 3; j++) apps.push({id: 'a' + i + '_' + j, label: '앱' + i + j, pkg: 'a.b' + i + j, stack: 's' + i}); }
      launcher.apps({stacks, apps, dock: ['a0_0', 'a0_1'], recent: []});
    });
    await p.clock.runFor(1500); await p.evaluate(() => { boards[0]._home(); }); await p.clock.runFor(1500);
    const rows = await p.evaluate(() => Math.min(...Array.from(document.querySelectorAll('#home .stack')).map(e => e.getBoundingClientRect().top)));
    let among = 0, hit = 0;
    for (let round = 0; round < 2; round++) for (const [st, text, ms] of states) {
      await p.evaluate(([st, text, ms]) => launcher.voice(st, text, ms || 0), [st, text, ms]);
      for (let t = 0; t < 5200; t += 400) { await p.clock.runFor(400); const s = await look(); if (!s.going && s.bottom > rows) among++; if (s.hit) hit++; }
    }
    assert.strictEqual(among, 0, 'no room among the folders: it stays above them (its playground, the empty middle of App Library\'s line)');
    assert.strictEqual(hit, 0, 'over nothing there either');
    await p.evaluate(() => { launcher.voice('done', ''); boards[0]._home(); launcher.apps({stacks: [{id: 'photo', name: '사진'}], apps: [{id: 'cam', label: '카메라', pkg: 'a.cam', stack: 'photo'}, {id: 'gal', label: '갤러리', pkg: 'a.gal', stack: 'photo'}], dock: ['cam', 'gal'], recent: []}); });
    await p.clock.runFor(4000);
    assert.deepStrictEqual(calling.errors, []);
  });
  /** Its body over something to press or read on the home page (a folder, a shortcut, a widget)? */
  const overThings = p => p.evaluate(() => {
    const r = document.querySelector('.buddy .body').getBoundingClientRect();
    return Array.from(document.querySelectorAll('#home .stack, #home .short, #home .when > *, #home .grid > .card, #home .mini-pill, #home .lib-head > *')).filter(e => e.offsetParent && e.offsetWidth > 0)
      .map(reachRect).filter(o => r.left < o.right && r.right > o.left && r.top < o.bottom && r.bottom > o.top).length;
  });
  /** An empty place of the home page with room for 퍼레 round it, below App Library's name (out of its playground), far px from 퍼레 or more. */
  const emptyPlace = (p, far, not) => p.evaluate(([far, not]) => {
    const bd = document.querySelector('.buddy').getBoundingClientRect(), cx = bd.left + bd.width / 2, cy = bd.top + bd.height / 2;
    const things = Array.from(document.querySelectorAll('#home .stack, #home .short, #home .lib-head > *, .dock, .pager')).filter(e => e.offsetWidth > 0).map(e => e.getBoundingClientRect());
    const lib = document.querySelector('.lib-head').getBoundingClientRect(), vw = document.documentElement.clientWidth, vh = document.documentElement.clientHeight;
    for (let y = lib.bottom + 90; y < vh - 60; y += 20) for (let x = 70; x < vw - 70; x += 20) {
      const el = document.elementFromPoint(x, y);
      if (!el || !document.getElementById('home').contains(el) || el.closest('.stack, .short, .lib-head, button, a')) continue;
      if (Math.hypot(x - cx, y - cy) < far || (not && Math.hypot(x - not.x, y - not.y) < 150)) continue;
      if (things.some(o => x - 62 < o.right && x + 62 > o.left && y - 80 < o.bottom && y + 70 > o.top)) continue;
      return {x, y};
    }
    return null;
  }, [far, not || null]);
  const inGround = p => p.evaluate(() => {
    const bd = document.querySelector('.buddy'), m = (bd.style.transform || '').match(/translate\(([-\d.]+)px,\s*([-\d.]+)px\)/), x = m ? +m[1] : 0, y = m ? +m[2] : 0;
    const lib = document.querySelector('.lib-head').getBoundingClientRect(), r = bd.getBoundingClientRect();
    return x <= 0 && y >= -10 && r.bottom <= lib.top + 8;
  });
  const hush = async p => { await p.evaluate(() => { document.querySelector('.buddy .bubble').classList.remove('on'); }); };
  /** Its box, as it is drawn now, in its zone at the top: not under App Library's line. */
  const inZone = p => p.evaluate(() => document.querySelector('.buddy').getBoundingClientRect().bottom <= document.querySelector('.lib-head').getBoundingClientRect().top + 8);
  /** How far down its playground goes (its y at the floor: the line above App Library's name). */
  const floorY = p => p.evaluate(() => { const bd = document.querySelector('.buddy'), top = bd.offsetParent.getBoundingClientRect().top + bd.offsetTop; return Math.max(0, Math.round(document.querySelector('.lib-head').getBoundingClientRect().top - bd.offsetHeight - 2 - top)); });
  /** A place to call it from where it would stand beside its playground (right of its corner: out of it, in its zone), with 퍼레 at its corner. */
  const besidePoint = p => p.evaluate(() => {
    const b = boards[0], bd = document.querySelector('.buddy').getBoundingClientRect(), cx = bd.left + bd.width / 2, cy = bd.top + bd.height / 2, vw = document.documentElement.clientWidth, line = document.querySelector('.lib-head').getBoundingClientRect().top;
    let best = null;
    for (let vy = 60; vy < line + 100; vy += 6) for (let vx = 0; vx <= vw; vx += 4) { const s = b._standFor(vx, vy); if (s && s.out && s.x > 4 && Math.hypot(vx - cx, vy - cy) >= 70 && (!best || s.x > best.sx)) best = {x: vx, y: vy, sx: s.x, sy: s.y}; }
    return best;
  });
  await check('a tap in the upper Home area calls 퍼레, a lower tap stays quiet: in its zone at the top it comes, comes halfway or stays as it feels, and gives in when called again and again; an explicit call points it toward its playground floor, never below App Library\'s line; not a tap on something, a long press or a drag', async () => {
    const p = calling.page;
    await calmDown(p);
    await p.evaluate(() => { boards[0]._home(); }); await p.clock.runFor(1500);
    const lines = await p.evaluate(() => ({come: TALK.lines('call:come'), half: TALK.lines('call:half'), no: TALK.lines('call:no').concat(TALK.lines('call:sleepy')), busy: TALK.lines('call:busy'), again: TALK.lines('call:again'), far: TALK.lines('call:far'), low: TALK.lines('call:low'), back: TALK.lines('call:back')}));
    for (const k in lines) assert(lines[k].length >= 4, 'words for ' + k);
    const says = (text, list) => list.some(l => text.startsWith(l));
    // Within its playground (the strip beside the clock): it comes to the place, and that is where it lives: no way back to take.
    // From its corner, no toy lying where a finger would tap. (In the second and a half before, a stroll of its own can take
    // it to the middle of its playground: a hand wide, so every place of it is then under 퍼레 itself, none to call it to.)
    await p.evaluate(() => { if (boards[0]._toys) boards[0]._toys.clear(); boards[0]._home(); });
    let pt = await freePoint(p); assert(pt.d >= 66, 'a free place of its playground to call it to, far enough to be a call: ' + JSON.stringify(pt));
    // What it said before the call is not a word of the call. (A stroll of its own in that second and a half says "산책 산책~"
    // for 1.8 s: the build of 0.4.775 read it as the word of arrival.)
    await hush(p);
    assert.strictEqual(await p.evaluate(pt => boards[0]._call(pt.x, pt.y, 'come'), pt), 'come');
    let gait = new Set(), hop = false, word = '';
    for (let t = 0; t < 3500; t += 100) { await p.clock.runFor(100); const s = await at(p); s.all.filter(c => c === 'walking' || c === 'skipping').forEach(c => gait.add(c)); if (s.all.includes('hop')) hop = true; if (s.on && s.sfx) word = s.text; }
    let now = await at(p);
    assert(Math.abs(now.x - pt.sx) <= 6 && Math.abs(now.y - pt.sy) <= 6, 'it stands where it was called in its playground: ' + JSON.stringify([now.x, now.y, pt.sx, pt.sy]));
    assert(await inGround(p), 'in its playground');
    assert(gait.size === 1 && hop, 'it walked (or skipped) over and hopped: ' + [...gait].join(' '));
    if (word) assert(says(word, lines.come), 'a word of arrival: ' + word);
    // From down the page (준, 2026-12-06: "퍼레 윗구역에만 있게 해줘 아래로 안 내려오게"): an empty place far under App Library's
    // name, where the build before brought it under the finger. It does not come down: it comes to the floor of its
    // playground on the finger's side, leans down that way and says it keeps up here.
    await hush(p); await p.clock.runFor(2500);
    await p.evaluate(() => { boards[0]._home(); }); await hush(p);
    pt = await emptyPlace(p, 200); assert(pt, 'an empty place down the page to call it from');
    let before = await at(p);
    assert.strictEqual(await p.evaluate(pt => boards[0]._call(pt.x, pt.y, 'come'), pt), 'far', 'called from under its zone');
    let leaned = false, under = 0; word = '';
    for (let t = 0; t < 4000; t += 100) { await p.clock.runFor(100); const s = await at(p); if (s.all.includes('leanin')) leaned = true; if (s.on && s.sfx) word = s.text; if (!(await inZone(p))) under++; }
    now = await at(p);
    const floor = await floorY(p);
    assert.strictEqual(under, 0, 'it never comes down under App Library\'s line');
    assert(await inGround(p), 'it keeps to its playground');
    assert(Math.abs(now.y - floor) <= 1, 'down at the floor of its playground, as near as it gets: ' + JSON.stringify([now.y, floor]));
    assert(Math.hypot(now.cx - pt.x, now.cy - pt.y) < Math.hypot(before.cx - pt.x, before.cy - pt.y) - 8, 'nearer the finger than it was: ' + JSON.stringify([before.cx, before.cy, now.cx, now.cy, pt]));
    assert(leaned, 'it leans down toward where it was called');
    assert.strictEqual(await overThings(p), 0, 'over nothing to press');
    if (word) assert(says(word, lines.low), 'it says it keeps up here: ' + word);
    // Called, it stays where the call left it a while, starting nothing of its own: no stroll, no play.
    await p.evaluate(() => { LIFE.wantsPlay = () => true; });
    const stood = await at(p); let moved = 0, played = false;
    for (let t = 0; t < 2100; t += 300) { await p.clock.runFor(300); const s = await at(p); if (Math.abs(s.x - stood.x) > 2 || Math.abs(s.y - stood.y) > 2) moved++; if (await p.evaluate(() => boards[0]._inPlay())) played = true; }
    assert(moved === 0 && !played, 'it stays where it was called, starting nothing: moved ' + moved + ', played ' + played);
    await p.evaluate(() => { LIFE.wantsPlay = () => false; });
    await calmDown(p); await hush(p);
    // Halfway: it stops between, with a tilt. (From its corner toward the far end of its playground.)
    await p.evaluate(() => { if (boards[0]._toys) boards[0]._toys.clear(); boards[0]._home(); });
    pt = await freePoint(p); before = await at(p);
    assert(pt.d >= 66, 'a place of its playground far enough for half a way: ' + JSON.stringify(pt));
    assert.strictEqual(await p.evaluate(pt => boards[0]._call(pt.x, pt.y, 'half'), pt), 'half');
    await p.clock.runFor(4000); now = await at(p);
    const whole = Math.hypot(pt.sx - before.x, pt.sy - before.y), went = Math.hypot(now.x - before.x, now.y - before.y);
    assert(went > whole * .25 && went < whole * .75, 'about half the way: ' + went.toFixed(0) + ' of ' + whole.toFixed(0));
    assert.strictEqual(await overThings(p), 0, 'halfway too, over nothing to press');
    // It would rather stay: no nearer, a shake of its head.
    await p.evaluate(() => { boards[0]._home(); }); await hush(p); await p.clock.runFor(2500);
    pt = await emptyPlace(p, 200); before = await at(p);
    await hush(p);
    assert.strictEqual(await p.evaluate(pt => boards[0]._call(pt.x, pt.y, 'no'), pt), 'no');
    // (Its word is said as it shakes its head: read then, not seconds later when a word of something else could be up.)
    const first = await at(p), shook = first.all.includes('shake') || first.all.includes('stretch');
    await p.clock.runFor(4000); now = await at(p);
    assert(shook, 'a shake of its head');
    assert(Math.hypot(now.cx - pt.x, now.cy - pt.y) >= Math.hypot(before.cx - pt.x, before.cy - pt.y) - 2, 'no nearer than before');
    assert(await inGround(p), 'still in its playground');
    if (first.on && first.sfx) assert(says(first.text, lines.no), 'a word of its own: ' + first.text);
    // What it wants decides: fond and playful it mostly comes; sleepy it mostly stays. Called from two places where it has
    // somewhere to stand (in or beside its playground), far apart, so no call is "again", and neither is where it is already.
    // (Each call is a touch that eases how much it missed the user, so what it wants is set again before each.)
    // The chance each call takes its mind from (the first it draws) is spread evenly over the sixty calls, the rest its own:
    // the count is then what its wish gives, the same every run. (Drawn from the page's run, sixty calls of a wish of three
    // in four fell under 36 once in four hundred runs: the build's run is not this machine's.)
    const tally = async needs => p.evaluate(needs => {
      const b = boards[0], bd = document.querySelector('.buddy'), r = bd.getBoundingClientRect(), cx = r.left + r.width / 2, cy = r.top + r.height / 2, got = {come: 0, half: 0, no: 0, far: 0, near: 0};
      const vw = document.documentElement.clientWidth, line = document.querySelector('.lib-head').getBoundingClientRect().top, chance = Math.random;
      const from = [];
      // (퍼레 is at its corner: a place to stand a good way from there, or the call is "here already".)
      for (let vy = 40; vy < line + 110; vy += 10) for (let vx = 10; vx < vw; vx += 10) { const s = Math.hypot(vx - cx, vy - cy) >= 72 && b._standFor(vx, vy); if (s && Math.hypot(s.x, s.y) >= 45) from.push({x: vx, y: vy}); }
      let a = null, c = null, most = 0;
      for (const q of from) for (const w of from) { const d = Math.hypot(q.x - w.x, q.y - w.y); if (d > most) { most = d; a = q; c = w; } }
      got.apart = Math.round(most);
      if (most < 100) return got;
      let first = false, i = 0, own = 13;
      Math.random = () => { if (first) { first = false; return (i + .5) / 60; } return (own = (own * 16807) % 2147483647) / 2147483647; };
      try {
        for (i = 0; i < 60; i++) { for (const k in needs) LIFE.set(k, needs[k]); first = true; const q = i % 2 ? a : c, k = b._call(q.x, q.y); got[k] = (got[k] || 0) + 1; }
      } finally { Math.random = chance; }
      return got;
    }, needs);
    await p.evaluate(() => { boards[0]._home(); }); await hush(p); await p.clock.runFor(2000);
    await p.evaluate(() => { boards[0]._home(); });
    const glad = await tally({fond: 1, playful: 1, curious: .6, bored: .5, sleepy: 0});
    assert(glad.apart >= 100, 'two places to call it from, far apart: ' + JSON.stringify(glad));
    assert(glad.come >= 42 && glad.come <= 50 && glad.come + glad.half >= 56, 'fond and playful, it comes three times in four: ' + JSON.stringify(glad));
    assert(glad.half >= 8 && glad.half <= 18, 'one time in five only halfway: ' + JSON.stringify(glad));
    await p.clock.runFor(1000); await p.evaluate(() => { boards[0]._home(); }); await hush(p); await p.clock.runFor(10000);
    await p.evaluate(() => { boards[0]._home(); });
    const tired = await tally({fond: 0, playful: 0, curious: 0, bored: 0, sleepy: 1});
    assert(tired.no >= 46, 'sleepy, it mostly stays: ' + JSON.stringify(tired));
    assert(tired.come + tired.half >= 4 && tired.come >= 1, 'but not always: ' + JSON.stringify(tired));
    await p.clock.runFor(1000); await p.evaluate(() => { boards[0]._home(); }); await hush(p); await p.clock.runFor(10000);
    // Called again and again at one place, it gives in: the third call brings it, whatever it wanted.
    await p.evaluate(() => { if (boards[0]._toys) boards[0]._toys.clear(); boards[0]._home(); });
    pt = await freePoint(p); assert(pt.d >= 66, 'a place of its playground to call it to: ' + JSON.stringify(pt));
    const three = await p.evaluate(pt => { const real = Math.random; Math.random = () => .99; const out = [boards[0]._call(pt.x, pt.y), boards[0]._call(pt.x, pt.y), boards[0]._call(pt.x, pt.y)]; Math.random = real; return out; }, pt);
    assert.deepStrictEqual(three, ['no', 'no', 'come'], 'the third call brings it');
    await p.clock.runFor(4000); now = await at(p);
    assert(Math.abs(now.x - pt.sx) <= 6 && Math.abs(now.y - pt.sy) <= 6, 'and there it is: ' + JSON.stringify([now.x, now.y, pt.sx, pt.sy]));
    await p.evaluate(() => { for (const [k, v] of [['fond', 1], ['playful', 1], ['curious', .6], ['bored', .5], ['sleepy', 0]]) LIFE.set(k, v); });
    // Beside its playground (a free place right of its corner, in its zone): it is out of its playground there, so
    // something that needs its floor (a toy asked for) brings it back first, the toy on its floor.
    await hush(p); await p.clock.runFor(10000);
    await p.evaluate(() => { boards[0]._home(); }); await hush(p);
    const beside = await besidePoint(p); assert(beside, 'a place beside its playground to call it to');
    assert.strictEqual(await p.evaluate(pt => boards[0]._call(pt.x, pt.y, 'come'), beside), 'come');
    await p.clock.runFor(3000);
    assert(!(await inGround(p)) && await inZone(p), 'out of its playground, beside it, in its zone: ' + JSON.stringify([await at(p), beside]));
    assert.strictEqual(await overThings(p), 0, 'beside its playground too, over nothing to press');
    await p.evaluate(() => { selfAct({toy: 'ball'}); });
    let toyAt = null;
    for (let t = 0; t < 6000 && !toyAt; t += 200) { await p.clock.runFor(200); toyAt = await p.evaluate(() => { const t = document.querySelector('.tb.ball'); if (!t) return null; const r = t.getBoundingClientRect(); return {bottom: Math.round(r.bottom), floor: Math.round(document.querySelector('.lib-head').getBoundingClientRect().top), in: null}; }); if (toyAt) toyAt.in = await inGround(p); }
    assert(toyAt && toyAt.in && toyAt.bottom <= toyAt.floor + 6, 'it was back in its playground when the toy came out, the toy on its floor: ' + JSON.stringify(toyAt));
    await p.clock.runFor(18000); await calmDown(p);
    await p.evaluate(() => { if (boards[0]._toys) boards[0]._toys.clear(); boards[0]._toysAway = 0; boards[0]._home(); }); await hush(p); await p.clock.runFor(10000);
    // A lower touch is quiet. An explicit call to the same spot still tests the movement
    // boundary; the actual upper-touch route is covered by the lower Home touch test above.
    const callsMade = () => p.evaluate(() => window._called || 0);
    await p.evaluate(() => { window._called = 0; const real = boards[0]._call; boards[0]._call = (x, y, how) => { window._called++; return real(x, y, how || 'come'); }; boards[0]._home(); });
    pt = await emptyPlace(p, 200); assert(pt, 'a blank spot under App Library');
    await p.touchscreen.tap(pt.x, pt.y);
    assert.strictEqual(await callsMade(), 0, 'a lower Home tap is not a call');
    assert.strictEqual(await p.evaluate(pt => boards[0]._call(pt.x, pt.y, 'come'), pt), 'far');
    under = 0;
    for (let t = 0; t < 4000; t += 200) { await p.clock.runFor(200); if (!(await inZone(p))) under++; }
    assert.strictEqual(await callsMade(), 1, 'the explicit call ran once');
    assert(under === 0 && await inGround(p), 'an explicit lower call keeps it in its zone: under the line ' + under);
    assert(Math.abs((await at(p)).y - await floorY(p)) <= 1, 'and it came to its playground floor for the call');
    const fire = (kind, x, y) => p.evaluate(([kind, x, y]) => { const el = document.elementFromPoint(x, y); const o = {clientX: x, clientY: y, bubbles: true, cancelable: true, pointerId: 9}; el.dispatchEvent(kind === 'click' ? new MouseEvent('click', o) : new PointerEvent(kind, o)); }, [kind, x, y]);
    const pt2 = await emptyPlace(p, 150, pt); assert(pt2, 'another empty place');
    await fire('pointerdown', pt2.x, pt2.y); await p.clock.runFor(700); await fire('pointerup', pt2.x, pt2.y); await fire('click', pt2.x, pt2.y);
    assert.strictEqual(await callsMade(), 1, 'a long press is the home screen\'s menu, not a call');
    await p.evaluate(() => launcher.back()); await p.clock.runFor(600);
    await fire('pointerdown', pt2.x - 60, pt2.y); await p.clock.runFor(120); await fire('pointerup', pt2.x, pt2.y); await fire('click', pt2.x, pt2.y);
    assert.strictEqual(await callsMade(), 1, 'a drag is not a call');
    const folder = await p.evaluate(() => { const r = document.querySelector('#home .stack').getBoundingClientRect(); return {x: r.left + r.width / 2, y: r.top + 20}; });
    await fire('pointerdown', folder.x, folder.y); await p.clock.runFor(80); await fire('pointerup', folder.x, folder.y); await fire('click', folder.x, folder.y);
    assert.strictEqual(await callsMade(), 1, 'a tap on a folder opens the folder');
    for (let i = 0; i < 4; i++) { await p.clock.runFor(400); if (!(await p.evaluate(() => launcher.back()))) break; }
    await p.clock.runFor(600);
    // With something open (a menu), the tap that closes it is not a call.
    await p.evaluate(() => { document.getElementById('menu').classList.add('on'); });
    await fire('pointerdown', pt2.x, pt2.y); await p.clock.runFor(80); await fire('pointerup', pt2.x, pt2.y); await p.evaluate(() => { document.getElementById('menu').classList.remove('on'); }); await fire('click', pt2.x, pt2.y);
    assert.strictEqual(await callsMade(), 1, 'the tap that closes a menu is not a call');
    // App Library scrolling while it stands beside its playground: it goes back at once.
    await p.clock.runFor(10000); await p.evaluate(() => { boards[0]._home(); }); await hush(p);
    const beside2 = await besidePoint(p); assert(beside2, 'a place beside its playground again');
    await p.evaluate(pt => boards[0]._call(pt.x, pt.y, 'come'), beside2); await p.clock.runFor(3000);
    assert(!(await inGround(p)), 'out beside its playground, where the call brought it');
    await p.evaluate(() => { document.querySelector('.stacks').dispatchEvent(new Event('scroll')); });
    await p.clock.runFor(3500);
    assert(await inGround(p), 'back in its playground when the folders scroll');
    // In the middle of a play of its own it says so and plays on; held, it is not called.
    await calmDown(p); await hush(p); await p.clock.runFor(3000);
    await p.evaluate(() => { boards[0]._play(boards[0]._playNames()[0]); });
    assert.strictEqual(await p.evaluate(pt => boards[0]._call(pt.x, pt.y), pt), 'busy');
    await p.clock.runFor(20000); await calmDown(p);
    await p.evaluate(() => { document.querySelector('.buddy').classList.add('held'); });
    assert.strictEqual(await p.evaluate(pt => boards[0]._call(pt.x, pt.y), pt), '');
    await p.evaluate(() => { document.querySelector('.buddy').classList.remove('held'); boards[0]._home(); }); await hush(p); await p.clock.runFor(4000);
    assert.deepStrictEqual(calling.errors, []);
  });
  await check('called just as a stroll of its own began, 퍼레 does not say the stroll\'s word on its way to the call', async () => {
    const p = calling.page;
    await calmDown(p);
    await hush(p); await p.clock.runFor(6500);   // past the stay after the last call, when it strolls again
    const roam = await p.evaluate(() => TALK.lines('roam'));
    assert(roam.length >= 4, 'words of a stroll');
    // Chance set so that the next stroll is taken and has a word to say (a stroll in 14 to 26 s, its word 0.3 s after it starts).
    await p.evaluate(() => { window.__chance = Math.random; Math.random = () => .01; if (boards[0]._toys) boards[0]._toys.clear(); boards[0]._home(); });
    try {
      let strolled = false;
      for (let t = 0; t < 60000 && !strolled; t += 100) { await p.clock.runFor(100); strolled = (await at(p)).all.includes('walking'); }
      assert(strolled, 'a stroll of its own');
      await p.evaluate(() => { Math.random = () => .9; });   // its chatter is not held back by chance
      await hush(p);
      const pt = await freePoint(p); assert(pt.d >= 66, 'a place to call it to: ' + JSON.stringify(pt));
      assert.strictEqual(await p.evaluate(pt => boards[0]._call(pt.x, pt.y, 'come'), pt), 'come');
      const said = [];
      for (let t = 0; t < 3500; t += 100) { await p.clock.runFor(100); const s = await at(p); if (s.on && s.sfx && !said.includes(s.text)) said.push(s.text); }
      assert(!said.some(w => roam.some(l => w.startsWith(l))), 'no word of the stroll on the way to the call: ' + said.join(' | '));
    } finally { await p.evaluate(() => { Math.random = window.__chance; }); }
    await hush(p); await p.clock.runFor(6500);
    assert.deepStrictEqual(calling.errors, []);
  });
  await check('called in a voice talk 퍼레 comes and stays there as it talks, no word of its own over the talk; called from down the page it keeps to its zone at the top and leans down, its words on the screen; among the folders it is never over one', async () => {
    const p = calling.page;
    await calmDown(p); await p.evaluate(() => { boards[0]._home(); }); await hush(p); await p.clock.runFor(3000);
    await p.evaluate(() => { if (boards[0]._toys) boards[0]._toys.clear(); boards[0]._home(); launcher.voice('listening', ''); });
    let pt = await freePoint(p); assert(pt.d >= 66, 'a free place of its playground to call it to: ' + JSON.stringify(pt));
    assert.strictEqual(await p.evaluate(pt => boards[0]._call(pt.x, pt.y, 'come'), pt), 'come');
    const small = ['nod', 'tilt', 'leanin', 'perk', 'antwiggle', 'swaying', 'bobbing', 'wiggle'], moves = new Set();
    let own = 0; const ownWords = new Set();
    for (let t = 0; t < 4000; t += 100) { await p.clock.runFor(100); const s = await at(p); if (s.sfx || s.text !== '듣고 있어…') { own++; ownWords.add((s.sfx ? 'sfx:' : '') + s.text); } s.all.filter(c => small.includes(c)).forEach(c => moves.add(c)); }
    const stood = await at(p);
    assert(Math.abs(stood.x - pt.sx) <= 6 && Math.abs(stood.y - pt.sy) <= 6, 'it came mid-talk: ' + JSON.stringify([stood.x, stood.y, pt.sx, pt.sy]));
    assert.strictEqual(own, 0, 'no word of its own over the talk: ' + [...ownWords].join(' / '));
    // The talk goes on: it stays where it was called a while (its small moves only), its words beside it on the screen.
    // (Called to a place of its playground it stays six seconds from when it got there; looked at till then.)
    let moved = 0, off = 0;
    await p.evaluate(() => launcher.voice('speaking', '음, 숨바꼭질 어때? 내가 먼저 숨을게!', 2000));
    for (let t = 0; t < 2000; t += 200) {
      await p.clock.runFor(200); const s = await at(p);
      if (Math.abs(s.x - stood.x) > 2 || Math.abs(s.y - stood.y) > 2) moved++;
      s.all.filter(c => small.includes(c)).forEach(c => moves.add(c));
      if (await p.evaluate(() => { const b = document.querySelector('.buddy .bubble'); if (!b.classList.contains('on')) return false; const r = b.getBoundingClientRect(); return r.left < 0 || r.right > document.documentElement.clientWidth + 1 || r.top < 0; })) off++;
    }
    assert.strictEqual(moved, 0, 'it stays where it was called while the talk goes on');
    assert(moves.size >= 2, 'with its small moves: ' + [...moves].join(' '));
    assert.strictEqual(off, 0, 'its words on the screen there');
    // Called from down the page, right above the shortcuts (준: "퍼레 윗구역에만 있게 해줘 아래로 안 내려오게"): it keeps to
    // its zone at the top and leans down; its words stay with it up there, on the screen.
    await p.clock.runFor(6000);
    const low = await p.evaluate(() => Math.min(...Array.from(document.querySelectorAll('#shorts, .dock, .pager')).filter(e => e.offsetHeight > 0 && e.children.length).map(e => e.getBoundingClientRect().top)));
    const lowPt = {x: 150, y: low - 60};
    assert.strictEqual(await p.evaluate(pt => { const el = document.elementFromPoint(pt.x, pt.y); return !!el && !el.closest('.stack, .short, button, a'); }, lowPt), true, 'an empty place right above the shortcuts');
    assert.strictEqual(await p.evaluate(pt => boards[0]._call(pt.x, pt.y, 'come'), lowPt), 'far', 'called from under its zone in a talk');
    let under = 0, leaned = false;
    for (let t = 0; t < 4000; t += 200) { await p.clock.runFor(200); if (!(await inZone(p))) under++; if ((await at(p)).all.includes('leanin')) leaned = true; }
    await p.evaluate(() => launcher.voice('speaking', '아래에서 불렀네! 나는 위에서 볼게, 여기서도 잘 보여.', 3000)); await p.clock.runFor(2600);
    const words = await p.evaluate(() => { const bd = document.querySelector('.buddy'), b = bd.querySelector('.bubble').getBoundingClientRect(); return {on: bd.querySelector('.bubble').classList.contains('on'), top: b.top, bottom: b.bottom, left: b.left, right: b.right, vw: document.documentElement.clientWidth}; });
    assert.strictEqual(under, 0, 'it never comes down under App Library\'s line');
    assert(leaned, 'it leans down toward the call');
    assert(await inGround(p), 'itself in its playground');
    assert(words.on && words.bottom <= low + 1 && words.top >= 0 && words.left >= 0 && words.right <= words.vw + 1, 'its words on the screen up there: ' + JSON.stringify([words, low]));
    await p.evaluate(() => launcher.voice('done', '')); await p.clock.runFor(3000);
    assert(await inGround(p), 'in its playground after the talk');
    // A page full of folders: a tap in a gap between them. It keeps up in its zone and leans down.
    await calmDown(p); await hush(p);
    await p.evaluate(() => {
      const stacks = [], apps = [];
      for (let i = 0; i < 20; i++) { stacks.push({id: 's' + i, name: '묶음 ' + (i + 1)}); for (let j = 0; j < 3; j++) apps.push({id: 'a' + i + '_' + j, label: '앱' + i + j, pkg: 'a.b' + i + j, stack: 's' + i}); }
      launcher.apps({stacks, apps, dock: ['a0_0', 'a0_1'], recent: []});
    });
    await p.clock.runFor(1500); await p.evaluate(() => { boards[0]._home(); }); await hush(p); await p.clock.runFor(2500);
    const gap = await p.evaluate(() => {
      const st = Array.from(document.querySelectorAll('#home .stack')).map(e => e.getBoundingClientRect());
      const a = st[5], c = st[6]; return {x: (a.right + c.left) / 2, y: (a.top + a.bottom) / 2, el: (document.elementFromPoint((a.right + c.left) / 2, (a.top + a.bottom) / 2) || {}).className || ''};
    });
    const before = await at(p);
    await hush(p);   // a word of a stroll of its own that began a moment ago ("새로운 자리 발견!") is not what it says to the call
    const k = await p.evaluate(pt => boards[0]._call(pt.x, pt.y, 'come'), gap);
    assert.strictEqual(k, 'far', 'among the folders, under its zone: ' + JSON.stringify(gap));
    let said = ''; leaned = false;
    for (let t = 0; t < 5000; t += 100) { await p.clock.runFor(100); const s = await at(p); if (s.all.includes('leanin')) leaned = true; if (s.on && s.sfx) said = s.text; }
    const now = await at(p);
    assert(leaned, 'it leans toward where it was called');
    assert(await inGround(p), 'as near as its playground lets it');
    assert(Math.hypot(now.cx - gap.x, now.cy - gap.y) <= Math.hypot(before.cx - gap.x, before.cy - gap.y) + 2, 'no farther than it was');
    assert.strictEqual(await overThings(p), 0, 'over no folder');
    if (said) assert((await p.evaluate(() => TALK.lines('call:low').concat(TALK.lines('call:far')))).some(l => said.startsWith(l)), 'it says it keeps up here: ' + said);
    // Any tap among the folders: wherever it ends up, never over one and never down among them.
    for (let i = 0; i < 12; i++) {
      await p.evaluate(i => { const vw = document.documentElement.clientWidth; boards[0]._call(40 + (i * 97) % (vw - 80), 330 + (i * 61) % 380, 'come'); }, i);
      await p.clock.runFor(3600);
      assert.strictEqual(await overThings(p), 0, 'call ' + i + ' left it over something');
      assert(await inZone(p), 'call ' + i + ' brought it down among the folders');
    }
    await p.evaluate(() => { boards[0]._home(); launcher.apps({stacks: [{id: 'photo', name: '사진'}], apps: [{id: 'cam', label: '카메라', pkg: 'a.cam', stack: 'photo'}, {id: 'gal', label: '갤러리', pkg: 'a.gal', stack: 'photo'}], dock: ['cam', 'gal'], recent: []}); });
    await hush(p); await p.clock.runFor(2000);
    assert.deepStrictEqual(calling.errors, []);
  });
  await check('퍼레와 대화: a tap on an empty place of the talk calls 퍼레 there, never over what is said; it walks up and down its stage as it talks', async () => {
    const p = calling.page;
    // An empty talk to begin with (the voice talks of the checks before are kept in 퍼레와 대화's talk, and would fill the screen).
    await p.evaluate(() => { boardChat(); thread.splice(0); drawChat(); }); await p.clock.runFor(3000);
    const palAt = () => p.evaluate(() => { const a = pal.at(), c = document.querySelector('.chatpal'), bd = c.querySelector('.buddy'); return {x: a.x, y: a.y, cx: (a.box.left + a.box.right) / 2, cy: (a.box.top + a.box.bottom) / 2, box: a.box, all: Array.from(bd.classList)}; });
    const stage = await p.evaluate(() => { const r = document.getElementById('stage').getBoundingClientRect(); return {left: r.left, top: r.top, right: r.right, bottom: r.bottom}; });
    let a = await palAt();
    // An empty talk: it comes right under the finger.
    let pt = {x: a.cx < 200 ? 300 : 90, y: Math.min(stage.bottom - 120, a.cy + 200)};
    const k0 = await p.evaluate(pt => pal.call(pt.x, pt.y, 'come'), pt);
    assert.strictEqual(k0, 'come', 'called in an empty talk: ' + JSON.stringify({at: [a.cx, a.cy], pt, said: await p.evaluate(() => document.querySelectorAll('#padBody .kb').length)}));
    let hop = false, took = 0;
    for (let t = 0; t < 5000; t += 100) { await p.clock.runFor(100); if ((await palAt()).all.includes('hop')) { hop = true; if (!took) took = t; } }
    a = await palAt();
    assert(Math.hypot(a.cx - pt.x, a.cy - pt.y) < 40 && hop, 'it came to the tap and hopped: ' + JSON.stringify([a.cx, a.cy, pt.x, pt.y]));
    // A long way is trotted, not strolled, as on the home screen (at its strolling pace the far corner of its stage took five seconds).
    assert(took <= 3200, 'there soon, however far: ' + took + ' ms');
    // It stays when it would rather, with a shake of its head.
    const here = await palAt();
    assert.strictEqual(await p.evaluate(pt => pal.call(pt.x, pt.y, 'no'), {x: here.cx < 200 ? 320 : 70, y: Math.max(stage.top + 80, here.cy - 220)}), 'no');
    await p.clock.runFor(3000); a = await palAt();
    assert(a.x === here.x && a.y === here.y, 'it stayed');
    // Things said in the talk: called onto them it stands beside them, never over them.
    await p.evaluate(() => { thread.push({who: 'me', text: '오늘 날씨 어때?', at: Date.now()}, {who: 'ai', text: '맑고 바람이 조금 불어. 산책하기 딱 좋은 날이야! 저녁엔 조금 쌀쌀해진대.', at: Date.now()}, {who: 'me', text: '그럼 나갈까', at: Date.now()}); drawChat(); });
    await p.clock.runFor(2500);
    const said = await p.evaluate(() => { const r = document.querySelector('#padBody .kb.ai').getBoundingClientRect(); return {x: r.left + r.width / 2, y: r.top + r.height / 2}; });
    const k = await p.evaluate(pt => pal.call(pt.x, pt.y, 'come'), said);
    await p.clock.runFor(5000);
    const overTalk = await p.evaluate(() => { const b = pal.at().box; return Array.from(document.querySelectorAll('#padBody .kb, #padBody time')).map(e => e.getBoundingClientRect()).filter(r => r.width > 0).some(r => b.left < r.right && b.right > r.left && b.top < r.bottom && b.bottom > r.top); });
    assert(k === 'come' || k === 'near', 'called onto what is said: ' + k);
    assert.strictEqual(overTalk, false, 'never over what is said');
    // A real tap on an empty place of the talk is a call; a tap on what is said is not.
    await p.evaluate(() => { window._padCalls = 0; const real = pal.call; pal.call = (x, y, how) => { window._padCalls++; return real(x, y, how || 'come'); }; });
    a = await palAt();
    const empty = await p.evaluate(a => {
      const body = document.getElementById('padBody').getBoundingClientRect(), ink = Array.from(document.querySelectorAll('#padBody .kb, #padBody time, #padBody .kday, #padBody .kface, #padBody .kname')).map(e => e.getBoundingClientRect());
      for (let y = body.bottom - 30; y > body.top + 40; y -= 24) for (let x = 40; x < body.right - 40; x += 30) {
        const el = document.elementFromPoint(x, y);
        if (el && el.closest('#padBody') && !el.closest('.kb, time, .kday, .kface, .kname, button') && Math.hypot(x - a.cx, y - a.cy) > 130 && !ink.some(r => x > r.left - 50 && x < r.right + 50 && y > r.top - 70 && y < r.bottom + 70)) return {x, y};
      }
      return null;
    }, a);
    assert(empty, 'an empty place of the talk to tap');
    await p.touchscreen.tap(empty.x, empty.y); await p.clock.runFor(3000);
    a = await palAt();
    assert.strictEqual(await p.evaluate(() => window._padCalls), 1, 'a tap on an empty place of the talk is a call');
    assert(Math.hypot(a.cx - empty.x, a.cy - empty.y) < 60, 'it came to the tap: ' + JSON.stringify([a.cx, a.cy, empty.x, empty.y]));
    await p.touchscreen.tap(said.x, said.y); await p.clock.runFor(600);
    assert.strictEqual(await p.evaluate(() => window._padCalls), 1, 'a tap on what is said is not a call');
    // As it talks it walks its stage up and down too, never over what is said.
    const ys = new Set(), xs = new Set(); let over = 0;
    for (let i = 0; i < 6; i++) {
      await p.evaluate(i => { if (i % 2) pal.thinking(); else pal.talking(); }, i);
      for (let t = 0; t < 12000; t += 300) {
        await p.clock.runFor(300); const s = await palAt(); ys.add(s.y); xs.add(s.x);
        if (!s.all.includes('walking') && await p.evaluate(() => { const b = pal.at().box; return Array.from(document.querySelectorAll('#padBody .kb')).map(e => e.getBoundingClientRect()).some(r => b.left < r.right - 2 && b.right > r.left + 2 && b.top < r.bottom - 2 && b.bottom > r.top + 2); })) over++;
      }
    }
    assert(ys.size >= 3 && xs.size >= 4, 'up and down too as it talks: heights ' + ys.size + ', places across ' + xs.size);
    assert.strictEqual(over, 0, 'never resting over what is said');
    await p.evaluate(() => pal.done(true, '응'));
    assert.deepStrictEqual(calling.errors, []);
  });
  await calling.ctx.close();

  await browser.close();
  console.log(failed ? failed + ' failed' : ONLY ? 'passed (only: ' + ONLY + ')' : 'all passed');
  process.exit(failed ? 1 : 0);
})();
