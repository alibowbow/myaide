/*
  들퍼레's add-on for the LP page (Opus 5.5 · 057 Hi-Fi Walnut — Vinyl Listening Room). The app serves the piece with a few
  hooks (core/PieceTune, resources piece-057.json) and puts this file before </body>; it works only on top of them
  (window.__lp, the piece's own state as getters), and does nothing without.

  준이 바란 것: "하방 스크롤 안하고 곡목록 보기 및 선택가능하게해줘", "내 폴더에 있는 음악들도 재생가능하게 해줘",
  "파일 선택해서 리스트 추가 할 수 있게". So:
    - a small now-playing bar at the bottom (the track, play/pause, the list) and the list in a sheet over it, every record's
      tracks a tap away without scrolling; the page itself stays as the piece made it;
    - 내 음악, a fourth record: music files picked on the phone (PieceExtras /__gyeot/music/…, the app's file picker), played
      by one audio element into the piece's own sound path (master: the volume knob, mute, the VU meters, the surface noise)
      but not its synthesizer bus. The piece's own transport runs it: the tonearm follows the files' real lengths, the silent
      bands sit between them, the arm returns after the last.
  Then (준, on the Galaxy Z Fold): "갤폴드인데 lp페이지는 여전히 스크롤 해야해 차라리 탭으로 구분하면 어떨까", "우측 조작패널들
  조작이 안돼 피치 큐", "mp3들은 자동인식해서 목록들을 쭉 가져오면 안될까 … 음성대화녹음파일들은 파일명 보고 자동으로 걸러",
  "내음악을 원음대로 재생만 돼 lp모드가 없어". So:
    - a screen wide for its height (the unfolded Fold, a tablet, a desktop: innerWidth ≥ 560 and innerHeight < 1.45 ×
      innerWidth) shows one part at a time, each sized to fit: 턴테이블 · 카세트 · 앰프 (the list: the bar's ≡), small pills at the end of the brand row
      (the last one remembered). Nothing there scrolls but the track list inside its own box. A tall screen (the folded
      cover screen, a phone) keeps the piece's own long page;
    - the deck's right-hand controls work (the piece only drew them): PITCH drags ±8 % (a detent at 0, a double tap back to
      it) and bends speed and pitch together as a turntable does (a record through the piece's own clock and one detune,
      H16–H21; a file by its playbackRate without keeping its pitch); CUE lifts the arm off the record (the sound stops, the
      platter keeps turning) and lowers it again; SKATE turns (a real deck's anti-skate is not heard either). They are see-
      through boxes over the deck at the drawn places, so they work with the 3D deck too, which draws them from controls();
    - + 휴대폰 노래: the songs Android's media index knows (PieceExtras /__gyeot/music/scan: music only, without ringtones,
      alarms, podcasts, recordings, voice and call recordings by their folders and names, or anything under 45 s), in a
      checklist sheet (only the rows in sight drawn), the chosen ones onto 내 음악 (/__gyeot/music/add-media);
    - 내 음악 plays as an LP by default (원음 / LP in its sheet): a little wow and flutter, a warmer tone, a light tape
      saturation and a slightly narrower stereo before the piece's master and its surface noise; 원음 is the file as it is.
  And by hand (준: "톤암(바늘)을 직접 드래그해 LP 판 원하는 위치에 올리면 해당 구간의 음악이 재생되게", "LP 판을 손가락으로 터치해
  멈추거나(브레이크), 돌릴 때 속도에 맞춰 음정과 속도가 변하는 물리 효과", "바늘이 판에 닿는 순간 미세한 '치직' 노이즈", "빛 반사(글레어)가
  도는 바이닐 질감과 부드러운 톤암 리프트"):
    - the tonearm picked up (a strip along it), swung round its pivot over the record and let go: it comes down there and plays
      from that point of the side (H1 hold/drop: the piece's own groove map; 내 음악's files make one side); off the record it
      goes to its rest; the gaps between tracks show as lighter lands (here over the CSS record, in the 3D deck's vinyl);
    - a finger on the record holds it still (the platter stops in a fraction of a second, the sound slowing, dropping and
      fading with it) or turns it at the finger's speed (the sound's speed and pitch with it); let go, the motor brings it back
      up, the sound rising with it (H22–H23 setRate; a file by its rate, which no element plays below 1/16 or backwards: there
      it is silent); a short tap is still play · pause;
    - each landing of the stylus a soft crackle from noise, well under the music; the arm lifts and lowers in about half a
      second, eased (H24), its shadow softer the higher it is; the glare on the vinyl (the piece's own, and the 3D deck's
      sheen) stays where the light is while the record turns.

  For the three.js deck (deck3d.js), window.__gy: onFrame(fn(dt)) in the piece's own frame (one loop; none while the page is
  hidden or out of the launcher's sight), onTrack(fn) when the track, the record or 내 음악's list changes, state() (spin, arm
  angle and lift, …), controls() (the pitch fader's offset in deck units, the anti-skate knob's angle), label() (the label's
  SVG group and a key that changes when it looks different), grooves() (the tracks' radii), report(stats), shown (whether
  the home screen says the page is in sight; null where nobody says).

  A file goes on to the next one out of the launcher's sight too (no frames there: its end starts the next here), plays on
  while the page is hidden (another app, the screen off: the app's media notification and audio focus, LpMedia), and a page
  opened while the phone is locked asks for 내 음악 again once it is shown unlocked.

  And a cassette deck beside the turntable (준: "옛날 카세트 플레이어를 설계하고 구현해줘. 턴테이블 탭 옆에 메뉴를 넣고 바로 전환 가능하게
  해줘", "lp와 같은 재생목록을 공유"): 턴테이블 · 카세트, two small pills at the end of the brand row on a tall phone (the first two
  tabs on a wide screen), the choice kept. Both are machines over the piece's one transport (one playlist, one position, one
  sound): the cassette (tape.js) has the piece's own steps run as a tape deck's (H1 tape), and a file through a tape's sound
  in place of the LP's. The deck chosen goes to the app with what plays (the notification reads 카세트 · <곡>).
*/
(() => {
  'use strict';
  const L = window.__lp;
  if (!L || window.__gy) return;
  const KEY = (window.__GY && window.__GY.key) || '';
  const ALBUMS = L.ALBUMS;
  const $ = id => document.getElementById(id);
  const q = u => u + (u.includes('?') ? '&' : '?') + 'k=' + encodeURIComponent(KEY);
  const fmt = s => L.fmt(s);
  const clip = (s, n) => { s = String(s || ''); return s.length > n ? s.slice(0, n - 1).trimEnd() + '…' : s; };
  const esc = s => String(s == null ? '' : s).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));
  const idle = (most = 8000) => new Promise(res => { const t0 = performance.now(); const tick = () => (!L.busy || performance.now() - t0 > most) ? res() : setTimeout(tick, 60); tick(); });
  // A file's level against the synthesizer records': measured with Web Audio (tests/browser/vinyl.test.js), a −14 LUFS
  // recording at TRIM sounds as loud as the records, and reads 0 VU at the default volume with VU as the meters' offset.
  const TRIM = 0.65, VU = 23.5, MOST = 500;
  // What this viewer chose last (the tab, the sound): a convenience only, so a blocked storage just means the defaults.
  const kept = { get(k, d) { try { const v = localStorage.getItem(k); return v == null ? d : v; } catch (e) { return d; } }, set(k, v) { try { localStorage.setItem(k, v); } catch (e) {} } };

  /* ── the hook ── */
  const frameFns = new Set(), trackFns = new Set();
  // When the piece's frame last ran: a frame out of sight (a launcher's page next to the one shown) gets none, though its page
  // is not hidden.
  let lastFrame = 0, frameCount = 0;
  window.__gyFrame = dt => { lastFrame = performance.now(); frameCount++; for (const f of frameFns) try { f(dt); } catch (e) { /* one listener never stops the others */ } };
  const framing = () => performance.now() - lastFrame < 250;
  window.__gyTrack = () => { for (const f of trackFns) try { f(); } catch (e) {} };

  /* ── where the top and the bottom of the screen are (the home screen tells; alone on a wallpaper, under the phone's bars) ── */
  const root = document.documentElement;
  let heard = false;
  // The top too (준, 2026-11-27: "시계 상태표시줄이 가려져": the brand row and the tabs sat under the status bar).
  function insets(top, bottom) {
    root.style.setProperty('--gyB', Math.max(0, Math.round(+bottom || 0)) + 'px');
    root.style.setProperty('--gyT', Math.max(0, Math.round(+top || 0)) + 'px');
  }
  insets(window.parent !== window ? 0 : 32, window.parent !== window ? 48 : 120);
  // and whether the page is in sight, where the home screen says so (the wallpaper's board slides its pages: the browser keeps
  // running a page next to the one shown); null where nobody says (the launcher's pages: the browser stops those itself)
  let inSight = null, songRequest = 0;
  addEventListener('message', e => {
    if (e.origin !== 'https://gyeot.local' || !e.data) return;
    if (e.data.gyeot === 'insets') { heard = true; insets(e.data.top, e.data.bottom); }
    else if (e.data.gyeot === 'shown') inSight = !!e.data.on;
    else if (e.source === parent && e.data.gyeot === 'lpSong' && typeof e.data.query === 'string') {
      const query = e.data.query.trim().slice(0, 80), request = ++songRequest;
      if (host && !locked && query) setSource('ytm').then(() => {
        if (request === songRequest && source === 'ytm') return ystart({q: query});
      }).catch(() => note('LP에서 곡을 틀지 못했어요'));
    }
    else if (e.source === parent && e.data.gyeot === 'lpDeck' && typeof e.data.deck === 'string') {
      useDeck(e.data.deck === 'tape' ? 'tape' : 'lp');
    }
    else if (e.data.gyeot === 'lp' && typeof e.data.cmd === 'string') command(e.data.cmd);   // (the media notification's buttons, via the home screen)
  });
  window.__gyInsets = (top, bottom) => { heard = true; insets(top, bottom); };

  /* ── 내 음악 ── */
  // How 내 음악 sounds: 'lp' (the vinyl chain below, the surface a little louder) or 'clean' (the file as it is).
  let sound = kept.get('gy.lp.sound', 'lp') === 'clean' ? 'clean' : 'lp';
  // Which machine plays (the turntable 'lp' or the cassette 'tape', the pills in the brand row), kept; the cassette only where
  // tape.js came and the piece has its hooks (H1 tape).
  let machine = kept.get('gy.lp.deck', 'lp') === 'tape' ? 'tape' : 'lp';
  const tapeHere = () => !!(window.__gyTape && L.tape && L.tape.hooks);
  const shownMachine = () => machine === 'tape' && tapeHere() ? 'tape' : 'lp';
  const LINER = { lp: '휴대폰에서 고른 음악을 이 턴테이블에 올렸어요. LP로 들어요: 살짝 흔들리는 회전, 따뜻한 음색, 레코드 표면 소리.',
    clean: '휴대폰에서 고른 음악을 이 턴테이블에 올렸어요. 소리는 원곡 그대로이고, 레코드 표면 소리만 살짝 깔려요.' };
  const LINER_TAPE = { lp: '휴대폰에서 고른 음악을 카세트에 담았어요. 테이프로 들어요: 살짝 흔들리는 테이프, 따뜻한 음색, 은은한 테이프 소리.',
    clean: '휴대폰에서 고른 음악을 카세트에 담았어요. 소리는 원곡 그대로이고, 테이프 소리만 살짝 깔려요.' };
  const linerNow = () => (shownMachine() === 'tape' ? LINER_TAPE : LINER)[sound];
  const CRACKLE = { lp: 0.75, clean: 0.5 };
  const MINE = { id: 3, title: '내 음악', artist: '휴대폰의 음악', cat: 'MY MUSIC', liner: LINER[sound],
    bpm: 60, beats: 4, wow: 0, crackle: CRACKLE[sound], rain: 0, scale: [], vu: VU, mine: null, tracks: [], starts: [], total: 1,
    all: [], sides: [], side: 0, sideName: 'A' };
  /*
    유튜브 뮤직 (준: "우측페이지 lp 카세트를 유튜브 뮤직과 연동시켜줘", "나의 구독중인 유튜브 뮤직을"): a fifth record whose one track is
    what 준's YouTube Music app plays (PieceExtras /__gyeot/ytm/…, YtMusicLink, core/YtMusic). His subscription plays in his
    app; the page shows it (the label, its picture, the place, the record and the reels turning only while it really plays)
    and drives it (▶ Ⅱ ■ ◀◀ ▶▶, the arm set down, a seek, a pick from its queue go to its session). The page's own music is
    shut off by a gate after its master while it is the source, so it never plays over his music or takes the sound from it;
    only the record's and the tape's texture (효과, on by default) goes round the gate, over his music (texNode), while the app
    puts the turntable's or the cassette's tone on YouTube Music's own sound (YtMusicTone). The choice of source is kept
    (gy.lp.src). The section near the end does the rest.
  */
  const YT = { id: 4, title: 'YouTube Music', artist: '유튜브 뮤직', cat: 'YOUTUBE MUSIC', ytm: true,
    liner: '', // 준: "이 안내 없애줘" — no explanation under the cover; vinyl.css hides the empty liner
    bpm: 60, beats: 4, wow: 0, crackle: 0, rain: 0, scale: [], vu: 17, mine: null, sideName: '♪',
    tracks: [{ id: 'none', title: '유튜브 뮤직', artist: '', dur: 240, bars: 1 }], starts: [0], total: 240 };
  let source = kept.get('gy.lp.src', 'page') === 'ytm' ? 'ytm' : 'page', gate = null, ySeen = false;
  // 효과: the turntable's or the cassette's sound on YouTube Music (the texture here, the tone in the app: YtMusicTone), kept
  let fxOn = kept.get('gy.lp.ytmFx', '1') !== '0';
  /** YouTube Music's session as the app last said it (core/YtMusic.page), t: when (performance.now()). */
  const yst = { app: true, access: true, session: false, playing: false, state: 'none', id: '', title: '', artist: '', album: '', art: '', dur: -1, pos: -1, rate: 0,
    can: {}, queue: [], at: -1, shared: false, qtitle: '', line: '', fix: '', vol: -1, vu: 'off', t: 0, heard: false };
  const ySentLog = [], yNeedle = { a: -50, v: 0 };
  const ytIdx = () => ALBUMS.indexOf(YT);
  /** Whether the page shows YouTube Music now: it is the source and its record is on the platter. */
  const ytmOn = () => source === 'ytm' && L.albumIdx === ytIdx() && ytIdx() >= 0;
  /*
    내 음악 in sides, as an LP's (준: "Lp레코드판에 5곡 이상 들어가면 노래테가 너무 좁아질 것 같은데?"): the record holds one side, at most four
    songs and 25 minutes (a long song closes a side early; one longer than that has a side of its own), so each song's band is
    a fingertip wide or more (four songs of four minutes: 40 of the grooves' 163 deck units, 29 px on the unfolded Fold's deck).
    MINE.all is the whole list, MINE.tracks the side on the platter (all the piece knows), A면, B면 … in the list.
  */
  const SIDE_MOST = 4, SIDE_SECONDS = 25 * 60;
  const sideName = s => { let n = '', x = s; do { n = String.fromCharCode(65 + x % 26) + n; x = Math.floor(x / 26) - 1; } while (x >= 0); return n; };
  function sidesOf(all) {
    const out = []; let from = 0, secs = 0;
    all.forEach((T, i) => {
      if (i > from && (i - from >= SIDE_MOST || secs + T.dur > SIDE_SECONDS)) { out.push({ from, to: i }); from = i; secs = 0; }
      secs += T.dur;
    });
    if (all.length) out.push({ from, to: all.length });
    return out;
  }
  const sideOf = g => Math.max(0, MINE.sides.findIndex(sd => g >= sd.from && g < sd.to));
  /** A side on the platter's list (the record itself turns over with the piece's turnOver). */
  function setSide(s) {
    s = Math.max(0, Math.min(MINE.sides.length - 1, s | 0));
    MINE.side = s; MINE.sideName = sideName(s);
    const sd = MINE.sides[s] || { from: 0, to: 0 };
    MINE.tracks = MINE.all.slice(sd.from, sd.to);
    restack();
  }
  let host = false, locked = false, rev = -1, waiting = null, pollT = 0, lockT = 0;
  const bad = new Map();
  function restack() {
    let s = 0; MINE.starts = [];
    for (const T of MINE.tracks) { MINE.starts.push(s); s += T.dur + L.GAP; }
    MINE.total = Math.max(1, s - L.GAP);
    MINE.cat = 'MY MUSIC · ' + (MINE.sides.length > 1 ? MINE.sideName + '면 · ' : '') + MINE.tracks.length + '곡 · ' + fmt(MINE.total);
  }
  const mineOn = () => L.albumIdx === 3 && ALBUMS[3] === MINE;
  const current = () => ALBUMS[L.albumIdx].tracks[L.trackIdx];

  /**
   * The LP sound for a file: the wow of a platter turning at 33⅓ (0.556 Hz, about 0.12 %) and a little flutter (7.3 Hz,
   * 0.04 %) as a short delay whose length is swung; a softer top (12.5 kHz) and a touch of low-mid warmth; a light tape-like
   * saturation (unity for quiet sound, rounding only the loudest); the stereo a little narrower (90 % width). The piece's own
   * surface noise sits on the master after it. Made once, on the piece's own audio context.
   * The cassette's (the same chain, other numbers): a capstan's slower wow (0.9 Hz, 0.1 %) and its flutter (7.8 Hz, 0.05 %),
   * a tape's low bump (+1.5 dB at 90 Hz), its top rolled off sooner (11 kHz), the tape a little more saturated (tanh 1.3),
   * 85 % width; its hiss is tape.js's, on the master.
   */
  const CHAIN = {
    lp: { wow: [100 / 180, 0.0012], flutter: [7.3, 0.0004], body: [240, 0.8, 1.6], top: [12500, 0.5], sat: 1.1, width: 0.8, out: 0.97 },
    tape: { wow: [0.9, 0.001], flutter: [7.8, 0.0005], body: [90, 0.9, 1.5], top: [11000, 0.6], sat: 1.3, width: 0.85, out: 0.97 } };
  function chainOf(ctx, P) {
    const inp = ctx.createGain(); inp.channelCount = 2; inp.channelCountMode = 'explicit'; inp.channelInterpretation = 'speakers'; // a mono file to both sides
    const dl = ctx.createDelay(0.05); dl.delayTime.value = 0.006;
    for (const [f, a] of [[P.wow[0], P.wow[1] / (2 * Math.PI * P.wow[0])], [P.flutter[0], P.flutter[1] / (2 * Math.PI * P.flutter[0])]]) {
      const o = ctx.createOscillator(); o.frequency.value = f; const g = ctx.createGain(); g.gain.value = a; o.connect(g); g.connect(dl.delayTime); o.start();
    }
    const body = ctx.createBiquadFilter(); body.type = 'peaking'; body.frequency.value = P.body[0]; body.Q.value = P.body[1]; body.gain.value = P.body[2];
    const top = ctx.createBiquadFilter(); top.type = 'lowpass'; top.frequency.value = P.top[0]; top.Q.value = P.top[1];
    const sat = ctx.createWaveShaper(), n = 2048, cv = new Float32Array(n);
    for (let i = 0; i < n; i++) { const x = (i / (n - 1)) * 2 - 1; cv[i] = Math.tanh(P.sat * x) / P.sat; }
    sat.curve = cv; sat.oversample = '2x';
    const split = ctx.createChannelSplitter(2), merge = ctx.createChannelMerger(2), out = ctx.createGain(); out.gain.value = P.out;
    const W = P.width, same = (1 + W) / 2, cross = (1 - W) / 2;
    for (const [from, to, k] of [[0, 0, same], [1, 0, cross], [1, 1, same], [0, 1, cross]]) { const g = ctx.createGain(); g.gain.value = k; split.connect(g, from); g.connect(merge, 0, to); }
    inp.connect(dl); dl.connect(body); body.connect(top); top.connect(sat); sat.connect(split); merge.connect(out);
    return { inp, out, nodes: [inp, dl, body, top, sat, split, merge, out] };
  }

  const player = (() => {
    const au = new Audio(); au.preload = 'auto';
    // The pitch fader bends a file's speed and pitch together, as a turntable does (not a time stretch).
    au.preservesPitch = false; au.mozPreservesPitch = false; au.webkitPreservesPitch = false;
    let node = null, trim = null, routed = '', swapping = false, want = false, at = -1, badRun = 0, unlocked = false, unlocking = false, handG = 1;
    const chains = {};
    function wire() {
      if (node || !L.actx || !L.master) return;
      try { node = L.actx.createMediaElementSource(au); trim = L.actx.createGain(); trim.gain.value = TRIM; node.connect(trim); route(); }
      catch (e) { node = null; }
    }
    /** Where the file goes: 원음 straight, else the chosen machine's sound (the LP's or the tape's). */
    const target = () => sound === 'clean' ? 'clean' : shownMachine() === 'tape' ? 'tape' : 'lp';
    /** The file to the master through the LP or the tape chain or straight; switched while playing, a 35 ms dip so it never clicks. */
    function route() {
      if (!trim || swapping || routed === target()) return;
      const ctx = L.actx;
      const swap = () => {
        const to = target();
        try { trim.disconnect(); } catch (e) {}
        if (to !== 'clean') { if (!chains[to]) { chains[to] = chainOf(ctx, CHAIN[to]); chains[to].out.connect(L.master); } trim.connect(chains[to].inp); } else trim.connect(L.master);
        routed = to;
      };
      if (!routed || au.paused) { swap(); return; }
      swapping = true; trim.gain.setTargetAtTime(0, ctx.currentTime, 0.006);
      setTimeout(() => { swap(); swapping = false; trim.gain.setTargetAtTime(TRIM * handG, ctx.currentTime, 0.01); if (routed !== target()) route(); }, 35);
    }
    function rate(r) { try { au.defaultPlaybackRate = r; au.playbackRate = r; } catch (e) {} }
    /** A hand on the record: the file quieter as it slows (an element plays no slower than 1/16, and never backwards). */
    function hand(g) { g = Math.max(0, Math.min(1, g)); if (Math.abs(g - handG) < 0.005) return; handG = g; if (trim && !swapping) trim.gain.setTargetAtTime(TRIM * g, L.actx.currentTime, 0.03); }
    function start(i, s) {
      const T = MINE.tracks[i]; if (!T) return;
      wire();
      if (!node) return; // no Web Audio: no sound outside the volume knob
      const url = q('/__gyeot/music/' + T.id);
      if (at !== i || au.dataset.id !== T.id) { au.src = url; au.dataset.id = T.id; at = i; }
      rate(L.speed || 1);
      try { au.currentTime = Math.max(0, s || 0); } catch (e) {}
      want = true; unlocking = false;
      const p = au.play();
      if (p && p.catch) p.catch(err => {
        if (!want || (err && err.name === 'AbortError')) return;
        // The web view lets sound start only after a tap (and this one came too long after): the next tap plays it.
        want = false; L.pause(); say('한 번 더 눌러 주세요');
      });
    }
    function stop() { want = false; try { au.pause(); } catch (e) {} }
    function pos() {
      const T = MINE.tracks[L.trackIdx];
      if (T && au.dataset.id === T.id && au.ended) return T.dur;
      return au.dataset.id === (T && T.id) ? (au.currentTime || 0) : L.songPos;
    }
    // The first tap lets this element sound later without one (the web view asks a tap for each element once).
    function unlock() {
      if (unlocked || unlocking || want || !MINE.all.length) return;
      unlocking = true;
      au.muted = true; au.src = SILENT; au.dataset.id = '';
      const p = au.play();
      const done = () => { if (unlocking) { try { au.pause(); } catch (e) {} } au.muted = false; unlocking = false; };
      if (p && p.then) p.then(() => { unlocked = true; done(); }, done); else done();
    }
    au.addEventListener('loadedmetadata', () => {
      const T = MINE.tracks.find(t => t.id === au.dataset.id);
      if (!T || !isFinite(au.duration) || au.duration <= 0) return;
      T.real = true;
      if (Math.abs(au.duration - T.dur) > 0.5) { T.dur = au.duration; restack(); if (mineOn()) retime(MINE.tracks.indexOf(T)); }
    });
    au.addEventListener('playing', () => { badRun = 0; bad.delete(au.dataset.id); });
    au.addEventListener('ended', () => {
      // The piece's frame turns to the next file. Out of sight in the launcher (the page next to the one shown) it gets no
      // frames, though its page is not hidden: then the next file starts here, and after the last the side ends.
      if (!want || !mineOn() || framing()) return;
      const i = L.trackIdx;
      if (i < MINE.tracks.length - 1) { L.setTrack(i + 1); L.refreshTrackUI(); start(i + 1, 0); }
      else { want = false; if (L.endOfSide) L.endOfSide(); }
    });
    au.addEventListener('error', () => {
      if (!want || !au.dataset.id || !mineOn()) return;
      const id = au.dataset.id, T = MINE.tracks.find(t => t.id === id);
      fetch(q('/__gyeot/music/' + id), { headers: { Range: 'bytes=0-1' } }).then(r => r.status, () => 0).then(async st => {
        bad.set(id, st === 404 ? '찾을 수 없어요' : '재생할 수 없는 형식이에요');
        drawSheet(false);
        if (++badRun >= MINE.tracks.length) { want = false; await idle(); L.pause(); say(T ? clip(T.title, 18) + ': ' + bad.get(id) : bad.get(id)); return; }
        await idle(); if (mineOn() && current() && current().id === id) L.gotoTrack(L.trackIdx + 1);
      });
    });
    /** The nodes from the file to the piece's master, in order (for checks: the LP or the tape chain, or the plain one). */
    const chain = () => !node ? [] : [node, trim].concat(routed !== 'clean' && chains[routed] ? chains[routed].nodes : []).map(n => n.constructor.name);
    return { au, start, stop, pos, unlock, route, rate, hand, chain, get want() { return want; }, get routed() { return routed; }, get handGain() { return handG; } };
  })();
  MINE.mine = player;
  // A tenth of a second of silence (8 kHz, 8-bit WAV): only to let the element sound after the first tap.
  const SILENT = (() => { const n = 800, b = new Uint8Array(44 + n), v = new DataView(b.buffer); const s = (o, t) => { for (let i = 0; i < t.length; i++) b[o + i] = t.charCodeAt(i); };
    s(0, 'RIFF'); v.setUint32(4, 36 + n, true); s(8, 'WAVEfmt '); v.setUint32(16, 16, true); v.setUint16(20, 1, true); v.setUint16(22, 1, true); v.setUint32(24, 8000, true);
    v.setUint32(28, 8000, true); v.setUint16(32, 1, true); v.setUint16(34, 8, true); s(36, 'data'); v.setUint32(40, n, true); b.fill(128, 44);
    let t = ''; for (const x of b) t += String.fromCharCode(x); return 'data:audio/wav;base64,' + btoa(t); })();
  for (const ev of ['pointerup', 'click', 'keydown']) document.addEventListener(ev, () => player.unlock(), true);
  // Every tap also wakes the piece's audio context if it sleeps (a web view that asks a tap for sound lets it start only then):
  // a record started after the swap animation, from the notification or by 퍼레 could leave it asleep, the record turning in
  // silence (준: "턴테이블 내음악 재생이 안돼").
  const wake = () => { try { const c = L.actx; if (c && c.state !== 'running') c.resume(); } catch (e) {} };
  for (const ev of ['pointerdown', 'pointerup', 'click', 'keydown']) document.addEventListener(ev, wake, true);
  /** Playing but asleep: said once, and the next tap anywhere wakes it (wake above). */
  let toldAsleep = 0;
  setInterval(() => {
    // (유튜브 뮤직: its own sound plays in its app; only the record's texture over it sleeps, said when 효과 is on)
    const c = L.actx; if (!L.playing || !c || c.state === 'running' || document.hidden || (source === 'ytm' && !fxOn)) { if (c && c.state === 'running') toldAsleep = 0; return; }
    wake();
    if (Date.now() - toldAsleep > 20000) { toldAsleep = Date.now(); say(source === 'ytm' ? '레코드 소리가 잠들었어요 · 화면을 한 번 눌러 주세요' : '소리가 잠들었어요 · 화면을 한 번 눌러 주세요', 4000); }
  }, 1500);

  /** 원음 or LP (테이프 on the cassette) for 내 음악: the chain, the surface's level, the liner notes; kept for next time. */
  function setSound(s) {
    sound = s === 'clean' ? 'clean' : 'lp'; kept.set('gy.lp.sound', sound);
    MINE.crackle = CRACKLE[sound]; MINE.liner = linerNow();
    player.route();
    if (mineOn()) { const ln = $('liner'); if (ln) ln.textContent = MINE.liner; if (L.playing && L.setSurface) L.setSurface(true); }
    drawSheet(false);
  }

  // A file whose size the phone does not know (a cloud document) plays straight through: its progress bar is not for seeking.
  document.addEventListener('pointerdown', e => {
    const T = mineOn() && current();
    if (T && T.seek === false && e.target && e.target.closest && e.target.closest('#prog')) { e.stopPropagation(); e.preventDefault(); say('이 곡은 건너뛰며 들을 수 없어요'); }
  }, true);

  /** A file's real length came (its element read it): the record's bands, its line in the piece's list, the clock, the sheet. */
  function retime(k) {
    const A = MINE, rec = $('record');
    if (rec) {
      const band = n => { if (A.starts[n] == null) return '-9%'; const t = A.starts[n] - L.GAP / 2; return ((L.R_OUT - (L.R_OUT - L.R_IN) * t / A.total) / 300 * 100).toFixed(2) + '%'; };
      rec.style.setProperty('--g1', band(1)); rec.style.setProperty('--g2', band(2));
    }
    const b = document.querySelectorAll('#tracks button')[k], d = b && b.querySelector('.dur');
    if (d && A.tracks[k]) d.textContent = fmt(L.trackDur(A, A.tracks[k]));
    const cat = $('cat'); if (cat) cat.textContent = A.cat;
    L.refreshTrackUI(); drawSheet(false);
  }
  function applyList(j) {
    if (!j || !Array.isArray(j.items)) return;
    const items = j.items.filter(it => it && /^[0-9a-f]{12}$/.test(it.id));
    // Never a moment on an empty 내 음악 (the piece's frame reads the current track): off it first, then empty.
    if (mineOn() && !items.length && MINE.all.length) {
      player.stop();
      (async () => { await idle(); if (L.playing) await L.pause(); await idle(); await L.changeAlbum(0); applyList(j); })();
      return;
    }
    rev = j.rev;
    const was = new Map(MINE.all.map(t => [t.id, t]));
    const curId = mineOn() && current() ? current().id : null;
    MINE.all = items.map(it => {
      const o = was.get(it.id), known = o && o.real;
      return { title: it.title || '제목 없는 곡', artist: it.artist || '', dur: known ? o.dur : it.dur > 0 ? it.dur : 180, real: !!known, id: it.id, seek: it.seek !== false, art: !!it.art, bars: 1 };
    });
    MINE.sides = sidesOf(MINE.all);
    // the side with the file on the platter (or the one that was there)
    const g = curId ? MINE.all.findIndex(t => t.id === curId) : -1;
    setSide(g >= 0 ? sideOf(g) : MINE.side);
    if (ALBUMS[3] !== MINE && ALBUMS.length === 3) ALBUMS.push(MINE);
    if (ALBUMS[3] === MINE && !ALBUMS.includes(YT)) ALBUMS.push(YT);
    ystart0();   // (opened while locked with 유튜브 뮤직 kept: its record goes on once the list comes, unlocked)
    if (mineOn()) {
      const k = curId ? MINE.tracks.findIndex(t => t.id === curId) : -1;
      if (k >= 0) L.setTrack(k, true);
      else {
        // The playing file left the list: the record stops, back at its first track.
        L.setTrack(0); player.stop();
        (async () => { await idle(); if (L.playing) await L.pause(); L.setTrack(0); L.refreshTrackUI(); })();
      }
      L.applyAlbum();
    }
    sleeve(); label(); drawSheet(false); window.__gyTrack();
    lpReady(true);
  }
  /** Locked, the app says nothing of the list: asked again when the page is shown, tapped, or every 15 s while it is seen. */
  function lpReady(ready) {
    if (parent !== window) parent.postMessage({gyeot: 'lpReady', ready}, 'https://gyeot.local');
  }
  function lockedNow() {
    lpReady(false);
    locked = true; clearTimeout(lockT);
    lockT = setTimeout(() => { if (!locked) return; if (document.hidden) lockedNow(); else refresh(); }, 15000);
  }
  async function refresh() {
    if (!host) return;
    let j;
    try { j = await (await fetch(q('/__gyeot/music/list.json?rev=' + rev), { cache: 'no-store' })).json(); } catch (e) { return; }
    if (j && j.locked) { lockedNow(); return; }
    if (locked && j.rev === rev) lpReady(true);
    locked = false; clearTimeout(lockT);
    const before = MINE.all.length;
    if (j.rev !== rev) {
      const was = waiting; waiting = null;
      applyList(j);
      if (was) { const added = MINE.all.length - before; note(added > 0 ? added + '곡을 담았어요' : '새로 담을 음악 파일이 없었어요'); }
    } else if (waiting) {
      if (j.pick === 'notification') note('알림을 눌러 파일을 골라 주세요');
      else if (j.pick === 'cancelled' || (j.pick === 'done' && Date.now() - waiting.since > 1500)) { note(j.pick === 'done' ? '새로 담을 음악 파일이 없었어요' : ''); waiting = null; drawSheet(false); }
    }
  }
  function poll() {
    clearTimeout(pollT);
    if (!waiting) return;
    if (Date.now() - waiting.since > 180000) { waiting = null; note(''); drawSheet(false); return; }
    pollT = setTimeout(async () => { await refresh(); poll(); }, 1200);
  }
  // Tapped again while it waits (the picker went away without an answer), the picker opens again.
  async function addMusic(kind) {
    clearTimeout(pollT);
    waiting = { since: Date.now(), kind }; note(kind === 'folder' ? '폴더를 고르는 창을 열어요…' : '파일을 고르는 창을 열어요…'); drawSheet(false);
    try {
      const j = await (await fetch(q('/__gyeot/music/pick?kind=' + kind), { cache: 'no-store' })).json();
      if (j.locked) { waiting = null; lockedNow(); note('잠금을 풀면 고를 수 있어요'); drawSheet(false); return; }
      if (j.via === 'notification') note('알림을 눌러 파일을 골라 주세요');
    } catch (e) { waiting = null; note('여기서는 파일을 고를 수 없어요'); drawSheet(false); return; }
    poll();
  }
  async function removeMusic(id) {
    try { applyList(await (await fetch(q('/__gyeot/music/' + id), { method: 'DELETE', cache: 'no-store' })).json()); }
    catch (e) { note('목록에서 빼지 못했어요'); }
  }
  addEventListener('focus', refresh);
  let tappedAt = 0;
  document.addEventListener('pointerdown', () => { if (locked && Date.now() - tappedAt > 2000) { tappedAt = Date.now(); refresh(); } }, true);
  // Hidden (another app in front, the screen off), the record plays on (준: "Lp가 다른창 열면 재생이 끊겨"): the app shows its
  // media notification and holds the audio focus (calls, other music, directions pause or lower it), see the end of this file.
  document.addEventListener('visibilitychange', () => {
    if (!document.hidden) { refresh(); if (!scan.hidden && scanS.state && scanS.state !== 'list') askScan(false); }
    report(true);
  });

  /* ── the fourth sleeve and label ── */
  const SVGNS = 'http://www.w3.org/2000/svg';
  let sleeveEl = null;
  function sleeve() {
    if (!host || sleeveEl) return;
    const box = document.querySelector('.sleeves'); if (!box) return;
    sleeveEl = document.createElement('button'); sleeveEl.type = 'button'; sleeveEl.className = 'sleeve'; sleeveEl.dataset.album = '3';
    sleeveEl.setAttribute('aria-pressed', String(L.albumIdx === 3));
    sleeveEl.innerHTML = '<span class="art a3"><span class="t">내 음악</span></span><span>내 음악</span>';
    sleeveEl.addEventListener('click', () => { if (MINE.all.length) L.changeAlbum(3); else openSheet(3); });
    box.appendChild(sleeveEl); box.classList.add('gy-four');
  }
  function label() {
    const svg = document.querySelector('#record svg.label'); if (!svg || !host) return;
    let g = $('lab3');
    if (!g) {
      g = document.createElementNS(SVGNS, 'g'); g.id = 'lab3'; g.setAttribute('font-family', 'Palatino Linotype, P052, Georgia, serif');
      if (L.albumIdx !== 3) g.style.display = 'none';
      g.innerHTML = '<circle r="100" fill="#4f201c"/><circle r="100" fill="none" stroke="#1c0b09" stroke-width="3"/><circle r="94" fill="none" stroke="#c9a227" stroke-width="1.3"/>'
        + '<circle r="56" fill="none" stroke="#efe6d8" stroke-opacity=".28" stroke-width=".7"/>'
        + '<clipPath id="lab3clip"><circle cy="-26" r="25"/></clipPath>'
        + '<g id="lab3note" transform="translate(0 -34)" fill="#c9a227"><path d="M-3 -12v18.5a5 4 0 1 1-2.4-3.4V-12l11-3v4z"/><circle cx="-7.6" cy="6.5" r="1.4" fill="#ffc86a" opacity=".7"/></g>'
        + '<image id="lab3art" x="-25" y="-51" width="50" height="50" clip-path="url(#lab3clip)" preserveAspectRatio="xMidYMid slice" style="display:none"/>'
        + '<text font-size="9.4" letter-spacing="2.4" fill="#efe6d8"><textPath href="#arcTop" startOffset="25%" text-anchor="middle">MY MUSIC · 내 음악</textPath></text>'
        + '<text font-size="6.4" letter-spacing="1.6" fill="#c9a227"><textPath href="#arcBot" startOffset="25%" text-anchor="middle">DEULPERAE · FROM YOUR PHONE</textPath></text>'
        + '<text id="lab3t" y="22" text-anchor="middle" font-size="8.2" font-style="italic" fill="#efe6d8"></text>'
        + '<text id="lab3a" y="32" text-anchor="middle" font-size="6.2" fill="#efe6d8" fill-opacity=".72"></text>'
        + '<text id="lab3s" y="44" text-anchor="middle" font-size="6.2" letter-spacing="1.6" fill="#c9a227"></text>';
      svg.appendChild(g);
    }
    const i = L.albumIdx === 3 ? L.trackIdx : 0, T = MINE.tracks[i];
    $('lab3t').textContent = T ? clip(T.title, 24) : '내 음악';
    $('lab3a').textContent = T ? clip(T.artist, 30) : '';
    $('lab3s').textContent = 'SIDE ' + MINE.sideName + ' · ' + (T ? (i + 1) + ' / ' + MINE.tracks.length : '33⅓ RPM');
    const art = $('lab3art'), pic = T && T.art ? q('/__gyeot/music/' + T.id + '/art') : '';
    if (pic) { if (art.getAttribute('href') !== pic) art.setAttribute('href', pic); art.style.display = ''; $('lab3note').style.display = 'none'; }
    else { art.removeAttribute('href'); art.style.display = 'none'; $('lab3note').style.display = ''; }
    // The cover in the liner notes shows the file's own picture too.
    const cover = $('cover');
    if (cover) {
      const on = mineOn() ? pic : ytmOn() ? ytArt() : '';
      cover.classList.toggle('pic', !!on); cover.style.backgroundImage = on ? 'url("' + on + '")' : '';
    }
    document.body.classList.toggle('gy-mine', mineOn());
    ytLabel();
  }

  /* ── the bar ── */
  const ICON = { play: '<svg viewBox="0 0 16 16" aria-hidden="true"><path d="M5 3.2v9.6L13 8z" fill="currentColor"/></svg>',
    pause: '<svg viewBox="0 0 16 16" aria-hidden="true"><path d="M4.4 3h2.7v10H4.4zM8.9 3h2.7v10H8.9z" fill="currentColor"/></svg>',
    list: '<svg viewBox="0 0 16 16" aria-hidden="true"><path d="M2.5 4.2h11M2.5 8h11M2.5 11.8h7" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"/></svg>' };
  const bar = document.createElement('div'); bar.id = 'gyBar'; bar.setAttribute('role', 'group'); bar.setAttribute('aria-label', '지금 곡');
  bar.innerHTML = '<button type="button" class="gy-title" aria-haspopup="dialog"><span class="gy-n"></span><span class="gy-t"></span></button>'
    + '<button type="button" class="gy-play" aria-label="재생">' + ICON.play + '</button>'
    + '<button type="button" class="gy-list" aria-label="곡 목록" aria-haspopup="dialog" aria-expanded="false">' + ICON.list + '</button><i class="gy-prog"></i>';
  document.body.appendChild(bar);
  const barN = bar.querySelector('.gy-n'), barT = bar.querySelector('.gy-t'), barPlay = bar.querySelector('.gy-play'), barList = bar.querySelector('.gy-list'), barProg = bar.querySelector('.gy-prog');
  bar.querySelector('.gy-title').addEventListener('click', () => sheet.hidden ? openSheet(L.albumIdx) : closeSheet());
  barList.addEventListener('click', () => sheet.hidden ? openSheet(L.albumIdx) : closeSheet());
  barPlay.addEventListener('click', () => L.toggle());
  let sayUntil = 0, sayT = 0;
  function say(words, ms = 2600) { sayUntil = Date.now() + ms; barT.textContent = words; barT.classList.add('say'); barN.textContent = ''; clearTimeout(sayT); sayT = setTimeout(drawBar, ms + 100); }
  function drawBar() {
    if (Date.now() < sayUntil) return;
    barT.classList.remove('say');
    if (source === 'ytm') { ytBar(); return; }
    const A = ALBUMS[L.albumIdx], T = current();
    barN.textContent = T ? L.NUM[L.trackIdx] : '';
    barT.textContent = T ? T.title : A.title;
    bar.querySelector('.gy-title').setAttribute('aria-label', (T ? L.NUM[L.trackIdx] + ' ' + T.title + ' · ' : '') + A.title + '. 눌러서 곡 목록');
  }
  let lastOn = null, lastU = -1;
  function frame() {
    const on = L.playing || (L.busy && L.motorOn);
    if (on !== lastOn) { lastOn = on; barPlay.innerHTML = on ? ICON.pause : ICON.play; barPlay.setAttribute('aria-label', on ? '일시 정지' : '재생'); }
    const A = ALBUMS[L.albumIdx], T = A.tracks[L.trackIdx];
    const u = T ? Math.max(0, Math.min(1, L.songPos / L.trackDur(A, T))) : 0;
    if (Math.abs(u - lastU) > 0.001) { lastU = u; barProg.style.transform = 'scaleX(' + u.toFixed(4) + ')'; }
  }
  frameFns.add(frame);

  /* ── the page's one row of choices (준: "메뉴가 조작도 어렵고 이상해 체계가 없어"): what plays, then on what. The source
     [레코드 | 유튜브 뮤직] (with its 효과 chip while 유튜브 뮤직 is chosen), then the machine [턴테이블 | 카세트] (and 앰프 on a screen
     wide for its height, the unfolded Fold, where one part shows at a time and the amplifier's VOLUME and meters have no other
     place). The track list is the bar's ≡ alone (곡목록 here showed the piece's own list, a second list of the same records).
     The row ends the brand row on a wide screen; on a tall phone in the app it is the line under the title (the piece's motto
     there gives way to it), and outside the app (no source to choose) the two machines end the logo's row as before. ── */
  const TABS = [['deck', '턴테이블'], ['tape', '카세트'], ['amp', '앰프']];
  let tab = kept.get('gy.lp.tab', 'deck');
  if (!TABS.some(t => t[0] === tab)) tab = 'deck';   // (곡목록, kept from before: the deck)
  const brand = document.querySelector('.brand'), logo = brand && brand.querySelector('.logo');
  /* our own name on the piece (준: "하이파이 월넛을 우리만의 이름으로 다시 바꾸자", "앱이름 deulperae야"): the title, the deck's
     nameplate, the amp's foot and the records' label line say Deulperae, not the piece's Hi-Fi Walnut */
  (function ourName() {
    const NAME = 'Deulperae', h1 = document.querySelector('.brand h1');
    if (h1) h1.innerHTML = NAME + ' <em>Hi-Fi</em>';
    document.title = NAME + ' Hi-Fi';
    for (const t of document.querySelectorAll('svg text, svg textPath')) {
      if (t.children.length) continue;
      const w = t.textContent;
      if (/HI-FI WALNUT/.test(w)) t.textContent = 'DEULPERAE · D-01';
      else if (/WALNUT & BRASS/.test(w)) t.textContent = w.replace('WALNUT & BRASS', 'DEULPERAE');
    }
    for (const sp of document.querySelectorAll('.face-foot span')) if (/hi-fi walnut/i.test(sp.textContent)) sp.textContent = 'deulperae hi-fi';
  })();
  const ctlsEl = document.createElement('div'); ctlsEl.className = 'gy-ctls'; ctlsEl.setAttribute('role', 'group'); ctlsEl.setAttribute('aria-label', '음악과 기계');
  const tabsEl = document.createElement('div'); tabsEl.className = 'gy-tabs'; tabsEl.setAttribute('role', 'tablist'); tabsEl.setAttribute('aria-label', 'LP 화면');
  tabsEl.innerHTML = TABS.map(([k, w]) => '<button type="button" role="tab" data-tab="' + k + '">' + w + '</button>').join('');
  ctlsEl.appendChild(tabsEl);
  if (brand) brand.appendChild(ctlsEl);
  const tabbed = () => !!brand && innerWidth >= 560 && innerHeight < 1.45 * innerWidth;
  /** The pills a viewer can use now: all four on a wide screen, the two machines on a tall one (턴테이블 alone without the cassette). */
  const pills = () => [...tabsEl.children].filter(b => getComputedStyle(b).display !== 'none');
  let laid = null;
  function layout() {
    const wide = tabbed(), m = shownMachine();
    root.classList.toggle('gy-tabbed', wide);
    root.classList.toggle('gy-notape', !tapeHere());
    // the deck's tab is the machine chosen (one choice, kept apart from the tab: folding or unfolding keeps it)
    if (tab === 'deck' || tab === 'tape') tab = m === 'tape' ? 'tape' : 'deck';
    root.dataset.gyTab = tab;
    root.dataset.gyView = m;
    // (the row: the brand row's end when wide; the line under the title on a phone in the app; the logo's row outside it)
    const hosted = root.classList.contains('gy-hassrc');
    const home = wide ? brand : hosted ? brand : logo || brand;
    if (home && ctlsEl.parentNode !== home) { if (home === brand && !wide && logo) logo.after(ctlsEl); else home.appendChild(ctlsEl); }
    else if (home === brand && !wide && logo && logo.nextSibling !== ctlsEl) logo.after(ctlsEl);
    const sel = wide ? tab : m === 'tape' ? 'tape' : 'deck';
    for (const b of tabsEl.children) { const on = b.dataset.tab === sel; b.setAttribute('aria-selected', String(on)); b.tabIndex = on ? 0 : -1; }
    if (L.tape) L.tape.set(m === 'tape');
    player.route();
    if (m !== laid) {
      const was = laid; laid = m;
      MINE.liner = linerNow();
      if (was) { if (mineOn()) { const ln = $('liner'); if (ln) ln.textContent = MINE.liner; } drawSheet(false); }
      dispatchEvent(new CustomEvent('gy:deck', { detail: m }));
    }
  }
  /** The machine: the turntable or the cassette (the same record, track and place, the music going on as it was). */
  function useDeck(k) {
    k = k === 'tape' ? 'tape' : 'lp';
    if (k === 'tape' && !tapeHere()) return;
    machine = k; kept.set('gy.lp.deck', k);
    if (tab === 'deck' || tab === 'tape') { tab = k === 'tape' ? 'tape' : 'deck'; kept.set('gy.lp.tab', tab); }
    layout();
    if (source === 'ytm') yfx();   // (the turntable's tone or the cassette's on YouTube Music)
  }
  function showTab(k) {
    if (!TABS.some(t => t[0] === k)) return;
    if (k === 'tape' && !tapeHere()) return;
    if (k === 'deck' || k === 'tape') { machine = k === 'tape' ? 'tape' : 'lp'; kept.set('gy.lp.deck', machine); }
    tab = k; kept.set('gy.lp.tab', k); layout();
    if (source === 'ytm' && k !== 'amp') yfx();
  }
  tabsEl.addEventListener('click', e => { const b = e.target.closest('[data-tab]'); if (!b) return; if (tabbed()) showTab(b.dataset.tab); else useDeck(b.dataset.tab === 'tape' ? 'tape' : 'lp'); });
  tabsEl.addEventListener('keydown', e => {
    const d = e.key === 'ArrowRight' ? 1 : e.key === 'ArrowLeft' ? -1 : 0; if (!d) return;
    e.preventDefault(); e.stopPropagation();
    const shown = pills(), at = shown.findIndex(b => b.getAttribute('aria-selected') === 'true'), b = shown[(at + d + shown.length) % shown.length];
    if (!b) return;
    if (tabbed()) showTab(b.dataset.tab); else useDeck(b.dataset.tab === 'tape' ? 'tape' : 'lp');
    b.focus();
  });
  addEventListener('resize', layout);
  layout();

  /* ── the deck's right-hand controls: PITCH, CUE and SKATE (the piece drew them; here they work) ── */
  const deckEl = $('deck');
  // Deck units (the SVG's 1000 × 780): the fader's knob sits at y 474, its marks ±42 (±4 %) and ±84 (±8 %) from it; up is faster.
  const FADER = { y: 474, travel: 84, most: 8 };
  let pitch = 0, skate = 0, knobG = null, skateMark = null;
  if (deckEl) {
    // The moving parts of the CSS deck in an SVG of their own over the plinth (the plinth's filtered wood is not drawn again
    // each time they move); the 3D deck hides it and draws its own.
    const plinth = deckEl.querySelector('svg.plinth');
    const fg = plinth && plinth.querySelector('g[transform="translate(952 330)"]'), sg = plinth && plinth.querySelector('g[transform="translate(944 150)"]');
    const kr = fg && fg.querySelector('rect[y="133"]'), kl = fg && fg.querySelector('path[d="M-12 144h24"]'), mk = sg && sg.querySelector('path[d="M0 -14v8"]');
    if (kr && kl && mk) {
      const art = document.createElementNS(SVGNS, 'svg'); art.setAttribute('class', 'gy-art'); art.setAttribute('viewBox', '0 0 1000 780'); art.setAttribute('aria-hidden', 'true');
      art.innerHTML = '<g transform="translate(952 330)"><g id="gyPitchKnob"></g></g><g transform="translate(944 150)"><g id="gySkate"></g></g>';
      knobG = art.querySelector('#gyPitchKnob'); skateMark = art.querySelector('#gySkate');
      knobG.append(kr, kl); skateMark.append(mk);
      // which way is faster, by the marks
      fg.insertAdjacentHTML('beforeend', '<g font-family="Palatino Linotype, P052, Georgia, serif" font-size="11" letter-spacing=".5" text-anchor="middle" fill="#ecd27a" fill-opacity=".8"><text x="-36" y="64">+8</text><text x="-36" y="232">−8</text></g>');
      plinth.after(art);
    }
  }
  const ctl = (tag, cls, x, y, w, h, attrs) => {
    const el = document.createElement(tag); el.className = 'gy-ctl ' + cls; if (tag === 'button') el.type = 'button';
    for (const k in attrs) el.setAttribute(k, attrs[k]);
    Object.assign(el.style, { left: (x / 10) + '%', top: (y / 7.8) + '%', width: (w / 10) + '%', height: (h / 7.8) + '%' });
    deckEl.appendChild(el); return el;
  };
  const sign = p => (p > 0 ? '+' : p < 0 ? '−' : '±') + Math.abs(p).toFixed(1) + '%';
  function drawControls() {
    if (knobG) knobG.setAttribute('transform', 'translate(0 ' + (-pitch / FADER.most * FADER.travel).toFixed(2) + ')');
    if (skateMark) skateMark.setAttribute('transform', 'rotate(' + skate.toFixed(1) + ')');
  }
  /** The pitch fader: ±8 %, held at 0 near it, speed and pitch together (a record through the piece, a file by its rate). */
  function setPitch(p, tell) {
    p = Math.max(-FADER.most, Math.min(FADER.most, +p || 0));
    if (Math.abs(p) < 0.35) p = 0;                                 // the detent at 0
    p = Math.round(p * 10) / 10;
    if (p !== pitch) {
      pitch = p; const r = 1 + p / 100;
      if (L.setSpeed) L.setSpeed(r);
      player.rate(r);
      drawControls();
      if (fader) { fader.setAttribute('aria-valuenow', String(p)); fader.setAttribute('aria-valuetext', p ? sign(p) : '0%, 33⅓'); }
    }
    if (tell && ytmOn()) { say('피치는 유튜브 뮤직 소리에 닿지 않아요', 2400); return; }
    if (tell) say('피치 ' + (p ? sign(p) : '0% · 33⅓'), 1600);
  }
  let fader = null;
  if (deckEl) {
    fader = ctl('div', 'gy-pitch', 916, 360, 84, 250, { role: 'slider', tabindex: '0', 'aria-label': '피치 (위로 빠르게)', 'aria-orientation': 'vertical', 'aria-valuemin': '-8', 'aria-valuemax': '8', 'aria-valuenow': '0', 'aria-valuetext': '0%, 33⅓' });
    const cue = ctl('button', 'gy-cue', 916, 200, 84, 104, { 'aria-label': '큐 레버: 바늘 들기 · 내리기', 'aria-pressed': 'false' });
    const knob = ctl('div', 'gy-skate', 916, 114, 84, 84, { role: 'slider', tabindex: '0', 'aria-label': '안티스케이팅', 'aria-valuemin': '0', 'aria-valuemax': '3', 'aria-valuenow': '1.5' });
    const unit = () => 780 / Math.max(1, deckEl.getBoundingClientRect().height);   // deck units per CSS pixel
    let fd = null, lastTap = 0;
    fader.addEventListener('pointerdown', e => {
      e.preventDefault(); e.stopPropagation();
      const now = performance.now(), again = now - lastTap < 320; lastTap = now;
      fd = { y: e.clientY, p: pitch, moved: false, again };
      try { fader.setPointerCapture(e.pointerId); } catch (_) {}
    });
    fader.addEventListener('pointermove', e => {
      if (!fd) return;
      const du = (e.clientY - fd.y) * unit();
      if (Math.abs(du) > 4) fd.moved = true;
      if (fd.moved) setPitch(fd.p - du / FADER.travel * FADER.most, true);
    });
    const fEnd = () => { if (fd && !fd.moved && fd.again) { setPitch(0, true); lastTap = 0; } fd = null; };
    fader.addEventListener('pointerup', fEnd); fader.addEventListener('pointercancel', () => { fd = null; });
    fader.addEventListener('keydown', e => {
      const m = { ArrowUp: 0.5, ArrowRight: 0.5, ArrowDown: -0.5, ArrowLeft: -0.5, PageUp: 2, PageDown: -2 };
      if (e.key in m) setPitch(pitch + m[e.key], true); else if (e.key === 'Home' || e.key === '0') setPitch(0, true); else return;
      e.preventDefault(); e.stopPropagation();
    });
    // CUE: the arm up off a playing record (the platter keeps turning), and down again where it was; the lever follows the
    // arm's lift in both decks (the piece's drawArm, the 3D deck's pose)
    cue.addEventListener('click', async e => {
      e.stopPropagation();
      if (L.busy || L.tweening) return;
      if (L.playing) { if (L.cueUp && await L.cueUp()) say('바늘을 들었어요', 1600); }
      else if (!L.runout) L.play();
    });
    frameFns.add(() => { const up = String(L.arm.lift > 0.5 && !L.busy); if (cue.getAttribute('aria-pressed') !== up) cue.setAttribute('aria-pressed', up); });
    // The start · stop key under a cued arm stops the motor (the piece's own key would lower the arm and play).
    const key = $('deckBtn');
    if (key) key.addEventListener('click', e => { if (!L.playing && !L.busy && !L.runout && L.motorOn && L.stopMotor) { e.stopImmediatePropagation(); L.stopMotor(); } }, true);
    // SKATE: a knob to turn (0 to 3 on its dial); as on a real deck, nothing to hear
    let sd = null;
    const setSkate = a => { skate = Math.max(-120, Math.min(120, a)); const v = (skate + 120) / 80; knob.setAttribute('aria-valuenow', v.toFixed(1)); drawControls(); say('안티스케이팅 ' + v.toFixed(1), 1400); };
    knob.addEventListener('pointerdown', e => { e.preventDefault(); e.stopPropagation(); sd = { x: e.clientX, y: e.clientY, a: skate }; try { knob.setPointerCapture(e.pointerId); } catch (_) {} });
    knob.addEventListener('pointermove', e => { if (sd) setSkate(sd.a + ((e.clientX - sd.x) - (e.clientY - sd.y)) * 1.4); });
    knob.addEventListener('pointerup', () => { sd = null; }); knob.addEventListener('pointercancel', () => { sd = null; });
    knob.addEventListener('keydown', e => { const m = { ArrowUp: 8, ArrowRight: 8, ArrowDown: -8, ArrowLeft: -8 }; if (!(e.key in m)) return; setSkate(skate + m[e.key]); e.preventDefault(); e.stopPropagation(); });
  }

  /* ── the hand on the deck (준: "톤암(바늘)을 직접 드래그해 LP 판 원하는 위치에 올리면 해당 구간의 음악이 재생되게", "LP 판을 손가락으로
     터치해 멈추거나(브레이크), 돌릴 때 속도에 맞춰 음정과 속도가 변하는 물리 효과", "바늘이 판에 닿는 순간 미세한 '치직' 노이즈"): the arm
     picked up and set down anywhere on the record (the piece's hold/drop: the track and the time under the stylus by its own
     R_OUT/R_IN/GAP; 내 음악's files are one side, so the arm finds the file and the place in it); a finger on the record holds it
     back or turns it, the sound following the platter (setRate, the file's rate) until the motor has it at speed again; a soft
     crackle when the stylus lands; the gaps between the tracks as lighter, smoother lands in the grooves ── */
  const toDeck = e => { const r = deckEl.getBoundingClientRect(); return { x: (e.clientX - r.left) * 1000 / r.width, y: (e.clientY - r.top) * 780 / r.height }; };
  const stylusR = a => { const t = a * Math.PI / 180; return Math.hypot(L.PX + L.AL * Math.cos(t) - L.CX, L.PY + L.AL * Math.sin(t) - L.CY); };
  /** Where a radius is in the side (the piece's mapping, as drop() has it): the track, and the seconds into it; null off the record. */
  function under(r) {
    const A = ALBUMS[L.albumIdx]; if (!A.tracks.length || !(r <= 300)) return null;
    const pos = Math.max(0, Math.min(A.total - 0.5, (L.R_OUT - Math.min(L.R_OUT, r)) / (L.R_OUT - L.R_IN) * A.total));
    let k = A.tracks.length - 1; while (k > 0 && A.starts[k] > pos + L.GAP) k--;
    return { k, s: Math.max(0, Math.min(L.trackDur(A, A.tracks[k]) - 0.5, pos - A.starts[k])) };
  }
  const ease = u => u < 0.5 ? 4 * u * u * u : 1 - Math.pow(-2 * u + 2, 3) / 2;   // (the piece's own, for the arm)
  // The arm: a see-through strip along it (from its pivot past the headshell), turning with it.
  let grab = null;
  if (deckEl && L.hold && L.drop) {
    const armHit = document.createElement('div'); armHit.className = 'gy-ctl gy-armhit'; armHit.setAttribute('aria-label', '톤암: 끌어서 판 위 듣고 싶은 곳에 내려놓기');
    Object.assign(armHit.style, { left: '85%', top: ((150 - 48) / 7.8) + '%', width: '56%', height: (96 / 7.8) + '%' });
    deckEl.appendChild(armHit);
    let at = null;
    const place = () => { const a = L.arm.angle; if (a !== at) { at = a; armHit.style.transform = 'rotate(' + a.toFixed(2) + 'deg)'; } };
    place(); frameFns.add(place);
    const inner = () => L.angleForRadius(L.R_IN - 14);
    armHit.addEventListener('pointerdown', e => {
      e.preventDefault(); e.stopPropagation();
      if (grab || !L.hold()) return;                                // (the arm already on its way somewhere: not now)
      const p = toDeck(e);
      grab = { id: e.pointerId, a0: L.arm.angle, f0: Math.atan2(p.y - L.PY, p.x - L.PX) * 180 / Math.PI, t: performance.now(), from: L.arm.lift };
      try { armHit.setPointerCapture(e.pointerId); } catch (_) {}
    });
    armHit.addEventListener('pointermove', e => {
      if (!grab || e.pointerId !== grab.id) return;
      const p = toDeck(e);
      let d = Math.atan2(p.y - L.PY, p.x - L.PX) * 180 / Math.PI - grab.f0;
      if (d > 180) d -= 360; if (d < -180) d += 360;
      L.arm.angle = Math.max(L.REST, Math.min(inner(), grab.a0 + d));   // round its pivot, from its rest to the run-out
      const u = under(stylusR(L.arm.angle)), A = ALBUMS[L.albumIdx];
      say(u ? L.NUM[u.k] + ' ' + clip(A.tracks[u.k].title, 18) + ' · ' + fmt(u.s) : '받침대로', 1200);
    });
    const letGo = e => {
      if (!grab || (e && e.pointerId !== grab.id)) return;
      grab = null;
      const r = stylusR(L.arm.angle);
      L.drop(r <= 300 ? r : null);
    };
    armHit.addEventListener('pointerup', letGo); armHit.addEventListener('pointercancel', letGo);
    // in the hand the arm rises (eased, in under half a second) and stays up until it is let go
    frameFns.add(() => { if (grab) L.arm.lift = grab.from + (1 - grab.from) * ease(Math.min(1, (performance.now() - grab.t) / 450)); });
  }

  // The record under a finger: held still it stops (the platter slows to a halt in a fraction of a second, the sound slowing
  // and dropping with it), moved round it turns at the finger's speed; let go, the motor brings it back to speed (with the
  // motor off it stays where the hand left it). A short tap is still the piece's own play · pause.
  const recHit = $('recHit');
  let held = null, coupled = false, stopNext = false, swallow = false, swallowT = 0, qg = 1;
  const ringAngle = p => Math.atan2(p.y - L.CY, p.x - L.CX) * 180 / Math.PI;
  if (deckEl && recHit && L.setRate) {
    recHit.addEventListener('pointerdown', e => {
      if (held) return;
      e.preventDefault();
      const now = performance.now();
      held = { id: e.pointerId, a: ringAngle(toDeck(e)), t: now, start: now, w: 0, moved: 0, lastMove: now };
      coupled = true;
      try { recHit.setPointerCapture(e.pointerId); } catch (_) {}
    });
    recHit.addEventListener('pointermove', e => {
      if (!held || e.pointerId !== held.id) return;
      const now = performance.now(), a = ringAngle(toDeck(e));
      let d = a - held.a; if (d > 180) d -= 360; if (d < -180) d += 360;
      const dt = Math.max(0.004, (now - held.t) / 1000);
      held.w = held.w * 0.35 + (d / dt) * 0.65; held.a = a; held.t = now; held.moved += Math.abs(d); held.lastMove = now;
    });
    const off = e => {
      if (!held || (e && e.pointerId !== held.id)) return;
      const tap = performance.now() - held.start < 250 && held.moved < 4;
      held = null;
      if (!tap) { swallow = true; clearTimeout(swallowT); swallowT = setTimeout(() => { swallow = false; }, 400); }
      if (!L.motorOn) stopNext = true;
    };
    recHit.addEventListener('pointerup', off); recHit.addEventListener('pointercancel', off);
    // (a hold or a turn is no tap: the piece's own click after it does nothing)
    recHit.addEventListener('click', e => { if (swallow) { swallow = false; e.stopImmediatePropagation(); e.preventDefault(); } }, true);
  }
  /**
   * The platter's speed while a hand has it (the piece's frame asks, H22): pulled to the finger's in about a tenth of a second,
   * the motor's own pull overruled (a finger stalls it), so a finger held still stops the record.
   */
  window.__gyHand = (omega, dt) => {
    if (stopNext) { stopNext = false; return 0; }
    if (!held) return null;
    if (held.om == null) held.om = omega;
    const w = performance.now() - held.lastMove > 70 ? 0 : held.w;     // a finger that stopped moving holds it still
    held.om += (w - held.om) * Math.min(1, dt / 0.09);
    if (Math.abs(held.om) < 0.3 && !w) held.om = 0;
    return held.om;
  };
  /** The music as loud as a record turning that fast sounds (near still or backwards: nothing), its surface noise with it. */
  function quiet(g) {
    // (within 0.005 of where it is nothing changes, but silence is silence: a level of 0.004 stayed up when the hand turned back)
    if (Math.abs(g - qg) < 0.005 && !(g === 0 && qg !== 0) && !(g === 1 && qg !== 1)) return;
    qg = g;
    const ctx = L.actx; if (!ctx) return;
    const t = ctx.currentTime;
    if (L.musicBus) L.musicBus.gain.setTargetAtTime(0.85 * g, t, 0.03);
    player.hand(g);
    if (L.crackleGain && L.playing) L.crackleGain.gain.setTargetAtTime(0.36 * (ALBUMS[L.albumIdx].crackle || 0) * g, t, 0.05);
  }
  const loudAt = r => { const u = Math.max(0, Math.min(1, (r - 0.1) / 0.45)); return u * u * (3 - 2 * u); };
  frameFns.add(() => {
    if (!coupled) return;
    const n = 200 * (L.fader || 1), r = L.omega / 200;
    if (!held && (L.motorOn ? Math.abs(L.omega - n) < n * 0.004 : Math.abs(L.omega) < 0.5)) {
      coupled = false; L.setRate(null); player.rate(L.fader || 1); quiet(1); return;
    }
    L.setRate(Math.max(0, r));
    player.rate(Math.max(0.0625, Math.min(4, r)));                    // (an audio element plays no slower than 1/16, never backwards)
    quiet(loudAt(r));
  });

  // The stylus landing: a few soft ticks in a breath of noise, filtered as the piece's surface noise is, well under the music.
  let lastLift = L.arm.lift, up = L.arm.lift > 0.3, drops = 0, lifts = 0, dropBuf = null, dropOut = null, blurAt = -1;
  const DROP = 0.9;
  function dropSound(ctx) {
    const sr = ctx.sampleRate, n = Math.round(sr * 0.36), b = ctx.createBuffer(2, n, sr);
    for (let c = 0; c < 2; c++) {
      const d = b.getChannelData(c); let s = 9173 + c * 4129, lp = 0;
      const rnd = () => (s = (s * 16807) % 2147483647) / 2147483647;
      for (let i = 0; i < n; i++) { const t = i / sr, env = t < 0.006 ? t / 0.006 : Math.exp(-(t - 0.006) / 0.06); const w = rnd() * 2 - 1; lp += (w - lp) * 0.45; d[i] = (w - lp) * 0.05 * env; }
      for (let k = 0; k < 7; k++) {
        const at = Math.floor((0.003 + Math.pow(rnd(), 1.8) * 0.22) * sr), amp = (0.05 + rnd() * 0.09) * Math.exp(-at / sr / 0.1), dec = 5 + rnd() * 22, sg = rnd() < 0.5 ? -1 : 1;
        for (let j = 0; j < dec * 6 && at + j < n; j++) d[at + j] += sg * amp * Math.exp(-j / dec) * (j < 2 ? 1 : rnd() * 1.2 - 0.2);
      }
    }
    return b;
  }
  // (into the texture's way in: the master as before, and round the gate onto YouTube Music while 효과 is on)
  function needleDown(lift) {
    const ctx = L.actx; if (!ctx || !L.master) return;
    if (!dropBuf) dropBuf = dropSound(ctx);
    if (!dropOut || dropOut.context !== ctx) {
      const hp = ctx.createBiquadFilter(); hp.type = 'highpass'; hp.frequency.value = 650; hp.Q.value = 0.6;
      const lp = ctx.createBiquadFilter(); lp.type = 'lowpass'; lp.frequency.value = 5200; lp.Q.value = 0.5;
      dropOut = ctx.createGain(); dropOut.gain.value = DROP; hp.connect(lp); lp.connect(dropOut); dropOut.connect(texNode() || L.master); dropOut.inp = hp;
    }
    const src = ctx.createBufferSource(); src.buffer = dropBuf; src.playbackRate.value = (lift ? 1.35 : 0.9) + (drops * 0.37) % 0.2;   // (never quite the same twice)
    if (lift) { const g = ctx.createGain(); g.gain.value = 0.45; src.connect(g); g.connect(dropOut.inp); } else src.connect(dropOut.inp);
    src.start(ctx.currentTime + 0.004);
    if (lift) lifts++; else drops++;
  }
  const blur = document.querySelector('#armBlur feGaussianBlur');
  frameFns.add(() => {
    const l = L.arm.lift;
    // the CSS deck's arm shadow: farther (the piece's own) and softer the higher the arm (kept with the arm while the cassette
    // moves it, so the turntable shown again has the shadow of where its arm is)
    if (blur && Math.abs(l - blurAt) > 0.02) { blurAt = l; blur.setAttribute('stdDeviation', (5 + l * 6).toFixed(1)); }
    // (the cassette moves the hidden arm at once: no stylus lands there)
    if (L.tape && L.tape.on) { lastLift = l; up = l > 0.3; return; }
    if (l === lastLift) return;
    // up from the record: on YouTube Music (the piece's thump is the page's own, shut by the gate) the stylus leaving the groove
    if (l > 0.3 && !up && ytmOn() && fxOn && stylusR(L.arm.angle) <= 300) needleDown(true);
    if (l > 0.3) up = true;
    else if (l === 0 && up) { up = false; if (stylusR(L.arm.angle) <= 300) needleDown(); }   // down from up: on the record, it lands
    lastLift = l;
  });

  // The gaps between the tracks (the CSS deck; the 3D deck has them in its vinyl): lighter, smoother lands where each track starts.
  const recEl = $('record');
  let lands = null, landsKey = '';
  function drawLands() {
    if (!recEl) return;
    const A = ALBUMS[L.albumIdx];
    const radii = (A.starts || []).slice(1).map(s => L.R_OUT - (L.R_OUT - L.R_IN) * Math.max(0, s - L.GAP / 2) / A.total);
    const key = L.albumIdx + ':' + radii.map(r => r.toFixed(1)).join(',');
    if (key === landsKey) return; landsKey = key;
    if (!lands) { lands = document.createElement('div'); lands.className = 'gy-lands'; recEl.insertBefore(lands, recEl.firstChild); }
    const w = 2.6 / 3;                                                   // ±2.6 units (1.3 mm) of the record's 300
    lands.style.background = radii.map(r => { const p = r / 3; return 'radial-gradient(circle closest-side,transparent ' + (p - w).toFixed(2) + '%,rgba(205,212,224,.14) ' + (p - w * 0.35).toFixed(2)
      + '%,rgba(236,240,248,.22) ' + p.toFixed(2) + '%,rgba(205,212,224,.14) ' + (p + w * 0.35).toFixed(2) + '%,transparent ' + (p + w).toFixed(2) + '%)'; }).join(',') || 'none';
    lands.dataset.r = radii.map(r => r.toFixed(1)).join(',');
  }
  drawLands(); trackFns.add(drawLands);

  /* ── the sheet ── */
  const scrim = document.createElement('div'); scrim.id = 'gyScrim'; scrim.hidden = true;
  const sheet = document.createElement('section'); sheet.id = 'gySheet'; sheet.hidden = true; sheet.setAttribute('role', 'dialog'); sheet.setAttribute('aria-label', '곡 목록');
  sheet.innerHTML = '<div class="gy-albums" role="tablist" aria-label="레코드"></div><div class="gy-head"><span class="gy-about"></span></div><div class="gy-adds"></div><div class="gy-note" aria-live="polite"></div><ol class="gy-tracks"></ol>';
  document.body.appendChild(scrim); document.body.appendChild(sheet);
  const chipsEl = sheet.querySelector('.gy-albums'), headEl = sheet.querySelector('.gy-head'), aboutEl = sheet.querySelector('.gy-about'), addsEl = sheet.querySelector('.gy-adds'), noteEl = sheet.querySelector('.gy-note'), listEl = sheet.querySelector('.gy-tracks');
  scrim.addEventListener('pointerdown', e => { e.preventDefault(); if (!scan.hidden) closeScan(false); else closeSheet(); });
  addEventListener('keydown', e => {
    if (e.key !== 'Escape') return;
    if (!scan.hidden) { e.stopPropagation(); closeScan(true); } else if (!sheet.hidden) { e.stopPropagation(); closeSheet(); }
  }, true);
  let view = 0, shown = 40, noteWords = '';
  const ROMAN = ['i.', 'ii.', 'iii.', 'iv.']; // the piece's own numbers (its NUM follows the record that is on, not the one shown)
  const SHORT = k => { const t = document.querySelector('.sleeve[data-album="' + k + '"] .art .t'); return t ? t.textContent : ALBUMS[k].title; };
  let noteT = 0;
  /** A short line under the list's head (what 파일 추가 is doing); a result goes away after a while. */
  function note(words) {
    noteWords = words || ''; noteEl.textContent = noteWords; clearTimeout(noteT);
    if (noteWords && !waiting) noteT = setTimeout(() => note(''), 6000);
  }
  function openSheet(k) {
    view = ALBUMS[k] ? k : L.albumIdx; shown = 40;
    // (유튜브 뮤직: its queue while it plays something, else 보관함; or the view asked for)
    if (source === 'ytm') { yview = yWant || (yst.session ? 'queue' : 'library'); yWant = ''; yLibIn = ''; yLib = null; yLibTries = 0; yDrawn = ''; }
    sheet.hidden = false; scrim.hidden = false; barList.setAttribute('aria-expanded', 'true');
    drawSheet(true);
    if (host) refresh();
  }
  function closeSheet() { sheet.hidden = true; scrim.hidden = true; barList.setAttribute('aria-expanded', 'false'); clearTimeout(yLibT); yLibT = 0; }
  window.__gyEmpty = i => { if (host && i === 3) openSheet(3); };
  const ADDS = [['songs', '+ 휴대폰 노래', '담는 중…'], ['files', '+ 파일 추가', '고르는 중…'], ['folder', '+ 폴더', '고르는 중…']];
  function drawSheet(scroll) {
    if (sheet.hidden) return;
    sheet.classList.toggle('gy-yt', source === 'ytm');
    if (source === 'ytm') { drawYt(scroll); return; }
    const albums = ALBUMS.filter(A => (A !== MINE || host) && A !== YT);
    if (view >= albums.length) view = L.albumIdx;
    chipsEl.innerHTML = albums.map((A, k) => '<button type="button" class="gy-chip' + (k === L.albumIdx ? ' on' : '') + '" role="tab" data-v="' + k + '" aria-selected="' + (k === view) + '">' + esc(SHORT(k)) + '</button>').join('');
    const A = ALBUMS[view];
    headEl.querySelectorAll('.gy-sound,.gy-ytgo,.gy-yview').forEach(b => b.remove());
    if (A === MINE) {
      aboutEl.textContent = MINE.all.length ? MINE.all.length + '곡' + (MINE.sides.length > 1 ? ' · ' + MINE.sides.length + '면' : '') + ' · ' + fmt(MINE.all.reduce((t, T) => t + T.dur, 0)) : '휴대폰의 음악';
      // 원음 / LP: how 내 음악 sounds (LP by default)
      const s = document.createElement('span'); s.className = 'gy-sound'; s.setAttribute('role', 'radiogroup'); s.setAttribute('aria-label', '내 음악 소리');
      s.innerHTML = [['clean', '원음'], ['lp', shownMachine() === 'tape' ? '테이프' : 'LP']].map(([k, w]) => '<button type="button" role="radio" data-s="' + k + '" aria-checked="' + (sound === k) + '">' + w + '</button>').join('');
      headEl.appendChild(s);
      addsEl.innerHTML = ADDS.map(([kind, words, busy]) => '<button type="button" class="gy-add" data-kind="' + kind + '">' + (waiting && waiting.kind === kind ? busy : words) + '</button>').join('');
    } else { aboutEl.textContent = A.artist + ' · ' + A.tracks.length + '곡 · ' + fmt(A.total); addsEl.innerHTML = ''; }
    noteEl.textContent = noteWords;
    if (A === MINE && !MINE.all.length) {
      listEl.innerHTML = '<li class="gy-empty">휴대폰의 노래나 음악 파일을 골라 이 턴테이블에 올려요. LP로 들으면 살짝 흔들리는 회전과 따뜻한 음색, 원음이면 원곡 그대로예요.</li>';
      return;
    }
    if (A === MINE) { listEl.innerHTML = mineRows(); scrollList(scroll); return; }
    const n = Math.min(A.tracks.length, shown);
    let html = '';
    for (let k = 0; k < n; k++) {
      const T = A.tracks[k], why = A === MINE ? bad.get(T.id) : '';
      const sub = why ? '<small class="bad">' + esc(why) + '</small>' : A === MINE && T.artist ? '<small>' + esc(T.artist) + '</small>' : '';
      const num = A === MINE ? 'A' + (k + 1) : ROMAN[k] || (k + 1) + '.';
      html += '<li><button type="button" class="gy-row" data-k="' + k + '" aria-current="' + (view === L.albumIdx && k === L.trackIdx) + '">'
        + '<span class="gy-num">' + esc(num) + '</span><span class="gy-ttl"><b>' + esc(T.title) + '</b>' + sub + '</span><span class="gy-dur">' + fmt(L.trackDur(A, T)) + '</span></button>'
        + (A === MINE ? '<button type="button" class="gy-x" data-id="' + T.id + '" aria-label="' + esc(T.title) + ' 목록에서 빼기">×</button>' : '') + '</li>';
    }
    if (A.tracks.length > n) html += '<li><button type="button" class="gy-more">' + (A.tracks.length - n) + '곡 더 보기</button></li>';
    listEl.innerHTML = html;
    scrollList(scroll);
  }
  /** 내 음악's list: every file under its side's header (A면 · 4곡 · 16:20, the side on the platter marked), 40 at a time. */
  const mineAt = () => mineOn() && MINE.sides[MINE.side] ? MINE.sides[MINE.side].from + L.trackIdx : -1;
  function mineRows() {
    const n = Math.min(MINE.all.length, shown), cur = mineAt();
    let html = '';
    MINE.sides.forEach((sd, s) => {
      if (sd.from >= n) return;
      const songs = MINE.all.slice(sd.from, sd.to), secs = songs.reduce((t, T) => t + T.dur, 0) + L.GAP * (songs.length - 1);
      html += '<li class="gy-side" data-s="' + s + '"><b>' + sideName(s) + '면</b> · ' + songs.length + '곡 · ' + fmt(secs) + (s === MINE.side && mineOn() ? '<i>판 위</i>' : '') + '</li>';
      for (let g = sd.from; g < Math.min(sd.to, n); g++) {
        const T = MINE.all[g], why = bad.get(T.id);
        const sub = why ? '<small class="bad">' + esc(why) + '</small>' : T.artist ? '<small>' + esc(T.artist) + '</small>' : '';
        html += '<li><button type="button" class="gy-row" data-k="' + g + '" aria-current="' + (g === cur) + '">'
          + '<span class="gy-num">' + sideName(s) + (g - sd.from + 1) + '</span><span class="gy-ttl"><b>' + esc(T.title) + '</b>' + sub + '</span><span class="gy-dur">' + fmt(T.dur) + '</span></button>'
          + '<button type="button" class="gy-x" data-id="' + T.id + '" aria-label="' + esc(T.title) + ' 목록에서 빼기">×</button></li>';
      }
    });
    if (MINE.all.length > n) html += '<li><button type="button" class="gy-more">' + (MINE.all.length - n) + '곡 더 보기</button></li>';
    return html;
  }
  function scrollList(scroll) {
    if (scroll) {
      const chip = chipsEl.querySelector('[aria-selected="true"]');
      chipsEl.scrollLeft = chip ? Math.max(0, chip.offsetLeft + chip.offsetWidth - chipsEl.clientWidth + 10) : 0;
      const cur = listEl.querySelector('[aria-current="true"]');
      listEl.scrollTop = cur ? Math.max(0, cur.parentNode.offsetTop - listEl.offsetTop - listEl.clientHeight / 2 + 20) : 0;
    }
  }
  function marks() {
    if (sheet.hidden) return;
    if (source === 'ytm') { drawSheet(false); return; }
    chipsEl.querySelectorAll('.gy-chip').forEach(c => c.classList.toggle('on', +c.dataset.v === L.albumIdx));
    const at = ALBUMS[view] === MINE ? mineAt() : L.trackIdx;
    listEl.querySelectorAll('.gy-row').forEach(b => b.setAttribute('aria-current', String(view === L.albumIdx && +b.dataset.k === at)));
    const on = listEl.querySelector('.gy-side i'), side = listEl.querySelector('.gy-side[data-s="' + MINE.side + '"]');
    if (ALBUMS[view] === MINE && side && !side.querySelector('i') && mineOn()) { if (on) on.remove(); side.insertAdjacentHTML('beforeend', '<i>판 위</i>'); }
  }
  chipsEl.addEventListener('click', e => { const c = e.target.closest('.gy-chip'); if (!c) return; view = +c.dataset.v; shown = 40; note(''); drawSheet(true); });
  headEl.addEventListener('click', e => { const s = e.target.closest('[data-s]'); if (s) setSound(s.dataset.s); });
  addsEl.addEventListener('click', e => { const b = e.target.closest('.gy-add'); if (!b) return; if (b.dataset.kind === 'songs') openScan(); else addMusic(b.dataset.kind); });
  let sureT = 0;
  listEl.addEventListener('click', e => {
    const more = e.target.closest('.gy-more'); if (more) { shown += 40; drawSheet(false); return; }
    const x = e.target.closest('.gy-x');
    if (x) {
      // Two taps: the first asks (빼기), the second takes the file off the list (the file itself stays on the phone).
      if (x.classList.contains('sure')) { clearTimeout(sureT); removeMusic(x.dataset.id); return; }
      listEl.querySelectorAll('.gy-x.sure').forEach(b => { b.classList.remove('sure'); b.textContent = '×'; });
      x.classList.add('sure'); x.textContent = '빼기'; clearTimeout(sureT);
      sureT = setTimeout(() => { x.classList.remove('sure'); x.textContent = '×'; }, 3000);
      return;
    }
    const yrow = e.target.closest('.gy-row[data-q]'); if (yrow) { if (!yrow.classList.contains('gy-going')) ypick(+yrow.dataset.q); return; }
    const row = e.target.closest('.gy-row'); if (row) pick(view, +row.dataset.k);
  });
  /** A track picked in the list: its record on the platter, the arm to it, and playing. */
  let picking = false;
  async function pick(a, k) {
    if (ALBUMS[a] === MINE) return pickMine(k);
    if (picking || !ALBUMS[a] || !ALBUMS[a].tracks[k]) return;
    picking = true;
    try {
      await idle();
      if (a !== L.albumIdx) {
        // Paused first, so the new record starts at the picked track (not its first, then a jump).
        if (L.playing) await L.pause();
        await L.changeAlbum(a);
        await idle();
      }
      if (k !== L.trackIdx) {
        if (L.playing) { await L.gotoTrack(k); return; }
        L.setTrack(k); L.refreshTrackUI();
      }
      if (!L.playing) await L.play();
    } finally { picking = false; }
  }

  /** A file picked in 내 음악's list (g of the whole list): its side on the platter (turned over if another was), then it. */
  async function pickMine(g) {
    if (picking || !MINE.all[g]) return;
    picking = true;
    try {
      await idle();
      const s = sideOf(g), i = g - MINE.sides[s].from;
      if (L.albumIdx !== 3) { if (L.playing) await L.pause(); setSide(s); await L.changeAlbum(3); await idle(); }
      else if (s !== MINE.side) { await turn(s, i, document.hidden || !framing()); await idle(); }
      if (i !== L.trackIdx) {
        if (L.playing) { await L.gotoTrack(i); return; }
        L.setTrack(i); L.refreshTrackUI();
      }
      if (!L.playing) await L.play();
    } finally { picking = false; }
  }
  // The end of a side: the record turned over to the next side (the piece's own flight; at once out of sight); ⏮ ⏭ past a
  // side's ends: the side before or after (H26, H27). On the cassette the same turn is its flip or a tape swapped (tape.js:
  // turning says to which side, so it knows which), and the end of the last side its own stop (__gyTape.sideEnd).
  const quickly = () => document.hidden || !framing();
  let turning = -1;
  function turn(s, k, quick) {
    turning = s;
    const p = L.turnOver(() => setSide(s), k, quick);
    Promise.resolve(p).then(() => { turning = -1; }, () => { turning = -1; });
    return p;
  }
  function nextSide() {
    if (!mineOn() || L.busy || MINE.side + 1 >= MINE.sides.length) return false;
    turn(MINE.side + 1, 0, quickly());
    return true;
  }
  window.__gySideEnd = () => ytmOn() ? true : (window.__gyTape && window.__gyTape.on) ? window.__gyTape.sideEnd() : nextSide();
  window.__gyCross = i => {
    // (YouTube Music's record holds the one track it plays: past it is its own next or previous)
    if (ytmOn()) { ysend(i < 0 ? 'previous' : 'next'); return true; }
    if (!mineOn() || L.busy) return false;
    const fwd = i >= MINE.tracks.length, s = MINE.side + (fwd ? 1 : -1);
    if (s < 0 || s >= MINE.sides.length) return false;
    turn(s, fwd ? 0 : MINE.sides[s].to - MINE.sides[s].from - 1, quickly());
    return true;
  };

  /* ── 휴대폰 노래: the phone's songs (its media index, recordings and short sounds left out by the app), as a checklist ── */
  const scan = document.createElement('section'); scan.id = 'gyScan'; scan.hidden = true; scan.setAttribute('role', 'dialog'); scan.setAttribute('aria-label', '휴대폰 노래');
  scan.innerHTML = '<div class="gy-shead"><b class="gy-stitle">휴대폰 노래</b><button type="button" class="gy-all" hidden>모두 선택</button><button type="button" class="gy-sx" aria-label="닫기">×</button></div>'
    + '<div class="gy-snote" aria-live="polite"></div><div class="gy-slist" role="listbox" aria-multiselectable="true" aria-label="휴대폰 노래"><div class="gy-spad"></div></div>'
    + '<div class="gy-sfoot"><span class="gy-ssum"></span><button type="button" class="gy-take" disabled>담기</button></div>';
  document.body.appendChild(scan);
  const sTitle = scan.querySelector('.gy-stitle'), sAll = scan.querySelector('.gy-all'), sNote = scan.querySelector('.gy-snote'), sList = scan.querySelector('.gy-slist'),
    sPad = scan.querySelector('.gy-spad'), sSum = scan.querySelector('.gy-ssum'), sTake = scan.querySelector('.gy-take');
  const ROW = 40;
  const scanS = { items: [], chosen: new Set(), hidden: 0, more: 0, state: '', since: 0, t: 0, a: -1, b: -1 };
  const free = () => scanS.items.filter(it => !it.on);
  function openScan() {
    closeSheet(); scan.hidden = false; scrim.hidden = false;
    Object.assign(scanS, { items: [], hidden: 0, more: 0, state: 'finding', since: 0 }); scanS.chosen.clear();
    sNote.textContent = '휴대폰에서 노래를 찾는 중…'; drawScan();
    askScan(true);
  }
  function closeScan(back) { scan.hidden = true; clearTimeout(scanS.t); if (back) openSheet(3); else scrim.hidden = true; }
  /** The list from the app; without the permission, it asks for it (once, then each 1 s for the answer). */
  async function askScan(ask) {
    clearTimeout(scanS.t);
    let j;
    try { j = await (await fetch(q('/__gyeot/music/scan?ask=' + (ask ? 1 : 0)), { cache: 'no-store' })).json(); }
    catch (e) { scanS.state = 'none'; sNote.textContent = '여기서는 휴대폰 노래를 찾을 수 없어요'; return; }
    if (scan.hidden) return;
    if (j.locked) { scanS.state = 'locked'; sNote.textContent = '잠금을 풀면 볼 수 있어요'; return; }
    if (Array.isArray(j.items)) {
      scanS.items = j.items.filter(it => it && /^[0-9a-f]{12}$/.test(it.id)); scanS.hidden = j.hidden | 0; scanS.more = j.more | 0; scanS.state = 'list';
      sNote.textContent = scanS.items.length ? '' : '휴대폰에서 노래를 찾지 못했어요. + 파일 추가로 골라 보세요.';
      sList.scrollTop = 0; drawScan(); return;
    }
    scanS.state = j.perm || 'ask';
    if (scanS.state === 'asking' || scanS.state === 'notification') {
      sNote.textContent = scanS.state === 'asking' ? '음악 파일을 읽어도 되는지 휴대폰이 물어요…' : '알림을 눌러 허용해 주세요';
      if (!scanS.since) scanS.since = Date.now();
      if (Date.now() - scanS.since < 120000) scanS.t = setTimeout(() => askScan(false), 1000);
      return;
    }
    // Refused (or never asked): what is blocked, and the way through in one tap; 파일 추가 needs no permission.
    sNote.innerHTML = '<span>휴대폰 노래를 보려면 ‘음악 및 오디오’ 권한이 필요해요. + 파일 추가는 그대로 돼요.</span>'
      + (scanS.state === 'blocked' ? '' : '<button type="button" class="gy-add" data-do="ask">허용하기</button>')
      + '<button type="button" class="gy-add" data-do="settings">설정 열기</button>';
  }
  sNote.addEventListener('click', async e => {
    const b = e.target.closest('[data-do]'); if (!b) return;
    if (b.dataset.do === 'ask') { scanS.since = 0; sNote.textContent = '음악 파일을 읽어도 되는지 휴대폰이 물어요…'; askScan(true); return; }
    try { await fetch(q('/__gyeot/music/settings'), { cache: 'no-store' }); sNote.textContent = '설정의 ‘권한 → 음악 및 오디오’에서 허용하고 돌아오면 바로 보여요'; }
    catch (e2) { sNote.textContent = '설정을 열지 못했어요'; }
  });
  function drawScan() {
    const n = scanS.items.length, f = free();
    sTitle.textContent = '휴대폰 노래' + (n ? ' ' + n + '곡' : '');
    sAll.hidden = !f.length;
    sAll.textContent = f.length && f.every(it => scanS.chosen.has(it.id)) ? '모두 해제' : '모두 선택';
    sPad.style.height = n * ROW + 'px';
    scanS.a = scanS.b = -1; rows();
    const k = scanS.chosen.size;
    sSum.textContent = (k ? k + '곡 고름' : n ? '담을 노래를 골라 주세요' : '') + (scanS.hidden ? ' · 녹음·짧은 소리 ' + scanS.hidden + '개는 뺐어요' : '')
      + (scanS.more ? ' · 앞의 ' + n + '곡만 보여요' : '');
    sTake.disabled = !k; sTake.textContent = k ? k + '곡 담기' : '담기';
  }
  /** Only the rows in sight (and a few around them) are on the page; the rest is the scroller's height. */
  function rows() {
    const n = scanS.items.length, top = sList.scrollTop, h = sList.clientHeight || 320;
    const a = Math.max(0, Math.floor(top / ROW) - 4), b = Math.min(n, Math.ceil((top + h) / ROW) + 4);
    if (a === scanS.a && b === scanS.b) return;
    scanS.a = a; scanS.b = b;
    let html = '';
    for (let i = a; i < b; i++) {
      const it = scanS.items[i], on = scanS.chosen.has(it.id);
      html += '<button type="button" class="gy-srow" role="option" data-i="' + i + '" style="top:' + (i * ROW) + 'px" aria-selected="' + (it.on || on) + '"' + (it.on ? ' aria-disabled="true"' : '') + '>'
        + '<span class="gy-box" aria-hidden="true"></span><span class="gy-ttl"><b>' + esc(it.title) + '</b>' + (it.artist ? '<small>' + esc(it.artist) + '</small>' : '') + '</span>'
        + '<span class="gy-dur">' + (it.on ? '담김' : it.dur > 0 ? fmt(it.dur) : '') + '</span></button>';
    }
    sPad.innerHTML = html;
  }
  let rowsRaf = 0;
  sList.addEventListener('scroll', () => { if (!rowsRaf) rowsRaf = requestAnimationFrame(() => { rowsRaf = 0; rows(); }); }, { passive: true });
  sList.addEventListener('click', e => {
    const r = e.target.closest('.gy-srow'); if (!r) return;
    const it = scanS.items[+r.dataset.i]; if (!it || it.on) return;
    if (scanS.chosen.has(it.id)) scanS.chosen.delete(it.id); else scanS.chosen.add(it.id);
    drawScan();
  });
  sAll.addEventListener('click', () => {
    const f = free(), all = f.length && f.every(it => scanS.chosen.has(it.id));
    scanS.chosen.clear(); if (!all) for (const it of f) scanS.chosen.add(it.id);
    drawScan();
  });
  scan.querySelector('.gy-sx').addEventListener('click', () => closeScan(true));
  sTake.addEventListener('click', async () => {
    let ids = scanS.items.filter(it => scanS.chosen.has(it.id)).map(it => it.id);
    const room = MOST - MINE.all.length;
    if (room <= 0) { sNote.textContent = '내 음악은 ' + MOST + '곡까지 담겨요. 몇 곡을 빼고 담아 주세요.'; return; }
    const cut = ids.length > room; if (cut) ids = ids.slice(0, room);
    let j;
    try { j = await (await fetch(q('/__gyeot/music/add-media?ids=' + ids.join(',')), { cache: 'no-store' })).json(); }
    catch (e) { sNote.textContent = '담지 못했어요'; return; }
    if (j.locked) { sNote.textContent = '잠금을 풀면 담을 수 있어요'; return; }
    if (!j.pending) { askScan(false); return; }
    clearTimeout(pollT);
    waiting = { since: Date.now(), kind: 'songs' };
    closeScan(true); view = 3; note(ids.length + '곡을 담는 중…' + (cut ? ' (' + MOST + '곡까지)' : '')); drawSheet(false);
    poll();
  });

  /*
    ── playing on out of sight (준: "Lp가 다른창 열면 재생이 끊겨") ──
    The piece's frame does a side's work (its clock, the next track, the arm's moves); out of sight the browser draws no frames,
    so a timer does it then (H1 tick; the bars are set 4 s ahead there, H25). The app hears what plays (/__gyeot/lp/state: a
    media notification with its buttons and the audio focus while it plays, nothing when it stops) and answers with what its
    buttons asked; the home screen hears it too (퍼레 hears music: {gyeot: 'playing'}), and sends the buttons' asks ({gyeot: 'lp'}).
  */
  let tickAt = performance.now();
  setInterval(() => {
    const now = performance.now(), dt = (now - tickAt) / 1000; tickAt = now;
    if (!framing() && L.tick && (L.playing || L.busy || L.runout || L.tweening || L.omega > 0)) L.tick(dt);
    if (!framing() && window.__gyTape && window.__gyTape.on) try { window.__gyTape.tick(dt); } catch (e) {}   // (the cassette's winds)
    report(false);
  }, 200);
  /** What the media notification and the home screen are told (a cassette's search between songs still plays: 'winding'). */
  function nowState() {
    const A = ALBUMS[L.albumIdx], T = current(), m = shownMachine(), winding = m === 'tape' && !!window.__gyTape && window.__gyTape.searching;
    return { playing: !!L.playing || winding, title: T ? T.title : '', artist: T ? T.artist || (A === MINE ? '' : A.artist) : '',
      album: A === MINE ? '내 음악' + (MINE.sides.length > 1 ? ' · ' + MINE.sideName + '면' : '') : A.title, hidden: !!document.hidden || inSight === false,
      audio: L.actx ? L.actx.state : 'none', file: winding ? 'winding' : A === MINE ? (player.au.error ? 'error ' + player.au.error.code : player.au.paused ? 'paused' : 'playing') : '',
      deck: m, src: source === 'ytm' ? 'ytm' : 'page' };   // (as the gate: whatever the page turns while it is shut is silent, so it takes no focus)
  }
  let told = '', toldAt = 0, toldOn = null, toldTitle = '', pausedAt = 0;
  function report(force) {
    const st = nowState(), now = Date.now();
    if (st.playing !== toldOn || (st.playing && st.title !== toldTitle)) {
      toldOn = st.playing; toldTitle = st.title; if (!st.playing) pausedAt = now;
      if (window.parent !== window) try { parent.postMessage({ gyeot: 'playing', on: st.playing, title: st.title }, 'https://gyeot.local'); } catch (e) {}
    }
    if (!host) return;
    const key = JSON.stringify(st);
    // on a change, and every 2 s while it plays (or a while after: the notification's buttons are asked for then too)
    // (YouTube Music on the page: its app has the notification and the focus, so only a change is told)
    if (!force && key === told && !(st.src !== 'ytm' && (st.playing || now - pausedAt < 600000) && now - toldAt > 2000)) return;
    told = key; toldAt = now;
    const p = new URLSearchParams({ playing: st.playing ? '1' : '0', title: st.title, artist: st.artist, album: st.album, hidden: st.hidden ? '1' : '0', audio: st.audio, file: st.file, deck: st.deck, src: st.src });
    fetch(q('/__gyeot/lp/state?' + p.toString()), { cache: 'no-store' }).then(r => r.ok ? r.json() : null).then(j => { if (j && j.cmd) command(j.cmd); }, () => {});
  }
  // a page going away (the frame unloaded) is no longer playing
  addEventListener('pagehide', () => {
    if (host && toldOn) try { fetch(q('/__gyeot/lp/state?playing=0&hidden=1'), { keepalive: true, cache: 'no-store' }); } catch (e) {}
    // (the page going away: nothing of it keeps colouring YouTube Music)
    if (host && source === 'ytm') try { fetch(q('/__gyeot/ytm/fx?fx=off&src=ytm&n=' + yN()), { keepalive: true, cache: 'no-store' }); } catch (e) {}
  });
  /** The media notification's buttons (and the audio focus): play, pause, stop (the arm to its rest, the motor off). */
  // (after the arm's move under way, so a call's pause is not lost to it)
  function command(c) {
    // on the cassette its own keys do it (play at the tape's end rewinds first; stop never opens its door)
    const tape = window.__gyTape;
    if (tape && tape.on) {
      Promise.resolve().then(() => tape.command(c)).catch(() => {}).then(() => report(true));
      setTimeout(() => report(true), 50);
      return;
    }
    (async () => {
      await idle();
      if (c === 'play') { if (!L.playing) await L.play(); }
      else if (c === 'pause') { if (L.playing) await L.pause(); }
      else if (c === 'toggle') await L.toggle();
      else if (c === 'stop') { if (L.playing) await L.pause(); await idle(); if (L.hold && L.hold()) await L.drop(null); }
    })().catch(() => {}).then(() => report(true));
    setTimeout(() => report(true), 50);
  }
  window.__gyCmd = c => command(String(c));   // (an app showing this page alone asks it straight)

  /* ── 유튜브 뮤직: the section (YT above) ──
     The app reads YouTube Music's session (알림 접근) and answers /__gyeot/ytm/state about once a second while the page shows
     it in sight (every 250 ms while the VU meters read its levels; every 4 s out of the launcher's sight; never while hidden).
     Between answers its place runs on at its speed. The piece's own transport plays YT as it plays 내 음악 (H2–H6: the clock
     is YT.mine.pos(), a start or a stop goes to YT.mine): a start is ▶ (play, and a seek when the place asked is not where it
     plays), a stop with the record stopped is Ⅱ; a stop on the way to another place (a skip, a seek) is not a pause. When
     YouTube Music plays, pauses or changes its track by itself (its own app, its notification, the next song), the page
     follows it, and for a moment after a key it waits for the app to catch up. */
  YT.mine = {
    start(i, s) {
      gateSet();
      if (!yst.heard) { ysend('play'); return; }   // (pressed before the app's first word: its session decides)
      if (!yst.session) {
        // no session (the record lowered a moment ago goes back up; it comes down when YouTube Music really plays)
        setTimeout(() => { if (ytmOn() && L.playing && !yst.session) yPauseFollow(); }, 0);
        if (yst.fix === 'notices' || yst.fix === 'store') { say(yst.line, 3600); return; }
        // its session gone (■ in its app, its notification swiped, the app closed in the background): a play key to YouTube Music
        // itself first, which resumes the song and the queue it had; what to play only when no session comes of it
        if (yResumeT) return;
        say('유튜브 뮤직을 이어 트는 중…', 2600); ysend('play');
        yResumeT = setTimeout(() => {
          yResumeT = 0;
          if (ytmOn() && !yst.session) { say('유튜브 뮤직에서 틀 것을 고르세요', 3000); openYLibrary(); }
        }, 5000);
        return;
      }
      const at = ypos();
      if (Math.abs((+s || 0) - at) > 2.5 && yst.can.seek) ysend('seek', { ms: Math.round(Math.max(0, +s || 0) * 1000) });
      if (!yst.playing) ysend('play');
    },
    stop() {
      // (leaving YouTube Music, following it, or a skip or a seek under way: not a pause; ■ just sent its own stop)
      if (yQuiet || yFollowing || L.playing || !ytmOn()) return;
      if (ySent === 'stop' && Date.now() - ySentAt < 800) return;
      if (yst.playing) ysend('pause');
    },
    pos: () => ypos()
  };
  /** The place the page last left the paused record at (null while it plays or a new track is put on): moved since, by hand. */
  let yHere = null, yResumeT = 0, ySaidN = -1, yOpenLib = false;
  let ySent = '', ySentAt = 0, yPollT = 0, yAsk = 0, yGot = 0, yQuiet = false, yFollowing = false, yLevels = [], yVolLast = null, yVolSentAt = 0, yVolT = 0, yOwn = 0, yDrawn = '';
  const yNoted = {};
  /**
   * Each ask that says the effect (/ytm/state, /ytm/fx) carries a rising number from the clock (higher after a reload too): the
   * web view hands them to the app on a pool of threads in no order, and a state ask sent while 유튜브 뮤직 was the source, taken
   * after the /ytm/fx that chose 레코드, put the tone back on YouTube Music (YtMusicTone drops one below the last taken).
   */
  let yNum = 0;
  const yN = () => (yNum = Math.max(yNum + 1, Date.now()));
  /** Where YouTube Music is in its track now (seconds): its last word moved on at its speed, never past the record's end. */
  function ypos() {
    if (yst.pos < 0) return 0;
    const p = yst.pos + (yst.rate > 0 ? (performance.now() - yst.t) / 1000 * yst.rate : 0), d = YT.tracks[0].dur;
    return Math.max(0, Math.min(d - 0.25, p));
  }
  const ytArt = () => yst.art ? q('/__gyeot/ytm/art?v=' + encodeURIComponent(yst.art)) : '';
  /** A key to YouTube Music's session (PieceExtras /__gyeot/ytm/do); the page asks how it went a moment later. */
  function ysend(c, extra) {
    ySent = c; ySentAt = Date.now(); ySentLog.push(c + (extra ? ' ' + Object.values(extra).join(' ') : '')); if (ySentLog.length > 50) ySentLog.shift();
    const p = new URLSearchParams(Object.assign({ c }, extra || {}));
    return fetch(q('/__gyeot/ytm/do?' + p.toString()), { cache: 'no-store' }).then(r => r.ok ? r.json() : null).then(j => {
      if (j && j.session === false && j.how !== 'button' && ytmOn()) { say('유튜브 뮤직에서 틀 것을 고르세요', 3000); }
      clearTimeout(yPollT); yPollT = setTimeout(ypoll, 350);
      return j;
    }, () => null);
  }
  /** The page's record stopped because YouTube Music stopped (nothing sent back to it). */
  function yPauseFollow() {
    if (yFollowing) return;
    yFollowing = true;
    Promise.resolve().then(() => L.pause()).catch(() => {}).then(() => { yFollowing = false; });
  }
  /** The page follows what YouTube Music does by itself: it plays (the record lowered there), it paused, its place moved. */
  function yfollow() {
    if (!ytmOn() || L.busy) return;
    if (Date.now() - ySentAt < 2500) return;   // (a key's effect on its way)
    if (yst.playing && !L.playing) { yHere = null; L.setPos(ypos()); L.play(); return; }
    if (!yst.playing && L.playing) { yPauseFollow(); return; }
    if (L.playing) { yHere = null; return; }
    // paused: the place moved here by hand since (the seek strip, the arm set down) goes to YouTube Music; else the page
    // takes YouTube Music's place (moved in its own app)
    if (yst.pos >= 0 && yHere != null && Math.abs(L.songPos - yHere) > 1 && yst.session && yst.can.seek) { yHere = L.songPos; ysend('seek', { ms: Math.round(Math.max(0, L.songPos) * 1000) }); return; }
    if (yst.pos >= 0 && Math.abs(L.songPos - ypos()) > 1) { L.setPos(ypos()); try { L.updateProgress(true); } catch (e) {} }
    yHere = L.songPos;
  }
  /** The one track on YouTube Music's record: the one it plays (a new one: the label, the record's length, the place). */
  function ytrack() {
    const id = yst.id || 'none', T = YT.tracks[0];
    const known = yst.dur > 0, dur = known ? yst.dur : Math.max(240, ypos() + 120);
    YT.title = yst.album ? clip(yst.album, 40) : 'YouTube Music';
    YT.artist = yst.artist || '유튜브 뮤직';
    YT.cat = 'YOUTUBE MUSIC' + (yst.qtitle ? ' · ' + clip(yst.qtitle, 28) : '');
    if (T.id === id && T.title === (yst.title || T.title)) {
      if (Math.abs(T.dur - dur) > 0.5 && (known || dur > T.dur)) { T.dur = dur; YT.total = Math.max(1, dur); yHere = null; if (ytmOn()) { L.applyAlbum(); L.refreshTrackUI(); } }
      return false;
    }
    YT.tracks = [{ id, title: yst.title || (id === 'none' ? '유튜브 뮤직' : '제목 없는 곡'), artist: yst.artist, dur, bars: 1, art: !!yst.art }];
    YT.starts = [0]; YT.total = Math.max(1, dur); yHere = null;
    if (ytmOn()) { L.setTrack(0, true); L.setPos(ypos()); L.applyAlbum(); L.refreshTrackUI(); }
    return true;
  }
  /** What the app says of YouTube Music, taken in: the track, the place, playing or not, the volume, the VU levels. */
  function yapply(j) {
    if (!j || typeof j !== 'object') return;
    if (j.locked) { Object.assign(yst, { line: '잠금을 풀면 보여요', fix: '' }); drawBar(); return; }
    const was = JSON.stringify([yst.id, yst.playing, yst.line, yst.art, yst.at, yst.queue.length, yst.title, yst.fix, yst.session]);
    for (const k of ['app', 'access', 'session', 'playing', 'state', 'id', 'title', 'artist', 'album', 'art', 'dur', 'pos', 'rate', 'at', 'shared', 'qtitle', 'line', 'fix', 'vol', 'vu']) if (j[k] !== undefined) yst[k] = j[k];
    yst.can = j.can || {}; yst.queue = Array.isArray(j.queue) ? j.queue : []; yst.t = performance.now(); yst.heard = true;
    // how the tone on YouTube Music's sound went (YtMusicTone): shown by the 효과 chip's one icon, never said on the bar
    // (준: "소리번호를 보여주지 않는다 메세지가 어색하고 너무 길어", "심플하게", "아이콘하나로 표시")
    if (j.tone && typeof j.tone === 'object') { yst.tone = j.tone; drawTone(); }
    if (Array.isArray(j.lv) && j.lv.length) {
      // the levels of the last moments, played out over the next quarter second (50 ms each)
      const t0 = performance.now(); j.lv.forEach((db, i) => yLevels.push({ at: t0 + i * 50, db: +db }));
      if (yLevels.length > 60) yLevels.splice(0, yLevels.length - 60);
    }
    // a start it quietly ignored (the app opened it in YouTube Music instead, or could not): said once
    if (typeof j.saidN === 'number') { if (ySaidN >= 0 && j.saidN !== ySaidN && j.said) { say(j.said, 3600); note(j.said); } ySaidN = j.saidN; }
    ytrack();
    if (yOpenLib) { yOpenLib = false; if (source === 'ytm' && yst.app && yst.access && !yst.session) setTimeout(openYLibrary, 0); }
    // the phone's media volume on the knob (not while the knob was just turned here)
    if (j.vol >= 0 && ytmOn() && Date.now() - yVolSentAt > 1500 && Math.abs(L.vol - j.vol) > 0.02 && L.setVolume) { yVolLast = j.vol; L.setVolume(j.vol); }
    yfollow();
    if (JSON.stringify([yst.id, yst.playing, yst.line, yst.art, yst.at, yst.queue.length, yst.title, yst.fix, yst.session]) !== was) window.__gyTrack();   // (the bar, the label, the list, the 3D decks' labels)
  }
  /** Asks the app about YouTube Music while it is the source: once a second in sight, faster while the VU meters read levels. */
  async function ypoll() {
    clearTimeout(yPollT);
    if (!host || source !== 'ytm' || document.hidden) return;
    const seen = inSight !== false && framing();
    const lv = ytmOn() && seen && yst.playing && (yst.vu === 'level' || yst.vu === 'off') ? 1 : 0;
    // (asks can overlap: a key's follow-up, the page shown again; an answer older than one already taken is dropped, else the
    // record would bounce back to what YouTube Music did a moment before)
    const n = ++yAsk;
    let j = null;
    try { j = await (await fetch(q('/__gyeot/ytm/state?lv=' + lv + '&fx=' + fxWord() + '&bass=' + bassNow().toFixed(3) + '&n=' + yN()), { cache: 'no-store' })).json(); } catch (e) { j = null; }
    if (j && n > yGot) { yGot = n; yapply(j); if (yBehind && n >= yBehindFrom) ycaughtUp(); }
    if (n !== yAsk) return;   // (a later ask schedules the next one)
    if (source === 'ytm' && !document.hidden) { clearTimeout(yPollT); yPollT = setTimeout(ypoll, lv ? 250 : seen ? 1000 : 4000); }
  }
  // Hidden (another app, the screen off) the page is not asked about YouTube Music and so cannot follow it: its own sound (shut
  // by the gate anyway) is suspended until it is seen again, and the first answer then puts the record where YouTube Music is.
  // Seen again, the page is behind YouTube Music until its first answer is in: the texture stays shut until then and for the
  // catch-up the page plays (a pause that happened while it was away lowers no needle and clunks no key into the speaker, and
  // the surface does not run over a song that already stopped).
  let ySlept = null, yBehind = false, yBehindFrom = 0, yBehindT = 0;
  document.addEventListener('visibilitychange', () => {
    const c = L.actx;
    if (document.hidden) {
      if (source === 'ytm' && c && c.state === 'running') { ySlept = c; c.suspend().catch(() => {}); }
      return;
    }
    if (source === 'ytm') { yBehind = true; yBehindFrom = yAsk + 1; clearTimeout(yBehindT); texSet(); }
    if (ySlept) { const was = ySlept; ySlept = null; if (was === L.actx && was.state === 'suspended') was.resume().catch(() => {}); }
    if (source === 'ytm') ypoll();
  });
  /** The first answer since the page was seen again is in: the texture opens once the record has followed (playing or not). */
  function ycaughtUp() {
    clearTimeout(yBehindT);
    const t0 = performance.now();
    const look = () => {
      if (!yBehind) return;
      const settled = !L.busy && !yFollowing && !!L.playing === !!yst.playing;
      if (settled || performance.now() - t0 > 6000) { yBehindT = setTimeout(() => { yBehind = false; texSet(); }, settled ? 900 : 0); return; }
      yBehindT = setTimeout(look, 150);
    };
    look();
  }
  /** A word said once (a knob or a meter that cannot reach YouTube Music's sound). */
  function yNote(kind) {
    // BASS: on YouTube Music's own sound while the app's tone is on it (sent with the next ask, now); said only when it cannot be
    // (said refused only when the app says the phone refused or another app holds it: waiting for it to play, or before the
    // first answer, nothing is refused and the knob's value goes with the next ask)
    // (when it cannot reach — 효과 off, or the phone refused — the 효과 chip's icon already shows it: nothing said)
    if (kind === 'bass') { if (fxOn) { clearTimeout(yPollT); yPollT = setTimeout(ypoll, 150); } return; }
    const W = { vu: 'VU: 유튜브 뮤직 소리 크기를 읽지 못해 재생 중인지만 보여요' };
    if (!W[kind] || (yNoted[kind] && Date.now() - yNoted[kind] < 20000)) return;
    yNoted[kind] = Date.now(); say(W[kind], 3600);
  }

  /**
   * The gate after the piece's master: the page's own music (its records, 내 음악, everything through the master) shut while
   * YouTube Music is the source (the meters before it read on). The texture goes round it (texNode).
   */
  function gateNode() {
    const c = L.actx, m = L.master;
    if (!c || !m) return null;
    if (!gate || gate.context !== c) {
      gate = c.createGain(); gate.gain.value = source === 'ytm' ? 0 : 1;
      try { m.disconnect(c.destination); } catch (e) { /* (not there) */ }
      m.connect(gate); gate.connect(c.destination);
    }
    return gate;
  }
  /*
    The texture on YouTube Music (준: "유튜브뮤직은 턴테이블 효과가 안돼"): the record's surface (the piece's own crackle), the needle
    landing and lifting, and on the cassette its hiss, hum, keys, latches and door, played over YouTube Music's sound while it
    really plays (the page follows its playing: the needle lands when it starts, lifts when it pauses, the surface and the hiss
    run only between). Those sounds go into texIn, which feeds both the master (heard there with the page's own records, as
    before) and tex, a way round the gate straight to the speaker that is open only while 유튜브 뮤직 is the source and 효과 is
    on; the page's music never goes that way. tex's level puts the sounds against YouTube Music's own (the app's ml, from the
    Visualizer, or a −14 LUFS song's level when it reads none) as they sit against the page's records (M_IN, tape.js's LEVEL),
    so never louder than on the records. Web Audio joins no media session in Chromium (only media elements do), so the texture
    takes no audio focus from YouTube Music; the app is told src=ytm and holds none either (LpPlayback).
  */
  const M_IN = -18.7;
  let tex = null, texIn = null, texCrackle = null, texAt = -1;
  function texNode() {
    const c = L.actx, m = L.master;
    if (!c || !m) return null;
    if (!tex || tex.context !== c) {
      tex = c.createGain(); tex.gain.value = 0; tex.connect(c.destination);
      texIn = c.createGain(); texIn.connect(m); texIn.connect(tex);
      texAt = -1; texCrackle = null;
    }
    // the piece's surface noise to it too (its level is the piece's setSurface, by the record's crackle: YT's while 효과 is on)
    if (L.crackleGain && texCrackle !== L.crackleGain) { try { L.crackleGain.connect(tex); texCrackle = L.crackleGain; } catch (e) {} }
    return texIn;
  }
  /** tex's level now: open only with 유튜브 뮤직 and 효과 on, at YouTube Music's level against the records'. */
  const texWant = () => source === 'ytm' && fxOn && ytmOn() && !yBehind ? Math.pow(10, ((+((yst.tone || {}).ml) || -18) - M_IN) / 20) : 0;
  function texSet() {
    if (!texNode()) return;
    const v = texWant();
    if (Math.abs(v - texAt) < 0.01 && !(v === 0 && texAt !== 0)) return;
    texAt = v; const t = L.actx.currentTime;
    tex.gain.cancelScheduledValues(t);
    if (!v && yBehind) tex.gain.setValueAtTime(0, t);   // (behind: shut at once, not faded, before the context runs again)
    else tex.gain.setTargetAtTime(v, t, v ? 0.6 : 0.03);
  }
  // (the surface as on the dustiest of the page's records, 1.15: it has to be heard over a whole song mastered loud, never over the song)
  const YT_CRACKLE = 1.15;
  YT.crackle = fxOn ? YT_CRACKLE : 0;
  /** 효과 on or off (the chip): the texture and the app's tone with it, kept; off lets the tone go at once. */
  function setFx(on) {
    fxOn = !!on; kept.set('gy.lp.ytmFx', fxOn ? '1' : '0');
    YT.crackle = fxOn ? YT_CRACKLE : 0;
    drawSrc(); texSet();
    if (ytmOn() && L.setSurface && L.actx) try { L.setSurface(!!L.playing); } catch (e) {}
    if (window.__gyTape && window.__gyTape.on && window.__gyHiss) try { window.__gyHiss(!!L.playing && fxOn); } catch (e) {}
    yfx(); say(fxOn ? '효과 켬 · ' + (shownMachine() === 'tape' ? '테이프' : '레코드') + ' 소리를 유튜브 뮤직에 입혀요' : '효과 끔 · 유튜브 뮤직 원래 소리', 2400);
  }
  /** What the app is told of the effect (YtMusicTone): the machine's, or off; the cassette's BASS knob. */
  const fxWord = () => source === 'ytm' && fxOn ? (shownMachine() === 'tape' ? 'tape' : 'lp') : 'off';
  const bassNow = () => shownMachine() === 'tape' && window.__gyTape && isFinite(window.__gyTape.bass) ? window.__gyTape.bass : 0.5;
  /** The effect said at once (레코드 chosen, 효과 turned, the page going): the app lets the tone go or sets it without waiting. */
  function yfx(keep) {
    if (!host) return;
    const p = new URLSearchParams({ fx: fxWord(), bass: bassNow().toFixed(3), src: source, n: yN() });
    try { fetch(q('/__gyeot/ytm/fx?' + p.toString()), { cache: 'no-store', keepalive: !!keep }).catch(() => {}); } catch (e) {}
  }
  function gateSet() {
    const g = gateNode(); if (!g) return;
    const v = source === 'ytm' ? 0 : 1;
    if (g.__v !== v) { g.__v = v; g.gain.cancelScheduledValues(L.actx.currentTime); g.gain.setTargetAtTime(v, L.actx.currentTime, v ? 0.02 : 0.004); }
    texSet();
  }

  /** The source: the page's own records and 내 음악, or YouTube Music (its record on the platter; leaving it pauses nothing). */
  async function setSource(s, byHand) {
    s = s === 'ytm' && host ? 'ytm' : 'page';
    if (s === 'ytm' && byHand) yOpenLib = true;   // (chosen by hand with nothing playing: the sheet on 보관함, once YouTube Music has answered)
    if (s === source && (s === 'page' || ytmOn() || L.busy)) { drawSrc(); return; }
    const from = source;
    source = s; kept.set('gy.lp.src', s); ySeen = false; drawSrc(); gateSet(); root.classList.toggle('gy-ytm', s === 'ytm');
    if (s === 'ytm') {
      if (L.albumIdx !== ytIdx() && L.albumIdx >= 0 && L.albumIdx < 4) yOwn = L.albumIdx;
      ypoll();
      yQuiet = true;
      try {
        await idle(); if (L.playing) await L.pause(); await idle();
        if (source === 'ytm' && ytIdx() >= 0 && L.albumIdx !== ytIdx()) await L.changeAlbum(ytIdx());
        await idle();
      } finally { yQuiet = false; }
      if (source === 'ytm') { ytrack(); yHere = null; L.setPos(ypos()); yfollow(); }
    } else if (from === 'ytm') {
      clearTimeout(yPollT);
      yfx();   // (the tone on YouTube Music's sound let go at once)
      // (YouTube Music plays on: going back to the records is not a pause; ▶ on a record takes the sound, as any music does)
      yQuiet = true;
      try { await idle(); if (L.playing) await L.pause(); await idle(); if (L.albumIdx === ytIdx()) await L.changeAlbum(ALBUMS[yOwn] && ALBUMS[yOwn] !== YT ? yOwn : 0); }
      finally { yQuiet = false; }
    }
    window.__gyTrack(); if (!sheet.hidden) drawSheet(true);
  }
  // Another record put on by hand (its sleeve, a key) while YouTube Music was on: the page's own music is the source again.
  trackFns.add(() => {
    if (source !== 'ytm' || yQuiet || ytIdx() < 0) return;
    if (L.albumIdx === ytIdx()) { ySeen = true; return; }
    if (!ySeen || L.busy) return;
    source = 'page'; kept.set('gy.lp.src', 'page'); drawSrc(); gateSet(); root.classList.remove('gy-ytm'); clearTimeout(yPollT); yfx();
  });

  /* the source's pill: 레코드 · 유튜브 뮤직, first in the page's one row of choices (the machine's after it), and the 효과 chip
     after it while 유튜브 뮤직 is chosen: the turntable's or the cassette's sound on YouTube Music, on by default, kept */
  const srcEl = document.createElement('span'); srcEl.className = 'gy-src'; srcEl.setAttribute('role', 'radiogroup'); srcEl.setAttribute('aria-label', '음악');
  srcEl.innerHTML = '<button type="button" role="radio" data-src="page">레코드</button><button type="button" role="radio" data-src="ytm">유튜브 뮤직</button>';
  srcEl.addEventListener('click', e => { const b = e.target.closest('[data-src]'); if (b) setSource(b.dataset.src, true); });
  const fxEl = document.createElement('button'); fxEl.type = 'button'; fxEl.className = 'gy-fx'; fxEl.hidden = true;   // (until the app answers: none outside it)
  fxEl.textContent = '효과'; fxEl.setAttribute('aria-label', '턴테이블·카세트 효과');
  fxEl.addEventListener('click', () => setFx(!fxOn));
  ctlsEl.insertBefore(srcEl, tabsEl); ctlsEl.insertBefore(fxEl, tabsEl);
  function drawSrc() {
    for (const b of srcEl.children) { const on = b.dataset.src === source; b.setAttribute('aria-checked', String(on)); b.tabIndex = on ? 0 : -1; }
    fxEl.setAttribute('aria-pressed', String(fxOn)); fxEl.hidden = !host || source !== 'ytm'; drawTone();
  }
  /** The 효과 chip's icon says how the tone went: a lit dot on YouTube Music's own sound (or waiting), a dot with a ring when it
   *  is on the phone's whole sound (directions too), a hollow ring when only the record's sounds play (refused, or another
   *  equalizer holds it). The words stay in the chip's label for a screen reader, not on the bar. */
  function drawTone() {
    const how = fxOn ? ((yst.tone || {}).how || '') : 'off', words = fxOn ? (yst.tone || {}).line || '' : '';
    fxEl.dataset.tone = how === 'global' ? 'global' : how === 'refused' || how === 'lost' ? 'none' : how === 'off' ? 'off' : 'on';
    fxEl.setAttribute('aria-label', '턴테이블·카세트 효과' + (words ? ' · ' + words : '')); fxEl.title = words;
  }
  /** Once the app has answered (the page is in the app): the pill, and YouTube Music if it was the source last time. */
  function ysetup() { if (!host) return; root.classList.add('gy-hassrc'); drawSrc(); layout(); root.classList.toggle('gy-ytm', source === 'ytm'); if (source === 'ytm') ypoll(); }
  /** YouTube Music put on as kept, once: when its record is first there (the first list, or the first after a lock). */
  let yBegun = false;
  function ystart0() { if (yBegun || !host || ytIdx() < 0) return; yBegun = true; if (source === 'ytm') { source = 'page'; setSource('ytm'); } }

  /* the bar, the label, the cassette's label */
  function ytBar() {
    const T = YT.tracks[0], on = ytmOn();
    const words = !yst.heard ? '유튜브 뮤직' : yst.line ? yst.line : T.id !== 'none' ? T.title + (T.artist ? ' · ' + T.artist : '') : '유튜브 뮤직';
    barN.textContent = on && yst.playing ? '♪' : '';
    barT.textContent = words;
    bar.querySelector('.gy-title').setAttribute('aria-label', '유튜브 뮤직 · ' + words + '. 눌러서 목록');
  }
  const ytLabelWords = () => yst.playing ? 'NOW PLAYING' : yst.session ? 'PAUSED' : 'YOUTUBE MUSIC';
  function ytLabel() {
    const svg = document.querySelector('#record svg.label'); if (!svg || !host || ytIdx() < 0) return;
    let g = $('lab' + ytIdx());
    if (!g) {
      g = document.createElementNS(SVGNS, 'g'); g.id = 'lab' + ytIdx(); g.setAttribute('font-family', 'Palatino Linotype, P052, Georgia, serif');
      g.innerHTML = '<circle r="100" fill="#6e1714"/><circle r="100" fill="none" stroke="#1c0706" stroke-width="3"/><circle r="94" fill="none" stroke="#e9d9b8" stroke-width="1.1" stroke-opacity=".8"/>'
        + '<circle r="56" fill="none" stroke="#efe6d8" stroke-opacity=".28" stroke-width=".7"/>'
        + '<clipPath id="lab4clip"><circle cy="-26" r="25"/></clipPath>'
        + '<g id="lab4note" transform="translate(0 -26)"><circle r="14" fill="#efe6d8"/><path d="M-4.5 -7v14l12 -7z" fill="#6e1714"/></g>'
        + '<image id="lab4art" x="-25" y="-51" width="50" height="50" clip-path="url(#lab4clip)" preserveAspectRatio="xMidYMid slice" style="display:none"/>'
        + '<text font-size="9.4" letter-spacing="2.4" fill="#efe6d8"><textPath href="#arcTop" startOffset="25%" text-anchor="middle">YOUTUBE MUSIC · 유튜브 뮤직</textPath></text>'
        + '<text font-size="6.4" letter-spacing="1.6" fill="#e9d9b8"><textPath href="#arcBot" startOffset="25%" text-anchor="middle">PLAYED BY YOUR YOUTUBE MUSIC APP</textPath></text>'
        + '<text id="lab4t" y="22" text-anchor="middle" font-size="8.2" font-style="italic" fill="#efe6d8"></text>'
        + '<text id="lab4a" y="32" text-anchor="middle" font-size="6.2" fill="#efe6d8" fill-opacity=".72"></text>'
        + '<text id="lab4s" y="44" text-anchor="middle" font-size="6.2" letter-spacing="1.6" fill="#e9d9b8"></text>';
      svg.appendChild(g);
    }
    g.style.display = L.albumIdx === ytIdx() ? '' : 'none';
    const T = YT.tracks[0];
    $('lab4t').textContent = T.id !== 'none' ? clip(T.title, 24) : '유튜브 뮤직';
    $('lab4a').textContent = T.id !== 'none' ? clip(T.artist, 30) : '';
    $('lab4s').textContent = ytLabelWords();
    const art = $('lab4art'), pic = ytArt();
    if (pic) { if (art.getAttribute('href') !== pic) art.setAttribute('href', pic); art.style.display = ''; $('lab4note').style.display = 'none'; }
    else { art.removeAttribute('href'); art.style.display = 'none'; $('lab4note').style.display = ''; }
  }
  /** The cassette's paper label (tape.js): the track and what comes after it in the queue, in ballpoint. */
  function ytTape() {
    const T = YT.tracks[0], lines = [];
    if (yst.shared) for (let i = yst.at; i < yst.queue.length && lines.length < 4; i++) lines.push(yst.queue[i].title);
    else if (T.id !== 'none') lines.push(T.title);
    return { id: T.id, title: T.id !== 'none' ? T.title : '유튜브 뮤직', artist: T.artist || '', lines };
  }

  /*
    the sheet with 유튜브 뮤직 (준: "유튜브 뮤직 가져오는게 어렵고", "리스트 눌러도 재생이 안돼"): its head says what YouTube Music
    plays from and ends with a small switcher, 대기열 | 보관함 | 찾기:
      대기열: YouTube Music's queue, the playing one marked; a tap plays that row (the app tries each way YouTube Music takes:
              YtMusicLink.pickRow), marked only once the session says it plays;
      보관함: what of his library this app can play: 좋아요 표시한 음악, 내 슈퍼믹스, YouTube Music's own browse tree when it answers
              this app (it may keep it for Android Auto: then one line says so), and 보관함의 재생목록, opened in his app;
      찾기:   a name, and the songs YouTube's search finds (no login), each played in his YouTube Music by its address.
    Choosing 유튜브 뮤직 with nothing playing opens the sheet on 보관함. The line and its one tap (알림 접근, the Play Store) stay.
  */
  const YVIEWS = [['queue', '대기열'], ['library', '보관함'], ['find', '찾기']];
  let yview = 'queue', yWant = '', yLib = null, yLibIn = '', yLibT = 0, yLibTries = 0, yLibAsking = null, yFound = null, yFindQ = '', yFinding = false, yGoing = null, yKept = null;
  /**
   * The queue the sheet shows: the session's, or while YouTube Music shares none for a moment (it skips: 12/6 04:30 녹화, the
   * sheet folded to one row and back at each step of a row on its way) the last one it shared, while a row is on its way or for
   * 3 s; its playing row then is the one with the session's title. null: none (just the song).
   */
  function yQueue() {
    if (yst.shared) { yKept = { queue: yst.queue, at: yst.at, t: Date.now() }; return { queue: yst.queue, at: yst.at, kept: false }; }
    if (!yst.session || !yKept || !(yGoing || Date.now() - yKept.t < 3000)) return null;
    const at = yKept.queue.findIndex(it => it.title && it.title === yst.title);
    return { queue: yKept.queue, at: at >= 0 ? at : yKept.at, kept: true };
  }
  function drawYt(scroll) {
    chipsEl.innerHTML = '';
    headEl.querySelectorAll('.gy-sound,.gy-ytgo,.gy-yview').forEach(b => b.remove());
    const v = yview;
    const yq = yQueue();
    aboutEl.textContent = v === 'queue' ? 'YouTube Music' + (yst.qtitle ? ' · ' + yst.qtitle : '') + (yq ? ' · ' + yq.queue.length + '곡' : '')
      : v === 'library' ? 'YouTube Music · 내 보관함' : 'YouTube Music · 곡 찾기';
    const sw = document.createElement('span'); sw.className = 'gy-sound gy-yview'; sw.setAttribute('role', 'tablist'); sw.setAttribute('aria-label', '유튜브 뮤직 목록');
    sw.innerHTML = YVIEWS.map(([k, w]) => '<button type="button" role="tab" data-yv="' + k + '" aria-selected="' + (k === v) + '" aria-checked="' + (k === v) + '">' + w + '</button>').join('');
    headEl.appendChild(sw);
    const fixes = { notices: '알림 접근 허용', store: 'Play 스토어에서 받기' };
    addsEl.innerHTML = fixes[yst.fix] ? '<button type="button" class="gy-add gy-ytfix" data-fix="' + yst.fix + '">' + fixes[yst.fix] + '</button>' : '';
    if (v === 'find') addsEl.insertAdjacentHTML('beforeend', '<form class="gy-ysearch"><input type="search" enterkeyhint="search" placeholder="곡·가수 이름" aria-label="곡이나 가수 이름" maxlength="80" value="' + esc(yFindQ) + '"><button type="submit">찾기</button></form>');
    if (v === 'queue') noteEl.textContent = noteWords || yst.line || (yst.session && !yq ? '유튜브 뮤직이 대기열을 알려 주지 않아 지금 곡만 보여요' : '');
    else if (v === 'library') noteEl.textContent = noteWords || (yst.fix && yst.fix !== 'menu' ? yst.line : '') || (yLib && yLib.line) || '';
    else noteEl.textContent = noteWords || (yFound && yFound.why) || '';
    let html = '';
    const row = (attrs, num, title, sub, cur) => '<li><button type="button" class="gy-row" ' + attrs + ' aria-current="' + !!cur + '"><span class="gy-num">' + num + '</span><span class="gy-ttl"><b>' + esc(title) + '</b>'
      + (sub ? '<small>' + esc(sub) + '</small>' : '') + '</span><span class="gy-dur"></span></button></li>';
    if (v === 'queue') {
      // (no session: nothing to show but why, and where to pick something)
      const rows = !yst.session ? [] : yq ? yq.queue : [{ id: -1, title: YT.tracks[0].title, artist: YT.tracks[0].artist }];
      if (!yst.session) html += '<li class="gy-empty">유튜브 뮤직이 지금 아무것도 틀지 않아요 · 보관함이나 찾기에서 골라 주세요</li>';
      const n = Math.min(rows.length, shown);
      // (the row on its way, by its id while that row is still the same song, else by its title: a queue may number its rows afresh)
      const idHolds = !!yGoing && rows.some(r => +r.id === yGoing.id && r.title === yGoing.title);
      for (let k = 0; k < n; k++) {
        const it = rows[k], cur = yq ? k === yq.at : true;
        const going = !!yGoing && !cur && (idHolds ? +it.id === yGoing.id : !!yGoing.title && it.title === yGoing.title);
        html += '<li><button type="button" class="gy-row' + (going ? ' gy-going' : '') + '" data-q="' + (+it.id) + '" aria-current="' + cur + '"' + (going ? ' aria-busy="true"' : '') + '>'
          + '<span class="gy-num">' + (going ? '…' : k + 1) + '</span><span class="gy-ttl"><b>' + esc(it.title || '제목 없는 곡') + '</b>' + (it.artist ? '<small>' + esc(it.artist) + '</small>' : '') + '</span>'
          + '<span class="gy-dur">' + (cur && yst.dur > 0 ? fmt(yst.dur) : '') + '</span></button></li>';
      }
      if (rows.length > n) html += '<li><button type="button" class="gy-more">' + (rows.length - n) + '곡 더 보기</button></li>';
    } else if (v === 'library') {
      if (yLibIn) html += row('data-lback="1"', '‹', '처음으로', '', false);
      else for (const l of (yLib && yLib.links) || [{ key: 'liked', title: '좋아요 표시한 음악', sub: '' }, { key: 'supermix', title: '내 슈퍼믹스', sub: '' }, { key: 'library', title: '보관함의 재생목록', sub: '유튜브 뮤직 앱에서 열어요' }])
        html += row('data-start="' + esc(l.key) + '"', l.plays === false ? '↗' : '▶', l.title, l.sub, false);
      for (const it of (yLib && yLib.items) || []) html += row(it.kind === 'play' ? 'data-play="' + esc(it.id) + '"' : 'data-lin="' + esc(it.id) + '"', it.kind === 'play' ? '▶' : '›', it.title, it.sub, false);
      if (!yLib || yLib.browse === 'trying') html += '<li class="gy-empty">유튜브 뮤직 보관함을 묻는 중…</li>';
    } else {
      if (yFinding) html += '<li class="gy-empty">찾는 중…</li>';
      else if (yFound && yFound.items.length) {
        // (an artist the name names first: ≡ all of its songs, then each of them with the artist's songs after it; then the search's)
        const n = Math.min(yFound.items.length, shown);
        for (let k = 0; k < n; k++) { const it = yFound.items[k]; html += row('data-v="' + esc(it.key) + '"' + (it.artist ? ' data-artist="1"' : ''), it.mark === '≡' ? '≡' : '▶', it.title, it.sub, false); }
        if (yFound.items.length > n) html += '<li><button type="button" class="gy-more">' + (yFound.items.length - n) + '곡 더 보기</button></li>';
      }
      else if (!yFound) html += '<li class="gy-empty">곡이나 가수 이름을 넣으면 찾아서 유튜브 뮤직에서 틀어요. 가수 이름이면 그 가수 노래만 이어서 틀 수 있어요. 소리는 유튜브 뮤직 앱에서 나와요.</li>';
    }
    const key = v + '|' + html + '|' + shown;
    if (key !== yDrawn || scroll) { yDrawn = key; listEl.innerHTML = html; }
    if (scroll) { const cur = listEl.querySelector('[aria-current="true"]'); listEl.scrollTop = cur ? Math.max(0, cur.parentNode.offsetTop - listEl.offsetTop - listEl.clientHeight / 2 + 20) : 0; }
    if (v === 'library' && !yLib && !yLibT && yLibAsking !== yLibIn) loadLib();
  }
  function setYView(k, scroll) { if (!YVIEWS.some(x => x[0] === k)) return; yview = k; note(''); shown = 40; yDrawn = ''; if (k === 'library') { yLib = null; yLibTries = 0; } drawSheet(scroll !== false); }
  /** The sheet open on 보관함 (YouTube Music chosen with nothing playing, ▶ with nothing to resume). */
  function openYLibrary() { yWant = 'library'; if (sheet.hidden) openSheet(ytIdx()); else { yview = 'library'; yWant = ''; yLibIn = ''; yLib = null; yLibTries = 0; drawSheet(true); } }
  async function loadLib() {
    clearTimeout(yLibT); yLibT = 0;
    // (one ask a folder at a time; an answer for a folder no longer open, as the root's arriving after a folder was opened, is dropped)
    const folder = yLibIn; yLibAsking = folder;
    let j = null;
    try { j = await (await fetch(q('/__gyeot/ytm/menu?in=' + encodeURIComponent(folder)), { cache: 'no-store' })).json(); } catch (e) { j = null; }
    if (yLibAsking === folder) yLibAsking = null;
    if (folder !== yLibIn) { if (!sheet.hidden && source === 'ytm') drawSheet(false); return; }
    if (sheet.hidden || source !== 'ytm') return;
    yLib = j && !j.locked ? j : { browse: 'none', items: [], links: null, line: '' };
    if (yLib.browse === 'trying' && yLibTries++ < 8) yLibT = setTimeout(loadLib, 900);
    drawSheet(false);
  }
  async function yfind(words) {
    yFindQ = String(words || '').trim().slice(0, 80); if (!yFindQ) return;
    yFinding = true; yFound = null; drawSheet(false);
    let j = null;
    try { j = await (await fetch(q('/__gyeot/ytm/find?q=' + encodeURIComponent(yFindQ)), { cache: 'no-store' })).json(); } catch (e) { j = null; }
    yFinding = false; yFound = j && Array.isArray(j.items) ? j : { items: [], why: '찾지 못했어요' }; shown = 40;
    drawSheet(true);
  }
  /** A row of the queue: played (the app's ways), marked as on its way until the session says it plays, or said why not. */
  function ypick(id) {
    if (id < 0) { if (!yst.playing) ysend('play'); return; }
    const at = yst.queue.findIndex(it => +it.id === id);
    if (at >= 0 && at === yst.at) { if (!yst.playing) ysend('play'); return; }
    yGoing = { id, at: Date.now(), title: (yst.queue[at] || {}).title || '' }; drawSheet(false);
    say('\'' + clip((yst.queue[at] || {}).title || '고른 곡', 20) + '\'(으)로 넘기는 중…', 2400);
    ysend('queue', { id });
    // (marked until the session plays it, or the app says no way did (its line, saidN), or 30 s: the app tries skipToQueueItem,
    // a song at a time, its media id and a search, the last two loading from the network for up to 5 s each)
    yGoing.said = ySaidN;
    const done = () => { if (!yGoing || yGoing.id !== id) return;
      const now = yst.shared ? yst.queue[yst.at] : null;
      if (now && +now.id === id && now.title === yGoing.title || yGoing.title && yst.title === yGoing.title) { yGoing = null; drawSheet(false); return; }
      if (Date.now() - yGoing.at > 30000 || (ySaidN !== yGoing.said && yGoing.said >= 0)) { yGoing = null; drawSheet(false); return; } setTimeout(done, 400); };
    setTimeout(done, 400);
  }
  headEl.addEventListener('click', e => { const b = e.target.closest('[data-yv]'); if (b) { e.stopPropagation(); setYView(b.dataset.yv); } });
  addsEl.addEventListener('click', e => {
    const f = e.target.closest('.gy-ytfix'); if (!f) return;
    e.stopImmediatePropagation();
    fetch(q('/__gyeot/ytm/' + (f.dataset.fix === 'store' ? 'store' : 'allow')), { cache: 'no-store' }).catch(() => {});
    note(f.dataset.fix === 'store' ? 'Play 스토어를 열어요' : '알림 접근을 허용하면 바로 보여요');
  }, true);
  addsEl.addEventListener('submit', e => { e.preventDefault(); const i = addsEl.querySelector('.gy-ysearch input'); if (i) { i.blur(); yfind(i.value); } });
  listEl.addEventListener('click', e => {
    if (source !== 'ytm') return;
    const b = e.target.closest('.gy-row'); if (!b) return;
    if (b.dataset.lback) { e.stopImmediatePropagation(); yLibIn = ''; yLib = null; yLibTries = 0; drawSheet(true); return; }
    if (b.dataset.lin) { e.stopImmediatePropagation(); yLibIn = b.dataset.lin; yLib = null; yLibTries = 0; drawSheet(true); return; }
    if (b.dataset.play) { e.stopImmediatePropagation(); ystart({ key: 'id:' + b.dataset.play }); return; }
    if (b.dataset.start) { e.stopImmediatePropagation(); ystart({ key: b.dataset.start }); return; }
    if (b.dataset.v) { e.stopImmediatePropagation(); ystart({ key: b.dataset.v }); }
  }, true);
  async function ystart(p) {
    note('유튜브 뮤직에서 트는 중…');
    let j = null;
    try { j = await (await fetch(q('/__gyeot/ytm/start?' + new URLSearchParams(p).toString()), { cache: 'no-store' })).json(); } catch (e) { j = null; }
    note(j && j.ok ? (j.how === 'app' ? '유튜브 뮤직 앱에서 틀어요 · 재생되면 이 판으로 돌아와요' : '유튜브 뮤직에서 틀어요') : (j && j.say) || '틀지 못했어요');
    ySentAt = Date.now(); clearTimeout(yPollT); yPollT = setTimeout(ypoll, 600);
    if (j && j.ok && p.key !== 'library') { yview = 'queue'; setTimeout(() => { if (!sheet.hidden && source === 'ytm') drawSheet(true); }, 1500); }
  }

  /* each frame while it shows YouTube Music: the gate, the VOLUME knob as the phone's media volume, the VU meters */
  const vuL = $('ndL'), vuR = $('ndR');
  let yVuSince = 0;
  const yAngle = db => { if (!(db > -90)) return -50; const pct = Math.pow(10, (db + 10) / 20); return -50 + Math.min(1.04, pct / 1.413) * 100; };
  frameFns.add(dt => {
    gateSet();
    if (!ytmOn()) { yVolLast = null; return; }
    // the knob turned here (the amplifier's or the cassette's VOLUME): the phone's media volume, a moment after the turn
    if (yVolLast == null) yVolLast = L.vol;
    else if (Math.abs(L.vol - yVolLast) > 0.004) {
      yVolLast = L.vol; yVolSentAt = Date.now(); clearTimeout(yVolT);
      yVolT = setTimeout(() => fetch(q('/__gyeot/ytm/volume?v=' + L.vol.toFixed(3)), { cache: 'no-store' }).catch(() => {}), 120);
    }
    if (!vuL || !vuR) return;
    // the VU needles: YouTube Music's levels where Android lets them be read, else only that it plays (a steady mark, said once)
    let target = -50;
    if (yst.playing && L.playing) {
      if (yst.vu === 'level') {
        const now = performance.now();
        while (yLevels.length > 1 && yLevels[1].at <= now) yLevels.shift();
        const s = yLevels[0];
        target = s && s.at <= now && now - s.at < 600 ? yAngle(s.db) : -50;
        yVuSince = 0;
      } else {
        target = yAngle(-22);
        if (!yVuSince) yVuSince = performance.now(); else if (performance.now() - yVuSince > 4000 && yst.vu !== 'off') yNote('vu');
      }
    }
    for (let t = Math.min(0.1, dt || 0); t > 1e-4; t -= 0.016) { const h = Math.min(0.016, t); const acc = 190 * (target - yNeedle.a) - 23 * yNeedle.v; yNeedle.v += acc * h; yNeedle.a += yNeedle.v * h; }
    if (yNeedle.a < -52) { yNeedle.a = -52; yNeedle.v = 0; } if (yNeedle.a > 53) { yNeedle.a = 53; yNeedle.v = 0; }
    // (every frame it differs: the piece writes its own needle when its silent meter moves, this goes over it)
    const tr = 'rotate(' + yNeedle.a.toFixed(2) + ' 100 128)';
    if (vuL.getAttribute('transform') !== tr) vuL.setAttribute('transform', tr);
    if (vuR.getAttribute('transform') !== tr) vuR.setAttribute('transform', tr);
  });
  // out of the launcher's sight no frames come: the gate is set from the timer too
  setInterval(() => { if (!framing()) gateSet(); }, 400);

  /* ── for the three.js deck ── */
  const labelKey = () => { const i = L.albumIdx, T = current(); if (ytmOn()) return 'lab' + i + ':' + (T ? T.id : '') + ':' + yst.art + ':' + ytLabelWords(); if (i !== 3) return 'lab' + i; return 'lab3:' + (T ? T.id + ':' + (T.art ? 1 : 0) : ''); };
  const reported = {}, toReport = {};
  window.__gy = {
    version: 1, lp: L,
    onFrame(fn) { frameFns.add(fn); return () => frameFns.delete(fn); },
    onTrack(fn) { trackFns.add(fn); return () => trackFns.delete(fn); },
    state() {
      return { spin: L.spin, omega: L.omega, motorOn: L.motorOn, armAngle: L.arm.angle, armLift: L.arm.lift, albumIdx: L.albumIdx, trackIdx: L.trackIdx,
        songPos: L.songPos, playing: L.playing, busy: L.busy, runout: L.runout, tweening: L.tweening };
    },
    /** The deck's controls as drawn: the pitch fader's knob, deck units from its middle (up is negative), and the anti-skate knob's turn in degrees. */
    controls() { return { fader: -pitch / FADER.most * FADER.travel, skate }; },
    /** The label on the record now: its SVG group (with arcTop/arcBot in the same svg's defs), a key, the file's picture. */
    label() {
      const T = current(), el = $('lab' + L.albumIdx);
      return { album: L.albumIdx, el, svg: el ? el.ownerSVGElement : null, key: labelKey(), art: mineOn() && T && T.art ? q('/__gyeot/music/' + T.id + '/art') : ytmOn() && ytArt() ? ytArt() : null };
    },
    /** The tracks' bands in deck units (radius from the spindle; 300 is the record's edge): lead-in at rOut, run-out below rIn. */
    grooves() {
      const A = ALBUMS[L.albumIdx], r = t => L.R_OUT - (L.R_OUT - L.R_IN) * Math.max(0, Math.min(1, t / A.total));
      return { album: L.albumIdx, rOut: L.R_OUT, rIn: L.R_IN, mine: A === MINE,
        tracks: A.tracks.map((T, k) => ({ r0: r(A.starts[k]), r1: r(A.starts[k] + L.trackDur(A, T)), title: T.title })) };
    },
    /** The deck's frame times, and why the CSS deck took over if it did: each sent once to the app's diagnostic report (when the app is there). */
    report(s) {
      // (each deck its own: the turntable's and the cassette's, d=tape)
      const kind = (s && s.deck === 'tape' ? 'tape:' : 'lp:') + (s && s.css ? 'css' : 'stats');
      if (!s || reported[kind]) return;
      if (!host) { toReport[kind] = toReport[kind] || s; return; }
      reported[kind] = true;
      const p = new URLSearchParams();
      if (s.deck === 'tape') p.set('d', 'tape');
      for (const k of ['avg', 'p95', 'fps', 'pr', 'w', 'h', 'dc', 'tri', 'gpu']) if (s[k] != null && isFinite(s[k])) p.set(k, String(Math.round(s[k] * 100) / 100));
      if (s.css) p.set('css', String(s.css).toLowerCase().replace(/[^a-z0-9 _-]/g, '').slice(0, 40));
      fetch(q('/__gyeot/deck/stats?' + p.toString()), { cache: 'no-store' }).catch(() => {});
    },
    stats: null,
    /** Whether the home screen says the page is in sight (null: nobody says). */
    get shown() { return inSight; },
    /** For checks: the audio element that plays 내 음악, how many frames the piece has run, the tab, 내 음악's sound and its chain, the pitch. */
    audio: player.au,
    get frames() { return frameCount; },
    get tab() { return root.classList.contains('gy-tabbed') ? tab : null; },
    /** The machine shown: 'lp' (the turntable) or 'tape' (the cassette); useDeck chooses it as its pill does. */
    get view() { return shownMachine(); },
    useDeck: k => useDeck(k),
    get routed() { return player.routed; },
    get sound() { return sound; },
    chain: () => player.chain(),
    get pitch() { return pitch; },
    /** For checks: the stylus landings heard, the sound they go through, a hand on the record (its speed), the lands' radii. */
    get drops() { return drops; }, get lifts() { return lifts; },
    get dropNode() { return dropOut; },
    get hand() { return held ? { w: held.w } : null; },
    get coupled() { return coupled; },
    get loud() { return qg; },
    lands: () => lands ? lands.dataset.r : '',
    /** For checks: what the app and the home screen are told, and 내 음악's sides ([from, to) of the whole list) and the one on the platter. */
    state: () => nowState(),
    get sides() { return MINE.sides.map(sd => [sd.from, sd.to]); },
    get side() { return MINE.side; },
    /** For checks: YouTube Music as the page has it (the source, its state, the commands sent, the gate's level, the VU mode). */
    ytm: { get source() { return source; }, get on() { return ytmOn(); }, state: () => Object.assign({}, yst), get sent() { return ySentLog.slice(); },
      get gate() { return gate ? gate.gain.value : null; }, use: s => setSource(s), get needle() { return yNeedle.a; },
      // the texture's way round the gate (its level, its input), 효과, what the app is told, how the tone went
      get tex() { return tex ? tex.gain.value : null; }, get texWant() { return texWant(); }, texIn: () => texNode(), texOut: () => (texNode(), tex), get fx() { return fxOn; }, setFx: on => setFx(on),
      get fxWord() { return fxWord(); }, get tone() { return Object.assign({}, yst.tone || {}); } },
    /** For the cassette (tape.js): the add-on's own pieces it works with. */
    kit: { say, kept, idle, framing, quickly, openSheet, closeSheet, sheetOpen: () => !sheet.hidden, current, mineOn, MINE, sideOf, sideName, q, fmt, clip,
      host: () => host, report: f => report(f), turn, nextSide, get turning() { return turning; }, relayout: () => layout(),
      // YouTube Music (the section above): its keys, its label, a word said once; the gate the page's own sound goes through
      gate: () => gateNode(), fx: () => texNode(), ytm: { on: () => ytmOn(), send: c => ysend(c), skip: d => ysend(d < 0 ? 'previous' : 'next'), note: k => yNote(k), label: () => ytTape() } }
  };
  trackFns.add(() => { drawBar(); label(); marks(); });

  /* ── start ── */
  drawBar();
  if (KEY) {
    fetch(q('/__gyeot/music/list.json'), { cache: 'no-store' }).then(r => r.ok ? r.json() : Promise.reject(r.status)).then(j => {
      host = true;
      for (const k in toReport) window.__gy.report(toReport[k]);
      ysetup();
      if (j && j.locked) { lockedNow(); return; } // opened while locked: the list once it is unlocked
      applyList(j); if (!ALBUMS.includes(MINE)) ALBUMS.push(MINE); if (!ALBUMS.includes(YT)) ALBUMS.push(YT); sleeve(); label(); ystart0();
    }, () => { /* opened outside the app: the three records only */ });
  }
  dispatchEvent(new Event('gy:ready'));
})();
