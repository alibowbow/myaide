/*
  들퍼레's cassette deck for the LP page, beside the turntable (준: "옛날 카세트 플레이어를 설계하고 구현해줘. 턴테이블 탭 옆에 메뉴를 넣고
  바로 전환 가능하게 해줘. 따뜻한 추억에 어울리는 카세트를 3d로 만들고, 오디오 재생·일시정지·정지·되감기와 재생 상태 표시를 구현해줘", "lp와
  같은 재생목록을 공유"). It comes after vinyl.js (window.__gy, its kit) and works only on the piece's hooks for it (H1 tape: the
  piece's own play, pause, skips and record changes run as a tape deck's while the cassette is chosen); without them, nothing.

  One machine more, not a second player: the piece's one transport (the record or 내 음악 on it, the track, the place, playing
  or not, one sound) is what the cassette shows and moves, so the list, the bar, the panel, the keyboard, the notification and
  the turntable all stay the same music, and switching never stops it. What a tape deck does that a turntable does not is
  done here as a tape does it:
    - the keys of a 1970s top-loader (◀◀ 되감기 · ▶ 재생 · ▶▶ 빨리 감기 · ■⏏ 정지·꺼내기 · ❚❚ 일시 정지) on one latch bar: PLAY and
      PAUSE stay down, STOP pops them, STOP on a stopped tape opens the door (the list then picks the tape);
    - winding (no music plays backwards or fast here: the place moves, a motor's whir is heard): from a stop to the face's
      start or end in about ten seconds, stopping there with a clunk; while playing a short search to the song before or after
      (⏮ ⏭ and a picked track too), then it plays from there, a breath of hiss before a record's song;
    - the end of a face is the tape's end (no run-out, no arm going home): 테이프 끝, and ▶ there rewinds first; 내 음악's next side
      is the other face of the same tape (turned over) or the next tape (swapped in);
    - the state, from the piece each frame (never kept apart from it): the keys down, the PLAY and PAUSE lamps, the amber
      window's words and time, the three-drum counter, the reels turning at a C-type cassette's speed (4.76 cm/s on hubs of
      11 mm; the packs growing and shrinking with the place in the face), the tape's hiss and its flutter.
  Every record is a tape dubbed from it ('LP 녹음 · <title>', its tracks in ballpoint), 내 음악's sides are mixtapes (side s is
  tape No. s/2+1, face A or B).

  Light (CLAUDE.md 화면은 가볍게): built when first chosen, drawn only while seen (in view, the page shown, the home screen not
  saying hidden), at most 30 a second and only what changed; nothing while stopped, a lamp's blink while paused; out of sight
  the winds go on from vinyl.js's timer (tick) and the tape's swaps and turns are done at once. The drawing is SVG in layers
  (the deck, the cassette, its door, the counter), so a turning reel repaints little; the cassette and its door move as layers
  of their own. tape3d.js draws the same machine in three.js over it, from the same table (LAY), and this drawing is the
  deck again whenever it cannot (no WebGL, too slow); while it draws, only the keys' states and the amber window's words change here.

  window.__gyTape: on, state(), press(k), command(c), sideEnd(), tick(dt), label(), math, searching, LAY, and for checks
  draws, anims, sound().
*/
(() => {
  'use strict';
  const G = window.__gy, L = window.__lp;
  if (!G || !L || !G.kit || !L.tape || !L.tape.hooks || window.__gyTape) return;
  const K = G.kit, ALBUMS = L.ALBUMS, MINE = K.MINE;
  const $ = id => document.getElementById(id);
  const SVGNS = 'http://www.w3.org/2000/svg';
  const reduce = !!(window.matchMedia && matchMedia('(prefers-reduced-motion: reduce)').matches);
  const clamp = (x, a, b) => Math.max(a, Math.min(b, x));
  const esc = s => String(s == null ? '' : s).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));
  const ease = u => u < 0.5 ? 4 * u * u * u : 1 - Math.pow(-2 * u + 2, 3) / 2;
  /** A seeded random (the same picture and the same sounds every time). */
  const seeded = seed => { let h = seed | 0; return () => { h = (h + 0x6d2b79f5) | 0; let t = Math.imul(h ^ (h >>> 15), 1 | h); t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t; return ((t ^ (t >>> 14)) >>> 0) / 4294967296; }; };

  /*
    The machine in deck units, as the turntable's (1000 × 780 over the box; x across, z down the screen, as the 3D deck's x and
    z), 1 mm = 6.37 units: a compact walnut top-loader. One table for the SVG, the 3D picture and the hit boxes.
  */
  const MM = 6.37;
  const LAY = {
    w: 1000, d: 780, mm: MM,
    cheek: 24, back: 30, lip: 748,                       // walnut at the sides (x 0–24, 976–1000), the back (z 0–30) and the front lip
    plate: [24, 30, 952, 718],                           // the brushed aluminium top: x, z, width, depth
    well: [56, 50, 688, 440],                            // the cassette's well
    door: [56, 50, 688, 440],                            // its smoked acrylic door over it, hinged at its back
    tape: [80, 66, 640, 406],                            // the cassette, 100.4 × 63.8 mm, label up, its open edge to the keys
    hubs: [[266, 262], [534, 262]],                      // 42 mm apart
    window: [216, 200, 368, 122],
    label: [116, 80, 568, 316],
    head: [370, 466, 60, 22], capstan: [600, 478, 5], pinch: [626, 476, 12],   // (inside the well: the 3D deck draws the roller over its bake)
    pinchIn: [-10, -6.5],                                // the roller's travel onto the capstan while the tape plays (12 units)
    counter: [764, 58, 196, 66], reset: [940, 144, 11],
    display: [764, 166, 196, 152],                       // (as wide as the column takes: its words at a size a phone reads)
    leds: { play: [796, 344], pause: [884, 344] },
    // a hexagonal pencil (the one every tape was wound back with), worn down to a stub: its point, its eraser's end, its width
    // (7 mm across, 56 mm long: a real pencil's width; a whole one would not fit the plate)
    pen: [[786, 418], [950, 728], 44],
    nameplate: [600, 753, 300, 22],
    keys: [['rew', 56], ['play', 197], ['ff', 338], ['stop', 479], ['pause', 620]].map(([k, x]) => ({ k, x, z: 560, w: 124, d: 140 }))
  };

  /* ── the tape's physics (a C-type cassette) ── */
  const V = 47.6, RH = 11, TH = 0.018;                  // mm/s at 1⅞ ips; the hub's radius, mm; the tape's thickness, mm
  const math = {
    /** A face of T seconds wound on one hub: its radius, mm. */
    rFull: T => Math.sqrt(RH * RH + V * T * TH / Math.PI),
    /** The two packs at u (0 the face's start, 1 its end), mm: the supply (left) and the take-up (right). */
    packs: (u, T) => { const R = math.rFull(T), k = R * R - RH * RH; u = clamp(u, 0, 1); return { sup: Math.sqrt(RH * RH + (1 - u) * k), take: Math.sqrt(RH * RH + u * k) }; },
    /** A hub's turns a second at the tape's speed on a pack of radius r mm. */
    omega: (r, v = V) => v / (2 * Math.PI * r),
    /** The counter: the take-up reel's turns over two (a real deck's, gear-driven from it): 0 at the face's start. */
    counter: (u, T) => (math.packs(u, T).take - RH) / TH / 2,
    /** How many times real time a wind runs: a whole face in about ten seconds, never slower than 30×. */
    windRate: T => Math.max(30, T / 10),
    /** A search's length, s: short hops quick, the longest 1.4 s. */
    searchTime: dx => clamp(0.4 + Math.abs(dx) / 120, 0.4, 1.4),
    /** The cassette a face fits on: C-20 … C-90 (minutes for both faces). */
    cLen: T => [20, 30, 46, 60, 90, 120].find(c => c * 30 >= T) || 120
  };

  /* ── what is on the deck ── */
  const album = () => ALBUMS[L.albumIdx];
  const mine = () => K.mineOn();
  const faceKey = () => L.albumIdx + ':' + (mine() ? MINE.side : 0);
  const tapeOf = () => mine() ? { no: Math.floor(MINE.side / 2) + 1, face: MINE.side % 2 ? 'B' : 'A' } : { no: 0, face: 'A' };
  const secsOf = sd => { if (!sd) return 0; let s = 0; for (let g = sd.from; g < sd.to; g++) s += MINE.all[g].dur; return s + L.GAP * Math.max(0, sd.to - sd.from - 1); };

  /** The label on the cassette in the deck: handwritten, as a tape dubbed at home is (the 3D deck draws it from this too). */
  function label() {
    const A = album(), t = tapeOf();
    if (!mine()) {
      return { key: 'rec' + L.albumIdx, head: 'LP 녹음 · ' + A.title, lines: A.tracks.map(T => T.title), face: 'A', tape: 'rec' + L.albumIdx, cLen: math.cLen(A.total), art: null };
    }
    const s0 = MINE.side - (MINE.side % 2), len = Math.max(secsOf(MINE.sides[s0]), secsOf(MINE.sides[s0 + 1]));
    const lines = MINE.tracks.slice(0, 4).map(T => T.title);
    return { key: 'mix' + MINE.side + ':' + MINE.tracks.map(T => T.id).join(','), head: 'MIX No.' + t.no + ' · ' + t.face, lines, face: t.face, tape: t.no,
      cLen: math.cLen(len || A.total), art: null };
  }

  /* ── state, derived from the piece each time ── */
  let wind = null, landing = false, endAt = '', door = { open: false, anim: null }, phase = '', zero = 0;
  /** play · pause · stop · end · rew · ff · search · open */
  function mode() {
    if (door.open) return 'open';
    if (wind) return wind.kind;
    if (L.playing || (L.busy && L.motorOn) || landing) return 'play';
    const A = album();
    if (A.tracks.length && L.albumPos() >= A.total - 0.6) return 'end';
    if (L.arm.lift > 0.5 && Math.abs(L.arm.angle - L.REST) > 0.01) return 'pause';
    return 'stop';
  }
  /** The keys down for a mode (one latch bar: PLAY and PAUSE latch, REW and FF while winding; a search keeps PLAY down). */
  const keysOf = m => m === 'play' ? ['play'] : m === 'pause' ? ['play', 'pause'] : m === 'rew' ? ['rew'] : m === 'ff' ? ['ff']
    : m === 'search' ? (wind && wind.play ? ['play'] : []).concat(wind && wind.dir < 0 ? 'rew' : 'ff') : [];
  const WORDS = { play: '▶ 재생', pause: '❚❚ 일시 정지', stop: '■ 정지', rew: '◀◀ 되감기', ff: '▶▶ 빨리 감기', end: '테이프 끝', open: '⏏ 열림' };
  // (a search: the deck's music search, its way shown by the arrows; short enough for the window on the narrowest cover)
  const wordOf = m => m === 'search' ? (wind && wind.dir < 0 ? '◀◀ 곡 찾기' : '▶▶ 곡 찾기') : WORDS[m];
  const uNow = () => { const A = album(); return A.total > 0 ? clamp(L.albumPos() / A.total, 0, 1) : 0; };
  const counterRaw = () => math.counter(uNow(), album().total);
  const counterNow = () => (((counterRaw() - zero) % 1000) + 1000) % 1000;
  /** The amber window's second and third lines: the face and the track, the time (or how long a wind still runs). */
  function lines(m) {
    const A = album(), T = A.tracks[L.trackIdx], t = tapeOf();
    const f = t.face + '면 · ' + (mine() ? (L.trackIdx + 1) + '/' + A.tracks.length : L.NUM[L.trackIdx]);
    let time = T ? K.fmt(Math.max(0, L.songPos)) + ' / ' + K.fmt(L.trackDur(A, T)) : '';
    if (wind && wind.kind !== 'search') { const left = Math.abs(wind.to - wind.x) / math.windRate(A.total); time = (wind.dir < 0 ? '처음까지 ' : '끝까지 ') + K.fmt(Math.ceil(left)); }
    else if (m === 'end') time = K.fmt(A.total) + ' · 끝';
    return [f, time];
  }

  /* ── the sounds: the keys, the motor's whir, the tape's hiss and flutter (all into the piece's master: the knob, mute, VU) ── */
  // Levels into the master (×vol²: at the default volume about 6 dB lower out of it). For 준 to hear and set before it is final.
  const LEVEL = { hiss: 0.0031, hissClean: 0.0016, flutter: 1.2, whir: 0.19, hum: 0.004, key: 0.12, latch: 0.11, pop: 0.1, clunk: 0.17, door: 0.07, tick: 0.045 };
  const snd = { bufs: null, hiss: null, hissG: null, hissOn: false, hissOff: 0, whir: null, flut: null };
  const ctxOk = () => !!(L.actx && L.master);
  /** Biquad coefficients (RBJ) for filtering a buffer once, here. */
  function biquad(type, f, q, sr) {
    const w = 2 * Math.PI * f / sr, c = Math.cos(w), a = Math.sin(w) / (2 * q);
    const b0 = type === 'lp' ? (1 - c) / 2 : (1 + c) / 2, b1 = type === 'lp' ? 1 - c : -(1 + c), b2 = b0, a0 = 1 + a, a1 = -2 * c, a2 = 1 - a;
    return x => { let x1 = 0, x2 = 0, y1 = 0, y2 = 0; for (let i = 0; i < x.length; i++) { const y = (b0 * x[i] + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2) / a0; x2 = x1; x1 = x[i]; y2 = y1; y1 = y; x[i] = y; } };
  }
  function buffers() {
    if (snd.bufs || !ctxOk()) return snd.bufs;
    const ctx = L.actx, sr = ctx.sampleRate, B = {};
    const norm = (d, peak) => { let m = 0; for (const v of d) m = Math.max(m, Math.abs(v)); const k = m > 0 ? peak / m : 0; for (let i = 0; i < d.length; i++) d[i] *= k; };
    // a mechanical sound: a click (filtered noise, a few ms), a body (a damped low tone with noise), optionally a second hit
    const mech = (seed, ms, click, body, f, dec, second) => {
      const n = Math.round(sr * ms / 1000), b = ctx.createBuffer(2, n, sr), r = seeded(seed);
      for (let c = 0; c < 2; c++) {
        const d = b.getChannelData(c); let lp = 0;
        for (let i = 0; i < n; i++) {
          const t = i / sr, w = r() * 2 - 1; lp += (w - lp) * 0.35;
          const ck = (w - lp) * click * Math.exp(-t / 0.0025), bd = body * Math.sin(2 * Math.PI * f * t * (1 - 0.15 * t / (ms / 1000))) * Math.exp(-t / dec) + lp * body * 0.6 * Math.exp(-t / (dec * 0.6));
          let s2 = 0; if (second) { const t2 = t - second; if (t2 > 0) s2 = (w - lp) * click * 0.5 * Math.exp(-t2 / 0.002) + body * 0.4 * Math.sin(2 * Math.PI * f * 1.3 * t2) * Math.exp(-t2 / (dec * 0.7)); }
          d[i] = ck + bd + s2;
        }
        norm(d, 1);
      }
      return b;
    };
    B.key = mech(311, 90, 1, 0.7, 210, 0.018, 0.028);
    B.latch = mech(523, 120, 0.8, 0.9, 150, 0.03, 0.045);
    B.pop = mech(733, 110, 1, 0.5, 260, 0.02, 0.06);
    B.clunk = mech(911, 220, 0.9, 1, 95, 0.06, 0.012);
    B.door = mech(1301, 260, 0.4, 0.6, 120, 0.08, 0.18);
    B.tick = mech(1709, 40, 1, 0.2, 400, 0.006, 0);
    // the hiss: pink noise above 1.8 kHz and under 13 kHz, 5 s looped (its ends crossfaded, no seam), RMS 1
    { const n = Math.round(sr * 5), x = Math.round(sr * 0.06), b = ctx.createBuffer(2, n, sr);
      for (let c = 0; c < 2; c++) {
        const r = seeded(4099 + c * 77), tmp = new Float32Array(n + x); let b0 = 0, b1 = 0, b2 = 0, b3 = 0, b4 = 0, b5 = 0, b6 = 0;
        for (let i = 0; i < tmp.length; i++) { const w = r() * 2 - 1; b0 = 0.99886 * b0 + w * 0.0555179; b1 = 0.99332 * b1 + w * 0.0750759; b2 = 0.969 * b2 + w * 0.153852; b3 = 0.8665 * b3 + w * 0.3104856; b4 = 0.55 * b4 + w * 0.5329522; b5 = -0.7616 * b5 - w * 0.016898; tmp[i] = b0 + b1 + b2 + b3 + b4 + b5 + b6 + w * 0.5362; b6 = w * 0.115926; }
        biquad('hp', 1800, 0.7, sr)(tmp); biquad('lp', 13000, 0.7, sr)(tmp);
        const d = b.getChannelData(c);
        for (let i = 0; i < n; i++) d[i] = tmp[i];
        for (let i = 0; i < x; i++) { const k = i / x; d[i] = tmp[i] * k + tmp[n + i] * (1 - k); }
        let e = 0; for (const v of d) e += v * v; const k = 1 / Math.sqrt(e / n || 1); for (let i = 0; i < n; i++) d[i] *= k;
      }
      B.hiss = b; }
    // the whir's noise: white, 2 s
    { const n = sr * 2, b = ctx.createBuffer(1, n, sr), r = seeded(6007), d = b.getChannelData(0); for (let i = 0; i < n; i++) d[i] = r() * 2 - 1; B.noise = b; }
    snd.bufs = B;
    return B;
  }
  let played = 0;
  /** A key's sound (seeded, a little different each time). */
  function key(kind) {
    if (!ctxOk() || !buffers()) return;
    const ctx = L.actx, s = ctx.createBufferSource(), g = ctx.createGain();
    s.buffer = snd.bufs[kind] || snd.bufs.key; s.playbackRate.value = 0.94 + ((played++ * 0.37) % 0.12);
    g.gain.value = LEVEL[kind] || LEVEL.key; s.connect(g); g.connect(L.master); s.start(ctx.currentTime + 0.003);
    s.onended = () => { try { g.disconnect(); } catch (e) {} };
  }
  /** The tape's hiss (and a record's flutter on the piece's one detune), on while the tape plays (the piece's setSurface, H1 tape). */
  function hiss(on) {
    if (!ctxOk() || !buffers()) return;
    const ctx = L.actx, t = ctx.currentTime;
    snd.hissOn = on;
    if (on && !snd.hiss) {
      snd.hissG = ctx.createGain(); snd.hissG.gain.value = 0;
      snd.hiss = ctx.createBufferSource(); snd.hiss.buffer = snd.bufs.hiss; snd.hiss.loop = true;
      snd.hiss.connect(snd.hissG); snd.hissG.connect(L.master); snd.hiss.start();
    }
    if (snd.hissG) snd.hissG.gain.setTargetAtTime(on ? (mine() && G.sound === 'clean' ? LEVEL.hissClean : LEVEL.hiss) : 0, t, on ? 0.08 : 0.04);
    clearTimeout(snd.hissOff);
    if (!on && snd.hiss) snd.hissOff = setTimeout(() => { if (snd.hissOn || !snd.hiss) return; try { snd.hiss.stop(); snd.hiss.disconnect(); snd.hissG.disconnect(); } catch (e) {} snd.hiss = null; snd.hissG = null; }, 1500);
    const pc = L.tape.pitchC;
    if (on && !mine() && pc && !snd.flut) {
      const o = ctx.createOscillator(), g = ctx.createGain(); o.frequency.value = 7.8; g.gain.value = LEVEL.flutter; o.connect(g); g.connect(pc.offset); o.start();
      snd.flut = { o, g };
    } else if ((!on || mine()) && snd.flut) { try { snd.flut.o.stop(); snd.flut.g.disconnect(); } catch (e) {} snd.flut = null; }
  }
  window.__gyHiss = on => { try { hiss(!!on && L.tape.on); } catch (e) {} };
  /** The motor winding: a whir rising with the speed and a faint hum. */
  function whir(on) {
    if (!ctxOk() || !buffers()) return;
    const ctx = L.actx, t = ctx.currentTime;
    if (on && !snd.whir) {
      const src = ctx.createBufferSource(); src.buffer = snd.bufs.noise; src.loop = true;
      const bp = ctx.createBiquadFilter(); bp.type = 'bandpass'; bp.frequency.value = 300; bp.Q.value = 1.4;
      const g = ctx.createGain(); g.gain.value = 0;
      const hum = ctx.createOscillator(); hum.frequency.value = 100; const hg = ctx.createGain(); hg.gain.value = 0;
      src.connect(bp); bp.connect(g); g.connect(L.master); hum.connect(hg); hg.connect(L.master); src.start(); hum.start();
      snd.whir = { src, bp, g, hum, hg };
    }
    if (!snd.whir) return;
    const w = snd.whir;
    if (on) { w.hg.gain.setTargetAtTime(LEVEL.hum, t, 0.05); }
    else {
      w.g.gain.setTargetAtTime(0, t, 0.05); w.hg.gain.setTargetAtTime(0, t, 0.05);
      snd.whir = null; setTimeout(() => { try { w.src.stop(); w.hum.stop(); w.g.disconnect(); w.hg.disconnect(); } catch (e) {} }, 400);
    }
  }
  /** The whir follows the wind's speed (a fraction of its top speed). */
  function whirAt(f) {
    const w = snd.whir; if (!w || !ctxOk()) return;
    const t = L.actx.currentTime; f = clamp(f, 0, 1);
    w.bp.frequency.setTargetAtTime(300 + 1100 * f, t, 0.08);
    w.g.gain.setTargetAtTime(LEVEL.whir * (0.25 + 0.75 * f), t, 0.08);
  }

  /* ── winding (the place, not the sound: the piece cannot play backwards) ── */
  /** The place x (seconds into the face) as the piece's: its track (the last that starts by x and its gap) and the time in it. */
  function apply(x) {
    const A = album(), n = A.tracks.length; if (!n) return;
    x = clamp(x, 0, A.total);
    let k = n - 1; while (k > 0 && A.starts[k] > x + L.GAP) k--;
    const d = L.trackDur(A, A.tracks[k]), s = clamp(x - A.starts[k], 0, d);
    const moved = k !== L.trackIdx;
    if (moved) L.setTrack(k, true);
    L.seekTo(d > 0 ? s / d : 0);
    if (moved) L.refreshTrackUI();
  }
  /** A wind from here to the face's start (dir −1) or end (+1), then: 'stop' (rewound), 'end', 'play' (rewound, then plays). */
  function startWind(dir, then) {
    if (wind) endWind();
    const A = album();
    wind = { kind: dir < 0 ? 'rew' : 'ff', dir, to: dir < 0 ? 0 : A.total, x: L.albumPos(), t: 0, v: 0, then, face: faceKey(), k0: L.trackIdx, at: L.albumPos() };
    whir(true);
  }
  /** A search: to the start of track k of this face, then on from there (playing if it was). */
  function search(dir, k, go) {
    const A = album(), n = A.tracks.length; if (!n) return Promise.resolve();
    k = clamp(k, 0, n - 1);
    const to = A.starts[k];
    if (wind && wind.kind === 'search') {
      Object.assign(wind, { dir, k, from: wind.x, to, t: 0, dur: math.searchTime(to - wind.x) }); if (go) wind.go = go;
      return wind.p;
    }
    if (wind) endWind();
    const x = L.albumPos(), play = !!(L.playing || landing);
    let done; const p = new Promise(r => { done = r; });
    wind = { kind: 'search', dir, k, x, from: x, to, t: 0, dur: math.searchTime(to - x), play, go, done, p, face: faceKey(), k0: L.trackIdx, at: x };
    whir(true);
    if (L.playing) {
      L.pause();                                       // (at once on the cassette; the hidden turntable's arm hovers)
      wind.x = wind.from = wind.at = L.albumPos();     // (the place the pause left: the search's own, from there)
    }
    return p;
  }
  /** A wind ended where it is (stop, the turntable chosen): no landing, no clunk. */
  function endWind() {
    const w = wind; if (!w) return null;
    wind = null; whir(false);
    if (w.done) w.done();
    return w;
  }
  /**
   * Whether something else moved the transport since the wind's last step: another record or side, a row picked in the list,
   * the progress line dragged, a record's sleeve (then the wind ends there, never laying its old place over the new one).
   */
  const movedElsewhere = w => faceKey() !== w.face || L.trackIdx !== w.k0 || Math.abs(L.albumPos() - w.at) > 0.25;
  /** A step applied: where the wind left the transport (to tell another's move from its own next time). */
  const applied = (w, x) => { apply(x); w.k0 = L.trackIdx; w.at = L.albumPos(); };
  function windStep(dt) {
    const w = wind, A = album();
    if (!w) return;
    if (w.kind === 'search') {
      if (L.playing && !landing) { endWind(); return; }          // played from elsewhere (the bar): on from where it is
      if (movedElsewhere(w)) { endWind(); return; }               // (a pick, another record: theirs, not the search's)
      w.t += dt;
      const u = Math.min(1, w.t / w.dur);
      w.x = w.from + (w.to - w.from) * ease(u);
      applied(w, w.x); whirAt(0.6 * Math.sin(Math.PI * u) + 0.2);
      if (u >= 1) land(w);
      return;
    }
    // (anyone else's move ends a plain wind where it is: ▶ from the bar, a pick, another record, a drag)
    if (L.playing || L.busy || movedElsewhere(w)) { endWind(); return; }
    const W = math.windRate(A.total), d = Math.abs(w.to - w.x);
    w.t += dt;
    w.v = W * Math.min(1, 0.08 + w.t / 0.6) * clamp(d / (0.02 * A.total), 0.12, 1);
    whirAt(w.v / W);
    const step = w.v * dt;
    if (step >= d) { w.x = w.to; applied(w, w.x); arrive(w); return; }
    w.x += w.dir * step; applied(w, w.x);
  }
  /** A search landed: the track (the piece's own skip when it came from one), a breath before a record's song, playing. */
  async function land(w) {
    wind = null; whir(false);
    landing = w.play;
    try {
      if (w.go) await w.go(w.k); else { L.setTrack(w.k); L.refreshTrackUI(); }
      if (w.play) { if (!mine()) L.setPos(-1); await L.play(); }
    } catch (e) { /* the piece busy: it stays where it is */ }
    finally { landing = false; if (w.done) w.done(); }
  }
  /** A wind at its end: the motor stops with a clunk and the keys pop; rewound for play, it plays. */
  function arrive(w) {
    wind = null; whir(false); key('clunk');
    if (w.then === 'play') { L.play(); return; }
    if (w.then === 'end') {
      // at the very end (the piece's seek stops half a second short): ▶ there ends again at once and rewinds, no last bit heard
      const A = album(), n = A.tracks.length; if (n) L.setPos(L.trackDur(A, A.tracks[n - 1]));
      K.say('테이프 끝', 2200);
    }
  }
  const atEnd = () => { const A = album(); return A.tracks.length > 0 && L.albumPos() >= A.total - 0.6; };

  /** The tape stopped where it is (the keys popped): paused, then the piece's arm home and its motor off, as its stop is. */
  async function halt() {
    endWind();
    await K.idle(3000);
    if (L.playing) await L.pause();
    await K.idle(3000);
    if (L.hold && L.hold()) await L.drop(null);
  }
  const running = () => !!wind || L.playing || landing || (L.busy && L.motorOn) || mode() === 'pause';

  /* ── the keys ── */
  let queue = Promise.resolve();
  /** A key pressed (rew · play · ff · stop · pause · reset · door): what a tape deck does with it now. */
  function press(k, quiet) { const p = queue.then(() => act(k, !!quiet)).catch(() => {}); queue = p; return p; }
  async function act(k, quiet) {
    try { L.ensureAudio(); } catch (e) {}
    const sound = kind => { if (!quiet) key(kind); };
    switch (k) {
      case 'play': {
        sound('latch');
        if (door.open) await shut();
        if (wind) { if (wind.kind === 'search') { wind.play = true; wind.t = wind.dur; return; } endWind(); }
        await K.idle(3000);
        if (L.playing || landing) return;
        if (atEnd()) { startWind(-1, 'play'); K.say('되감고 재생', 2200); return; }
        await L.play();
        return;
      }
      case 'pause': {
        if (wind) { sound('tick'); return; }
        await K.idle(3000);
        if (L.playing) { sound('latch'); await L.pause(); return; }
        if (mode() === 'pause') { sound('pop'); await L.play(); return; }
        sound('tick');
        return;
      }
      case 'stop': {
        if (running()) { sound('clunk'); await halt(); return; }
        if (door.open) { sound('door'); await shut(); return; }
        sound('door'); eject();
        return;
      }
      case 'rew': case 'ff': {
        const dir = k === 'rew' ? -1 : 1;
        sound('key');
        if (door.open) await shut();
        if (wind && wind.kind === 'search') { search(dir, wind.k + dir); return; }
        if (wind && wind.dir === dir) return;
        if (wind) endWind();
        await K.idle(3000);
        const A = album();
        if (L.playing) {
          if (dir < 0) search(-1, L.songPos > 4 ? L.trackIdx : L.trackIdx - 1);
          else if (L.trackIdx < A.tracks.length - 1) search(1, L.trackIdx + 1);
          else { await halt(); startWind(1, 'end'); }
          return;
        }
        if (dir > 0 && atEnd()) return;
        if (dir < 0 && L.albumPos() <= 0.05) return;
        if (mode() === 'pause') await halt();         // (PLAY and PAUSE pop first)
        startWind(dir, dir < 0 ? 'stop' : 'end');
        const left = Math.abs(wind.to - wind.x) / math.windRate(A.total);
        K.say((dir < 0 ? '되감는 중 · 처음까지 ' : '빨리 감는 중 · 끝까지 ') + K.fmt(Math.ceil(left)), 2400);
        return;
      }
      case 'reset': zero = counterRaw(); sound('tick'); dirty = true; return;
      case 'door': if (door.open) { sound('door'); await shut(); } else if (!running()) { sound('door'); eject(); } return;
      // (the notification's and the focus's: decided once the piece is idle, as the turntable's are, so a call's pause is not
      // lost to a tape being swapped or turned over, or to ▶'s moment before the sound)
      case 'cmd:play': case 'cmd:pause': case 'cmd:stop': case 'cmd:toggle': {
        await K.idle(3000);
        let c = k.slice(4);
        const searching = !!(wind && wind.kind === 'search' && wind.play) || landing;
        if (c === 'toggle') c = L.playing || searching ? 'pause' : 'play';
        if (c === 'play') { if (!L.playing && !searching) await act('play', true); return; }
        if (c === 'pause') { if (L.playing) await act('pause', true); return; }
        if (running()) await act('stop', true);
        return;
      }
      default: return;
    }
  }
  /** The media notification's buttons and the audio focus (vinyl.js command): the same keys, never the door. */
  async function command(c) {
    // a search between songs (the piece not busy, nothing queued to wait for): ❚❚ lands it where it was going, not playing
    if (wind && wind.kind === 'search' && (c === 'pause' || (c === 'toggle' && wind.play))) {
      const w = endWind(); try { if (w.go) await w.go(w.k); else { L.setTrack(w.k); L.refreshTrackUI(); } } catch (e) {}
      return;
    }
    if (c === 'play' || c === 'pause' || c === 'stop' || c === 'toggle') await press('cmd:' + c, true);
  }

  /** The end of a face (the piece's endOfSide, H26): 내 음악's next side turned or swapped in; else the tape's end. */
  function sideEnd() {
    // (▶ on a face already at its end, from the keys, the bar or the notification alike: this face from its start again;
    // only a face that has just played to its end goes on to the next side)
    const again = !!endAt && endAt === faceKey();
    if (!again && K.nextSide()) return true;
    L.tape.end();
    if (again) { startWind(-1, 'play'); K.say('되감고 재생', 2200); }    // (▶ at the end: from the start again)
    else { key('clunk'); K.say('테이프 끝', 2200); }
    return true;
  }

  /* ── skips (the piece's gotoTrack while the cassette plays, H1 tape) ── */
  window.__gyTapeGo = (i, go) => {
    const A = album(), n = A.tracks.length;
    if (!n || L.busy || !seen() || (A.mine && (i < 0 || i >= n))) return go(i);   // (out of sight, or to another side: at once)
    const k = ((i % n) + n) % n, dir = A.starts[k] < L.albumPos() ? -1 : 1;
    return search(dir, k, go);
  };

  /* ── the drawing (2D: crisp SVG layers; the 3D picture, when there, draws over it) ── */
  let box = null, built = false, inView = false, io = null;
  const seen = () => !!(L.tape.on && inView && !document.hidden && G.shown !== false);
  const P = (x, z, w, d) => 'left:' + (x / 10) + '%;top:' + (z / 7.8) + '%;width:' + (w / 10) + '%;height:' + (d / 7.8) + '%';
  const ICON = {
    rew: '<path d="M11 3v10L4 8zM20 3v10l-7-5z"/>', play: '<path d="M8 3v10l9-5z"/>', ff: '<path d="M4 3v10l7-5zM13 3v10l7-5z"/>',
    stop: '<path d="M2.5 4h7.5v7.5H2.5zM13.5 9.6l4.75-6.1 4.75 6.1zM13.5 11h9.5v1.9h-9.5z"/>', pause: '<path d="M7.5 3h3.2v10H7.5zM13.3 3h3.2v10h-3.2z"/>' };
  const NAMES = { rew: ['되감기', 'REW'], play: ['재생', 'PLAY'], ff: ['빨리 감기', 'F.FWD'], stop: ['정지·꺼내기', 'STOP<br>EJECT'], pause: ['일시 정지', 'PAUSE'] };
  const rr = (x, z, w, d, r) => 'M' + (x + r) + ' ' + z + 'h' + (w - 2 * r) + 'a' + r + ' ' + r + ' 0 0 1 ' + r + ' ' + r + 'v' + (d - 2 * r) + 'a' + r + ' ' + r + ' 0 0 1 -' + r + ' ' + r + 'h-' + (w - 2 * r) + 'a' + r + ' ' + r + ' 0 0 1 -' + r + ' -' + r + 'v-' + (d - 2 * r) + 'a' + r + ' ' + r + ' 0 0 1 ' + r + ' -' + r + 'z';

  /** The deck itself, drawn once: walnut, the brushed plate and its printing, the well, the bezels, the pen, the nameplate. */
  function bodySvg() {
    const [px, pz, pw, pd] = LAY.plate, [wx, wz, ww, wd] = LAY.well, [cx, cz, cw, cd] = LAY.counter, [dx, dz, dw, dd] = LAY.display;
    const r = seeded(77);
    let dust = ''; for (let i = 0; i < 26; i++) dust += '<circle cx="' + (40 + r() * 920).toFixed(1) + '" cy="' + (40 + r() * 700).toFixed(1) + '" r="' + (0.6 + r() * 1.3).toFixed(2) + '" opacity="' + (0.25 + r() * 0.4).toFixed(2) + '"/>';
    const [[ax, az], [bx, bz], pw2] = LAY.pen, ang = Math.atan2(bz - az, bx - ax) * 180 / Math.PI, len = Math.hypot(bx - ax, bz - az);
    return '<svg class="gy-tbody" viewBox="0 0 1000 780" preserveAspectRatio="none" aria-hidden="true"><defs>'
      + '<clipPath id="gyT-clip"><rect width="1000" height="780" rx="28"/></clipPath>'
      + '<linearGradient id="gyT-alu" x1="0" y1="0" x2=".35" y2="1"><stop offset="0" stop-color="#d2cbbe"/><stop offset=".45" stop-color="#b4ac9e"/><stop offset="1" stop-color="#8b8477"/></linearGradient>'
      + '<linearGradient id="gyT-lamp" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#ffd9a8" stop-opacity=".26"/><stop offset=".45" stop-color="#ffd9a8" stop-opacity="0"/><stop offset=".75" stop-color="#000" stop-opacity=".06"/><stop offset="1" stop-color="#000" stop-opacity=".3"/></linearGradient>'
      + '<pattern id="gyT-brush" width="9" height="3" patternUnits="userSpaceOnUse"><rect width="9" height="1" fill="#fff" opacity=".16"/><rect y="2" width="5" height=".6" fill="#000" opacity=".05"/></pattern>'
      + '<linearGradient id="gyT-well" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#0b0908"/><stop offset=".12" stop-color="#171312"/><stop offset=".9" stop-color="#1a1615"/><stop offset="1" stop-color="#262120"/></linearGradient>'
      + '<linearGradient id="gyT-chrome" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#f4f5f6"/><stop offset=".5" stop-color="#a9aeb4"/><stop offset="1" stop-color="#e1e3e6"/></linearGradient>'
      + '<linearGradient id="gyT-brass" x1="0" y1="0" x2="1" y2="0"><stop offset="0" stop-color="#8a6d12"/><stop offset=".3" stop-color="#f0d77e"/><stop offset=".55" stop-color="#c9a227"/><stop offset="1" stop-color="#7d620f"/></linearGradient>'
      + '<radialGradient id="gyT-amber" cx=".5" cy=".55" r=".75"><stop offset="0" stop-color="#4a2706"/><stop offset=".7" stop-color="#241104"/><stop offset="1" stop-color="#120802"/></radialGradient>'
      // (the pencil across its width: a side face, the top face catching the lamp, the other side face; its wood, its ferrule, its eraser)
      + '<linearGradient id="gyT-pen" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#9c7012"/><stop offset=".3" stop-color="#c7951d"/><stop offset=".31" stop-color="#eab941"/><stop offset=".67" stop-color="#d9a62c"/><stop offset=".68" stop-color="#b17f17"/><stop offset="1" stop-color="#7f5a0d"/></linearGradient>'
      + '<linearGradient id="gyT-wood" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#b48c5c"/><stop offset=".4" stop-color="#e2c394"/><stop offset="1" stop-color="#a27d50"/></linearGradient>'
      + '<linearGradient id="gyT-ferrule" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#8f8a78"/><stop offset=".35" stop-color="#f1ecdc"/><stop offset=".6" stop-color="#c6bea4"/><stop offset="1" stop-color="#7a7461"/></linearGradient>'
      + '<linearGradient id="gyT-eraser" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#b56b60"/><stop offset=".4" stop-color="#e39a8c"/><stop offset="1" stop-color="#a35d53"/></linearGradient>'
      + '</defs><g clip-path="url(#gyT-clip)">'
      + '<rect width="1000" height="780" fill="#5c3d2e"/>'
      + '<image href="/__gyeot/addon/walnut-col.jpg" x="-12" y="-10" width="1030" height="804" preserveAspectRatio="xMidYMid slice"/>'
      + '<rect width="1000" height="780" fill="url(#gyT-lamp)"/>'
      + '<rect x="2.5" y="2.5" width="995" height="775" rx="26" fill="none" stroke="#ffe2bd" stroke-opacity=".2" stroke-width="3"/>'
      + '<rect x="1" y="1" width="998" height="778" rx="27" fill="none" stroke="#000" stroke-opacity=".45" stroke-width="2"/>'
      // the plate: brushed aluminium, a bevel, the lamp's warmth on it
      + '<rect x="' + (px + 2) + '" y="' + (pz + 4) + '" width="' + pw + '" height="' + pd + '" rx="12" fill="#000" opacity=".35"/>'
      + '<rect x="' + px + '" y="' + pz + '" width="' + pw + '" height="' + pd + '" rx="12" fill="url(#gyT-alu)"/>'
      + '<rect x="' + px + '" y="' + pz + '" width="' + pw + '" height="' + pd + '" rx="12" fill="url(#gyT-brush)"/>'
      + '<rect x="' + px + '" y="' + pz + '" width="' + pw + '" height="' + pd + '" rx="12" fill="url(#gyT-lamp)"/>'
      + '<rect x="' + (px + 1) + '" y="' + (pz + 1) + '" width="' + (pw - 2) + '" height="' + (pd - 2) + '" rx="11" fill="none" stroke="#fff" stroke-opacity=".55" stroke-width="1.6"/>'
      + '<rect x="' + px + '" y="' + pz + '" width="' + pw + '" height="' + pd + '" rx="12" fill="none" stroke="#2a2c30" stroke-opacity=".6" stroke-width="1.2"/>'
      // the well: black flock, shaded where the plate overhangs it
      + '<rect x="' + (wx - 4) + '" y="' + (wz - 4) + '" width="' + (ww + 8) + '" height="' + (wd + 8) + '" rx="14" fill="#2c2e31"/>'
      + '<rect x="' + wx + '" y="' + wz + '" width="' + ww + '" height="' + wd + '" rx="11" fill="url(#gyT-well)"/>'
      + '<rect x="' + wx + '" y="' + wz + '" width="' + ww + '" height="' + wd + '" rx="11" fill="none" stroke="#000" stroke-opacity=".7" stroke-width="3"/>'
      // the keys' slot
      + '<rect x="48" y="550" width="704" height="160" rx="10" fill="#191a1c"/><rect x="48" y="550" width="704" height="160" rx="10" fill="none" stroke="#fff" stroke-opacity=".35" stroke-width="1.2"/>'
      // printing: black enamel, small caps
      // (the legends a phone can read: 18 units is 7 px on a 412 px screen)
      + '<g font-family="Palatino Linotype, P052, Georgia, serif" fill="#1b1c1f" font-size="16" letter-spacing="2.4">'
      + '<text x="60" y="530">STEREO CASSETTE DECK</text><text x="744" y="530" text-anchor="end">AUTO STOP · 4.76 cm/s</text>'
      + '<text x="' + cx + '" y="' + (cz - 9) + '" font-size="18" letter-spacing="1.8">TAPE COUNTER</text>'
      + '<text x="' + (LAY.reset[0] - 17) + '" y="' + (LAY.reset[1] + 6) + '" font-size="18" letter-spacing="1.4" text-anchor="end">RESET</text>'
      + '<text x="' + (LAY.leds.play[0] + 14) + '" y="' + (LAY.leds.play[1] + 6) + '" font-size="18" letter-spacing="1.4">PLAY</text>'
      + '<text x="' + (LAY.leds.pause[0] + 14) + '" y="' + (LAY.leds.pause[1] + 6) + '" font-size="18" letter-spacing="1.4">PAUSE</text></g>'
      // the counter's bezel and the amber window's
      + '<rect x="' + (cx - 3) + '" y="' + (cz - 3) + '" width="' + (cw + 6) + '" height="' + (cd + 6) + '" rx="9" fill="url(#gyT-chrome)"/>'
      + '<rect x="' + cx + '" y="' + cz + '" width="' + cw + '" height="' + cd + '" rx="6" fill="#0d0d0e"/>'
      + '<circle cx="' + LAY.reset[0] + '" cy="' + LAY.reset[1] + '" r="' + (LAY.reset[2] + 3) + '" fill="url(#gyT-chrome)"/><circle cx="' + LAY.reset[0] + '" cy="' + LAY.reset[1] + '" r="' + LAY.reset[2] + '" fill="#2a2b2e"/>'
      + '<rect x="' + (dx - 3) + '" y="' + (dz - 3) + '" width="' + (dw + 6) + '" height="' + (dd + 6) + '" rx="10" fill="url(#gyT-chrome)"/>'
      + '<rect x="' + dx + '" y="' + dz + '" width="' + dw + '" height="' + dd + '" rx="7" fill="url(#gyT-amber)"/>'
      + '<path d="' + rr(dx + 4, dz + 4, dw - 8, 26, 6) + '" fill="#fff" opacity=".06"/>'
      + '<circle cx="' + LAY.leds.play[0] + '" cy="' + LAY.leds.play[1] + '" r="9" fill="url(#gyT-chrome)"/><circle cx="' + LAY.leds.pause[0] + '" cy="' + LAY.leds.pause[1] + '" r="9" fill="url(#gyT-chrome)"/>'
      // a hexagonal pencil left on the plate, worn down (the one every tape was wound back with)
      + pencilSvg(ax, az, ang, len, pw2)
      // the nameplate on the lip
      + '<g transform="translate(' + LAY.nameplate[0] + ' ' + LAY.nameplate[1] + ')"><rect width="' + LAY.nameplate[2] + '" height="' + LAY.nameplate[3] + '" rx="3" fill="url(#gyT-brass)" stroke="#5a4508"/>'
      + '<text x="' + (LAY.nameplate[2] / 2) + '" y="15.5" text-anchor="middle" font-family="Didot, Bodoni 72, Palatino Linotype, P052, Georgia, serif" font-size="11.5" letter-spacing="2.6" fill="#3b2c06">HI-FI WALNUT · C-7 STEREO</text></g>'
      + '<g fill="#fff">' + dust + '</g>'
      + '</g></svg>';
  }
  /** The pencil, its point at (x, z) and lying at ang degrees: graphite, the sharpened wood, the painted hexagon, the ferrule, the eraser. */
  function pencilSvg(x, z, ang, P, D) {
    const h = D / 2, x0 = P * 0.2, x1 = P * 0.82, x2 = P * 0.9, n = v => v.toFixed(1);
    // (where the cone cut the paint: scalloped, the faces' middles reaching further toward the point than their edges)
    const edge = 'M' + n(x0 + 7) + ' ' + n(-h) + 'Q' + n(x0 - 4) + ' ' + n(-0.62 * h) + ' ' + n(x0 + 5) + ' ' + n(-0.31 * h) + 'Q' + n(x0 - 7) + ' 0 ' + n(x0 + 5) + ' ' + n(0.31 * h)
      + 'Q' + n(x0 - 4) + ' ' + n(0.62 * h) + ' ' + n(x0 + 7) + ' ' + n(h);
    return '<g transform="translate(' + x + ' ' + z + ') rotate(' + ang.toFixed(2) + ')">'
      + '<path d="M8 9L' + n(x0 + 8) + ' ' + n(9 - h) + 'H' + n(P - h + 8) + 'A' + n(h) + ' ' + n(h) + ' 0 0 1 ' + n(P - h + 8) + ' ' + n(9 + h) + 'H' + n(x0 + 8) + 'Z" fill="#000" opacity=".24"/>'
      + '<path d="M' + n(P * 0.05) + ' ' + n(-0.3 * h) + 'L' + n(x0 + 6) + ' ' + n(-h) + 'V' + n(h) + 'L' + n(P * 0.05) + ' ' + n(0.3 * h) + 'Z" fill="url(#gyT-wood)"/>'
      + '<path d="M0 0L' + n(P * 0.05) + ' ' + n(-0.3 * h) + 'V' + n(0.3 * h) + 'Z" fill="#2a2a2e"/><path d="M1.5 -.6L' + n(P * 0.045) + ' ' + n(-0.2 * h) + '" stroke="#8a8c92" stroke-width="1"/>'
      + '<path d="' + edge + 'L' + n(x1) + ' ' + n(h) + 'V' + n(-h) + 'Z" fill="url(#gyT-pen)"/>'
      + '<path d="M' + n(x0 + 20) + ' ' + n(-0.31 * h) + 'H' + n(x1) + 'M' + n(x0 + 20) + ' ' + n(0.31 * h) + 'H' + n(x1) + '" stroke="#000" stroke-opacity=".12" stroke-width="1"/>'
      + '<rect x="' + n(x1) + '" y="' + n(-h - 1) + '" width="' + n(x2 - x1) + '" height="' + n(D + 2) + '" fill="url(#gyT-ferrule)"/>'
      + '<path d="M' + n(x1 + 6) + ' ' + n(-h - 1) + 'V' + n(h + 1) + 'M' + n(x1 + 11) + ' ' + n(-h - 1) + 'V' + n(h + 1) + 'M' + n(x2 - 6) + ' ' + n(-h - 1) + 'V' + n(h + 1) + '" stroke="#6d6855" stroke-opacity=".6" stroke-width="1.2"/>'
      + '<path d="M' + n(x2) + ' ' + n(-0.94 * h) + 'H' + n(P - h * 0.55) + 'Q' + n(P) + ' ' + n(-0.94 * h) + ' ' + n(P) + ' 0Q' + n(P) + ' ' + n(0.94 * h) + ' ' + n(P - h * 0.55) + ' ' + n(0.94 * h) + 'H' + n(x2) + 'Z" fill="url(#gyT-eraser)"/>'
      + '</g>';
  }
  /** Through the cassette's window: the two packs of tape and the white hubs (they turn), drawn under the shell. */
  function reelsSvg() {
    const [x, z, w, d] = LAY.window, hub = (id, [hx, hz]) => {
      let teeth = ''; for (let i = 0; i < 6; i++) teeth += '<rect x="-3.2" y="-27" width="6.4" height="8" rx="1.2" fill="#efece4" transform="rotate(' + (i * 60) + ')"/>';
      let star = ''; for (let i = 0; i < 6; i++) star += '<rect x="-2.6" y="-17" width="5.2" height="12" rx="1.5" fill="#2c2e31" transform="rotate(' + (i * 60 + 30) + ')"/>';
      return '<g id="' + id + '" transform="translate(' + hx + ' ' + hz + ')"><g class="r">'
        + '<circle r="70" fill="#f1eee6"/><circle r="70" fill="none" stroke="#c9c3b6" stroke-width="2"/><circle r="64" fill="none" stroke="#fff" stroke-opacity=".7" stroke-width="1.4"/>'
        + '<rect x="46" y="-6" width="20" height="12" rx="2" fill="#d9d4c8"/><rect x="48" y="-3" width="16" height="6" rx="1.5" fill="#b8b1a2"/>'
        + '<circle r="27" fill="#1d1b19"/>' + star + '<circle r="5" fill="#8c9096"/>' + teeth
        + '</g><circle class="s" r="23" fill="none" stroke="#e6e1d6" stroke-width="9" opacity="0"/></g>';
    };
    return '<svg class="gy-treels" viewBox="0 0 1000 780" preserveAspectRatio="none" aria-hidden="true"><defs>'
      + '<clipPath id="gyT-win"><path d="' + rr(x, z, w, d, 10) + '"/></clipPath>'
      + '<radialGradient id="gyT-pack" cx=".5" cy=".5" r=".5"><stop offset="0" stop-color="#3a281d"/><stop offset=".72" stop-color="#2b1d15"/><stop offset=".9" stop-color="#3c2a1f"/><stop offset=".97" stop-color="#2a1c14"/><stop offset="1" stop-color="#1b120d"/></radialGradient>'
      + '</defs><g clip-path="url(#gyT-win)"><rect x="' + x + '" y="' + z + '" width="' + w + '" height="' + d + '" fill="#120e0b"/>'
      + '<rect x="' + x + '" y="' + (z + d / 2 - 2) + '" width="' + w + '" height="4" fill="#000" opacity=".25"/>'
      + '<circle id="gyTpackL" cx="' + LAY.hubs[0][0] + '" cy="' + LAY.hubs[0][1] + '" r="100" fill="url(#gyT-pack)"/>'
      + '<circle id="gyTpackR" cx="' + LAY.hubs[1][0] + '" cy="' + LAY.hubs[1][1] + '" r="70" fill="url(#gyT-pack)"/>'
      + '<circle id="gyTlead" cx="' + LAY.hubs[0][0] + '" cy="' + LAY.hubs[0][1] + '" r="100" fill="none" stroke="#efe9d8" stroke-opacity=".28" stroke-width="4" style="display:none"/>'
      + hub('gyThubL', LAY.hubs[0]) + hub('gyThubR', LAY.hubs[1]) + '</g></svg>';
  }
  /** The cassette's shell over them: ivory, worn at the corners, its window, five screws, the label, the tape at its edge. */
  function shellSvg() {
    const [x, z, w, d] = LAY.tape, [wx, wz, ww, wd] = LAY.window, [lx, lz, lw, ld] = LAY.label;
    const hole = rr(wx, wz, ww, wd, 10), lhole = rr(wx - 10, wz - 10, ww + 20, wd + 20, 14);
    const screw = (sx, sz, a) => '<g transform="translate(' + sx + ' ' + sz + ') rotate(' + a + ')"><circle r="10.5" fill="#cfd2d6" stroke="#8f9399" stroke-width="1.2"/><circle r="10.5" fill="none" stroke="#fff" stroke-opacity=".6" stroke-width=".8" transform="translate(-.8 -.8)"/>'
      + '<path d="M-6 0h12M0 -6v12" stroke="#55595f" stroke-width="2.4" stroke-linecap="round"/></g>';
    let finger = '';
    for (let i = 0; i < 7; i++) finger += '<ellipse cx="528" cy="286" rx="' + (6 + i * 4.5) + '" ry="' + (4 + i * 3.4) + '" transform="rotate(-24 528 286)" fill="none" stroke="#fff" stroke-opacity="' + (0.045 - i * 0.004).toFixed(3) + '" stroke-width="1.4"/>';
    const opens = [[124, 20], [214, 26], [384, 32], [552, 26], [656, 20]].map(([ox, ow]) => '<rect x="' + ox + '" y="' + (z + d - 20) + '" width="' + ow + '" height="17" rx="3" fill="#100c0a"/>').join('');
    return '<svg class="gy-tshell" viewBox="0 0 1000 780" preserveAspectRatio="none" aria-hidden="true"><defs>'
      + '<linearGradient id="gyT-shell" x1="0" y1="0" x2=".3" y2="1"><stop offset="0" stop-color="#f3ecda"/><stop offset=".55" stop-color="#e6dcc4"/><stop offset="1" stop-color="#d3c7ab"/></linearGradient>'
      + '<radialGradient id="gyT-wear" cx=".5" cy=".5" r=".5"><stop offset="0" stop-color="#fffaf0" stop-opacity=".55"/><stop offset="1" stop-color="#fffaf0" stop-opacity="0"/></radialGradient>'
      + '<linearGradient id="gyT-paper" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#f7f0de"/><stop offset="1" stop-color="#ebe1c9"/></linearGradient>'
      + '<linearGradient id="gyT-glare" x1="0" y1="0" x2="1" y2=".35"><stop offset="0" stop-color="#fff" stop-opacity="0"/><stop offset=".36" stop-color="#fff" stop-opacity="0"/><stop offset=".4" stop-color="#fff" stop-opacity=".22"/>'
      + '<stop offset=".47" stop-color="#fff" stop-opacity=".3"/><stop offset=".5" stop-color="#fff" stop-opacity=".05"/><stop offset=".56" stop-color="#fff" stop-opacity=".12"/><stop offset=".6" stop-color="#fff" stop-opacity="0"/><stop offset="1" stop-color="#fff" stop-opacity="0"/></linearGradient>'
      + '</defs>'
      // its shadow in the well (soft, without a filter: three steps)
      + [[16, 0.12], [10, 0.16], [5, 0.22]].map(([g, o]) => '<path d="' + rr(x - g + 6, z - g + 10, w + 2 * g, d + 2 * g, 14 + g) + '" fill="#000" opacity="' + o + '"/>').join('')
      + '<path fill-rule="evenodd" d="' + rr(x, z, w, d, 14) + hole + '" fill="url(#gyT-shell)"/>'
      + '<path fill-rule="evenodd" d="' + rr(x, z, w, d, 14) + hole + '" fill="none" stroke="#a89c80" stroke-width="2"/>'
      + [[x + 18, z + 18], [x + w - 18, z + 18], [x + 18, z + d - 18], [x + w - 18, z + d - 18]].map(([cx, cz]) => '<circle cx="' + cx + '" cy="' + cz + '" r="34" fill="url(#gyT-wear)"/>').join('')
      + '<path d="M' + (x + 14) + ' ' + (z + 1.5) + 'H' + (x + w - 14) + '" stroke="#fffaf0" stroke-opacity=".8" stroke-width="2"/>'
      // the write-protect tabs, broken out (as one did to keep a tape)
      + '<rect x="' + (x + 34) + '" y="' + z + '" width="26" height="13" rx="2" fill="#120e0b"/><rect x="' + (x + w - 60) + '" y="' + z + '" width="26" height="13" rx="2" fill="#120e0b"/>'
      // the front: its raised head area and openings, the tape across them, the felt pad behind it, the corner guides
      + '<path d="M' + (x + 128) + ' ' + (z + d) + 'L' + (x + 160) + ' ' + (z + d - 66) + 'H' + (x + w - 160) + 'L' + (x + w - 128) + ' ' + (z + d) + '" fill="#e0d5ba" stroke="#a89c80" stroke-width="1.6"/>'
      + opens
      + '<rect x="392" y="' + (z + d - 18) + '" width="16" height="9" fill="#e9dfc6"/>'
      + '<path d="M' + (x + 22) + ' ' + (z + d - 7) + 'H' + (x + w - 22) + '" stroke="#3a281d" stroke-width="3.4"/>'
      + '<circle cx="' + (x + 22) + '" cy="' + (z + d - 10) + '" r="7" fill="#d9d4c8" stroke="#8f8676"/><circle cx="' + (x + w - 22) + '" cy="' + (z + d - 10) + '" r="7" fill="#d9d4c8" stroke="#8f8676"/>'
      + '<text x="' + (x + 30) + '" y="' + (z + d - 34) + '" font-family="Palatino Linotype, P052, Georgia, serif" font-size="12" letter-spacing="1.6" fill="#7b705a">NORMAL · 120 μs</text>'
      // the label (cream paper with its own hole round the window), printed, then written on
      + '<path fill-rule="evenodd" d="' + rr(lx, lz, lw, ld, 8) + lhole + '" fill="url(#gyT-paper)"/>'
      + '<path fill-rule="evenodd" d="' + rr(lx, lz, lw, ld, 8) + lhole + '" fill="none" stroke="#c9bea3" stroke-width="1.2"/>'
      + '<rect x="' + (lx + 14) + '" y="' + (wz - 24) + '" width="' + (lw - 28) + '" height="5" fill="#7a2a24" opacity=".85"/><rect x="' + (lx + 14) + '" y="' + (wz - 17) + '" width="' + (lw - 28) + '" height="3" fill="#c9a227" opacity=".9"/>'
      + '<g stroke="#8fa3b8" stroke-opacity=".32" stroke-width="1"><path d="M' + (lx + 18) + ' ' + (lz + 50) + 'H' + (lx + lw - 18) + 'M' + (lx + 18) + ' ' + (lz + 84) + 'H' + (lx + lw - 18)
      + 'M' + (lx + 18) + ' ' + (wz + wd + 40) + 'H' + (lx + lw - 18) + 'M' + (lx + 18) + ' ' + (wz + wd + 68) + 'H' + (lx + lw - 18) + '"/></g>'
      + '<rect x="' + (lx + 12) + '" y="' + (lz + 12) + '" width="30" height="30" rx="3" fill="none" stroke="#7a2a24" stroke-width="1.6"/>'
      + '<text id="gyTside" x="' + (lx + 27) + '" y="' + (lz + 35) + '" text-anchor="middle" font-family="Palatino Linotype, P052, Georgia, serif" font-size="22" fill="#7a2a24">A</text>'
      + '<text id="gyTclen" x="' + (lx + lw - 14) + '" y="' + (lz + 32) + '" text-anchor="end" font-family="Palatino Linotype, P052, Georgia, serif" font-size="17" letter-spacing="1.5" fill="#7a2a24">C-20</text>'
      + '<g id="gyTink"></g>'
      // the window's clear plastic: the room's light across it, a fingerprint
      + '<path d="' + hole + '" fill="url(#gyT-glare)"/><path d="' + hole + '" fill="none" stroke="#fff" stroke-opacity=".35" stroke-width="1.6"/>' + finger
      + screw(x + 18, z + 18, 12) + screw(x + w - 18, z + 18, 38) + screw(x + 18, z + d - 46, 71) + screw(x + w - 18, z + d - 46, 23) + screw(400, z + d - 52, 55)
      + '</svg>';
  }
  /** The deck's head, capstan and pinch roller at the cassette's open edge (the roller closes in on PLAY). */
  function frontSvg() {
    const [hx, hz, hw, hd] = LAY.head, [cx, cz, cr] = LAY.capstan, [qx, qz, qr] = LAY.pinch;
    return '<svg class="gy-tfront" viewBox="0 0 1000 780" preserveAspectRatio="none" aria-hidden="true">'
      + '<rect x="' + hx + '" y="' + hz + '" width="' + hw + '" height="' + hd + '" rx="5" fill="url(#gyT-chrome)" stroke="#5b5f66"/><rect x="' + (hx + 24) + '" y="' + hz + '" width="12" height="5" fill="#3c4046"/>'
      + '<circle cx="' + cx + '" cy="' + cz + '" r="' + (cr + 2) + '" fill="url(#gyT-chrome)" stroke="#5b5f66"/>'
      // (the roller on its satin arm, so the black rubber shows against metal, not the well's black)
      + '<g id="gyTpinch"><rect x="' + (qx - 3) + '" y="' + (qz - 7) + '" width="40" height="14" rx="7" fill="url(#gyT-chrome)" stroke="#5b5f66" stroke-width="1"/>'
      + '<circle cx="' + qx + '" cy="' + qz + '" r="' + (qr + 3.5) + '" fill="url(#gyT-chrome)" stroke="#5b5f66" stroke-width="1"/>'
      + '<circle cx="' + qx + '" cy="' + qz + '" r="' + qr + '" fill="#141414" stroke="#3b3b3e" stroke-width="1.5"/><circle cx="' + (qx - 4) + '" cy="' + (qz - 5) + '" r="5" fill="#fff" opacity=".12"/></g>'
      + '</svg>';
  }
  /** The smoked acrylic door over the well, hinged at its back: a crisp reflection of the room across it, a little dust. */
  function doorSvg() {
    const [x, z, w, d] = LAY.door, r = seeded(5153);
    let dust = ''; for (let i = 0; i < 22; i++) dust += '<circle cx="' + (x + 12 + r() * (w - 24)).toFixed(1) + '" cy="' + (z + 10 + r() * (d - 60)).toFixed(1) + '" r="' + (0.7 + r() * 1.1).toFixed(2) + '" opacity="' + (0.18 + r() * 0.3).toFixed(2) + '"/>';
    return '<svg viewBox="0 0 1000 780" preserveAspectRatio="none" aria-hidden="true"><defs>'
      + '<linearGradient id="gyT-smoke" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#2a1d14" stop-opacity=".42"/><stop offset="1" stop-color="#1b120c" stop-opacity=".3"/></linearGradient>'
      + '<linearGradient id="gyT-panel" x1="0" y1="0" x2="1" y2=".3"><stop offset="0" stop-color="#fff" stop-opacity="0"/><stop offset=".18" stop-color="#fff" stop-opacity="0"/><stop offset=".2" stop-color="#fff" stop-opacity=".13"/>'
      + '<stop offset=".31" stop-color="#fff" stop-opacity=".13"/><stop offset=".315" stop-color="#fff" stop-opacity=".02"/><stop offset=".335" stop-color="#fff" stop-opacity=".02"/><stop offset=".34" stop-color="#fff" stop-opacity=".12"/><stop offset=".46" stop-color="#fff" stop-opacity=".1"/><stop offset=".47" stop-color="#fff" stop-opacity="0"/></linearGradient>'
      + '</defs><path d="' + rr(x, z, w, d, 11) + '" fill="url(#gyT-smoke)"/>'
      + '<path d="' + rr(x, z, w, d, 11) + '" fill="url(#gyT-panel)"/>'
      + '<path d="' + rr(x, z, w, d, 11) + '" fill="none" stroke="#fff" stroke-opacity=".3" stroke-width="2"/>'
      + '<rect x="' + (x + 24) + '" y="' + (z + 4) + '" width="' + (w - 48) + '" height="3" rx="1.5" fill="#fff" opacity=".28"/>'
      + '<ellipse cx="' + (x + w - 120) + '" cy="' + (z + d - 70) + '" rx="22" ry="15" fill="#fff" opacity=".035"/>'
      + '<g fill="#fff">' + dust + '</g></svg>';
  }
  /** The counter's drums and the two lamps (they change; small, a layer of their own). */
  function panelSvg() {
    const [cx, cz, cw, cd] = LAY.counter, dw = 40, gap = 10, x0 = cx + (cw - 3 * dw - 2 * gap) / 2;
    let drums = '';
    for (let i = 0; i < 3; i++) {
      const x = x0 + i * (dw + gap);
      drums += '<clipPath id="gyT-drum' + i + '"><rect x="' + x + '" y="' + (cz + 9) + '" width="' + dw + '" height="' + (cd - 18) + '" rx="3"/></clipPath>'
        + '<g clip-path="url(#gyT-drum' + i + ')"><rect x="' + x + '" y="' + (cz + 9) + '" width="' + dw + '" height="' + (cd - 18) + '" fill="#161617"/>'
        + '<g id="gyTdrum' + i + '" font-family="Palatino Linotype, P052, Georgia, serif" font-size="34" text-anchor="middle" fill="#f2efe8">'
        + '<text x="' + (x + dw / 2) + '" y="' + (cz + 45) + '">0</text><text x="' + (x + dw / 2) + '" y="' + (cz + 45 + 44) + '">1</text></g>'
        + '<rect x="' + x + '" y="' + (cz + 9) + '" width="' + dw + '" height="' + (cd - 18) + '" fill="url(#gyT-drumshade)"/></g>';
    }
    const led = (id, [lx, lz]) => '<circle id="' + id + '" cx="' + lx + '" cy="' + lz + '" r="6" fill="#4a2a0c"/><circle id="' + id + 'g" cx="' + lx + '" cy="' + lz + '" r="20" fill="url(#gyT-ledglow)" opacity="0"/>';
    return '<svg class="gy-tpanel" viewBox="0 0 1000 780" preserveAspectRatio="none" aria-hidden="true"><defs>'
      + '<linearGradient id="gyT-drumshade" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#000" stop-opacity=".75"/><stop offset=".28" stop-color="#000" stop-opacity="0"/><stop offset=".72" stop-color="#000" stop-opacity="0"/><stop offset="1" stop-color="#000" stop-opacity=".75"/></linearGradient>'
      + '<radialGradient id="gyT-ledglow"><stop offset="0" stop-color="#ffb04a" stop-opacity=".9"/><stop offset=".35" stop-color="#ff9a2e" stop-opacity=".35"/><stop offset="1" stop-color="#ff8a2a" stop-opacity="0"/></radialGradient>'
      + '</defs>' + drums + led('gyTledP', LAY.leds.play) + led('gyTledU', LAY.leds.pause) + '</svg>';
  }

  let el = {};
  /** Built when the cassette is first chosen (nothing of it before): the layers, the keys, the window's words, the boxes. */
  function build() {
    if (built) return;
    built = true;
    const [dx, dz, dw, dd] = LAY.display, [cx, cz, cw, cd] = LAY.counter, [wx, wz, ww, wd] = LAY.well;
    box.innerHTML = bodySvg() + '<div class="gy-tcas">' + reelsSvg() + shellSvg() + '</div>' + frontSvg() + '<div class="gy-tdoor">' + doorSvg() + '</div>' + panelSvg()
      + '<div class="gy-tdisp" style="' + P(dx, dz, dw, dd) + '"><span class="gy-tw" role="status" aria-live="polite"></span><span class="gy-tf" aria-hidden="true"></span><span class="gy-tt" aria-hidden="true"></span></div>'
      + LAY.keys.map(k => '<button type="button" class="gy-tctl gy-tkey" data-k="' + k.k + '" aria-label="' + NAMES[k.k][0] + '" aria-pressed="false" style="' + P(k.x, k.z, k.w, k.d) + '">'
        + '<svg viewBox="0 0 24 16" aria-hidden="true">' + ICON[k.k] + '</svg><span>' + NAMES[k.k][1] + '</span></button>').join('')
      + '<button type="button" class="gy-tctl gy-treset" aria-label="카운터 0으로" style="' + P(cx - 4, cz - 4, cw + 8, LAY.reset[1] + LAY.reset[2] - cz + 8) + '"></button>'
      + '<button type="button" class="gy-tctl gy-tdoorhit" aria-label="문 닫기" hidden style="' + P(wx, wz, ww, wd) + '"></button>';
    el = { cas: box.querySelector('.gy-tcas'), door: box.querySelector('.gy-tdoor'), doorHit: box.querySelector('.gy-tdoorhit'),
      packL: $('gyTpackL'), packR: $('gyTpackR'), lead: $('gyTlead'), hubL: box.querySelector('#gyThubL .r'), hubR: box.querySelector('#gyThubR .r'),
      smearL: box.querySelector('#gyThubL .s'), smearR: box.querySelector('#gyThubR .s'), ink: $('gyTink'), side: $('gyTside'), clen: $('gyTclen'),
      pinch: $('gyTpinch'), drums: [0, 1, 2].map(i => $('gyTdrum' + i)), ledP: $('gyTledP'), ledPg: $('gyTledPg'), ledU: $('gyTledU'), ledUg: $('gyTledUg'),
      w: box.querySelector('.gy-tw'), f: box.querySelector('.gy-tf'), t: box.querySelector('.gy-tt'), keys: {} };
    for (const b of box.querySelectorAll('.gy-tkey')) el.keys[b.dataset.k] = b;
    box.addEventListener('click', e => {
      const b = e.target.closest('.gy-tkey'); if (b) { press(b.dataset.k); return; }
      if (e.target.closest('.gy-treset')) press('reset');
      else if (e.target.closest('.gy-tdoorhit')) press('door');
    });
    io = new IntersectionObserver(es => { for (const e of es) inView = e.isIntersecting; dirty = true; });
    io.observe(box);
    inkFor(label());
    dirty = true;
  }

  /* ── the label's handwriting (blue ballpoint, each line a little askew, each letter a little off its line) ── */
  let inkKey = '';
  const wide = ch => /[ᄀ-ᇿ　-鿿가-힯＀-￯]/.test(ch);
  /** As much of a line as fits w units at size f (Korean letters about a square, others about half). */
  function fit(s, f, w) { let out = '', used = 0; for (const ch of String(s)) { const c = (wide(ch) ? 0.98 : 0.52) * f; if (used + c > w) return out.trimEnd() + '…'; out += ch; used += c; } return out; }
  function inkFor(lab) {
    if (!el.ink || lab.key === inkKey) return;
    inkKey = lab.key;
    const [lx, lz, lw] = LAY.label, [, wz, , wd] = LAY.window, r = seeded([...lab.key].reduce((h, c) => (h * 31 + c.charCodeAt(0)) | 0, 7));
    const font = "'Nanum Pen Script','Gamja Flower','Segoe Print','Bradley Hand','Comic Sans MS',cursive";
    // (each letter a little off its line in a hand's script; a letter in the phone's own print, 한글 here, kept on it: its
    // print shaken letter by letter reads as a jitter, not as a hand; the whole line still askew)
    const line = (text, x, z, f, w) => {
      const t = fit(text, f, w), tilt = (r() * 1.2 - 0.6).toFixed(2), dys = []; let acc = 0, at = 0;
      for (const ch of t) { const v = (r() * 2 - 1) * 1.2 - acc * 0.5; acc += v; const to = wide(ch) ? 0 : +acc.toFixed(2); dys.push((to - at).toFixed(2)); at = to; }
      const one = (ox, oz, o) => '<text x="' + (x + ox) + '" y="' + (z + oz) + '" dy="' + dys.join(' ') + '" font-size="' + f + '" opacity="' + o + '">' + esc(t) + '</text>';
      return '<g transform="rotate(' + tilt + ' ' + x + ' ' + z + ')">' + one(0, 0, 1) + one(0.8, 0.5, 0.5) + '</g>';
    };
    const songs = lab.lines.map((s, i) => (i + 1) + '. ' + s);
    let ink = line(lab.head, lx + 58, lz + 46, 30, lw - 140);
    if (songs[0]) ink += line(songs[0], lx + 22, lz + 80, 23, lw - 44);
    const below = [wz + wd + 36, wz + wd + 64];
    if (songs.length <= 3) songs.slice(1, 3).forEach((s, i) => { ink += line(s, lx + 22, below[i], 23, lw - 44); });
    else { ink += line(songs[1], lx + 22, below[0], 21, lw / 2 - 30) + line(songs[2], lx + lw / 2 + 6, below[0], 21, lw / 2 - 30) + line(songs[3], lx + 22, below[1], 21, lw - 44); }
    el.ink.innerHTML = '<g font-family="' + font + '" fill="#23348a">' + ink + '</g>';
    el.side.textContent = lab.face;
    el.clen.textContent = 'C-' + lab.cLen;
  }

  /* ── the cassette's own moves (H1 tape: the piece's record flight is these): out and in, turned over, the door ── */
  const anims = [];
  let pending = [], outAnim = null, outKind = 'swap';
  const PERS = 'perspective(1500px) ';
  function finishAll() {
    for (const res of pending) res(); pending = [];
    for (const a of [outAnim, door.anim]) if (a) try { a.finish(); a.cancel(); } catch (e) {}
    outAnim = null; door.anim = null; phase = '';
    if (el.cas) try { el.cas.getAnimations().forEach(a => a.cancel()); } catch (e) {}
  }
  /** The door up (18°, the cassette rising on its springs) or down. */
  function setDoor(open, animated) {
    if (door.open === open) return Promise.resolve();
    door.open = open; dirty = true;
    if (!el.door) return Promise.resolve();
    el.door.classList.toggle('open', open); el.doorHit.hidden = !open;
    box.classList.toggle('gy-open', open && !phase);              // (opened by ⏏: the cassette up on its springs)
    if (!animated) return Promise.resolve();
    const closed = PERS + 'rotateX(0deg)', up = PERS + 'rotateX(-24deg)';
    const frames = open ? [{ transform: closed }, { transform: PERS + 'rotateX(-27deg)', offset: 0.8 }, { transform: up }] : [{ transform: up }, { transform: closed }];
    try { if (door.anim) door.anim.cancel(); door.anim = el.door.animate(frames, { duration: reduce ? 120 : open ? 350 : 250, easing: open ? 'cubic-bezier(.2,.7,.3,1)' : 'cubic-bezier(.5,0,.7,.4)' }); return door.anim.finished.then(() => {}, () => {}); }
    catch (e) { return Promise.resolve(); }
  }
  const shut = () => setDoor(false, seen());
  function eject() { setDoor(true, seen()); K.openSheet(L.albumIdx); }
  const sameTape = (a, b) => Math.floor(a / 2) === Math.floor(b / 2);
  /** The piece's record flight (changeAlbum, turnOver) on the cassette: out (up and away, or up and turning over), then in. */
  window.__gyTapeAnim = ph => {
    if (!seen() || !el.cas || !K.framing()) {
      // (at once: out of sight, or a frame long in coming. An 'in' at once is home at once: the 'out' before it, seen, had
      // lifted the cassette and opened the door; left so, the deck would stand open with its new tape)
      if (ph === 'in') {
        inkFor(label());
        if (outAnim) { try { outAnim.cancel(); } catch (e) {} outAnim = null; }
        if (phase) { phase = ''; dirty = true; }
        if (door.open) setDoor(false, false);
      }
      return null;
    }
    const flip = ph === 'out' ? (mine() && K.turning >= 0 && K.turning !== MINE.side && sameTape(MINE.side, K.turning)) : outKind === 'flip';
    anims.push(ph + ':' + (flip ? 'flip' : 'swap')); if (anims.length > 40) anims.shift();
    phase = ph + ':' + (flip ? 'flip' : 'swap'); dirty = true;
    const base = PERS + 'translateX(0) translateY(0) scale(1) rotateX(0deg)';
    let frames, ms;
    if (ph === 'out') {
      outKind = flip ? 'flip' : 'swap';
      if (flip) K.say((K.turning % 2 ? 'B' : 'A') + '면으로', 1800);
      box.classList.remove('gy-open');
      setDoor(true, true);
      if (reduce) { frames = [{ opacity: 1 }, { opacity: 0 }]; ms = 250; }
      else if (flip) { frames = [{ transform: base }, { transform: PERS + 'translateX(0) translateY(-1%) scale(1.045) rotateX(0deg)', offset: 0.35 }, { transform: PERS + 'translateX(0) translateY(-1%) scale(1.045) rotateX(90deg)' }]; ms = 500; }
      else { frames = [{ transform: base, opacity: 1 }, { transform: PERS + 'translateX(0) translateY(-1%) scale(1.04) rotateX(0deg)', opacity: 1, offset: 0.3 }, { transform: PERS + 'translateX(-62%) translateY(-1%) scale(1.04) rotateX(0deg)', opacity: 0 }]; ms = 450; }
    } else {
      inkFor(label());
      if (reduce) { frames = [{ opacity: 0 }, { opacity: 1 }]; ms = 250; }
      else if (outKind === 'flip') { frames = [{ transform: PERS + 'translateX(0) translateY(-1%) scale(1.045) rotateX(-90deg)' }, { transform: PERS + 'translateX(0) translateY(-1%) scale(1.045) rotateX(0deg)', offset: 0.65 }, { transform: base }]; ms = 500; }
      else { frames = [{ transform: PERS + 'translateX(-62%) translateY(-1%) scale(1.04) rotateX(0deg)', opacity: 0 }, { transform: PERS + 'translateX(0) translateY(-1%) scale(1.04) rotateX(0deg)', opacity: 1, offset: 0.7 }, { transform: base, opacity: 1 }]; ms = 550; }
    }
    return new Promise(res => {
      pending.push(res);
      const done = () => { pending = pending.filter(r => r !== res); res(); };
      try {
        if (ph === 'in' && outAnim) { outAnim.cancel(); outAnim = null; }
        const a = el.cas.animate(frames, { duration: ms, easing: ph === 'out' ? 'cubic-bezier(.45,0,.75,.5)' : 'cubic-bezier(.2,.65,.3,1)', fill: ph === 'out' ? 'forwards' : 'none' });
        if (ph === 'out') outAnim = a;
        a.finished.then(() => {
          if (ph === 'in') { phase = ''; dirty = true; setDoor(false, seen()).then(done); return; }
          done();
          // (an 'out' with no 'in' after it: the cassette back where it was)
          setTimeout(() => { if (outAnim === a) { a.cancel(); outAnim = null; phase = ''; dirty = true; } }, 3000);
        }, done);
      } catch (e) { done(); }
    });
  };

  /* ── each frame: the state, then (seen) the drawing ── */
  let lastMode = 'stop', dirty = true, lastDraw = 0, draws = 0, angKey = '', lastX = 0, shownK = -1;
  const ang = { l: 0, r: 0, sl: 0, sr: 0 };
  const shown = {};
  function step(dt) {
    if (!L.tape.on) return;
    if (wind) windStep(clamp(dt, 0, 0.5));
    if (door.open && (L.playing || (L.busy && L.motorOn))) setDoor(false, seen());
    const m = mode();
    if (m === 'end') endAt = faceKey(); else if (endAt && (!atEnd() || faceKey() !== endAt)) endAt = '';
    if (m !== lastMode) { lastMode = m; dirty = true; }
  }
  const put = (node, attr, v) => { if (node && node.getAttribute(attr) !== v) { node.setAttribute(attr, v); return 1; } return 0; };
  /** A word of the amber window a little smaller where the phone's font sets it wider than the glass (looked at only when it changes). */
  function fits(span) { span.classList.remove('gy-fit'); if (span.scrollWidth > span.clientWidth + 0.5) span.classList.add('gy-fit'); }
  function draw(force) {
    if (!built || !seen()) return;
    const now = performance.now();
    if (!force && now - lastDraw < 30) return;
    const A = album(), m = mode(), x = L.albumPos(), u = uNow(), pk = math.packs(u, A.total), fk = faceKey();
    shownK = L.trackIdx;
    // the hubs: turned by the tape that went past them since the last picture (at most 25° a picture, so 6 teeth never read backwards)
    if (fk !== angKey) { angKey = fk; lastX = x; }
    const dl = x - lastX; lastX = x;
    const tl = V * dl / pk.sup * 180 / Math.PI, tr = V * dl / pk.take * 180 / Math.PI;
    ang.sl = clamp(tl, -25, 25); ang.sr = clamp(tr, -25, 25);
    ang.l = (ang.l + ang.sl) % 360; ang.r = (ang.r + ang.sr) % 360;
    let n = 0;
    const keys = keysOf(m), playLit = keys.includes('play'), pauseLit = m === 'pause' && Math.floor(now / 500) % 2 === 0;
    // (the 3D deck over it draws the reels, the counter, the lamps and the roller: the SVG's are left as they are)
    const flat = !box.classList.contains('gy3d');
    if (flat) {
      n += put(el.packL, 'r', (pk.sup * MM).toFixed(1)) + put(el.packR, 'r', (pk.take * MM).toFixed(1));
      const lead = u < 0.01 || u > 0.99;
      n += put(el.lead, 'style', lead ? '' : 'display:none');
      if (lead) { const [hx, hz] = LAY.hubs[u < 0.5 ? 0 : 1]; n += put(el.lead, 'cx', String(hx)) + put(el.lead, 'cy', String(hz)) + put(el.lead, 'r', ((u < 0.5 ? pk.sup : pk.take) * MM - 2).toFixed(1)); }
      n += put(el.hubL, 'transform', 'rotate(' + (-ang.l).toFixed(1) + ')') + put(el.hubR, 'transform', 'rotate(' + (-ang.r).toFixed(1) + ')');
      const sm = s => clamp((Math.abs(s) - 15) / 10, 0, 0.85).toFixed(2);
      n += put(el.smearL, 'opacity', sm(ang.sl)) + put(el.smearR, 'opacity', sm(ang.sr));
      // the counter: units roll on, tens and hundreds as an odometer's
      const c = counterNow(), units = c % 10, uf = units - Math.floor(units);
      const roll = [Math.floor(c / 100) % 10 + (Math.floor(c / 10) % 10 === 9 && Math.floor(units) === 9 ? uf : 0), Math.floor(c / 10) % 10 + (Math.floor(units) === 9 ? uf : 0), units];
      roll.forEach((v, i) => { const d = Math.floor(v) % 10, f = v - Math.floor(v), g = el.drums[i];
        n += put(g, 'transform', 'translate(0 ' + (-f * 44).toFixed(1) + ')');
        if (g.firstChild.textContent !== String(d)) { g.firstChild.textContent = String(d); g.lastChild.textContent = String((d + 1) % 10); n++; } });
      // the lamps: PLAY steady, PAUSE blinking once a second
      n += put(el.ledP, 'fill', playLit ? '#ffb04a' : '#4a2a0c') + put(el.ledPg, 'opacity', playLit ? '1' : '0') + put(el.ledU, 'fill', pauseLit ? '#ffb04a' : '#4a2a0c') + put(el.ledUg, 'opacity', pauseLit ? '1' : '0');
      // the pinch roller in against the capstan while the tape plays
      n += put(el.pinch, 'transform', playLit && m !== 'search' ? 'translate(' + LAY.pinchIn.join(' ') + ')' : '');
    }
    for (const k in el.keys) n += put(el.keys[k], 'aria-pressed', String(keys.includes(k)));
    // the amber window: its words when they change, the time when its second does
    const w = wordOf(m), [f, t] = lines(m);
    if (shown.w !== w) { shown.w = w; el.w.textContent = w; fits(el.w); n++; }
    if (shown.f !== f) { shown.f = f; el.f.textContent = f; fits(el.f); n++; }
    if (shown.t !== t) { shown.t = t; el.t.textContent = t; n++; }                 // (its widest, 59:59 / 59:59, fits the narrowest cover)
    if (dirty) inkFor(label());
    if (n) { draws++; lastDraw = now; }
    dirty = false;
  }
  // (drawn when anything shown changed: the place too, moved while stopped by the progress line or ←/→)
  const moved = () => Math.abs(L.albumPos() - lastX) > 0.004 || L.trackIdx !== shownK || faceKey() !== angKey;
  G.onFrame(dt => { step(dt); if (built && (dirty || wind || L.playing || lastMode === 'pause' || phase || Math.abs(ang.sl) > 0.01 || moved())) draw(false); });
  G.onTrack(() => { dirty = true; panelWords(); if (built && !phase) inkFor(label()); });

  /* ── the panel's words for the machine (the piece's own, back for the turntable) ── */
  let npWas = null, crateWas = null;
  function panelWords() {
    const np = document.querySelector('.panel .np span:last-child'), crate = $('crateLab');
    if (np) {
      if (npWas == null) npWas = np.textContent;
      const t = tapeOf(), words = L.tape.on ? (t.no && MINE.sides.length > 2 ? 'No.' + t.no + ' · ' : '') + 'Side ' + t.face + ' · 1⅞ ips' : npWas;
      if (np.textContent !== words) np.textContent = words;
    }
    if (crate) { if (crateWas == null) crateWas = crate.textContent; const words = L.tape.on ? 'Change the tape' : crateWas; if (crate.textContent !== words) crate.textContent = words; }
  }

  /* ── the machine chosen (vinyl.js: the pills) ── */
  function chosen(m) {
    if (m === 'tape') { build(); panelWords(); dirty = true; return; }
    // the turntable now: a search lands and plays there, a wind stops where it is, the tape's end is the side's start again
    const w = wind;
    finishAll();
    if (w) {
      endWind();
      if (w.kind === 'search' && w.play) (async () => { try { if (w.go) await w.go(w.k); else { L.setTrack(w.k); L.refreshTrackUI(); } await K.idle(3000); if (!L.playing) await L.play(); } catch (e) {} })();
    }
    if (endAt) { endAt = ''; if (!L.playing) { L.setTrack(0); L.refreshTrackUI(); } }
    if (door.open) setDoor(false, false);
    landing = false;
    panelWords();
  }
  addEventListener('gy:deck', e => chosen(e.detail));
  addEventListener('resize', () => { dirty = true; });
  document.addEventListener('visibilitychange', () => { dirty = true; });

  /* ── the box: right after the turntable's, the same size; shown by vinyl.js's html[data-gy-view] ── */
  const deckEl = $('deck');
  box = document.createElement('section'); box.className = 'gy-tape'; box.id = 'gyTape'; box.setAttribute('aria-label', '카세트 데크');
  if (deckEl) deckEl.after(box); else (document.querySelector('.left') || document.body).appendChild(box);

  window.__gyTape = {
    get on() { return L.tape.on; },
    LAY, math,
    state() {
      const A = album(), m = mode(), u = uNow(), pk = math.packs(u, A.total), t = tapeOf(), [f, time] = lines(m);
      return { mode: m, keys: keysOf(m), face: t.face, tape: mine() ? t.no : 'rec' + L.albumIdx, door: door.open ? 'open' : 'shut', x: L.albumPos(), u,
        packs: { sup: pk.sup, take: pk.take }, angles: { l: ang.l, r: ang.r, sl: ang.sl, sr: ang.sr }, counter: counterNow(), word: wordOf(m), line: f + ' ' + time,
        anim: phase, dir: wind ? wind.dir : 0, v: wind ? wind.v || 0 : 0 };
    },
    press: k => press(String(k)), command: c => command(String(c)), sideEnd, tick: dt => step(+dt || 0), label,
    /** Drawn again on its next frame (the 3D deck over it gone: its own drawing catches up). */
    redraw: () => { dirty = true; },
    get searching() { return !!(wind && wind.kind === 'search' && wind.play) || landing; },
    /** For checks: pictures drawn, the cassette's moves seen (out/in), the sound's levels. */
    get draws() { return draws; }, get anims() { return anims.slice(); },
    sound: () => ({ hiss: snd.hissG ? snd.hissG.gain.value : 0, whir: snd.whir ? snd.whir.g.gain.value : 0, flutter: !!snd.flut, level: LEVEL })
  };
  // On now if the cassette was the deck chosen last time (vinyl.js knew of it only now).
  K.relayout();
  if (L.tape.on) chosen('tape');
})();
