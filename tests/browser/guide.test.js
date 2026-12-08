/*
  퍼레 공략집 (app/src/main/assets/decor/guide.html, guide.js) as BuddyGuideActivity serves it: the page at its own address with the
  app's words (BuddyBoard's TOYS, CLOTHES and PLAYS, read here from BuddyBoard.java the way the activity hands them over) and a stub
  GuideApp bridge.
  Checked: every piece in board.js WEAR, every toy and play the app knows and every face in FACES is in exactly one section (a new
  one left out fails), the props of the plays are board.js's own, at a phone's width (412) and an open fold's (841) nothing scrolls
  sideways and every tap target is big enough, a card's picture is 퍼레 wearing that piece alone with ids of its own, search, a
  card's words and its 시키기 (the app's call), and back closing an open card first.
  Run: node guide.test.js   (GUIDE_SHOTS=<dir> saves pictures)
*/
const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');

const DECOR = path.join(__dirname, '../../app/src/main/assets/decor');
const JAVA = path.join(__dirname, '../../app/src/main/java/dev/jun/gyeot/BuddyBoard.java');
const BASE = 'https://guide.gyeot.invalid/';
const shots = process.env.GUIDE_SHOTS;
let failures = 0;
const check = (yes, what) => { console.log((yes ? 'ok   ' : 'FAIL ') + what); if (!yes) failures++; };

/** A map of BuddyBoard.java: id → its names, first the one the guide shows (comments taken out line by line). */
function javaMap(name) {
  const src = fs.readFileSync(JAVA, 'utf8').split('\n');
  let i = src.findIndex(l => l.includes('static final Map<String, String> ' + name + ' = map('));
  const out = {};
  for (; i < src.length; i++) {
    const line = src[i].replace(/\/\/.*$/, '');
    for (const m of line.matchAll(/"([^"]*)",\s*"([^"]*)"/g)) (out[m[2]] = out[m[2]] || []).push(m[1]);
    if (/\);\s*$/.test(line)) break;
  }
  return out;
}
const toys = javaMap('TOYS'), clothes = javaMap('CLOTHES'), plays = javaMap('PLAYS');
delete toys.away; delete clothes['']; delete clothes.any;
const GUIDE = {toys, clothes, plays};
const board = fs.readFileSync(path.join(DECOR, 'board.js'), 'utf8');
const WEAR = [...board.match(/const WEAR = \[([\s\S]*?)\];/)[1].matchAll(/"([a-z0-9]+)"/g)].map(m => m[1]);
const PROPS = Function('return ' + board.match(/const PROPS = (\{[\s\S]*?\});/)[1])();

function serve(page) {
  return page.route('**/*', route => {
    const u = new URL(route.request().url());
    if (u.host !== 'guide.gyeot.invalid') return route.abort();
    const name = u.pathname === '/' ? 'guide.html' : u.pathname.slice(1);
    if (!/^(guide\.(html|js)|board\.(css|js)|talk\.js|life\.js)$/.test(name)) return route.fulfill({status: 404, body: ''});
    let body = fs.readFileSync(path.join(DECOR, name), 'utf8');
    if (name === 'guide.html') body = body.replace('/*GUIDE*/', 'window.GUIDE=' + JSON.stringify(GUIDE) + ';');
    return route.fulfill({status: 200, contentType: name.endsWith('.css') ? 'text/css' : name.endsWith('.js') ? 'text/javascript' : 'text/html', body});
  });
}

(async () => {
  const browser = await chromium.launch();
  for (const [label, width, height] of [['phone', 412, 915], ['fold', 841, 701]]) {
    const page = await browser.newPage({viewport: {width, height}, deviceScaleFactor: shots ? 2 : 1});
    const errors = [];
    page.on('pageerror', e => errors.push(e.message));
    page.on('console', m => { if (m.type() === 'error') errors.push(m.text()); });
    await page.addInitScript(() => { window.__asked = []; window.GuideApp = {ask: s => { window.__asked.push(s); return 'later'; }}; });
    await serve(page);
    await page.goto(BASE + 'guide.html');
    await page.waitForFunction(() => window.guideBook && document.querySelectorAll('.g-card').length > 100);
    const book = await page.evaluate(() => {
      const g = window.guideBook;
      return {wear: g.WEAR_PARTS.flatMap(p => p.ids), toys: g.TOY_PARTS.flatMap(p => Object.keys(p.ids)), plays: g.PLAY_PARTS.flatMap(p => p.ids),
        faces: g.FACE_PARTS.flatMap(p => Object.keys(p.faces)), auto: Object.keys(g.AUTO), props: g.PROPS_OF, FACES: Object.keys(FACES)};
    });
    if (label === 'phone') {
      const once = (list, all, what) => {
        const dup = list.filter((x, i) => list.indexOf(x) !== i), missing = all.filter(x => !list.includes(x)), extra = list.filter(x => !all.includes(x));
        check(!dup.length && !missing.length && !extra.length, what + ': every one once' + (dup.length ? ' · twice ' + dup : '') + (missing.length ? ' · left out ' + missing : '') + (extra.length ? ' · unknown ' + extra : ''));
      };
      once(book.wear, WEAR, 'pieces (board.js WEAR, ' + WEAR.length + ')');
      once(book.toys, Object.keys(toys), 'toys (BuddyBoard.TOYS, ' + Object.keys(toys).length + ')');
      once(book.plays, Object.keys(plays), 'plays (BuddyBoard.PLAYS, ' + Object.keys(plays).length + ')');
      once(book.faces, book.FACES, 'faces (board.js FACES as the page has them, ' + book.FACES.length + ')');
      check(book.auto.every(x => WEAR.includes(x)), 'what it wears by itself is all in WEAR');
      check(JSON.stringify(book.props) === JSON.stringify(PROPS), 'the plays\' props are board.js PROPS');
      const named = await page.evaluate(() => window.guideBook.entries().filter(e => e.kind !== 'faces' && (!e.name || /^[a-z0-9]+$/.test(e.name))).map(e => e.kind + ':' + e.id));
      check(!named.length, 'every entry shows its Korean name' + (named.length ? ' · ' + named : ''));
    }
    const wide = await page.evaluate(() => document.documentElement.scrollWidth - innerWidth);
    check(wide <= 0, label + ': no sideways scroll (' + wide + 'px)');
    const small = await page.evaluate(() => [...document.querySelectorAll('#nav button, .g-card, .g-go')].filter(b => b.offsetParent && b.getBoundingClientRect().height < 34).length);
    check(small === 0, label + ': tap targets 34px and up (' + small + ' smaller)');
    if (shots) await page.screenshot({path: path.join(shots, 'guide_' + label + '_top.png')});
    // 의상: the cat ears card, drawn when in view: 퍼레 with that piece alone, ids its own
    await page.click('#nav [data-go="wear"]'); await page.waitForTimeout(700);
    const pic = await page.evaluate(() => {
      const e = window.guideBook.entries().find(x => x.kind === 'clothes' && x.id === 'catears');
      e.el.scrollIntoView({block: 'center'});
      return new Promise(r => setTimeout(() => {
        const svg = e.el.querySelector('svg.bot'); if (!svg) return r(null);
        const accs = [...svg.querySelectorAll('.acc')], shown = accs.filter(a => getComputedStyle(a).display !== 'none');
        const ids = [...document.querySelectorAll('[id]')].map(x => x.id), dup = ids.filter((x, i) => ids.indexOf(x) !== i);
        r({accs: accs.map(a => a.getAttribute('class')), shown: shown.length, wear: svg.classList.contains('w-catears'), dup: dup.length, size: svg.outerHTML.length});
      }, 400));
    });
    check(pic && pic.accs.every(c => c.split(' ').includes('catears')) && pic.shown >= 1 && pic.wear, label + ': the cat ears card is 퍼레 wearing cat ears alone (' + (pic && pic.accs.join(', ')) + ')');
    check(pic && pic.dup === 0, label + ': no id twice in the page (' + (pic && pic.dup) + ')');
    check(pic && pic.size < 40000, label + ': a picture is small (' + (pic && pic.size) + ' chars, 퍼레 whole is 200,000)');
    if (shots) await page.screenshot({path: path.join(shots, 'guide_' + label + '_wear.png')});
    // 표정 and 놀이 in view
    await page.click('#nav [data-go="faces"]'); await page.waitForTimeout(900);
    const at = await page.evaluate(() => ({y: scrollY, top: document.querySelector('#ch-faces').offsetTop, head: document.querySelector('header').offsetHeight,
      on: (document.querySelector('#nav .g-on') || {dataset: {}}).dataset.go, scrolls: getComputedStyle(document.documentElement).overflowY !== 'hidden' && getComputedStyle(document.body).overflowY !== 'hidden'}));
    check(at.scrolls && Math.abs(at.y + at.head + 4 - at.top) < 40 && at.on === 'faces', label + ': the page scrolls by itself and 표정 in the table of contents goes there and is marked (y ' + at.y + ', chapter ' + at.top + ', marked ' + at.on + ')');
    if (shots) await page.screenshot({path: path.join(shots, 'guide_' + label + '_faces.png')});
    await page.click('#nav [data-go="toys"]'); await page.waitForTimeout(700);
    if (shots) await page.screenshot({path: path.join(shots, 'guide_' + label + '_toys.png')});
    await page.click('#nav [data-go="plays"]'); await page.waitForTimeout(700);
    if (shots) await page.screenshot({path: path.join(shots, 'guide_' + label + '_plays.png')});
    // search
    await page.fill('#q', '고양이');
    const found = await page.evaluate(() => ({text: document.querySelector('#found').textContent,
      cat: window.guideBook.entries().find(x => x.id === 'catears').el.hidden, ball: window.guideBook.entries().find(x => x.kind === 'toys' && x.id === 'bowling').el.hidden}));
    check(/찾았어요/.test(found.text) && !found.cat && found.ball, label + ': search finds 고양이 귀 and hides the rest (' + found.text + ')');
    await page.fill('#q', '');
    // a card's words, and 시키기
    await page.evaluate(() => window.guideBook.open(window.guideBook.entries().find(x => x.id === 'catears')));
    const card = await page.evaluate(() => document.querySelector('#detail .g-body').innerText);
    check(/고양이 귀 써 봐/.test(card), label + ': its card says how to ask (“고양이 귀 써 봐”)');
    if (shots) await page.screenshot({path: path.join(shots, 'guide_' + label + '_card.png')});
    await page.click('#detail .g-go');
    const asked = await page.evaluate(() => window.__asked.slice());
    check(asked.length === 1 && asked[0] === '{"wear":["catears"]}', label + ': 입혀 보기 asks the app for the cat ears (' + asked + ')');
    const toast = await page.textContent('#toast');
    check(/홈 화면으로 가면/.test(toast), label + ': and says when (' + toast + ')');
    const back = await page.evaluate(() => [window.guideBack(), document.querySelector('#detail').hidden, window.guideBack()]);
    check(back[0] === true && back[1] === true && back[2] === false, label + ': back closes the open card first, then lets the screen go');
    // a toy and a play ask what the app knows
    await page.evaluate(() => { const g = window.guideBook; g.open(g.entries().find(x => x.kind === 'toys' && x.id === 'bowling')); });
    await page.click('#detail .g-go');
    await page.evaluate(() => { window.guideBack(); const g = window.guideBook; g.open(g.entries().find(x => x.kind === 'plays' && x.id === 'fishing')); });
    const fish = await page.evaluate(() => document.querySelector('#detail .g-body').innerText);
    check(/낚싯대/.test(fish), label + ': a play\'s card says what it holds (' + fish.replace(/\n/g, ' / ').slice(0, 80) + ')');
    await page.click('#detail .g-go');
    const asked2 = await page.evaluate(() => window.__asked.slice(1));
    check(JSON.stringify(asked2) === JSON.stringify(['{"toy":"bowling"}', '{"play":"fishing"}']), label + ': a toy and a play ask for themselves (' + asked2 + ')');
    check(!errors.length, label + ': no error on the page' + (errors.length ? ' · ' + errors.slice(0, 3).join(' | ') : ''));
    await page.close();
  }
  await browser.close();
  console.log(failures ? failures + ' failed' : 'all passed');
  process.exit(failures ? 1 : 0);
})();
