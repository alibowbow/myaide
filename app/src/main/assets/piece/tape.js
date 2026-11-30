/*
  들퍼레's cassette player for the LP page, beside the turntable (준: "옛날 카세트 플레이어를 설계하고 구현해줘. 턴테이블 탭 옆에 메뉴를
  넣고 바로 전환 가능하게 해줘 … 오디오 재생·일시정지·정지·되감기와 재생 상태 표시", "lp와 같은 재생목록을 공유"; of a reference page,
  a flat CSS "우리들의 카세트": "이런식으로 3d로 만들고 효과음도 넣고. 퀄리티는 이것보다 훨씬 높이자"; then "카세트플레이어는 어디있어?",
  "가로로 길쭉하게 만들어야지", "내가 소스코드 줬자나. 그거처럼", "카세트플레이어 찾아봐 인터넷에서"). It comes after vinyl.js (window.__gy,
  its kit) and works only on the piece's hooks for it (H1 tape: the piece's own play, pause, skips and record changes run as a
  tape deck's while the cassette is chosen); without them, nothing.

  The player is a portable cassette player as the first ones with a window door were (the 1981 kind after the 1979 one with
  its window on the front and its keys on top): a landscape body a little larger than the tape, in the reference's warm tan
  (#e4d2b1 → #d8c4a1 → #c9b28e, its thin darker rails, a screw in each corner), its whole front a door with a big clear window
  that shows the tape almost whole (the reference's paper label: SUMMER MEMORIES, the SIDE tag, the title in ballpoint; the two
  hubs turning, the packs of tape), its keys along the top edge pressed down from above (◀◀ ▶/Ⅱ ■ ▶▶, ▶ in the reference's
  terracotta), a knurled volume wheel at its right side and a headphone jack on top, standing on a warm floor under one lamp,
  seen from in front and a little above. Under it, as the reference has them under its window, the status (an LED, 재생 중 …,
  the track) and the timeline (elapsed, a line to drag, the length). tape3d.js draws the player in three.js over this page's
  own flat drawing of the same view (the 2D player: the same camera, frame()), which is the player again whenever 3D cannot be;
  the keys, the wheel and the window are this page's hit boxes laid where frame() puts them (one table, LAY).

  One machine more, not a second player: the piece's one transport (the record or 내 음악 on it, the track, the place, playing
  or not, one sound) is what the cassette shows and moves, so the list, the bar, the panel, the keyboard, the notification and
  the turntable all stay the same music, and switching never stops it. What a tape deck does that a turntable does not is done
  here as a tape does it:
    - the keys on one latch bar: ▶ latches down (and shows Ⅱ: pressed again it pauses, the key at half travel, the LED
      blinking), ■ pops every key, ■ on a stopped tape opens the door (it swings down, the tape tips out with it) and the list
      opens to pick a tape;
    - winding (the place moves, the motor's whir is heard): from a stop to the face's start or end in about ten seconds, the
      driven hub at a constant rate (the tape faster as its pack grows, the emptying hub spinning up sharply at the end), then
      the leader's tug and the auto-stop; while playing a short search to the song before or after (⏮ ⏭ and a picked track too);
    - the end of a face is the tape's end: 테이프 끝, and ▶ there rewinds first; 내 음악's next side is the other face of the
      same tape (the door opens, the tape comes out, turns round, goes back) or the next tape (out to the left, the next in from
      the right); a tape with two faces turns over on its A면/B면 chip or a double tap on the window;
    - the sounds of a deck, each at a level set against the music (LEVEL): keys, latches, the pinch roller, the motor, the
      whir, the leader's thunk, the hiss and the wow and flutter; two recordings (CC0, Spring Spring on OpenGameArt) for the
      door let go and shut.
  Every record is a tape dubbed from it ("LP 녹음", its title in ballpoint), 내 음악's sides are mixtapes (side s is tape No.
  s/2+1, face A or B, "MIX No.n").

  Light (CLAUDE.md 화면은 가볍게): built when first chosen, drawn only while seen (in view, the page shown, the home screen not
  saying hidden), at most 30 a second and only what changed: nothing while stopped or paused (the LED blinks by CSS); out of
  sight the winds go on from vinyl.js's timer (tick) and the tape's swaps and turns are done at once.

  window.__gyTape: on, state(), press(k), command(c), sideEnd(), tick(dt), label(), math, searching, LAY, frame(w, h), and for
  checks redraw, draws, anims, sound(), ink(text).
*/
(() => {
  'use strict';
  const G = window.__gy, L = window.__lp;
  if (!G || !L || !G.kit || !L.tape || !L.tape.hooks || window.__gyTape) return;
  const K = G.kit, ALBUMS = L.ALBUMS, MINE = K.MINE;
  const $ = id => document.getElementById(id);
  const ASSET = '/__gyeot/addon/';
  const reduce = !!(window.matchMedia && matchMedia('(prefers-reduced-motion: reduce)').matches);
  const clamp = (x, a, b) => Math.max(a, Math.min(b, x));
  const cl = u => clamp(u, 0, 1);
  const esc = s => String(s == null ? '' : s).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));
  const ease = u => u < 0.5 ? 4 * u * u * u : 1 - Math.pow(-2 * u + 2, 3) / 2;
  const easeOut = u => 1 - Math.pow(1 - u, 3), easeIn = u => u * u * u;
  /** A seeded random (the same picture and the same sounds every time). */
  const seeded = seed => { let h = seed | 0; return () => { h = (h + 0x6d2b79f5) | 0; let t = Math.imul(h ^ (h >>> 15), 1 | h); t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t; return ((t ^ (t >>> 14)) >>> 0) / 4294967296; }; };
  const hash = s => [...String(s)].reduce((h, c) => (h * 31 + c.charCodeAt(0)) | 0, 7);

  /*
    The cassette in millimetres (IEC 60094: 100.4 × 63.8 × 12; x across, y up its face from its middle) and the player around it,
    in millimetres too: a portable cassette player as the first ones with a window door were (a landscape body a little larger
    than the tape, its whole front a door with a big clear window that shows the tape almost whole, the keys along its top edge
    pressed down from above, a knurled volume wheel at its right side, a headphone jack on top), standing on a warm floor. The
    player's world: y up from the floor, z toward the viewer, x across, its middle over the origin. One table for the 2D drawing,
    the 3D picture (tape3d.js fits its camera to frame()) and the page's hit boxes laid over the player.
  */
  const CAS = {
    W: 100.4, H: 63.8, T: 12,
    LABEL: { x0: -43.6, y0: -18, w: 87.2, h: 46.5, r: 2.2 }, LHOLE: { x: 0, y: 2.5, w: 64.6, h: 21.8, r: 3.4 },
    WIN: { x: 0, y: 2.5, w: 60, h: 18, r: 2.8 }, HUBX: [-21.3, 21.3], HUBY: 2.5, HUB: 10.9,
    WELLS: [[-46.6, 28.3], [46.6, 28.3], [-46.6, -28.3], [46.6, -28.3]], CWELL: [0, -24.3],
    TRAPV: [[-36.2, -30.3], [36.2, -30.3], [28.8, -19.2], [-28.8, -19.2]],
    THRU: [[-25.4, -26.6, 1.95], [25.4, -26.6, 1.95], [-17.4, -22.2, 1.3], [17.4, -22.2, 1.3]],
    OPEN: [[-29.2, -21.8], [-16.4, -12.2], [-5.6, 5.6], [12.2, 16.4], [21.8, 29.2]],
    SIDE: { x: 30.4, y: 27.4, w: 11.4, h: 4.8 }
  };
  const BODY = { W: 120, H: 86, T: 30, R: 6.5, BEV: 2.4 };
  // the door (its middle cy above the floor), its window (its middle), hinged along its bottom edge
  const DOOR = { w: 112, h: 77, cy: 41.5, r: 4.6, t: 2.4, gap: 0.5, win: { w: 98, h: 59.5, r: 5.2, cy: 44 } };
  // the cassette's middle in the player (upright behind the window, face A out, its open edge down)
  const CASAT = [0, DOOR.win.cy, BODY.T / 2 + 0.3 - DOOR.t - 1.0 - CAS.T / 2];
  // the keys along the top: from x0, each w wide with gap between, d deep round cz, up above the top at rest, travel down
  const KEYS = { x0: -52, w: [19, 26, 19, 19], gap: 2.2, d: 13, cz: 1.5, up: 5.2, travel: 2.8 };
  // (the wheel in the back half of the body, behind the tape's well)
  const JACK = [46, 1.5], WHEEL = { x: 56.5, y: 64, r: 11, t: 5, z: -8 };
  const EL = 24, AZ = 9, FOV = 15, D2R = Math.PI / 180;       // the camera: in front, 24° above, a little to the right, a long lens
  const LAY = {
    w: 1000, h: 680,                                          // the stage: 0.68 as tall as the box is wide
    bw: 0.8, top: 0.045,                                      // the player 80 % of the width, its key tops 4.5 % of the width down
    strip: 62, stripWide: 72, wideAt: 600,                    // the strip under it (status, timeline), CSS px (72 from a 600 px box)
    hit: [56, 44],                                            // a key's hit box at least (CSS px)
    keys: ['rew', 'play', 'stop', 'ff'],
    CAS, BODY, DOOR, CASAT, KEYS, JACK, WHEEL, EL, AZ, FOV
  };
  /** A key's span across the top (mm): [x0, x1] for key i. */
  const keyX = i => { let x = KEYS.x0; for (let j = 0; j < i; j++) x += KEYS.w[j] + KEYS.gap; return [x, x + KEYS.w[i]]; };
  const sub = (a, b) => [a[0] - b[0], a[1] - b[1], a[2] - b[2]], dot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
  const cross = (a, b) => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]];
  const unit = a => { const l = Math.hypot(...a) || 1; return a.map(v => v / l); };
  /**
   * The picture's geometry for a box of cw × ch CSS px: the camera (fov, pitch, turn, distance in mm, its view offsets in px)
   * that puts the player 80 % of the width wide in the middle and its key tops 4.5 % of the width down, and P(x, y, z): where a
   * world point lands (px from the box's top left). The 2D drawing, the page's hit boxes and tape3d.js's camera all take it.
   */
  function frame(cw, ch) {
    const a = cw / ch, tv = Math.tan(FOV / 2 * D2R), th = tv * a, el = EL * D2R, az = AZ * D2R;
    const T = [0, BODY.H / 2, 0], dir = [Math.sin(az) * Math.cos(el), Math.sin(el), Math.cos(az) * Math.cos(el)];
    const f = dir.map(v => -v), r0 = unit(cross(f, [0, 1, 0])), u0 = cross(r0, f);
    // (the camera rolled a little about its own axis so the face's level edges stay level, as a product shot is: looking down
    // and from the right at once tilts them by about 4°)
    let r = r0, u = u0;
    const rollTo = ph => { const c = Math.cos(ph), s = Math.sin(ph); r = r0.map((v, i) => v * c + u0[i] * s); u = u0.map((v, i) => -r0[i] * s + v * c); };
    const proj = (d, x, y, z) => { const q = sub([x, y, z], [T[0] + dir[0] * d, T[1] + dir[1] * d, T[2] + dir[2] * d]), zc = dot(q, f); return [dot(q, r) / zc / th, dot(q, u) / zc / tv]; };
    const tilt = d => { const [ua, va] = proj(d, -BODY.W / 2, BODY.H / 2, BODY.T / 2), [ub, vb] = proj(d, BODY.W / 2, BODY.H / 2, BODY.T / 2); return Math.atan2((vb - va) * ch, (ub - ua) * cw); };
    const level = d => { rollTo(0); const a0 = tilt(d); rollTo(0.01); const a1 = tilt(d); const roll = -a0 * 0.01 / (a1 - a0); rollTo(roll); return roll; };
    let roll = level(500);
    const [k0, k1] = [keyX(0)[0], keyX(3)[1]], B = BODY;
    const hull = [];
    for (const x of [-B.W / 2, B.W / 2]) for (const y of [0, B.H]) for (const z of [-B.T / 2, B.T / 2]) hull.push([x, y, z]);
    for (const x of [k0, k1]) for (const z of [KEYS.cz - KEYS.d / 2, KEYS.cz + KEYS.d / 2]) hull.push([x, B.H + KEYS.up, z]);
    for (const z of [WHEEL.z - WHEEL.t / 2, WHEEL.z + WHEEL.t / 2]) hull.push([WHEEL.x + WHEEL.r, WHEEL.y, z], [B.W / 2, WHEEL.y + WHEEL.r, z], [B.W / 2, WHEEL.y - WHEEL.r, z]);
    const span = d => { let x0 = 1e9, x1 = -1e9, y0 = 1e9; for (const p of hull) { const [uu, vv] = proj(d, ...p); x0 = Math.min(x0, uu); x1 = Math.max(x1, uu); y0 = Math.min(y0, (1 - vv) / 2 * ch); } return [(x1 - x0) / 2 * cw, (x0 + x1 + 2) / 4 * cw, y0]; };
    let lo = 50, hi = 5000;
    for (let i = 0; i < 44; i++) { const d = (lo + hi) / 2; if (span(d)[0] > LAY.bw * cw) lo = d; else hi = d; }
    let d = (lo + hi) / 2;
    roll = level(d);
    const [, mid, top] = span(d);
    const offX = mid - cw / 2, off = top - LAY.top * cw;
    const P = (x, y, z) => { const [uu, vv] = proj(d, x, y, z); return [(uu + 1) / 2 * cw - offX, (1 - vv) / 2 * ch - off]; };
    // px per mm on the door at its middle: across, and down (the door seen from 24° above: a little shorter than wide)
    const zf = B.T / 2, kx = (P(1, DOOR.cy, zf)[0] - P(-1, DOOR.cy, zf)[0]) / 2, ky = (P(0, DOOR.cy - 1, zf)[1] - P(0, DOOR.cy + 1, zf)[1]) / 2;
    return { d, off, offX, roll, fov: FOV, el: EL, az: AZ, P, kx, ky, cw, ch, foot: P(0, 0, B.T / 2)[1], top: LAY.top * cw };
  }
  LAY.frame = frame; LAY.keyX = keyX;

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
    /** How many times real time a wind runs on average: a whole face in about ten seconds, never slower than 30×. */
    windRate: T => Math.max(30, T / 10),
    /**
     * A wind's speed (times real time) with the driven hub (the one filling) at a constant rate: v = c · r_driven, so the tape
     * goes faster as its pack grows; c makes a whole face take about ten seconds and the slowest moment 30×.
     */
    windSpeed: (u, T, dir) => {
      const R = math.rFull(T), c = Math.max(30 / RH, 2 * T / (10 * (R + RH))), pk = math.packs(u, T);
      return c * (dir < 0 ? pk.sup : pk.take);
    },
    /**
     * The packs as drawn: a C-60's (its label says so: 25.2 mm full, the hub 10.9 mm) at the same place u, so a face of any length
     * fills the window as a real tape does; state().packs keeps the face's own (its length's).
     */
    shown: u => { const k = 25.2 * 25.2 - 10.9 * 10.9; u = clamp(u, 0, 1); return { sup: Math.sqrt(10.9 * 10.9 + (1 - u) * k), take: Math.sqrt(10.9 * 10.9 + u * k) }; },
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
  /** Whether this tape has another face (내 음악's side with its pair): only such a tape turns over. */
  const twoFaced = () => mine() && MINE.sides.length > (MINE.side - (MINE.side % 2)) + 1;
  const kept = (k, v) => { try { const o = localStorage.getItem(k); if (o != null) return o; if (v != null) localStorage.setItem(k, v); } catch (e) {} return v; };
  /** The date written on a label: a record's own '9x day (seeded), a mixtape's the day it was first shown (kept). */
  function dateOf(id) {
    if (String(id).startsWith('rec')) {
      const i = +String(id).slice(3); if (i === 0) return "'94. 8. 15";
      const r = seeded(1994 + i * 131); return "'9" + (Math.floor(r() * 10)) + '. ' + (1 + Math.floor(r() * 12)) + '. ' + (1 + Math.floor(r() * 28));
    }
    const d = new Date(), today = "'" + String(d.getFullYear()).slice(2) + '. ' + (d.getMonth() + 1) + '. ' + d.getDate();
    return kept('gy.lp.mixDate.' + id, today) || today;
  }
  /** The label on the cassette: printed SUMMER MEMORIES, its title, face and date in ballpoint (the 3D deck draws it from this too). */
  function label() {
    const A = album(), t = tapeOf();
    if (!mine()) {
      const id = 'rec' + L.albumIdx;
      return { key: id, head: 'LP 녹음 · ' + A.title, title: A.title, small: 'LP 녹음', lines: A.tracks.map(T => T.title), face: 'A', faces: 1, tape: id, cLen: math.cLen(A.total),
        date: dateOf(id), brand: 'SUMMER MEMORIES', art: null };
    }
    const s0 = MINE.side - (MINE.side % 2), len = Math.max(secsOf(MINE.sides[s0]), secsOf(MINE.sides[s0 + 1]));
    const lines = MINE.tracks.slice(0, 4).map(T => T.title), date = dateOf('mix' + t.no);
    return { key: 'mix' + MINE.side + ':' + MINE.tracks.map(T => T.id).join(',') + ':' + date, head: 'MIX No.' + t.no + ' · ' + t.face, title: 'MIX No.' + t.no, small: '',
      lines, face: t.face, faces: twoFaced() ? 2 : 1, tape: t.no, cLen: math.cLen(len || A.total), date, brand: 'SUMMER MEMORIES', art: null };
  }

  /* ── state, derived from the piece each time ── */
  let wind = null, landing = false, endAt = '', phase = '', drag = null, rewPlay = 0;
  const door = { open: false, at: 0, shutAt: -1e9 };          // ⏏: the cassette let go (at: when, ms), set back (shutAt)
  /** play · pause · stop · end · rew · ff · search · open */
  function mode() {
    if (door.open) return 'open';
    if (wind) return wind.kind;
    // (rewound for ▶: the moment between the auto-stop and the roller closing is the play it is about to be)
    if (L.playing || (L.busy && L.motorOn) || landing || rewPlay) return 'play';
    const A = album();
    if (A.tracks.length && L.albumPos() >= A.total - 0.6) return 'end';
    if (L.arm.lift > 0.5 && Math.abs(L.arm.angle - L.REST) > 0.01) return 'pause';
    return 'stop';
  }
  /** The keys down for a mode (one latch bar: ▶ latches, ◀◀ ▶▶ while winding; paused, ▶ at half travel; a search keeps ▶ down). */
  const keysOf = m => m === 'play' || m === 'pause' ? ['play'] : m === 'rew' ? ['rew'] : m === 'ff' ? ['ff']
    : m === 'search' ? (wind && wind.play ? ['play'] : []).concat(wind && wind.dir < 0 ? 'rew' : 'ff') : [];
  const WORDS = { play: '재생 중', pause: '일시정지', stop: '정지', rew: '되감는 중', ff: '빨리 감는 중', search: '곡 찾는 중', end: '테이프 끝', open: '꺼냄' };
  const wordOf = m => drag ? '곡 찾는 중' : WORDS[m];
  const uNow = () => { const A = album(); return A.total > 0 ? clamp(L.albumPos() / A.total, 0, 1) : 0; };
  const counterNow = () => math.counter(uNow(), album().total);
  const trackName = k => { const A = album(), T = A.tracks[k]; return T ? (mine() ? (k + 1) + '. ' : L.NUM[k] + ' ') + T.title : ''; };
  /** The status line after the word: the track, how long a wind still runs, or what to do. */
  function detail(m) {
    const A = album();
    if (m === 'open') return '테이프를 고르세요';
    if (m === 'end') return '▶ 되감고 처음부터';
    if (wind && wind.kind !== 'search') { const left = Math.abs(wind.to - wind.x) / Math.max(1, wind.v || math.windRate(A.total)); return (wind.dir < 0 ? '처음까지 ' : '끝까지 ') + K.fmt(Math.ceil(left)); }
    if (wind && wind.kind === 'search') return trackName(wind.k);
    return trackName(L.trackIdx);
  }
  /** The elapsed time and the length of the song (the seek row). */
  function times() { const A = album(), T = A.tracks[L.trackIdx]; if (!T) return ['0:00', '0:00', 0]; const d = L.trackDur(A, T); return [K.fmt(Math.max(0, L.songPos)), K.fmt(d), d > 0 ? clamp(L.songPos / d, 0, 1) : 0]; }

  /* ── the sounds (all into the piece's master: the knob, mute, the VU meters) ── */
  /*
    For 준 to hear and set: every level in dB against M, the music's RMS at the master (the checks' level(): about −24.5 dB for
    the records, −23.9 dB for −14 LUFS files at the knob's default). One-shots are peaks, running sounds RMS.
  */
  const M_IN = -18.7;                                       // M into the master (its gain at the knob's default is about −5.8 dB)
  const LEVEL = {
    key: -10,        // a key going down: the keycap's tick, the stem bottoming out, a faint spring
    keyUp: -16,      // a key let up (■, or a key popping up)
    latch: -8,       // ▶ (or ◀◀ ▶▶) catching on the latch bar
    thock: -12,      // the pinch roller closing on the capstan
    pauseLatch: -12, // Ⅱ: the lighter latch
    rollerUp: -16,   // the roller lifting off
    clunk: -5,       // ■: the latch bar letting every key go (the loudest of the keys)
    keysBack: -20,   // the keys springing back after it
    thunk: -4,       // the leader tugging the hub at the end of a wind
    autoStop: -9,    // the auto-stop letting the key go
    tuk: -14,        // playing reaching the end of a face
    eject: -6,       // the door let go by ■ (eject_open.ogg)
    doorOut: -13,    // the door let go for a tape to come out (the same recording from its latch)
    seat: -8,        // the door shut on a new tape (door_close.ogg)
    seatFlip: -10,   // shut on the tape turned round
    seatBack: -12,   // shut when the list closes without a pick
    rattle: -22,     // the loose hubs as the cassette is picked up
    rattle2: -20,    // and falling to the other side at the turn's middle
    motorUp: -36,    // the capstan motor spinning up (RMS)
    motorDown: -30,  // and running down (RMS)
    hum: -52,        // its hum while playing, heard between songs (RMS)
    hiss: -34,       // the tape's hiss (RMS)
    hissClean: -40,  // with 원음 on 내 음악
    whirStart: -22, whirFull: -13, whirEnd: -12,   // the wind (RMS): spinning up, at speed, the last seconds
    whirMotor: -30,  // its motor's whine within it
    flutter: 1.2, wow: 1.7, drift: 1               // a record's pitch, cents (files: vinyl.js's tape chain)
  };
  const gainOf = dB => Math.pow(10, (M_IN + dB) / 20);
  const snd = { bufs: null, ogg: {}, oggBytes: {}, hiss: null, hissG: null, hissOn: false, hissOff: 0, whir: null, flut: null, hum: null, ramp: null, fired: [] };
  const ctxOk = () => !!(L.actx && L.master);
  /** Biquad coefficients (RBJ) for filtering a buffer once, here. */
  function biquad(type, f, q, sr) {
    const w = 2 * Math.PI * f / sr, c = Math.cos(w), a = Math.sin(w) / (2 * q);
    let b0, b1, b2;
    if (type === 'lp') { b0 = (1 - c) / 2; b1 = 1 - c; b2 = b0; }
    else if (type === 'hp') { b0 = (1 + c) / 2; b1 = -(1 + c); b2 = b0; }
    else { b0 = a; b1 = 0; b2 = -a; }                                       // band-pass (0 dB peak)
    const a0 = 1 + a, a1 = -2 * c, a2 = 1 - a;
    return x => { let x1 = 0, x2 = 0, y1 = 0, y2 = 0; for (let i = 0; i < x.length; i++) { const y = (b0 * x[i] + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2) / a0; x2 = x1; x1 = x[i]; y2 = y1; y1 = y; x[i] = y; } };
  }
  function buffers() {
    if (snd.bufs || !ctxOk()) return snd.bufs;
    const ctx = L.actx, sr = ctx.sampleRate, B = {};
    const norm = (d, peak) => { let m = 0; for (const v of d) m = Math.max(m, Math.abs(v)); const k = m > 0 ? peak / m : 0; for (let i = 0; i < d.length; i++) d[i] *= k; };
    const buf = (ms, fill) => { const n = Math.round(sr * ms / 1000), b = ctx.createBuffer(1, n, sr), d = b.getChannelData(0); fill(d); norm(d, 1); return b; };
    const add = (d, at, x) => { const o = Math.round(at * sr); for (let i = 0; i < x.length && o + i < d.length; i++) if (o + i >= 0) d[o + i] += x[i]; };
    /** Filtered noise, n seconds, its envelope exp(−t/tau), band-passed at f (or low-passed: lp). */
    const noise = (r, sec, f, q, tau, kind = 'bp') => { const n = Math.round(sec * sr), x = new Float32Array(n); for (let i = 0; i < n; i++) x[i] = (r() * 2 - 1) * Math.exp(-i / sr / tau); biquad(kind, f, q, sr)(x); return x; };
    /** A damped tone sliding from f0 to f1. */
    const tone = (sec, f0, f1, tau, amp = 1) => { const n = Math.round(sec * sr), x = new Float32Array(n); let ph = 0; for (let i = 0; i < n; i++) { const t = i / sr, f = f0 + (f1 - f0) * Math.min(1, t / sec); ph += 2 * Math.PI * f / sr; x[i] = amp * Math.sin(ph) * Math.exp(-t / tau) * Math.min(1, t / 0.0006); } return x; };
    const peakOf = x => { let m = 0; for (const v of x) m = Math.max(m, Math.abs(v)); return m || 1; };
    const scaled = (x, p) => { const k = p / peakOf(x); return x.map(v => v * k); };
    const keyDown = (r, d, at) => {
      add(d, at, scaled(noise(r, 0.004, 2800, 1.5, 0.0011), 1));                       // the keycap's tick
      add(d, at + 0.002, tone(0.018, 180, 150, 0.0055, 0.75));                          // the stem bottoming out
      add(d, at + 0.004, tone(0.04, 3100, 3100, 0.012, 0.063));                         // a faint spring ping, 24 dB down
    };
    B.key = buf(70, d => keyDown(seeded(311), d, 0));
    B.keyUp = buf(50, d => { const r = seeded(331); add(d, 0, scaled(noise(r, 0.003, 3400, 1.6, 0.0009), 1)); add(d, 0.0015, tone(0.012, 230, 210, 0.004, 0.45)); });
    const chk = (r, d, at, k = 1) => { add(d, at, tone(0.025, 1900, 1880, 0.006, 0.6 * k)); add(d, at, tone(0.025, 4600, 4600, 0.0045, 0.42 * k)); add(d, at, scaled(noise(r, 0.004, 3800, 2, 0.001), 0.5 * k)); };
    B.latch = buf(110, d => { const r = seeded(523); keyDown(r, d, 0); chk(r, d, 0.038); });
    B.pauseLatch = buf(100, d => { const r = seeded(541); keyDown(r, d, 0); chk(r, d, 0.034, 0.6); });
    B.thock = buf(70, d => { const r = seeded(577); add(d, 0, tone(0.05, 110, 95, 0.012, 1)); add(d, 0, scaled(noise(r, 0.03, 1200, 0.7, 0.008, 'lp'), 0.5)); });
    B.clunk = buf(120, d => { const r = seeded(911); add(d, 0, tone(0.07, 135, 120, 0.018, 1)); add(d, 0, scaled(noise(r, 0.005, 2200, 1.4, 0.0016), 0.85)); add(d, 0.002, scaled(noise(r, 0.04, 900, 0.6, 0.01, 'lp'), 0.35)); });
    B.keysBack = buf(90, d => { const r = seeded(937); for (const at of [0, 0.021, 0.048]) add(d, at, scaled(noise(r, 0.003, 3200 + r() * 600, 1.5, 0.0009), 0.7 + r() * 0.3)); });
    B.thunk = buf(130, d => { const r = seeded(1013); add(d, 0, tone(0.1, 82, 70, 0.025, 1)); add(d, 0.001, scaled(noise(r, 0.004, 2500, 1.2, 0.0012), 0.5)); add(d, 0, scaled(noise(r, 0.06, 500, 0.6, 0.015, 'lp'), 0.4)); });
    B.autoStop = buf(90, d => { const r = seeded(1031); add(d, 0, tone(0.05, 160, 150, 0.012, 0.9)); add(d, 0, scaled(noise(r, 0.004, 2600, 1.4, 0.0011), 1)); });
    B.tuk = buf(60, d => { const r = seeded(1051); add(d, 0, tone(0.035, 150, 140, 0.01, 1)); add(d, 0, scaled(noise(r, 0.02, 800, 0.7, 0.005, 'lp'), 0.3)); });
    const rattle = seed => buf(260, d => { const r = seeded(seed), n = 5 + Math.floor(r() * 4); let at = 0.004; for (let i = 0; i < n; i++) { add(d, at, scaled(noise(r, 0.004 + r() * 0.004, 3500 + r() * 2500, 2.2, 0.0016), 0.5 + r() * 0.5)); at += 0.015 + r() * 0.045; } });
    B.rattle = rattle(1103); B.rattle2 = rattle(1117);
    // (the recordings' stand-ins, until they are decoded or if they cannot be: a door let go, a double tock on lacquered wood)
    B.eject = buf(420, d => { const r = seeded(1301); keyDown(r, d, 0.008); add(d, 0.3, scaled(noise(r, 0.006, 2400, 1.4, 0.002), 0.6)); add(d, 0.37, scaled(noise(r, 0.005, 2800, 1.4, 0.0015), 0.55)); add(d, 0.42, tone(0.06, 160, 140, 0.015, 0.9)); add(d, 0.42, scaled(noise(r, 0.005, 2000, 1.2, 0.0015), 0.8)); });
    B.seat = buf(200, d => { const r = seeded(1327); for (const at of [0, 0.055]) { add(d, at, tone(0.012, 1400, 1400, 0.004, 0.6)); add(d, at, tone(0.012, 2600, 2600, 0.003, 0.45)); add(d, at, tone(0.05, 190, 180, 0.012, 0.8)); add(d, at, scaled(noise(r, 0.004, 2200, 1.4, 0.001), 0.5)); } });
    // the hiss: pink noise above 1.8 kHz and under 13 kHz, 5 s looped (its ends crossfaded, no seam), RMS 1
    { const n = Math.round(sr * 5), x = Math.round(sr * 0.06), b = ctx.createBuffer(2, n, sr);
      for (let c = 0; c < 2; c++) {
        const r = seeded(4099 + c * 77), tmp = new Float32Array(n + x); let b0 = 0, b1 = 0, b2 = 0, b3 = 0, b4 = 0, b5 = 0, b6 = 0;
        for (let i = 0; i < tmp.length; i++) { const w = r() * 2 - 1; b0 = 0.99886 * b0 + w * 0.0555179; b1 = 0.99332 * b1 + w * 0.0750759; b2 = 0.969 * b2 + w * 0.153852; b3 = 0.8665 * b3 + w * 0.3104856; b4 = 0.55 * b4 + w * 0.5329522; b5 = -0.7616 * b5 - w * 0.016898; tmp[i] = b0 + b1 + b2 + b3 + b4 + b5 + b6 + w * 0.5362; b6 = w * 0.115926; }
        biquad('hp', 1800, 0.7, sr)(tmp); biquad('lp', 13000, 0.7, sr)(tmp);
        const dd = b.getChannelData(c);
        for (let i = 0; i < n; i++) dd[i] = tmp[i];
        for (let i = 0; i < x; i++) { const k = i / x; dd[i] = tmp[i] * k + tmp[n + i] * (1 - k); }
        let e = 0; for (const v of dd) e += v * v; const k = 1 / Math.sqrt(e / n || 1); for (let i = 0; i < n; i++) dd[i] *= k;
      }
      B.hiss = b; }
    // white noise for the whir, 2 s, RMS 1
    { const n = sr * 2, b = ctx.createBuffer(1, n, sr), r = seeded(6007), d = b.getChannelData(0); for (let i = 0; i < n; i++) d[i] = (r() * 2 - 1) * Math.sqrt(3); B.noise = b; }
    snd.bufs = B;
    decodeOgg();
    return B;
  }
  /** The two recordings, read when the cassette is built and decoded once the piece's sound is there. */
  const OGG = { eject: 'sfx/eject_open.ogg', seat: 'sfx/door_close.ogg' };
  function fetchOgg() {
    for (const [k, p] of Object.entries(OGG)) {
      if (snd.oggBytes[k]) continue;
      snd.oggBytes[k] = fetch(ASSET + p).then(r => r.ok ? r.arrayBuffer() : null, () => null);
    }
  }
  function decodeOgg() {
    if (!ctxOk()) return;
    fetchOgg();
    for (const k of Object.keys(OGG)) {
      if (snd.ogg[k] !== undefined) continue;
      snd.ogg[k] = null;
      snd.oggBytes[k].then(ab => ab ? new Promise((res, rej) => L.actx.decodeAudioData(ab.slice(0), res, rej)) : null).then(b => {
        if (!b) { snd.ogg[k] = false; return; }
        // (normalized to a peak of 1, the level then as for the synthesized ones)
        let m = 0; for (let c = 0; c < b.numberOfChannels; c++) for (const v of b.getChannelData(c)) m = Math.max(m, Math.abs(v));
        if (m > 0) for (let c = 0; c < b.numberOfChannels; c++) { const d = b.getChannelData(c); for (let i = 0; i < d.length; i++) d[i] /= m; }
        snd.ogg[k] = b;
      }, () => { snd.ogg[k] = false; });
    }
  }
  let played = 0;
  /**
   * A one-shot: kind's buffer at its LEVEL (a little different each time: ±3 % rate, ±1 dB, seeded), at ctx time `at`, from
   * `offset` into it; quiet (the notification's commands) plays nothing. Logged for checks (sound().last).
   */
  function sfx(kind, o = {}) {
    if (o.quiet || !ctxOk() || !buffers()) return;
    const ctx = L.actx, rec = snd.ogg[kind], b = rec || snd.bufs[kind];
    if (!b) return;
    const s = ctx.createBufferSource(), g = ctx.createGain(), r = seeded(9001 + played++);
    s.buffer = b; s.playbackRate.value = 0.97 + r() * 0.06;
    const lv = o.level != null ? o.level : LEVEL[kind];
    g.gain.value = gainOf(lv + (r() * 2 - 1));
    const at = Math.max(ctx.currentTime, o.at != null ? o.at : ctx.currentTime + 0.003);
    // (an offset is into the recording: its short stand-in plays from its start)
    s.connect(g); g.connect(L.master); s.start(at, rec ? (o.offset || 0) : 0);
    s.onended = () => { try { g.disconnect(); } catch (e) {} };
    snd.fired.push({ kind, at, level: lv, file: !!rec }); if (snd.fired.length > 60) snd.fired.shift();
  }
  /** A tone for a while: the motor spinning up or running down (RMS at its LEVEL), with a faint belt whine going up. */
  function motor(up, o = {}) {
    if (o.quiet || !ctxOk()) return;
    const ctx = L.actx, t = ctx.currentTime + 0.002, dur = up ? (o.short ? 0.15 : 0.35) : (o.long ? 0.3 : 0.25);
    const os = ctx.createOscillator(), g = ctx.createGain(), wh = ctx.createOscillator(), wg = ctx.createGain();
    const lv = gainOf(up ? LEVEL.motorUp : LEVEL.motorDown) * Math.SQRT2;
    os.frequency.setValueAtTime(up ? 40 : 100, t); os.frequency.linearRampToValueAtTime(up ? 100 : 30, t + dur);
    wh.type = 'triangle'; wh.frequency.setValueAtTime(up ? 700 : 1200, t); wh.frequency.linearRampToValueAtTime(up ? 1200 : 500, t + dur);
    g.gain.setValueAtTime(0, t); g.gain.linearRampToValueAtTime(lv, t + (up ? dur * 0.4 : 0.01)); g.gain.linearRampToValueAtTime(up ? gainOf(LEVEL.hum) * Math.SQRT2 : 0, t + dur);
    wg.gain.setValueAtTime(0, t); wg.gain.linearRampToValueAtTime(lv * 0.08, t + dur * 0.3); wg.gain.linearRampToValueAtTime(0, t + dur);
    os.connect(g); wh.connect(wg); g.connect(L.master); wg.connect(L.master);
    os.start(t); wh.start(t); os.stop(t + dur + 0.02); wh.stop(t + dur + 0.02);
    os.onended = () => { try { g.disconnect(); wg.disconnect(); } catch (e) {} };
    snd.fired.push({ kind: up ? 'motorUp' : 'motorDown', at: t, level: up ? LEVEL.motorUp : LEVEL.motorDown }); if (snd.fired.length > 60) snd.fired.shift();
  }
  /** The tape's hiss, the motor's hum and a record's wow and flutter, on while the tape plays (the piece's setSurface, H1 tape). */
  function hiss(on) {
    if (!ctxOk() || !buffers()) return;
    const ctx = L.actx, t = ctx.currentTime;
    snd.hissOn = on;
    if (on && !snd.hiss) {
      snd.hissG = ctx.createGain(); snd.hissG.gain.value = 0;
      snd.hiss = ctx.createBufferSource(); snd.hiss.buffer = snd.bufs.hiss; snd.hiss.loop = true;
      snd.hiss.connect(snd.hissG); snd.hissG.connect(L.master); snd.hiss.start();
      const h = ctx.createOscillator(), hg = ctx.createGain(); h.frequency.value = 100; hg.gain.value = 0; h.connect(hg); hg.connect(L.master); h.start(); snd.hum = { h, hg };
    }
    // in over a quarter second with the roller closing, out in 80 ms
    if (snd.hissG) { snd.hissG.gain.cancelScheduledValues(t); snd.hissG.gain.setTargetAtTime(on ? gainOf(mine() && G.sound === 'clean' ? LEVEL.hissClean : LEVEL.hiss) : 0, t, on ? 0.08 : 0.025); }
    if (snd.hum) { snd.hum.hg.gain.cancelScheduledValues(t); snd.hum.hg.gain.setTargetAtTime(on ? gainOf(LEVEL.hum) * Math.SQRT2 : 0, t, on ? 0.1 : 0.03); }
    clearTimeout(snd.hissOff);
    if (!on && snd.hiss) snd.hissOff = setTimeout(() => {
      if (snd.hissOn || !snd.hiss) return;
      try { snd.hiss.stop(); snd.hiss.disconnect(); snd.hissG.disconnect(); snd.hum.h.stop(); snd.hum.hg.disconnect(); } catch (e) {}
      snd.hiss = null; snd.hissG = null; snd.hum = null;
    }, 1500);
    const pc = L.tape.pitchC;
    if (on && !mine() && pc && !snd.flut) {
      // flutter 7.8 Hz, wow 0.9 Hz and a slow seeded drift, in cents on the piece's one detune
      const r = seeded(4421 + L.albumIdx), mk = (f, c) => { const o = ctx.createOscillator(), g = ctx.createGain(); o.frequency.value = f; g.gain.value = c; o.connect(g); g.connect(pc.offset); o.start(); return { o, g }; };
      snd.flut = [mk(7.8, LEVEL.flutter), mk(0.9, LEVEL.wow), mk(0.1 + r() * 0.2, LEVEL.drift)];
    } else if ((!on || mine()) && snd.flut) { for (const x of snd.flut) try { x.o.stop(); x.g.disconnect(); } catch (e) {} snd.flut = null; }
  }
  window.__gyHiss = on => { try { hiss(!!on && L.tape.on); } catch (e) {} };
  /** The music coming up to speed (▶) or winding down (■, Ⅱ): a record's detune in cents, a file's rate. */
  function musicRamp(up) {
    if (!ctxOk()) return;
    const ctx = L.actx, t = ctx.currentTime, pc = L.tape.pitchC;
    if (mine()) {
      const p = MINE.mine, s = L.speed || 1; if (!p || !p.rate) return;
      if (up) { p.rate(s * 0.97); setTimeout(() => p.rate(s * 0.985), 120); setTimeout(() => p.rate(L.speed || 1), 250); }
      else { p.rate(s * 0.95); setTimeout(() => p.rate(s * 0.9), 60); if (p.hand) p.hand(0); setTimeout(() => { p.rate(L.speed || 1); if (p.hand) p.hand(1); }, 260); }
      return;
    }
    if (!pc || !ctx.createConstantSource) return;
    if (!snd.ramp) { snd.ramp = ctx.createConstantSource(); snd.ramp.offset.value = 0; snd.ramp.connect(pc.offset); snd.ramp.start(); }
    const o = snd.ramp.offset; o.cancelScheduledValues(t);
    if (up) { o.setValueAtTime(-25, t); o.setValueAtTime(-25, t + 0.15); o.linearRampToValueAtTime(0, t + 0.45); }
    else { o.setValueAtTime(0, t); o.linearRampToValueAtTime(-30, t + 0.12); o.setValueAtTime(-30, t + 0.2); o.setValueAtTime(0, t + 0.25); }
  }
  /*
    The wind's whir, three layers following the wind's own numbers each frame: (a) the wind motor's whine, a band-limited saw at
    about 140 and 280 Hz; (b) the emptying hub's buzz, six a turn (one a spline tooth), 60 → 260 Hz; (c) air and the tape's
    friction, noise band-passed from 400 Hz up to 1.8 kHz as the speed rises. NA, NB, NC(f): each layer's RMS at unit gain,
    measured once in an OfflineAudioContext (the noise's grows as its band moves up and widens).
  */
  const NA = 0.494, NB = 0.51, NC = f => 0.167 + 0.17 * f;
  function whir(on) {
    if (!ctxOk() || !buffers()) return;
    const ctx = L.actx, t = ctx.currentTime;
    if (on && !snd.whir) {
      const mo = ctx.createOscillator(), mo2 = ctx.createOscillator(), mlp = ctx.createBiquadFilter(), ga = ctx.createGain(), g2 = ctx.createGain();
      mo.type = mo2.type = 'sawtooth'; mo.frequency.value = 140; mo2.frequency.value = 280; g2.gain.value = 0.5; mlp.type = 'lowpass'; mlp.frequency.value = 900;
      mo.connect(mlp); mo2.connect(g2); g2.connect(mlp); mlp.connect(ga);
      const bz = ctx.createOscillator(), bbp = ctx.createBiquadFilter(), gb = ctx.createGain();
      bz.type = 'square'; bz.frequency.value = 60; bbp.type = 'bandpass'; bbp.frequency.value = 240; bbp.Q.value = 0.8; bz.connect(bbp); bbp.connect(gb);
      const src = ctx.createBufferSource(), nbp = ctx.createBiquadFilter(), gc = ctx.createGain();
      src.buffer = snd.bufs.noise; src.loop = true; nbp.type = 'bandpass'; nbp.frequency.value = 400; nbp.Q.value = 0.9; src.connect(nbp); nbp.connect(gc);
      const out = ctx.createGain(); out.gain.value = 0;
      for (const g of [ga, gb, gc]) { g.gain.value = 0; g.connect(out); }
      out.connect(L.master);
      for (const x of [mo, mo2, bz, src]) x.start();
      snd.whir = { mo, mo2, bz, src, bbp, nbp, ga, gb, gc, out, level: -99, f: 0 };
      out.gain.setTargetAtTime(1, t, 0.03);
    }
    if (!snd.whir) return;
    if (!on) {
      const w = snd.whir; snd.whir = null;
      w.out.gain.cancelScheduledValues(t); w.out.gain.setTargetAtTime(0, t, 0.04);
      setTimeout(() => { try { for (const x of [w.mo, w.mo2, w.bz, w.src]) x.stop(); w.out.disconnect(); } catch (e) {} }, 400);
    }
  }
  /** The whir heard or not, the wind going on (a drag held still): its output down or up in 40 ms. */
  function whirOut(on) {
    const w = snd.whir; if (!w || !ctxOk()) return;
    const t = L.actx.currentTime; w.out.gain.cancelScheduledValues(t); w.out.gain.setTargetAtTime(on ? 1 : 0, t, 0.04); w.held = !on;
  }
  /**
   * The whir now: f the speed as a fraction of the wind's top (0 spinning up … 1), turns the emptying hub's turns a second,
   * late whether the wind is in its last seconds. Its total RMS: M−22 spinning up, M−13 at speed, M−12 at the end.
   */
  function whirAt(f, turns, late) {
    const w = snd.whir; if (!w || !ctxOk()) return;
    const t = L.actx.currentTime; f = cl(f);
    const total = late ? LEVEL.whirEnd : LEVEL.whirStart + (LEVEL.whirFull - LEVEL.whirStart) * f;
    const pTot = Math.pow(10, total / 10), pA = Math.pow(10, LEVEL.whirMotor / 10), rest = Math.max(0, pTot - pA), m = Math.pow(10, M_IN / 20);
    const tc = 0.06;
    w.ga.gain.setTargetAtTime(m * Math.sqrt(pA) / NA, t, tc);
    w.gb.gain.setTargetAtTime(m * Math.sqrt(rest * 0.4) / NB, t, tc);
    w.gc.gain.setTargetAtTime(m * Math.sqrt(rest * 0.6) / NC(f), t, tc);
    const fb = clamp(6 * (turns || 0), 60, 260);
    w.bz.frequency.setTargetAtTime(fb, t, tc); w.bbp.frequency.setTargetAtTime(fb * 2.2, t, tc);
    w.nbp.frequency.setTargetAtTime(400 + 1400 * f, t, tc);
    w.mo.frequency.setTargetAtTime(128 + 22 * f, t, tc); w.mo2.frequency.setTargetAtTime(256 + 44 * f, t, tc);
    w.level = total; w.f = fb;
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
    whir(true); whirAt(0, 0, false);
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
    wind = { kind: 'search', dir, k, x, from: x, to, t: 0, dur: math.searchTime(to - x), play, go, done, p, face: faceKey(), k0: L.trackIdx, at: x, v: 0 };
    whir(true);
    if (L.playing) {
      quietUntil = performance.now() + 300;           // (the search's own pause: no stop sounds, the whir says it)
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
  /** The emptying hub's turns a second at a wind of v times real time. */
  const emptyTurns = (w, u, T) => { const pk = math.packs(u, T); return (w.v || 0) * V / (2 * Math.PI * (w.dir < 0 ? pk.take : pk.sup)); };
  function windStep(dt) {
    const w = wind, A = album();
    if (!w) return;
    if (w.kind === 'search') {
      if (L.playing && !landing) { endWind(); return; }          // played from elsewhere (the bar): on from where it is
      if (movedElsewhere(w)) { endWind(); return; }               // (a pick, another record: theirs, not the search's)
      w.t += dt;
      const u = Math.min(1, w.t / w.dur), x0 = w.x;
      w.x = w.from + (w.to - w.from) * ease(u);
      w.v = dt > 0 ? Math.abs(w.x - x0) / dt : 0;
      applied(w, w.x);
      const top = math.windSpeed(0.5, A.total, w.dir);
      whirAt(0.6 * Math.sin(Math.PI * u) + 0.2, emptyTurns(w, uNow(), A.total), false);
      if (w.v > top) w.v = top;
      if (u >= 1) land(w);
      return;
    }
    // (anyone else's move ends a plain wind where it is: ▶ from the bar, a pick, another record, a drag)
    if (L.playing || L.busy || movedElsewhere(w)) { endWind(); return; }
    const d = Math.abs(w.to - w.x), u = A.total > 0 ? cl(w.x / A.total) : 0;
    w.t += dt;
    const full = math.windSpeed(u, A.total, w.dir), spin = Math.min(1, 0.08 + w.t / 0.6);
    w.v = full * spin;
    const step = w.v * dt, top = math.windSpeed(w.dir < 0 ? 0 : 1, A.total, w.dir), late = d / Math.max(1, full) < 3;
    whirAt(spin * full / top, emptyTurns(w, u, A.total), late && spin >= 1);
    if (step >= d) { w.x = w.to; applied(w, w.x); arrive(w); return; }
    w.x += w.dir * step; applied(w, w.x);
  }
  /** A search landed: the track (the piece's own skip when it came from one), a breath before a record's song, playing. */
  async function land(w) {
    wind = null; whir(false);
    landing = w.play;
    if (w.play) quietUntil = performance.now() + 600;           // (a search's own landing: the music on, no ▶ sounds)
    try {
      if (w.go) await w.go(w.k); else { L.setTrack(w.k); L.refreshTrackUI(); }
      if (w.play) { if (!mine()) L.setPos(-1); await L.play(); }
    } catch (e) { /* the piece busy: it stays where it is */ }
    finally { landing = false; if (w.done) w.done(); }
  }
  /** A wind at its end: the leader's tug, then the auto-stop lets the key go and the motor runs down; rewound for play, it plays. */
  function arrive(w) {
    wind = null; whir(false);
    sfx('thunk'); tug = performance.now();
    const t = ctxOk() ? L.actx.currentTime + 0.14 : 0;
    sfx('autoStop', { at: t }); setTimeout(() => motor(false, { long: true }), 140);
    travel.pop = performance.now() + 140; travel.popKey = w.dir < 0 ? 'rew' : 'ff';
    if (w.then === 'play') {
      // (the 260 ms before the roller closes is play already: ■ there stops it, a quiet pause keeps it from starting)
      clearTimeout(rewPlay);
      rewPlay = setTimeout(() => { rewPlay = 0; L.play(); }, 260);
      return;
    }
    if (w.then === 'end') {
      // at the very end (the piece's seek stops half a second short): ▶ there ends again at once and rewinds, no last bit heard
      const A = album(), n = A.tracks.length; if (n) L.setPos(L.trackDur(A, A.tracks[n - 1]));
      K.say('테이프 끝', 2200);
    }
  }
  let tug = -1e9;
  const atEnd = () => { const A = album(); return A.tracks.length > 0 && L.albumPos() >= A.total - 0.6; };

  /** The play waiting after a rewind called off (■, a pause, the turntable): it never starts. */
  const unRewPlay = () => { if (!rewPlay) return false; clearTimeout(rewPlay); rewPlay = 0; return true; };
  /** The tape stopped where it is (the keys popped): paused, then the piece's arm home and its motor off, as its stop is. */
  async function halt() {
    endWind(); unRewPlay();
    await K.idle(3000);
    if (L.playing) await L.pause();
    await K.idle(3000);
    if (L.hold && L.hold()) await L.drop(null);
  }
  const running = () => !!wind || !!rewPlay || L.playing || landing || (L.busy && L.motorOn) || mode() === 'pause';

  /* ── the keys ── */
  // each key's travel (0 up … 1 bottomed, 2.4 mm): a press dips it to the bottom, then it rests where its latch holds it
  const travel = { rew: 0, play: 0, stop: 0, ff: 0, dip: { rew: -1e9, play: -1e9, stop: -1e9, ff: -1e9 }, pop: -1e9, popKey: '' };
  const LATCH = 1.6 / 2.4, HALF = 0.5;
  const dip = k => { if (k in travel.dip) travel.dip[k] = performance.now(); dirty = true; };
  let queue = Promise.resolve(), quietUntil = 0;
  /** A key pressed (rew · play · ff · stop · pause · door · playkey · flip): what a tape deck does with it now. */
  function press(k, quiet) { const p = queue.then(() => act(k, !!quiet)).catch(() => {}); queue = p; return p; }
  async function act(k, quiet) {
    try { L.ensureAudio(); } catch (e) {}
    try { buffers(); } catch (e) {}
    const S = (kind, o) => sfx(kind, Object.assign({ quiet }, o));
    if (quiet) quietUntil = performance.now() + 1200;
    switch (k) {
      case 'playkey': {
        // the ▶/Ⅱ key: playing (or searching to play), it pauses; paused, it plays on; else it plays
        const searchingPlay = !!(wind && wind.kind === 'search' && wind.play);
        if (L.playing || landing || searchingPlay) return act('pause', quiet);
        if (mode() === 'pause') return act('pause', quiet);
        return act('play', quiet);
      }
      case 'play': {
        dip('play'); S('latch');
        if (door.open) shut(true);
        if (wind) { if (wind.kind === 'search') { wind.play = true; wind.t = wind.dur; return; } endWind(); }
        await K.idle(3000);
        if (L.playing || landing) return;
        if (atEnd()) { startWind(-1, 'play'); K.say('되감고 재생', 2200); return; }
        await L.play();
        return;
      }
      case 'pause': {
        dip('play');
        // (Ⅱ during a search to play: it lands where it was going, not playing, as the notification's pause does)
        if (wind && wind.kind === 'search' && wind.play) {
          S('key'); const w = endWind();
          try { if (w.go) await w.go(w.k); else { L.setTrack(w.k); L.refreshTrackUI(); } } catch (e) {}
          return;
        }
        if (wind) { S('keyUp'); return; }
        if (unRewPlay()) { S('key'); return; }
        await K.idle(3000);
        if (L.playing) {
          S('key'); S('pauseLatch', { at: ctxOk() ? L.actx.currentTime + 0.02 : undefined }); S('thock', { level: LEVEL.rollerUp, at: ctxOk() ? L.actx.currentTime + 0.07 : undefined });
          if (!quiet) { musicRamp(false); await new Promise(r => setTimeout(r, 110)); }
          setStop('pause'); await L.pause(); return;
        }
        if (mode() === 'pause') { S('key'); resumeKind = 'unpause'; await L.play(); return; }
        S('keyUp');
        return;
      }
      case 'stop': {
        dip('stop');
        if (running()) {
          const wasPlaying = L.playing || landing, winding = !!wind;
          S('key'); S('clunk', { at: ctxOk() ? L.actx.currentTime + 0.025 : undefined }); S('keysBack', { at: ctxOk() ? L.actx.currentTime + 0.05 : undefined });
          if (wasPlaying) { sfx('thock', { quiet, level: LEVEL.rollerUp }); motor(false, { quiet }); }
          if (wasPlaying && !quiet) { musicRamp(false); await new Promise(r => setTimeout(r, 120)); }
          setStop('stop');
          if (winding) motor(false, { quiet });
          await halt(); return;
        }
        if (door.open) { S('key'); shut(true); return; }
        eject(quiet);
        return;
      }
      case 'rew': case 'ff': {
        const dir = k === 'rew' ? -1 : 1;
        dip(k);
        if (door.open) shut(true);
        if (wind && wind.kind === 'search') { S('key'); search(dir, wind.k + dir); return; }
        if (wind && wind.dir === dir) { S('key'); return; }
        if (wind) endWind();
        await K.idle(3000);
        const A = album();
        if (L.playing) {
          S('key');
          if (dir < 0) search(-1, L.songPos > 4 ? L.trackIdx : L.trackIdx - 1);
          else if (L.trackIdx < A.tracks.length - 1) search(1, L.trackIdx + 1);
          else { setStop('quiet'); await halt(); S('latch'); startWind(1, 'end'); }
          return;
        }
        if (dir > 0 && atEnd()) { S('keyUp'); return; }
        if (dir < 0 && L.albumPos() <= 0.05) { S('keyUp'); return; }
        if (mode() === 'pause') { setStop('quiet'); await halt(); }   // (▶ pops first)
        S('latch');
        startWind(dir, dir < 0 ? 'stop' : 'end');
        const left = Math.abs(wind.to - wind.x) / math.windRate(A.total);
        K.say((dir < 0 ? '되감는 중 · 처음까지 ' : '빨리 감는 중 · 끝까지 ') + K.fmt(Math.ceil(left)), 2400);
        return;
      }
      case 'door': if (door.open) { S('key'); shut(true); } else if (!running()) eject(quiet); return;
      case 'flip': flip(); return;
      case 'reset': return;                                        // (the old deck's counter; the cassette has none to reset)
      // (the notification's and the focus's: decided once the piece is idle, as the turntable's are, so a call's pause is not
      // lost to a tape being swapped or turned over, or to ▶'s moment before the sound)
      case 'cmd:play': case 'cmd:pause': case 'cmd:stop': case 'cmd:toggle': {
        await K.idle(3000);
        let c = k.slice(4);
        const searching = !!(wind && wind.kind === 'search' && wind.play) || landing;
        if (c === 'toggle') c = L.playing || searching || rewPlay ? 'pause' : 'play';
        if (c === 'play') { if (!L.playing && !searching) await act('play', true); return; }
        if (c === 'pause') { if (unRewPlay()) return; if (L.playing) await act('pause', true); return; }
        if (running()) await act('stop', true);
        return;
      }
      default: return;
    }
  }
  /** The media notification's buttons and the audio focus (vinyl.js command): the same keys, quiet, never the eject. */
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
    if (!again) { sfx('tuk'); const t = ctxOk() ? L.actx.currentTime + 0.16 : 0; sfx('autoStop', { at: t }); setTimeout(() => motor(false), 160); travel.pop = performance.now() + 160; travel.popKey = 'play'; setStop('quiet'); }
    if (!again && K.nextSide()) return true;
    L.tape.end();
    if (again) { startWind(-1, 'play'); K.say('되감고 재생', 2200); }    // (▶ at the end: from the start again)
    else K.say('테이프 끝', 2200);
    return true;
  }
  /** The other face of this tape (the A면/B면 chip, a double tap): lifted, turned over, set down; playing on if it was. */
  function flip() {
    if (!twoFaced() || L.busy || phase || door.open) return false;
    if (wind) endWind();
    const s = MINE.side ^ 1;
    if (!MINE.sides[s]) return false;
    K.turn(s, 0, !seen() || !K.framing());
    return true;
  }

  /* ── skips (the piece's gotoTrack while the cassette plays, H1 tape) ── */
  window.__gyTapeGo = (i, go) => {
    const A = album(), n = A.tracks.length;
    if (!n || L.busy || !seen() || (A.mine && (i < 0 || i >= n))) return go(i);   // (out of sight, or to another side: at once)
    const k = ((i % n) + n) % n, dir = A.starts[k] < L.albumPos() ? -1 : 1;
    return search(dir, k, go);
  };

  /* ── the player's own moves: the same numbers for the 2D drawing and the 3D picture ── */
  /*
    A pose in millimetres and degrees: door (the door swung down about its hinge, its top toward you), tip (the tape held in it,
    swung with it), x across, lift up and z toward you (the tape out of the door, in the world's frame), rot (the tape turned
    round its upright axis, added to the face out: 0 for A, 180 for B), tiltX/tiltZ (a finger's lean: the whole player about its
    foot), o (a cross-fade, reduced motion).
  */
  const REST = { x: 0, z: 0, lift: 0, rot: 0, door: 0, tip: 0, tiltX: 0, tiltZ: 0, o: 1 };
  const OPEN = 30;                                             // the door open for a tape to come out or go in, degrees
  /** The milliseconds of each move (the 2D animation runs them, the 3D reads how far it has run). */
  const MS = { swapOut: 700, swapIn: 650, flipOut: 600, flipIn: 600, fade: 150 };
  /** Where a swap or a turn has the tape (and the door), u (0 … 1) into its phase ('out:swap', 'in:flip' …). */
  function casPose(ph, u) {
    const p = Object.assign({}, REST, { phase: ph || '' }); if (!ph) return p;
    const [kind, how] = ph.split(':');
    if (reduce) { p.o = kind === 'out' ? 1 - u : u; return p; }
    // (out of the door: up and toward you, as the world has it; turned round on its upright axis it comes far enough out for its
    // ends to clear the door, and high enough to stay in the picture)
    const flip = how === 'flip', far = flip ? 48 : 22, up = flip ? 24 : 12;
    if (kind === 'out') {
      // the door swings down (.0–.3), the tape comes up and out of it (.25–.6), then turns round or goes away to the left
      p.door = p.tip = OPEN * easeOut(cl(u / 0.3));
      const s = ease(cl((u - 0.25) / 0.35)); p.lift = up * s; p.z = far * s; p.tip = p.door * (1 - s);   // (upright again in the hand)
      if (flip) p.rot = 90 * ease(cl((u - 0.55) / 0.45));
      else p.x = -180 * easeIn(cl((u - 0.55) / 0.45));
      return p;
    }
    // the turn's other half, or the next tape in from the right (.0–.45); into the door (.4–.72); the door shut (.72–1)
    if (flip) p.rot = 90 + 90 * ease(cl(u / 0.45));
    else p.x = 180 * (1 - easeOut(cl(u / 0.45)));
    const s = 1 - ease(cl((u - 0.4) / 0.32)); p.lift = up * s; p.z = far * s;
    p.door = OPEN * (1 - easeIn(cl((u - 0.72) / 0.28))); p.tip = p.door * (1 - s);
    return p;
  }
  /** The door let go (⏏): nothing for 0.25 s (the latch), down to 26° by 0.42 s (its stop), settled at 24° by 0.7 s; shut in 0.25 s. */
  function doorAngle(now) {
    if (door.open) { const t = (now - door.at) / 1000; if (t < 0.25) return 0; if (t < 0.42) return 26 * easeOut((t - 0.25) / 0.17); return 24 + 2 * (1 - ease(cl((t - 0.42) / 0.28))); }
    const t = (now - door.shutAt) / 1000; return t < 0.25 ? door.from * (1 - easeIn(cl(t / 0.25))) : 0;
  }
  // the finger's lean: toward where it touches, at most 2.2°, back on release, critically damped (.25 s)
  const tilt = { x: 0, z: 0, vx: 0, vz: 0, tx: 0, tz: 0 };
  function tiltStep(dt) {
    const w = 2 * Math.PI / 0.25 * 0.6;
    for (const [k, v, t] of [['x', 'vx', 'tx'], ['z', 'vz', 'tz']]) {
      const a = w * w * (tilt[t] - tilt[k]) - 2 * w * tilt[v];
      tilt[v] += a * dt; tilt[k] += tilt[v] * dt;
      if (Math.abs(tilt[k] - tilt[t]) < 0.002 && Math.abs(tilt[v]) < 0.01) { tilt[k] = tilt[t]; tilt[v] = 0; }
    }
  }
  /** The pose now (the 3D picture reads it each frame): a move's, else the door as the eject has it, the tape tipping out with it. */
  function poseNow(now = performance.now()) {
    const p = casPose(phase, phaseU());
    if (!phase) { const d = doorAngle(now); p.door = p.tip = d; p.lift = 3 * d / 24; }
    p.tiltX = tilt.x; p.tiltZ = tilt.z;
    return p;
  }
  /** How far the 2D move of the tape has run (0 … 1): its animation's own time. */
  function phaseU() {
    if (!phase) return 0;
    let u = phase.startsWith('out') ? 1 : 0;
    try { const a = moveAnim; if (a) { const d = +a.effect.getComputedTiming().duration || 1; u = cl((+a.currentTime || 0) / d); } } catch (e) {}
    return u;
  }

  /* ── the drawing: the player flat as the camera sees it (2D; the 3D picture, when there, draws over it), the strip under it ── */
  let box = null, built = false, inView = false, io = null, fr = null;
  const seen = () => !!(L.tape.on && inView && !document.hidden && G.shown !== false);
  const ICON = {
    rew: '<path d="M11 3v10L4 8zM20 3v10l-7-5z"/>', play: '<path d="M8 3v10l9-5z"/>', pause: '<path d="M7.5 3h3.2v10H7.5zM13.3 3h3.2v10h-3.2z"/>',
    stop: '<path d="M7.5 3.5h9v9h-9z"/>', ff: '<path d="M4 3v10l7-5zM13 3v10l7-5z"/>' };
  const NAMES = { rew: '되감기', play: '재생/일시 정지', stop: '정지·꺼내기', ff: '빨리 감기' };
  // the tape's face in tenths of a millimetre from its top left (x right, y down)
  const FX = x => +((x + CAS.W / 2) * 10).toFixed(2), FY = y => +((CAS.H / 2 - y) * 10).toFixed(2), FL = v => +(v * 10).toFixed(2);
  const rr = (x, y, w, h, r) => 'M' + (x + r) + ' ' + y + 'h' + (w - 2 * r) + 'a' + r + ' ' + r + ' 0 0 1 ' + r + ' ' + r + 'v' + (h - 2 * r) + 'a' + r + ' ' + r + ' 0 0 1 -' + r + ' ' + r + 'h-' + (w - 2 * r) + 'a' + r + ' ' + r + ' 0 0 1 -' + r + ' -' + r + 'v-' + (h - 2 * r) + 'a' + r + ' ' + r + ' 0 0 1 ' + r + ' -' + r + 'z';
  const rrm = (cx, cy, w, h, r) => rr(FX(cx - w / 2), FY(cy + h / 2), FL(w), FL(h), FL(r));
  const HAND = "'Nanum Pen Script','Gamja Flower','Segoe Print','Bradley Hand',cursive";
  const INKC = '#23348a';
  const n1 = v => +(+v).toFixed(1), n3 = v => +(+v).toFixed(4);
  const ptsPath = P => 'M' + P.map(p => n1(p[0]) + ' ' + n1(p[1])).join('L') + 'Z';
  /** The plane through o (mm) laid on the box: its x along ex, its y along ey (unit mm a unit), as an SVG matrix. */
  const affine = (o, ex, ey, unit = 1) => {
    const O = fr.P(...o), X = fr.P(o[0] + ex[0] * unit, o[1] + ex[1] * unit, o[2] + ex[2] * unit), Y = fr.P(o[0] + ey[0] * unit, o[1] + ey[1] * unit, o[2] + ey[2] * unit);
    return 'matrix(' + [X[0] - O[0], X[1] - O[1], Y[0] - O[0], Y[1] - O[1]].map(n3).join(' ') + ' ' + n1(O[0]) + ' ' + n1(O[1]) + ')';
  };
  /** A rounded rectangle of the body seen from the front (middle cx, cy above the floor, w × h, corners r) at depth z: its outline. */
  const rrAt = (cx, cy, w, h, r, z, seg = 6) => {
    const P = [], x0 = cx - w / 2, x1 = cx + w / 2, y0 = cy - h / 2, y1 = cy + h / 2;
    for (const [ax, ay, a0] of [[x1 - r, y0 + r, -90], [x1 - r, y1 - r, 0], [x0 + r, y1 - r, 90], [x0 + r, y0 + r, 180]])
      for (let i = 0; i <= seg; i++) { const a = (a0 + i / seg * 90) * D2R; P.push(fr.P(ax + r * Math.cos(a), ay + r * Math.sin(a), z)); }
    return ptsPath(P);
  };
  /** The tape flat (the 3D one's picture of it: its shell, the label's print and writing, the window with its packs and hubs). */
  function tapeSvg() {
    const W = 1004, H = 638, r = seeded(77);
    const lab = CAS.LABEL, hole = CAS.LHOLE, win = CAS.WIN;
    const screw = (x, y, a) => '<g transform="translate(' + FX(x) + ' ' + FY(y) + ') rotate(' + a + ')"><circle r="21" fill="#3a2d22" opacity=".55"/><circle r="17.5" fill="url(#gyT-zinc)"/>'
      + '<path d="M-10 0h20M0 -10v20" stroke="#2a221b" stroke-width="4.4" stroke-linecap="round"/></g>';
    const thru = CAS.THRU.map(([x, y, rd]) => '<circle cx="' + FX(x) + '" cy="' + FY(y) + '" r="' + FL(rd) + '" fill="#1a130e"/>').join('');
    const trap = 'M' + CAS.TRAPV.map(([x, y]) => FX(x) + ' ' + FY(y)).join('L') + 'Z';
    let dust = ''; for (let i = 0; i < 14; i++) dust += '<circle cx="' + (FX(win.x - win.w / 2) + 8 + r() * (FL(win.w) - 16)).toFixed(1) + '" cy="' + (FY(win.y + win.h / 2) + 6 + r() * (FL(win.h) - 12)).toFixed(1) + '" r="' + (0.8 + r() * 1.4).toFixed(2) + '" fill="#fff" opacity="' + (0.15 + r() * 0.3).toFixed(2) + '"/>';
    // the hubs as the 3D ones: white nylon, six teeth round a dark spline hole, the leader clamp in the rim
    const hub = (id, i) => {
      let teeth = ''; for (let k = 0; k < 6; k++) teeth += '<rect x="-7" y="-46" width="14" height="13" rx="2.5" fill="#f3efe6" transform="rotate(' + (k * 60) + ')"/>';
      return '<g id="' + id + '" transform="translate(' + FX(CAS.HUBX[i]) + ' ' + FY(CAS.HUBY) + ')"><g class="r">'
        + '<circle r="109" fill="#f3efe6"/><circle r="109" fill="none" stroke="#cfc6b6" stroke-width="3"/><circle r="98" fill="none" stroke="#fff" stroke-opacity=".7" stroke-width="2"/>'
        + '<rect x="70" y="-11" width="30" height="22" rx="3" fill="#d9d2c4"/><rect x="74" y="-4" width="22" height="8" rx="2" fill="#5a4c40"/>'
        + '<circle r="46" fill="#1c1814"/>' + teeth + '</g><circle class="s" r="40" fill="none" stroke="#8f8980" stroke-width="16" opacity="0"/></g>';
    };
    const wx = FX(win.x - win.w / 2), wy = FY(win.y + win.h / 2), ww = FL(win.w), wh = FL(win.h);
    return '<path d="' + rr(0, 0, W, H, 34) + '" fill="url(#gyT-shell)"/>'
      + '<path d="' + rr(1.5, 1.5, W - 3, H - 3, 33) + '" fill="none" stroke="#fff4dc" stroke-opacity=".5" stroke-width="3"/>'
      + '<path d="' + trap + '" fill="#d3bf9a" stroke="#a8916c" stroke-width="3" stroke-linejoin="round"/>' + thru
      + '<path d="' + rr(wx - 10, wy - 10, ww + 20, wh + 20, FL(win.r) + 8) + '" fill="#a89270"/>'
      + '<g clip-path="url(#gyT-tclip)"><rect x="' + wx + '" y="' + wy + '" width="' + ww + '" height="' + wh + '" fill="url(#gyT-win)"/>'
      + '<circle id="gyTpackL" cx="' + FX(CAS.HUBX[0]) + '" cy="' + FY(CAS.HUBY) + '" r="160" fill="url(#gyT-pack)"/>'
      + '<circle id="gyTpackR" cx="' + FX(CAS.HUBX[1]) + '" cy="' + FY(CAS.HUBY) + '" r="110" fill="url(#gyT-pack)"/>'
      + hub('gyThubL', 0) + hub('gyThubR', 1)
      + '<g fill="#efe6d6" opacity=".75">' + [...Array(13)].map((_, i) => '<rect x="' + (W / 2 + (i - 6) * 20 - 1) + '" y="' + (wy + wh - 21 - (i % 3 ? 8 : 14)) + '" width="2" height="' + (i % 3 ? 8 : 14) + '"/>').join('') + '</g>'
      + '<rect x="' + wx + '" y="' + wy + '" width="' + ww + '" height="' + wh + '" fill="url(#gyT-band)"/>' + dust + '</g>'
      + '<g clip-path="url(#gyT-lclip)"><svg x="' + FX(lab.x0) + '" y="' + FY(lab.y0 + lab.h) + '" width="' + FL(lab.w) + '" height="' + FL(lab.h) + '" viewBox="0 0 1024 546" preserveAspectRatio="none" class="gy-tlab">'
      + '<rect width="1024" height="546" fill="#f2e8d5"/><image href="' + ASSET + 'cassette/label-col.webp" width="1024" height="1092"/></svg></g>'
      + '<path clip-rule="evenodd" fill="none" stroke="#b9a37f" stroke-width="2" d="' + rrm(lab.x0 + lab.w / 2, lab.y0 + lab.h / 2, lab.w, lab.h, lab.r) + rrm(hole.x, hole.y, hole.w, hole.h, hole.r) + '"/>'
      + '<g id="gyTink"></g>'
      + CAS.WELLS.map(([x, y], i) => screw(x, y, [12, 38, 71, 23][i])).join('') + screw(CAS.CWELL[0], CAS.CWELL[1], 55);
  }
  /** px per mm downward at the top of the body (a key's travel), and the key's corners for key i at travel t (0 … 1). */
  const keyQuads = (i, t) => {
    const [x0, x1] = keyX(i), y1 = BODY.H + KEYS.up - t * KEYS.travel, y0 = BODY.H - 0.5, z0 = KEYS.cz - KEYS.d / 2, z1 = KEYS.cz + KEYS.d / 2, P = fr.P;
    return { top: [P(x0, y1, z0), P(x1, y1, z0), P(x1, y1, z1), P(x0, y1, z1)], front: [P(x0, y1, z1), P(x1, y1, z1), P(x1, y0, z1), P(x0, y0, z1)], side: [P(x1, y1, z1), P(x1, y1, z0), P(x1, y0, z0), P(x1, y0, z1)], x0, x1, y1 };
  };
  /** A key flat: its side, front and top (the sign printed on the top), down by its travel. */
  function keySvg(k, i, t, sign) {
    const q = keyQuads(i, t), play = k === 'play', cs = play ? ['#914b35', '#a85a3e', '#c66f4f', '#f6ecdb'] : ['#b49e7d', '#d6c3a2', '#f1e5cf', '#493b32'];
    const w = q.x1 - q.x0, s = Math.min(0.5 * w / 24, 0.62 * KEYS.d / 16), cx = (q.x0 + q.x1) / 2;
    return '<path d="' + ptsPath(q.side) + '" fill="' + cs[0] + '"/><path d="' + ptsPath(q.front) + '" fill="' + cs[1] + '"/><path d="' + ptsPath(q.top) + '" fill="' + cs[2] + '" stroke="rgba(255,255,255,.35)" stroke-width=".6"/>'
      + '<g transform="' + affine([cx - 12 * s, q.y1, KEYS.cz - 8 * s], [1, 0, 0], [0, 0, 1], s) + '" fill="' + cs[3] + '">' + ICON[sign] + '</g>';
  }
  /** The volume wheel's part outside the body (its knurls turned by a): the rim, its face, the ridges. */
  function wheelSvg(a) {
    const P = fr.P, Wl = WHEEL, x0 = BODY.W / 2, th = Math.acos(clamp((x0 - Wl.x) / Wl.r, -1, 1)), arc = (z, rr2) => { const o = []; for (let i = 0; i <= 18; i++) { const t = -th + 2 * th * i / 18; o.push(P(Wl.x + rr2 * Math.cos(t), Wl.y + rr2 * Math.sin(t), z)); } return o; };
    const front = arc(Wl.z + Wl.t / 2, Wl.r), back = arc(Wl.z - Wl.t / 2, Wl.r);
    let ridges = '';
    for (let i = 0; i < 60; i++) { const t = ((i / 60) * 360 + a) % 360 * D2R, tt = t > Math.PI ? t - 2 * Math.PI : t; if (Math.abs(tt) > th) continue;
      const p0 = P(Wl.x + Wl.r * Math.cos(tt), Wl.y + Wl.r * Math.sin(tt), Wl.z + Wl.t / 2), p1 = P(Wl.x + Wl.r * Math.cos(tt), Wl.y + Wl.r * Math.sin(tt), Wl.z - Wl.t / 2);
      ridges += 'M' + n1(p0[0]) + ' ' + n1(p0[1]) + 'L' + n1(p1[0]) + ' ' + n1(p1[1]); }
    return '<path d="' + ptsPath(front.concat(back.slice().reverse())) + '" fill="#9c845f"/><path d="' + ptsPath(front) + '" fill="#bfa47b"/><path d="' + ridges + '" stroke="#6e5a40" stroke-width=".9" opacity=".8"/>';
  }
  /**
   * The player flat, as the camera sees it: its shadow, its back outline, its right side, its top with the keys' slots, the
   * jack and the keys, the wheel, its front, the door (the reference's tan, its rails, its print, its screws) with the window
   * and the tape behind it.
   */
  function playerSvg() {
    const f = fr, P = f.P, B = BODY, D = DOOR, Z = B.T / 2, ZD = Z + 0.3, cw = f.cw, dh = Math.round(cw * LAY.h / LAY.w);
    const foot = P(0, 0, 0), sx = (P(B.W / 2, 0, 0)[0] - P(-B.W / 2, 0, 0)[0]) / 2;
    const slots = LAY.keys.map((k, i) => { const [x0, x1] = keyX(i), z0 = KEYS.cz - KEYS.d / 2 - 0.7, z1 = KEYS.cz + KEYS.d / 2 + 0.7; return '<path d="' + ptsPath([P(x0 - 0.7, B.H, z0), P(x1 + 0.7, B.H, z0), P(x1 + 0.7, B.H, z1), P(x0 - 0.7, B.H, z1)]) + '" fill="#3a2d22" opacity=".7"/>'; }).join('');
    const legends = ['REW', 'PLAY / PAUSE', 'STOP / EJECT', 'FF'].map((t, i) => { const [x0, x1] = keyX(i); return '<text x="' + n1((x0 + x1) / 2) + '" y="0" text-anchor="middle">' + t + '</text>'; }).join('');
    const jc = P(JACK[0], B.H, JACK[1]), jr = (P(JACK[0] + 3.4, B.H, JACK[1])[0] - jc[0]), jry = Math.abs(P(JACK[0], B.H, JACK[1] + 3.4)[1] - jc[1]);
    const hinge = P(0, D.cy - D.h / 2, ZD)[1];
    const lp = '<path d="' + rr(-D.w / 2 * 10, -D.h / 2 * 10, D.w * 10, D.h * 10, D.r * 10) + '"/>';
    const wl = { x: -D.win.w / 2, y: -(D.win.cy - D.cy) - D.win.h / 2, w: D.win.w, h: D.win.h, r: D.win.r };
    const wpath = rr(wl.x, wl.y, wl.w, wl.h, wl.r);
    const screws = [[-1, -1], [1, -1], [1, 1], [-1, 1]].map(([a, b], i) => '<g transform="translate(' + n1(a * (D.w / 2 - 4.6)) + ' ' + n1(b * (D.h / 2 - 4.6)) + ') rotate(' + [20, 64, 11, 40][i] + ')"><circle r="2.5" fill="#8c7656" opacity=".6"/><circle r="1.95" fill="url(#gyT-zinc)"/><path d="M-1.1 0h2.2M0 -1.1v2.2" stroke="#3a2d22" stroke-width=".45" stroke-linecap="round"/></g>').join('');
    return '<svg class="gy-tsvg" viewBox="0 0 ' + cw + ' ' + dh + '" aria-hidden="true"><defs>'
      + '<linearGradient id="gyT-body" gradientTransform="rotate(55 .5 .5)"><stop offset="0" stop-color="#e4d2b1"/><stop offset=".55" stop-color="#d8c4a1"/><stop offset="1" stop-color="#c9b28e"/></linearGradient>'
      + '<linearGradient id="gyT-door" gradientTransform="rotate(55 .5 .5)"><stop offset="0" stop-color="#e8d7b7"/><stop offset=".55" stop-color="#dac6a3"/><stop offset="1" stop-color="#cab38f"/></linearGradient>'
      + '<linearGradient id="gyT-side" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#bca682"/><stop offset="1" stop-color="#9a8464"/></linearGradient>'
      + '<linearGradient id="gyT-shell" gradientTransform="rotate(55 .5 .5)"><stop offset="0" stop-color="#e4d2b1"/><stop offset=".5" stop-color="#d8c4a1"/><stop offset="1" stop-color="#c9b28e"/></linearGradient>'
      + '<radialGradient id="gyT-zinc" cx=".4" cy=".35"><stop offset="0" stop-color="#d6cfbd"/><stop offset=".8" stop-color="#ada389"/><stop offset="1" stop-color="#7f7563"/></radialGradient>'
      + '<linearGradient id="gyT-win" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#5d4e40"/><stop offset="1" stop-color="#3d3229"/></linearGradient>'
      + '<radialGradient id="gyT-pack" cx=".5" cy=".5" r=".5"><stop offset="0" stop-color="#6b4428"/><stop offset=".8" stop-color="#5a3a22"/><stop offset=".95" stop-color="#7a5434"/><stop offset="1" stop-color="#3e2716"/></radialGradient>'
      + '<linearGradient id="gyT-band" x1="0" y1="0" x2="1" y2=".4"><stop offset="0" stop-color="#fff" stop-opacity="0"/><stop offset=".38" stop-color="#fff" stop-opacity="0"/><stop offset=".45" stop-color="#fff2df" stop-opacity=".22"/><stop offset=".52" stop-color="#fff" stop-opacity=".04"/><stop offset=".58" stop-color="#fff2df" stop-opacity=".1"/><stop offset=".64" stop-color="#fff" stop-opacity="0"/></linearGradient>'
      + '<linearGradient id="gyT-pane" x1="0" y1="0" x2="1" y2=".55"><stop offset="0" stop-color="#fff" stop-opacity=".16"/><stop offset=".3" stop-color="#fff" stop-opacity=".05"/><stop offset=".34" stop-color="#fff" stop-opacity="0"/><stop offset="1" stop-color="#000" stop-opacity=".1"/></linearGradient>'
      + '<filter id="gyT-soft" x="-20%" y="-60%" width="140%" height="220%"><feGaussianBlur stdDeviation="' + n1(sx * 0.05) + '"/></filter>'
      + '<clipPath id="gyT-wclip"><path d="' + wpath + '"/></clipPath>'
      + '<clipPath id="gyT-tclip"><path d="' + rr(FX(CAS.WIN.x - CAS.WIN.w / 2), FY(CAS.WIN.y + CAS.WIN.h / 2), FL(CAS.WIN.w), FL(CAS.WIN.h), FL(CAS.WIN.r)) + '"/></clipPath>'
      + '<clipPath id="gyT-lclip"><path clip-rule="evenodd" d="' + rrm(CAS.LABEL.x0 + CAS.LABEL.w / 2, CAS.LABEL.y0 + CAS.LABEL.h / 2, CAS.LABEL.w, CAS.LABEL.h, CAS.LABEL.r) + rrm(CAS.LHOLE.x, CAS.LHOLE.y, CAS.LHOLE.w, CAS.LHOLE.h, CAS.LHOLE.r) + '"/></clipPath>'
      + '</defs><g class="gy-tplayer">'
      + '<ellipse cx="' + n1(foot[0]) + '" cy="' + n1(foot[1] - sx * 0.02) + '" rx="' + n1(sx * 1.08) + '" ry="' + n1(sx * 0.16) + '" fill="#5a3f26" opacity=".42" filter="url(#gyT-soft)"/>'
      + '<path d="' + rrAt(0, B.H / 2, B.W, B.H, B.R, -Z) + '" fill="#a88e6c"/>'
      + '<path d="' + ptsPath([P(B.W / 2, B.R, Z), P(B.W / 2, B.R, -Z), P(B.W / 2, B.H - B.R, -Z), P(B.W / 2, B.H - B.R, Z)]) + '" fill="url(#gyT-side)"/>'
      + '<g class="gy-twheel">' + wheelSvg(0) + '</g>'
      + '<path d="' + ptsPath([P(-B.W / 2 + B.R, B.H, Z), P(B.W / 2 - B.R, B.H, Z), P(B.W / 2 - B.R, B.H, -Z), P(-B.W / 2 + B.R, B.H, -Z)]) + '" fill="#e9dabd"/>'
      + slots
      + '<g transform="' + affine([0, B.H, KEYS.cz - KEYS.d / 2 - 2.6], [1, 0, 0], [0, 0, 1]) + '" font-size="1.9" fill="#6f5d4d" font-family="ui-rounded,system-ui,sans-serif" letter-spacing=".25">' + legends
      + '<text x="' + JACK[0] + '" y="-3.2" text-anchor="middle">PHONES</text></g>'
      + '<ellipse cx="' + n1(jc[0]) + '" cy="' + n1(jc[1]) + '" rx="' + n1(jr) + '" ry="' + n1(jry) + '" fill="#cfc8bb"/><ellipse cx="' + n1(jc[0]) + '" cy="' + n1(jc[1]) + '" rx="' + n1(jr * 0.56) + '" ry="' + n1(jry * 0.56) + '" fill="#1c1612"/>'
      + LAY.keys.map((k, i) => '<g class="gy-tk" data-k="' + k + '">' + keySvg(k, i, 0, k) + '</g>').join('')
      + '<path d="' + rrAt(0, B.H / 2, B.W, B.H, B.R, Z) + '" fill="url(#gyT-body)"/>'
      + '<g class="gy-tswing" data-hinge="' + n1(hinge) + '"><g transform="' + affine([0, D.cy, ZD], [1, 0, 0], [0, -1, 0]) + '">'
      + '<path d="' + rr(-D.w / 2, -D.h / 2, D.w, D.h, D.r) + '" fill="url(#gyT-door)" stroke="#b49e7d" stroke-width=".4"/>'
      + '<rect x="' + (-D.w / 2 + 6) + '" y="' + (-D.h / 2 + 2.2) + '" width="' + (D.w - 12) + '" height="1.1" rx=".55" fill="#9a8464" opacity=".5"/>'
      + '<rect x="' + (-D.w / 2 + 6) + '" y="' + (D.h / 2 - 3.3) + '" width="' + (D.w - 12) + '" height="1.1" rx=".55" fill="#9a8464" opacity=".5"/>'
      + '<g font-family="ui-rounded,system-ui,sans-serif"><text x="' + (-D.w / 2 + 7.5) + '" y="' + (D.h / 2 - 6.4) + '" font-size="3" font-weight="800" letter-spacing=".5" fill="#bd6849">DULPERE</text>'
      + '<text x="' + (D.w / 2 - 7.5) + '" y="' + (D.h / 2 - 6.4) + '" font-size="1.9" letter-spacing=".3" fill="#6f5d4d" text-anchor="end">STEREO CASSETTE PLAYER  <tspan font-weight="800">DP-2</tspan></text></g>'
      + '<g clip-path="url(#gyT-wclip)"><path d="' + wpath + '" fill="#2e261f"/>'
      + '<g class="gy-tmove"><g transform="translate(' + n1(CASAT[0] - CAS.W / 2) + ' ' + n1(-(CASAT[1] + CAS.H / 2 - D.cy)) + ') scale(.1)">' + tapeSvg() + '</g></g>'
      + '<path d="' + wpath + '" fill="url(#gyT-pane)"/></g>'
      + '<path d="' + wpath + '" fill="none" stroke="#695948" stroke-width="1.5"/>'
      + screws + '</g></g></g></svg>';
  }
  let el = {};
  /** Built when the cassette is first chosen (nothing of it before): the player's stage and the strip of status and timeline. */
  function build() {
    if (built) return;
    built = true;
    if (!document.querySelector('link[href$="fonts/pen.css"]')) { const l = document.createElement('link'); l.rel = 'stylesheet'; l.href = ASSET + 'fonts/pen.css'; document.head.appendChild(l); }
    fetchOgg();
    const keyBtn = k => '<button type="button" class="gy-tctl gy-tkey" data-k="' + k + '" aria-label="' + NAMES[k] + '" aria-pressed="false"></button>';
    box.innerHTML = '<div class="gy-tdesk"><div class="gy-tpic"></div><div class="gy-thit" aria-hidden="true"></div>'
      + '<div class="gy-tkeys">' + LAY.keys.map(keyBtn).join('') + '</div>'
      + '<div class="gy-tctl gy-tvol" role="slider" tabindex="0" aria-label="음량" aria-valuemin="0" aria-valuemax="100" aria-valuenow="70"></div></div>'
      + '<div class="gy-tstrip"><div class="gy-trow"><span class="gy-tst"><i class="gy-tled" data-m="stop"></i><span class="gy-tw" role="status" aria-live="polite">정지</span><span class="gy-tn"></span></span>'
      + '<button type="button" class="gy-tctl gy-tface" hidden aria-label="테이프 뒤집기">A면</button></div>'
      + '<div class="gy-tseekrow"><span class="gy-tel">0:00</span><div class="gy-tseek" role="slider" tabindex="0" aria-label="재생 위치" aria-valuemin="0" aria-valuemax="100" aria-valuenow="0">'
      + '<i class="gy-trail"><i class="gy-tfill"></i></i><i class="gy-tthumb"></i></div><span class="gy-tdu">0:00</span></div></div>';
    el = { desk: box.querySelector('.gy-tdesk'), pic: box.querySelector('.gy-tpic'), hit: box.querySelector('.gy-thit'), vol: box.querySelector('.gy-tvol'),
      led: box.querySelector('.gy-tled'), w: box.querySelector('.gy-tw'), n: box.querySelector('.gy-tn'), face: box.querySelector('.gy-tface'),
      el: box.querySelector('.gy-tel'), du: box.querySelector('.gy-tdu'), seek: box.querySelector('.gy-tseek'), fill: box.querySelector('.gy-tfill'), thumb: box.querySelector('.gy-tthumb'), keys: {} };
    for (const b of box.querySelectorAll('.gy-tkey')) el.keys[b.dataset.k] = b;
    box.addEventListener('click', e => {
      const b = e.target.closest('.gy-tkey');
      if (b) { press(b.dataset.k === 'play' ? 'playkey' : b.dataset.k); return; }
      if (e.target.closest('.gy-tface')) press('flip');
    });
    // a key held: drawn down while the finger is on it (the 3D keys too)
    const held = e => { const b = e.target.closest && e.target.closest('.gy-tkey'); if (b) { if (e.type === 'pointerdown') dip(b.dataset.k); } };
    box.addEventListener('pointerdown', held);
    wireSeek(); wireCassette(); wireVolume();
    io = new IntersectionObserver(es => { for (const e of es) inView = e.isIntersecting; dirty = true; });
    io.observe(box);
    placeDesk();
    dirty = true;
  }
  /** The flat player drawn for the box's size (frame()), the hit boxes where frame() has the window, the keys and the wheel. */
  let placed = '', drawnKeys = '', drawnWheel = -1;
  function placeDesk() {
    if (!el.pic) return;
    const r = box.getBoundingClientRect(); if (r.width < 2) return;
    const key = Math.round(r.width) + 'x' + Math.round(r.height); if (key === placed) return; placed = key;
    fr = frame(r.width, r.height);
    el.pic.innerHTML = playerSvg();
    Object.assign(el, { svg: el.pic.firstChild, packL: $('gyTpackL'), packR: $('gyTpackR'), hubL: box.querySelector('#gyThubL .r'), hubR: box.querySelector('#gyThubR .r'),
      smearL: box.querySelector('#gyThubL .s'), smearR: box.querySelector('#gyThubR .s'), ink: $('gyTink'), lab: box.querySelector('.gy-tlab'),
      mv: box.querySelector('.gy-tmove'), swing: box.querySelector('.gy-tswing'), player: box.querySelector('.gy-tplayer'), wheel: box.querySelector('.gy-twheel'), k2d: {} });
    for (const g of box.querySelectorAll('.gy-tk')) el.k2d[g.dataset.k] = g;
    drawnKeys = ''; drawnWheel = -1; inkKey = '';
    const px = v => n1(v) + 'px', bb = pts => { const xs = pts.map(p => p[0]), ys = pts.map(p => p[1]); return [Math.min(...xs), Math.min(...ys), Math.max(...xs), Math.max(...ys)]; };
    // the window (a finger leans the player; two taps turn a two-faced tape over)
    const D = DOOR, ZD = BODY.T / 2 + 0.3, wb = bb([fr.P(-D.win.w / 2, D.win.cy - D.win.h / 2, ZD), fr.P(D.win.w / 2, D.win.cy + D.win.h / 2, ZD), fr.P(D.win.w / 2, D.win.cy - D.win.h / 2, ZD), fr.P(-D.win.w / 2, D.win.cy + D.win.h / 2, ZD)]);
    Object.assign(el.hit.style, { left: px(wb[0]), top: px(wb[1]), width: px(wb[2] - wb[0]), height: px(wb[3] - wb[1]) });
    // the keys: each box over its key's top and front, at least 56 × 44, and never over the next key's middle
    LAY.keys.forEach((k, i) => {
      const q = keyQuads(i, 0), b = bb([...q.top, ...q.front]), cx = (b[0] + b[2]) / 2, cy = (b[1] + b[3]) / 2;
      const w = Math.max(LAY.hit[0], b[2] - b[0] + 6), h = Math.max(LAY.hit[1], b[3] - b[1] + 10);
      Object.assign(el.keys[k].style, { left: px(cx - w / 2), top: px(cy - h / 2), width: px(w), height: px(h) });
    });
    // the wheel: what sticks out of the side and a finger's width round it
    const Wl = WHEEL, vb = bb([fr.P(BODY.W / 2, Wl.y - Wl.r, Wl.z + Wl.t / 2), fr.P(Wl.x + Wl.r, Wl.y, Wl.z - Wl.t / 2), fr.P(BODY.W / 2, Wl.y + Wl.r, Wl.z + Wl.t / 2)]);
    const vw = Math.max(40, vb[2] - vb[0] + 16), vh = Math.max(56, vb[3] - vb[1] + 8), vx = (vb[0] + vb[2]) / 2, vy = (vb[1] + vb[3]) / 2;
    Object.assign(el.vol.style, { left: px(Math.min(r.width - vw, vx - vw / 2)), top: px(vy - vh / 2), width: px(vw), height: px(vh) });
    box.style.setProperty('--gyTkx', n3(fr.kx));
    inkFor(label());
  }

  /* ── the label's handwriting (blue-black ballpoint: each letter a little off its line, the line a little askew) ── */
  let inkKey = '';
  const wide = ch => /[ᄀ-ᇿ　-鿿가-힯＀-￯]/.test(ch);
  /**
   * The letters of a line as a hand wrote them: [{ch, dx (mm), dy (mm), rot (rad)}]. A letter of the phone's own print (한글,
   * a fallback when the pen's font is not there yet) keeps to its line: its print shaken letter by letter reads as a jitter.
   */
  function hand(text, size, seed, o = {}) {
    const r = seeded(seed), out = [];
    for (const ch of String(text)) {
      const dy = (r() - 0.5) * size * 0.06, rot = (r() - 0.5) * 0.07 + (o.slant || 0), sc = 1 + (r() - 0.5) * 0.07;
      out.push(wide(ch) ? { ch, dy: 0, rot: 0, sc: 1 } : { ch, dy: +dy.toFixed(3), rot: +rot.toFixed(3), sc: +sc.toFixed(3) });
    }
    return out;
  }
  /** The label's writing, in mm on its face (the 3D deck writes the same): the title, "LP 녹음", the face, the date. */
  function writing(lab, face) {
    const k = hash(lab.key + face), t = lab.title, size = clamp(58 / Math.max(6, [...t].reduce((s, ch) => s + (wide(ch) ? 1 : 0.5), 0)), 4.6, 7.4);
    const out = [{ text: t, x: -39.2, y: 15.25, size, seed: k, rise: -0.0016, slant: -0.012 }];
    if (lab.small) out.push({ text: lab.small, x: 23.5, y: 15.5, size: 3.9, seed: k + 3 });
    out.push({ text: face, x: CAS.SIDE.x + CAS.SIDE.w - 3.55, y: CAS.SIDE.y - 3.85, size: 4.6, seed: k + 5 });
    out.push({ text: lab.date, x: 21.5, y: -16.0, size: 3.8, seed: k + 7, rise: 0.001 });
    return out.map(w => Object.assign(w, { letters: hand(w.text, w.size, w.seed, w) }));
  }
  function inkFor(lab) {
    if (!el.ink || lab.key + lab.face === inkKey) return;
    inkKey = lab.key + lab.face;
    let ink = '';
    for (const w of writing(lab, lab.face)) {
      const dy = w.letters.map(l => FL(l.dy)), d = []; let at = 0;
      for (const v of dy) { d.push((v - at).toFixed(1)); at = v; }
      const tilt = w.rise ? Math.atan(w.rise * 23.5) * 180 / Math.PI : 0;     // (the prototype's rise per pixel at 23.5 px/mm)
      const one = (ox, op) => '<text x="' + (FX(w.x) + ox) + '" y="' + (FY(w.y) + ox * 0.5) + '" dy="' + d.join(' ') + '" font-size="' + FL(w.size) + '" opacity="' + op + '">' + esc(w.text) + '</text>';
      ink += '<g transform="rotate(' + tilt.toFixed(2) + ' ' + FX(w.x) + ' ' + FY(w.y) + ')">' + one(0, 0.9) + one(1.2, 0.3) + '</g>';
    }
    el.ink.innerHTML = '<g font-family="' + HAND + '" fill="' + INKC + '">' + ink + '</g>';
    if (el.lab) el.lab.setAttribute('viewBox', lab.face === 'B' ? '0 546 1024 546' : '0 0 1024 546');
  }

  /* ── the tape's own moves (H1 tape: the piece's record flight is these): out of the door and in, turned round; the door ── */
  const anims = [];
  let pending = [], moveAnim = null, outKind = 'swap';
  function finishAll() {
    for (const res of pending) res(); pending = [];
    if (moveAnim) try { moveAnim.cancel(); } catch (e) {}
    moveAnim = null; phase = '';
    if (el.mv) try { el.mv.getAnimations().forEach(a => a.cancel()); } catch (e) {}
  }
  /** Let go: the door swings down and the tape tips out with it; the list opens to pick a tape. */
  function eject(quiet) {
    if (door.open) return;
    door.open = true; door.at = performance.now(); dirty = true;
    // (the recording's own moments: its key click with ■'s dip, the latch letting go at 0.30 s as the door starts down)
    sfx('eject', { quiet });
    box.classList.add('gy-open');
    K.openSheet(L.albumIdx);
  }
  /** Set back (■ again, ▶, the list closed without a pick); quietly when another tape is coming in (seat false). */
  function shut(seat) {
    if (!door.open) return;
    door.from = doorAngle(performance.now()); door.open = false; door.shutAt = performance.now(); dirty = true;
    box.classList.remove('gy-open');
    if (seat) {
      const t = ctxOk() ? L.actx.currentTime + 0.2 : undefined; sfx('seat', { offset: 0.8, level: LEVEL.seatBack, at: t });
      if (K.sheetOpen()) K.closeSheet();
    }
  }
  const sameTape = (a, b) => Math.floor(a / 2) === Math.floor(b / 2);
  /** The 2D move from the pose's numbers (the 3D one reads the same pose): a few keyframes of it (mm: the door's own plane). */
  function frames2d(ph, n = 12) {
    const out = [];
    for (let i = 0; i <= n; i++) {
      const u = i / n, p = casPose(ph, u), k = 1 + p.z / 260;
      out.push({ offset: u, opacity: p.o, transform: 'translate(' + p.x.toFixed(2) + 'px,' + (-p.lift - p.z * 0.25).toFixed(2) + 'px) scale(' + (k * Math.cos(p.rot * D2R)).toFixed(4) + ',' + k.toFixed(4) + ')' });
    }
    return out;
  }
  /** The piece's record flight (changeAlbum, turnOver) on the cassette: the door down, the tape out (away, or turned round), then in. */
  window.__gyTapeAnim = ph => {
    if (!seen() || !el.mv || !K.framing()) {
      // (at once: out of sight, or a frame long in coming; an 'in' at once is home at once)
      if (ph === 'in') {
        inkFor(label());
        if (moveAnim) { try { moveAnim.cancel(); } catch (e) {} moveAnim = null; }
        if (phase) { phase = ''; dirty = true; }
        if (door.open) shut(false);
      }
      return null;
    }
    const flipping = ph === 'out' ? (mine() && K.turning >= 0 && K.turning !== MINE.side && sameTape(MINE.side, K.turning)) : outKind === 'flip';
    const how = flipping ? 'flip' : 'swap';
    anims.push(ph + ':' + how); if (anims.length > 40) anims.shift();
    phase = ph + ':' + how; dirty = true;
    const ms = reduce ? MS.fade : how === 'flip' ? (ph === 'out' ? MS.flipOut : MS.flipIn) : (ph === 'out' ? MS.swapOut : MS.swapIn);
    if (ph === 'out') {
      outKind = how;
      if (door.open) { door.open = false; door.shutAt = -1e9; box.classList.remove('gy-open'); }
      // the door let go (the recording from its latch, 0.28 s in, as the door starts down); turned round: the loose hubs rattle
      if (!reduce) sfx('eject', { offset: 0.28, level: LEVEL.doorOut });
      if (how === 'flip') { K.say((K.turning % 2 ? 'B' : 'A') + '면으로', 1800); sfx('rattle', { at: ctxOk() ? L.actx.currentTime + 0.25 : undefined }); }
    } else {
      inkFor(label());
      // the door shut where the move ends: the recording's first clack (0.835 s into it) at 0.98 of the phase
      if (how === 'flip') sfx('rattle2');
      sfx('seat', reduce ? { offset: 0.8, level: how === 'flip' ? LEVEL.seatFlip : LEVEL.seat } : { offset: Math.max(0, 0.835 - 0.98 * ms / 1000), level: how === 'flip' ? LEVEL.seatFlip : LEVEL.seat });
    }
    return new Promise(res => {
      pending.push(res);
      const done = () => { pending = pending.filter(r => r !== res); res(); };
      try {
        if (ph === 'in' && moveAnim) { moveAnim.cancel(); moveAnim = null; }
        const a = el.mv.animate(frames2d(phase), { duration: ms, easing: 'linear', fill: ph === 'out' ? 'forwards' : 'none' });
        moveAnim = a;
        a.finished.then(() => {
          if (ph === 'in') { phase = ''; moveAnim = null; dirty = true; done(); return; }
          done();
          // (an 'out' with no 'in' after it: the tape back where it was)
          setTimeout(() => { if (moveAnim === a) { a.cancel(); moveAnim = null; phase = ''; dirty = true; } }, 3000);
        }, done);
      } catch (e) { done(); }
    });
  };

  /* ── the seek line: dragged, the place moves (the reels turn with it, the whir follows the finger), played on from there ── */
  function wireSeek() {
    const s = el.seek;
    const at = e => { const r = s.getBoundingClientRect(); return cl((e.clientX - r.left) / Math.max(1, r.width)); };
    let last = null;
    const move = (u, now) => {
      const A = album(), T = A.tracks[L.trackIdx]; if (!T) return;
      const d = L.trackDur(A, T), x0 = L.albumPos();
      L.seekTo(u);
      const dx = Math.abs(L.albumPos() - x0), dt = last ? Math.max(0.016, (now - last) / 1000) : 0.05; last = now;
      const rate = dx / dt;                                   // (times real time)
      whir(true); whirOut(true); whirAt(clamp(rate / Math.max(1, math.windRate(A.total)), 0, 1), rate * V / (2 * Math.PI * 14), false);
      // (the finger held still: the reels stop, so does the whir)
      clearTimeout(drag.quiet); drag.quiet = setTimeout(() => { if (drag) whirOut(false); }, 140);
      dirty = true;
    };
    s.addEventListener('pointerdown', e => {
      if (L.busy || wind) return;
      try { s.setPointerCapture(e.pointerId); } catch (x) {}
      try { L.ensureAudio(); buffers(); } catch (x) {}
      drag = { was: !!L.playing, quiet: 0 }; last = null;
      quietUntil = performance.now() + 1e9;
      if (L.playing) L.pause();
      move(at(e), performance.now());
    });
    s.addEventListener('pointermove', e => { if (drag) move(at(e), performance.now()); });
    const up = async () => {
      if (!drag) return;
      const was = drag.was; clearTimeout(drag.quiet); drag = null; whir(false); dirty = true;
      quietUntil = performance.now() + 400;
      if (was) { await K.idle(3000); await L.play(); }
    };
    s.addEventListener('pointerup', up); s.addEventListener('pointercancel', up);
    s.addEventListener('keydown', e => {
      const A = album(), T = A.tracks[L.trackIdx]; if (!T) return;
      const d = L.trackDur(A, T), step = e.key === 'ArrowRight' ? 5 : e.key === 'ArrowLeft' ? -5 : 0;
      if (!step) return;
      e.preventDefault(); e.stopPropagation(); L.seekTo(cl((L.songPos + step) / d)); dirty = true;
    });
  }
  /* ── a finger on the cassette: it leans toward it; two taps within 350 ms turn a two-faced tape over ── */
  function wireCassette() {
    let lastTap = 0;
    const lean = e => {
      const r = el.hit.getBoundingClientRect();
      const x = clamp(((e.clientX - r.left) / r.width) * 2 - 1, -1, 1), y = clamp(((e.clientY - r.top) / r.height) * 2 - 1, -1, 1);
      if (!reduce) { tilt.tx = 2.2 * y; tilt.tz = -2.2 * x; tilt.at = performance.now(); }
      dirty = true;
    };
    el.hit.addEventListener('pointerdown', e => {
      try { el.hit.setPointerCapture(e.pointerId); } catch (x) {}
      lean(e);
      const now = performance.now();
      if (now - lastTap < 350) { lastTap = 0; if (twoFaced()) press('flip'); } else lastTap = now;
    });
    el.hit.addEventListener('pointermove', e => { if (tilt.at) lean(e); });
    const off = () => { tilt.tx = 0; tilt.tz = 0; tilt.at = 0; dirty = true; };
    el.hit.addEventListener('pointerup', off); el.hit.addEventListener('pointercancel', off); el.hit.addEventListener('pointerleave', off);
  }
  /* ── the volume wheel at the side: a thumb rolls it up or down (the amplifier's knob turns with it), ↑ ↓ on it too ── */
  const setVolume = v => {
    v = cl(v);
    if (L.setVolume) L.setVolume(v);
    else { const kn = $('knob'); if (kn) for (let i = 0; i < 40 && Math.abs(L.vol - v) > 0.026; i++) kn.dispatchEvent(new KeyboardEvent('keydown', { key: L.vol < v ? 'ArrowUp' : 'ArrowDown', bubbles: true })); }
    dirty = true;
  };
  function wireVolume() {
    const v = el.vol; let at = null;
    v.addEventListener('pointerdown', e => { at = { y: e.clientY, v: L.vol }; try { v.setPointerCapture(e.pointerId); } catch (x) {} e.preventDefault(); });
    // (a wheel's 270° under about 160 px of thumb)
    v.addEventListener('pointermove', e => { if (at) setVolume(at.v + (at.y - e.clientY) / 160); });
    const up = () => { at = null; };
    v.addEventListener('pointerup', up); v.addEventListener('pointercancel', up);
    v.addEventListener('keydown', e => { const d = { ArrowUp: 0.05, ArrowRight: 0.05, ArrowDown: -0.05, ArrowLeft: -0.05 }[e.key]; if (d == null) return; e.preventDefault(); e.stopPropagation(); setVolume(L.vol + d); });
  }

  /* ── each frame: the state, then (seen) the drawing ── */
  let lastMode = 'stop', dirty = true, lastDraw = 0, draws = 0, lastX = 0, shownK = -1, angKey = '', lastAt = performance.now(), stopKind = '', stopAt = 0, resumeKind = '';
  /** How the next stop is heard (its own sounds already made): kept for the change it leads to, never longer than 2 s. */
  function setStop(k) { stopKind = k; stopAt = performance.now(); }
  const ang = { l: 0, r: 0, sl: 0, sr: 0 };
  const shown = {};
  let tipShown = false;
  function step(dt) {
    if (!L.tape.on) return;
    const now = performance.now();
    if (wind) windStep(clamp(dt, 0, 0.5));
    if (door.open && (L.playing || (L.busy && L.motorOn))) shut(false);
    // let go and the list closed without a pick (not by a tape going in): set back
    if (door.open && !phase && now - door.at > 600 && !K.sheetOpen() && !L.busy) shut(true);
    const m = mode();
    if (m === 'end') endAt = faceKey(); else if (endAt && (!atEnd() || faceKey() !== endAt)) endAt = '';
    if (m !== lastMode) { transition(lastMode, m); lastMode = m; dirty = true; }
    // the keys: dipped to the bottom for 90 ms, then to where the latch holds them (paused: half travel); the auto-stop pops them
    for (const k of LAY.keys) {
      const keys = keysOf(m), held = now - travel.dip[k] < 90;
      let to = keys.includes(k) ? (k === 'play' && m === 'pause' ? HALF : LATCH) : 0;
      if (now < travel.pop && travel.popKey === k) to = LATCH;          // (latched until the auto-stop lets it go)
      if (held) to = 1;
      const x = travel[k], sp = to > x ? 28 : 16;
      travel[k] = Math.abs(to - x) < 0.004 ? to : x + (to - x) * Math.min(1, dt * sp);
      if (travel[k] !== x) dirty = true;
    }
    if (Math.abs(tilt.x - tilt.tx) > 0.001 || Math.abs(tilt.z - tilt.tz) > 0.001 || tilt.vx || tilt.vz) { tiltStep(Math.min(dt, 0.05)); dirty = true; }
    if (twoFaced() && !tipShown && seen()) { tipShown = true; if (kept('gy.lp.flipTip') == null) { kept('gy.lp.flipTip', '1'); K.say('테이프를 두 번 누르면 뒤집혀요', 2800); } }
  }
  /** A mode's change heard as a deck's: the roller and the motor when it starts to play, the motor running down when it stops. */
  function transition(from, to) {
    const quiet = performance.now() < quietUntil;
    if (to === 'play' && from !== 'play' && from !== 'search') {
      if (!quiet) {
        const t = ctxOk() ? L.actx.currentTime : 0;
        sfx('thock', { at: t + (resumeKind === 'unpause' ? 0.01 : 0.06) });
        motor(true, { short: resumeKind === 'unpause' });
        musicRamp(true);
      }
      resumeKind = '';
    }
    const kind = performance.now() - stopAt < 2000 ? stopKind : '';
    if (from === 'play' && to !== 'play' && to !== 'search') {
      if (!quiet && kind === '' && to !== 'open') motor(false);
    }
    // (any change spends it: a ■ on a paused tape or a wind leaves nothing for a later stop)
    stopKind = '';
  }
  const put = (node, attr, v) => { if (node && node.getAttribute(attr) !== v) { node.setAttribute(attr, v); return 1; } return 0; };
  const text = (node, v) => { if (node && node.textContent !== v) { node.textContent = v; return 1; } return 0; };
  function draw(force) {
    if (!built || !seen()) return;
    const now = performance.now();
    if (!force && now - lastDraw < 30) return;
    placeDesk();
    const A = album(), m = mode(), x = L.albumPos(), u = uNow(), pk = math.packs(u, A.total), fk = faceKey();
    shownK = L.trackIdx;
    // the hubs: turned by the tape that went past them since the last picture (at most 25° a picture, so 6 teeth never read backwards)
    if (fk !== angKey) { angKey = fk; lastX = x; }
    const dl = x - lastX; lastX = x;
    const ps = math.shown(u), tl = V * dl / ps.sup * 180 / Math.PI, tr = V * dl / ps.take * 180 / Math.PI;   // (on the packs as drawn)
    ang.sl = clamp(tl, -25, 25); ang.sr = clamp(tr, -25, 25);
    ang.l = (ang.l + ang.sl) % 360; ang.r = (ang.r + ang.sr) % 360;
    let n = 0;
    const keys = keysOf(m);
    // (the 3D deck over it draws the cassette: the flat one is left as it is)
    // the ▶/Ⅱ key's sign: Ⅱ while it plays (pressed then it pauses)
    const sign = (m === 'play' || (m === 'search' && wind && wind.play)) ? 'pause' : 'play';
    const flat = !box.classList.contains('gy3d');
    if (flat) {
      const k = 10;                                           // (mm to the drawing's tenths)
      n += put(el.packL, 'r', (ps.sup * k).toFixed(1)) + put(el.packR, 'r', (ps.take * k).toFixed(1));
      n += put(el.hubL, 'transform', 'rotate(' + (-ang.l).toFixed(1) + ')') + put(el.hubR, 'transform', 'rotate(' + (-ang.r).toFixed(1) + ')');
      const sm = s => clamp((Math.abs(s) - 15) / 10, 0, 0.85).toFixed(2);
      n += put(el.smearL, 'opacity', sm(ang.sl)) + put(el.smearR, 'opacity', sm(ang.sr));
      const p = poseNow(now);
      // the door swung down about its hinge (seen from 24° above: shorter as it comes toward you); the finger's lean
      const hy = +el.swing.dataset.hinge, ks = Math.cos((EL + p.door) * D2R) / Math.cos(EL * D2R);
      n += put(el.swing, 'transform', p.door ? 'translate(0 ' + n1(hy) + ') scale(1 ' + n3(ks) + ') translate(0 ' + n1(-hy) + ')' : '');
      const [fx, fy] = fr.P(0, 0, 0);
      n += put(el.player, 'transform', p.tiltX || p.tiltZ ? 'rotate(' + n3(-p.tiltZ * 0.8) + ' ' + n1(fx) + ' ' + n1(fy) + ') translate(0 ' + n3(-p.tiltX * 0.6) + ')' : '');
      // the keys down by their travel, the ▶ key's sign; the wheel's knurls turned with the volume
      const kk = LAY.keys.map(k => travel[k].toFixed(3)).join() + sign;
      if (kk !== drawnKeys) { drawnKeys = kk; LAY.keys.forEach((k, i) => { el.k2d[k].innerHTML = keySvg(k, i, travel[k], k === 'play' ? sign : k); }); n++; }
      const wa = Math.round(L.vol * 270);
      if (wa !== drawnWheel) { el.wheel.innerHTML = wheelSvg(-wa); n++; }
    }
    drawnWheel = Math.round(L.vol * 270);
    for (const k in el.keys) n += put(el.keys[k], 'aria-pressed', keys.includes(k) ? (k === 'play' && m === 'pause' ? 'mixed' : 'true') : 'false');
    n += put(el.vol, 'aria-valuenow', String(Math.round(L.vol * 100)));
    // the status: its LED, the word, the track or how long a wind runs; the chip for a tape with two faces
    const led = m === 'play' ? 'play' : m === 'pause' ? 'pause' : (m === 'rew' || m === 'ff' || m === 'search' || drag) ? 'wind' : 'stop';
    n += put(el.led, 'data-m', led);
    n += text(el.w, wordOf(m)) + text(el.n, detail(m) ? ' · ' + detail(m) : '');
    const two = twoFaced(), face = tapeOf().face + '면';
    if (el.face.hidden === two) { el.face.hidden = !two; n++; }
    n += text(el.face, face) + put(el.face, 'aria-label', '테이프 뒤집기 (지금 ' + face + ')');
    const [te, td, tu] = times();
    n += text(el.el, te) + text(el.du, td) + put(el.seek, 'aria-valuenow', String(Math.round(tu * 100))) + put(el.seek, 'aria-valuetext', te + ' / ' + td);
    const fw = (tu * 100).toFixed(2) + '%';
    if (el.fill.style.width !== fw) { el.fill.style.width = fw; el.thumb.style.left = fw; n++; }
    if (dirty) inkFor(label());
    if (n) { draws++; lastDraw = now; }
    dirty = false;
  }
  // (drawn when anything shown changed: the place too, moved while stopped by the progress line or ←/→)
  const moved = () => Math.abs(L.albumPos() - lastX) > 0.004 || L.trackIdx !== shownK || faceKey() !== angKey;
  const keysMoving = () => LAY.keys.some(k => { const m = mode(), on = keysOf(m).includes(k); return travel[k] !== (on ? (k === 'play' && m === 'pause' ? HALF : LATCH) : 0); });
  G.onFrame(dt => {
    lastAt = performance.now();
    step(dt);
    if (built && (dirty || wind || L.playing || phase || drag || door.open || performance.now() - door.shutAt < 400 || Math.abs(ang.sl) > 0.01 || moved() || keysMoving() || Math.round(L.vol * 270) !== drawnWheel)) draw(false);
  });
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
    // (the music went on while the turntable was the deck: the cassette takes it up as it is, nothing heard for a change it did not make)
    if (m === 'tape') { build(); lastMode = mode(); panelWords(); placed = ''; dirty = true; return; }
    // the turntable now: a search lands and plays there, a wind stops where it is, the tape's end is the side's start again
    const w = wind;
    finishAll();
    if (w) {
      endWind();
      if (w.kind === 'search' && w.play) (async () => { try { if (w.go) await w.go(w.k); else { L.setTrack(w.k); L.refreshTrackUI(); } await K.idle(3000); if (!L.playing) await L.play(); } catch (e) {} })();
    }
    // (a drag on the seek line cut short: its quiet lifted, and the music it paused on again, as letting go would have)
    unRewPlay();
    if (drag) { const was = drag.was; clearTimeout(drag.quiet); drag = null; whir(false); quietUntil = 0; if (was) (async () => { try { await K.idle(3000); if (!L.playing) await L.play(); } catch (e) {} })(); }
    if (endAt) { endAt = ''; if (!L.playing) { L.setTrack(0); L.refreshTrackUI(); } }
    if (door.open) { door.open = false; door.shutAt = -1e9; if (box) box.classList.remove('gy-open'); }
    landing = false;
    panelWords();
  }
  addEventListener('gy:deck', e => chosen(e.detail));
  addEventListener('resize', () => { placed = ''; dirty = true; });
  document.addEventListener('visibilitychange', () => { dirty = true; });

  /* ── the box: right after the turntable's, in its place; shown by vinyl.js's html[data-gy-view] ── */
  const deckEl = $('deck');
  box = document.createElement('section'); box.className = 'gy-tape'; box.id = 'gyTape'; box.setAttribute('aria-label', '카세트');
  if (deckEl) deckEl.after(box); else (document.querySelector('.left') || document.body).appendChild(box);
  if (window.ResizeObserver) new ResizeObserver(() => { placed = ''; dirty = true; }).observe(box);

  window.__gyTape = {
    get on() { return L.tape.on; },
    LAY, math, CAS, frame,
    state() {
      const A = album(), m = mode(), u = uNow(), pk = math.packs(u, A.total), t = tapeOf(), now = performance.now();
      const p = poseNow(now), [te, td] = times(), d = detail(m);
      return { mode: m, keys: keysOf(m), half: m === 'pause', face: t.face, faces: twoFaced() ? 2 : 1, tape: mine() ? t.no : 'rec' + L.albumIdx, door: door.open ? 'open' : 'shut',
        x: L.albumPos(), u, packs: { sup: pk.sup, take: pk.take }, shown: math.shown(u), angles: { l: ang.l, r: ang.r, sl: ang.sl, sr: ang.sr }, counter: counterNow(),
        word: wordOf(m), line: wordOf(m) + (d ? ' · ' + d : ''), time: [te, td], anim: phase, phaseU: phaseU(), dir: wind ? wind.dir : 0, v: wind ? wind.v || 0 : 0,
        drag: !!drag, tug: (now - tug) / 1000,
        travel: { rew: travel.rew, play: travel.play, stop: travel.stop, ff: travel.ff }, sign: (m === 'play' || (m === 'search' && wind && wind.play)) ? 'pause' : 'play',
        pose: p, lift: p.lift, hinge: p.door, tilt: { x: p.tiltX, z: p.tiltZ }, flip: phase.endsWith(':flip') ? p.rot : 0, vol: L.vol };
    },
    press: k => press(String(k)), command: c => command(String(c)), sideEnd, tick: dt => step(+dt || 0), label,
    /** The label's writing in mm on its face (the 3D deck paints it on its picture of the label). */
    writing: (lab, face) => writing(lab || label(), face || (lab || label()).face),
    /** A pose for a phase and its progress (the 3D deck's moves). */
    casPose, MS,
    /** Drawn again on its next frame (the 3D deck over it gone: its own drawing catches up). */
    redraw: () => { placed = ''; dirty = true; },
    get searching() { return !!(wind && wind.kind === 'search' && wind.play) || landing; },
    /** For checks: pictures drawn, the cassette's moves seen (out/in), the sound: its levels, the recordings, the last one-shots. */
    get draws() { return draws; }, get anims() { return anims.slice(); },
    sound: () => ({ hiss: snd.hissG ? snd.hissG.gain.value : 0, whir: snd.whir && !snd.whir.held ? snd.whir.out.gain.value : 0, whirHeld: !!(snd.whir && snd.whir.held), whirLevel: snd.whir ? snd.whir.level : null, buzz: snd.whir ? snd.whir.f : 0,
      flutter: !!snd.flut, level: LEVEL, mIn: M_IN, files: { eject: !!snd.ogg.eject, seat: !!snd.ogg.seat }, last: snd.fired.slice() }),
    /** For checks: a line as the hand writes it (letters off their line; the phone's own print kept on it). */
    ink: (t, size = 7.4, seed = 7) => hand(t, size, seed)
  };
  // On now if the cassette was the deck chosen last time (vinyl.js knew of it only now).
  K.relayout();
  if (L.tape.on) chosen('tape');
})();
