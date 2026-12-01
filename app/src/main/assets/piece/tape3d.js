/*
  들퍼레's cassette player in three.js (준: "이런식으로 3d로 만들고 효과음도 넣고. 퀄리티는 이것보다 훨씬 높이자", "가로로 길쭉하게
  만들어야지", "카세트플레이어 찾아봐 인터넷에서", then three photos of what he meant: portable radio-cassette recorders), drawn over
  tape.js's flat picture in the same box, from its table (window.__gyTape.LAY, frame()) and its state (__gyTape.state()): a
  radio-cassette recorder (카세트 라디오) as the photos have it, in the reference page's warm tan, standing on a warm floor under
  one lamp, seen at first straight from the front (4° over the face's middle) with a long lens (fov 15°), turned round by 준's
  finger from there (tape.js: the view; drawn live from it while it moves, baked again where it rests).

  What is drawn (in engine/story/engine3d/GRAPHICS.md's order):
    ① light: one warm key lamp up and to the left (soft PCF shadows: the player's on the floor, the handle's and the keys' on
       its top, the knobs' on its face, the door frame's on the tape), a soft front fill, a rim from behind; the turntable's
       listening room (kit3d.js room()) with a panel in front that lays one soft band across the door's window; the floor's
       lamp pool falling off toward the edges;
    ② parts that meet: the shell swept from its front-view outline (rounded corners, its edges rounded over, the parting line
       round it), the face's openings (the door's well, the dial's recess with its satin lip, the grille's step), the door in
       its opening with its own rounded edges, the window cut through it and the clear pane inside; behind the window the
       well (dark, the heads and the pinch roller down in it) and the tape itself: the C-60 of before (its shell, its screws,
       the paper label 0.12 mm proud of the face, its smoked window, the white nylon hubs with six teeth and the leader clamp,
       the packs of tape); six piano keys standing up through the top's slots, the handle swept up from its sockets, the
       knurled knobs on their skirts, the chrome ring round the speaker, rubber feet;
    ③ surfaces: the tan ABS on every part (the reference's #d8c4a1, lighter up and to the left, a little mottling, lighter worn
       edges, a satin coat), its print painted here (the face's knob scales, the door's PUSH ▲, DEULPERAE, AUTO STOP and model
       line, the dial's FM, AM and SW scales, the keys' signs and names), the grille a painted perforated plate with the cone
       seen through its holes (averaged by its mipmaps: no shimmer), satin and chrome metal; the tape's own pictures
       (assets/piece/cassette/*.webp, painted once offline: tools/cassette_maps) and its writing in ballpoint (tape.js's
       writing(), in Nanum Pen Script);
    ⑥ no stair-steps: the bakes at twice the size (or 4× MSAA), the live window with 4× MSAA, the packs' rims real edges.

  What keeps it light on a phone (as deck3d.js):
    - nothing is made before the player is seen: three.js and kit3d.js are read, the pictures loaded and the light baked once
      the piece's frames have kept coming for 0.7 s with the player in view and the home screen not saying it is hidden;
    - the light is baked: A, everything still but the keys, the knobs and the dial's pointer and glass (the floor, its pool,
      the shadows, the body, the door, the tape), and G, the tape's face up and the door's pane alone on a clear picture; again
      only for a new label, a new size or pixel ratio. While the tape moves only its window is drawn live, in a scissor round
      it: the slip sheet, the packs, the hubs and the well, then G over them; the keys, the dial (its pointer is the place in
      the side) and the knobs are drawn live in scissors of their own; the whole scene is drawn live only while the door or
      the tape moves (eject, a swap, a turn, a finger's lean: about a second);
    - a frame is drawn only when something drawn changes (a hub by half a degree, a pack by a fiftieth of a millimetre, a key,
      a knob by half a degree, the pointer by a twentieth of a millimetre, the door): nothing while stopped or paused (the LED
      blinks by CSS in the page), at most 30 a second while it moves; at most 2 device pixels per CSS pixel (fewer, then the
      2D player, when the phone cannot keep up);
    - nothing is drawn while the player is not seen, and after 30 s unseen everything it holds on the GPU is let go (the
      context too), on the launcher's next page as well (a timer of its own looks); seen again, it is made again;
    - when it gives up (no WebGL2, too slow, an error), the 2D player under it is the player again, and the app hears why once
      (d=tape).

  Coordinates: millimetres; the player stands on the floor (y up from it), its middle over the origin, its face toward the
  viewer (+z), x across. The tape inside keeps its own (x across, y up its face, z out of face A). The camera is tape.js's
  frame() for the box (kit3d fitCam).
*/
const G = window.__gy, L = G && G.lp, TP = window.__gyTape, box = document.getElementById('gyTape');
// (test: checks' handles — probe, bench, pose, off, lost — and noRender, slow, releaseMs, adaptEvery, which only a check uses)
const OPT = Object.assign({ adapt: true, fps: 30, slow: [55, 80], releaseMs: 30000 }, window.__GY_TAPE || {});
if (!OPT.test) { delete OPT.noRender; delete OPT.adaptEvery; OPT.slow = [55, 80]; OPT.releaseMs = 30000; }
/** How many pictures in a row of moving parts before the frame times are looked at (a check makes it shorter). */
const EVERY = OPT.adaptEvery > 0 ? Math.round(OPT.adaptEvery) : 60;
/** The lamp's shadow blur, texels of its 2048 map (what a still picture has; shadowSize keeps its width in mm). */
const SHADOW_R = 4;
const D2R = Math.PI / 180, ASSET = '/__gyeot/addon/';
const stats = { css: null, prep: {}, frames: 0, work: [], gaps: [], pr: 0, w: 0, h: 0, calls: 0, triangles: 0, programs: 0, reported: false, releases: 0, passes: {} };
const api = window.__gyTapeDeck = { ready: false, started: false, css: null, draws: 0, bakes: 0, opt: OPT, stats: () => summary() };
export default api;

let THREE = null, K = null;

function summary() {
  const s = stats, w = s.work.slice().sort((a, b) => a - b), g = s.gaps.slice().sort((a, b) => a - b);
  const mean = a => a.length ? a.reduce((x, y) => x + y, 0) / a.length : 0, p95 = a => a.length ? a[Math.min(a.length - 1, Math.floor(a.length * 0.95))] : 0;
  return { css: s.css, frames: s.frames, avg: +mean(w).toFixed(2), p95: +p95(w).toFixed(2), gapAvg: +mean(g).toFixed(2), gapP95: +p95(g).toFixed(2),
    fps: g.length ? +(1000 / mean(g)).toFixed(1) : 0, pr: s.pr, w: s.w, h: s.h, resized: s.resized || 0, calls: s.calls, triangles: s.triangles, programs: s.programs,
    prep: s.prep, releases: s.releases, bakes: api.bakes, passes: Object.assign({}, s.passes) };
}

/* ───────────────────────────── the tape and the player, in mm ───────────────────────────── */

const C = TP ? TP.CAS : null, LY = TP ? TP.LAY : null;
const W = 100.4, H = 63.8, Z = 6, RC = 3.4, BEV = 0.85;
const HUBX = [-21.3, 21.3], HUBY = 2.5, HUB_R = 10.9, TAPE = 3.81, RING = 25.8;
const PLAT = 0.45, OZ = 4.1, ODEEP = 3.6;
const SHELL = 0xd8c5a1;
const HAND = '"Nanum Pen Script","Gamja Flower","Segoe Print","Bradley Hand",cursive,"Noto Sans KR",sans-serif', INK = '#23348a';
const PRINT = 'ui-rounded,"Noto Sans KR","Noto Sans CJK KR",system-ui,sans-serif';

/* ───────────────────────────── pictures ───────────────────────────── */

async function load(url, srgb = true, o = {}) {
  const t = await new THREE.TextureLoader().loadAsync(url);
  t.colorSpace = srgb ? THREE.SRGBColorSpace : THREE.NoColorSpace; t.anisotropy = o.aniso || 8;
  if (o.wrap) { t.wrapS = t.wrapT = THREE.RepeatWrapping; if (o.repeat) t.repeat.set(o.repeat[0], o.repeat[1]); }
  if (o.channel) t.channel = o.channel;
  return t;
}
/**
 * A hub turning too fast to see its teeth: what a picture of it held open would average to, as a ring picture over the hub
 * (sRGB, alpha). Only what turning changes: the teeth band (white teeth over the dark spline hole, about 28 % of it white)
 * and the leader clamp's slot near the rim; the solid ring between them and the hole inside the teeth stay the hub's own.
 */
function smearPic(R) {
  const S = 128, [c, g] = K.canvas2d(S, S), m = S / 2, k = m / R;
  const ring = (r0, r1, col, a) => { g.beginPath(); g.arc(m, m, r1 * k, 0, Math.PI * 2); g.arc(m, m, r0 * k, 0, Math.PI * 2, true); g.fillStyle = 'rgba(' + col + ',' + a + ')'; g.fill(); };
  g.filter = 'blur(' + (0.18 * k).toFixed(2) + 'px)';
  ring(3.3, 4.4, '143,137,128', 1);     // teeth over the hole: 0.28 of #f3efe6 and 0.72 of #1c1814, averaged in light
  ring(9.62, 10.18, '196,186,172', 0.8); // the clamp's dark slot, 7 % of its circle
  return K.tex(c, { srgb: true });
}
/**
 * A soft rounded shadow: the cassette's and the key bar's contact with the desk. Grey on black, not white on clear: an alpha
 * map reads the green channel, and white on clear is white wherever the blur is at all, a hard-edged rectangle a blur wider.
 */
function contactPic(w, h, pad, S, r, blur, a) {
  const [c, g] = K.canvas2d(Math.round((w + 2 * pad) * S), Math.round((h + 2 * pad) * S));
  g.fillStyle = '#000'; g.fillRect(0, 0, c.width, c.height);
  g.filter = 'blur(' + blur * S + 'px)'; g.fillStyle = 'rgba(255,255,255,' + a + ')';
  g.beginPath(); g.roundRect(pad * S, pad * S, w * S, h * S, r * S); g.fill();
  return K.tex(c, { srgb: false });
}
/**
 * The label: its printed picture (both faces, A over B) with tape.js's writing in ballpoint over it, each letter a little off its
 * line and turned, the ink glossier than the paper (a roughness picture of its own). Returns [colour, roughness] canvases.
 */
function labelCanvases(base, lab, old) {
  const LB = C.LABEL, w = base.naturalWidth || base.width, h = base.naturalHeight || base.height, half = h / 2, S = w / LB.w;
  const [cc, g] = old ? [old[0], old[0].getContext('2d')] : K.canvas2d(w, h), [rc, r] = old ? [old[1], old[1].getContext('2d')] : K.canvas2d(w >> 1, h >> 1);
  g.globalAlpha = 1; g.drawImage(base, 0, 0, w, h);
  r.fillStyle = 'rgb(217,217,217)'; r.fillRect(0, 0, rc.width, rc.height);                 // paper: rough 0.85
  for (const [face, oy] of [['A', 0], ['B', half]]) {
    for (const wr of TP.writing(lab, face)) {
      const px = wr.size * S, X0 = (wr.x - LB.x0) * S, Y0 = oy + (LB.y0 + LB.h - wr.y) * S, ang = wr.rise ? Math.atan(wr.rise * 23.5) : 0;
      for (const c of [g, r]) { c.save(); if (c === r) c.scale(0.5, 0.5); c.translate(X0, Y0); c.rotate(-ang); c.font = px + 'px ' + HAND; c.textBaseline = 'alphabetic'; }
      let cx = 0;
      for (const L1 of wr.letters) {
        const cw = g.measureText(L1.ch).width;
        for (const [c, col, a, off] of [[g, INK, 0.92, 0], [g, INK, 0.25, 0.012], [r, 'rgb(102,102,102)', 1, 0]]) {
          c.save(); c.translate(cx + cw / 2 + off * px, -L1.dy * S + off * px * 0.4); c.rotate(L1.rot || 0); c.scale(L1.sc || 1, L1.sc || 1);
          c.globalAlpha = a; c.fillStyle = col; c.fillText(L1.ch, -cw / 2, 0); c.restore();
        }
        cx += cw;
      }
      g.restore(); r.restore();
    }
  }
  return [cc, rc];
}

/* ───────────────────────────── shader touches ───────────────────────────── */

function patch(m, key, fn) { m.onBeforeCompile = sh => { fn(sh); m.userData.shader = sh; }; m.customProgramCacheKey = () => key; return m; }
const OBJ_V = sh => { sh.vertexShader = sh.vertexShader.replace('#include <common>', '#include <common>\nvarying vec3 vObj; varying vec3 vObjN;')
  .replace('#include <begin_vertex>', '#include <begin_vertex>\nvObj = position; vObjN = normal;'); };
const NOISE = `
float h21(vec2 p){ p = fract(p*vec2(123.34, 456.21)); p += dot(p, p+45.32); return fract(p.x*p.y); }
float vn(vec2 p){ vec2 i = floor(p), f = fract(p); f = f*f*(3.-2.*f); return mix(mix(h21(i), h21(i+vec2(1,0)), f.x), mix(h21(i+vec2(0,1)), h21(i+vec2(1,1)), f.x), f.y); }`;
function must(src, a, b) { if (!src.includes(a)) throw new Error('shader patch missed: ' + a.slice(0, 40)); return src.replace(a, b); }

/* ───────────────────────────── the scene ───────────────────────────── */

/** An extrusion's caps and its sides apart; of the caps only the one facing out (+z: the other faces into the cassette). */
function splitGroups(g) {
  const out = [];
  g = g.index ? g.toNonIndexed() : g;
  g.groups.forEach((gr, gi) => {
    const keep = [];
    for (let t = gr.start; t < gr.start + gr.count; t += 3) if (gi > 0 || g.attributes.normal.getZ(t) > 0) keep.push(t);
    const n = new THREE.BufferGeometry();
    for (const k of ['position', 'normal', 'uv']) {
      const a = g.attributes[k], arr = new Float32Array(keep.length * 3 * a.itemSize);
      keep.forEach((t, i) => arr.set(a.array.slice(t * a.itemSize, (t + 3) * a.itemSize), i * 3 * a.itemSize));
      n.setAttribute(k, new THREE.BufferAttribute(arr, a.itemSize));
    }
    out.push(n);
  });
  return out;
}

/** Letters spaced as CSS letter-spacing does (a canvas without its own letterSpacing). */
function spaced(g, t, x, y, sp, align = 'left') {
  const w = [...t].reduce((s, ch) => s + g.measureText(ch).width + sp, -sp);
  let cx = align === 'center' ? x - w / 2 : align === 'right' ? x - w : x;
  for (const ch of t) { g.fillText(ch, cx, y); cx += g.measureText(ch).width + sp; }
}
/*
  The radio's print, painted here once (S px a millimetre, each picture the part's own mm with y down): the face (the knobs'
  scales and names), the door (PUSH ▲, DEULPERAE, AUTO STOP, the model line, the window's dark frame), the dial (its FM, AM and
  SW scales and the pointer's rail), the speaker's grille (a perforated plate over the cone), the keys' signs. Their tan is
  flat here: the body's shader gives it the lamp's gradient, a little mottling and its worn edges, the same on every part.
*/
const TAN = '#d8c4a1', INKC = '#493b32', SOFT = '#6f5d4d', TERRA = '#bd6849', PAPER = '#f2e8d5';
/** A painted panel's ground: the flat tan and its faint blotches (moulded ABS under a satin paint). */
function ground(g, w, h, S, seed, col = TAN) {
  g.fillStyle = col; g.fillRect(0, 0, w, h);
  const r = K.seeded(seed), n = Math.round(w * h / (S * S * 30));
  for (let i = 0; i < n; i++) { g.fillStyle = 'rgba(' + (r() < 0.5 ? '255,250,240' : '120,95,60') + ',' + (0.018 + r() * 0.03) + ')'; g.beginPath(); g.arc(r() * w, r() * h, (0.6 + r() * 3.5) * S, 0, 7); g.fill(); }
}
const font = (g, px, weight = 600) => { g.font = weight + ' ' + px + 'px ' + PRINT; g.textBaseline = 'alphabetic'; };
/** The face: tan, and round each knob its scale (VOLUME 0 … 10, BASS − … +) and its name. */
function facePic(S) {
  const BD = LY.BODY, W = BD.W, H = BD.H, [c, g] = K.canvas2d(Math.round(W * S), Math.round(H * S));
  ground(g, c.width, c.height, S, 5101);
  const X = x => (x + W / 2) * S, Y = y => (LY.TOP - y) * S, KN = LY.KNOBS;
  // the seam round the face (the front panel set in its frame, as the photos' radios have it): a dark line, lit along its lower lip
  for (const [d, col, wd] of [[5.6, 'rgba(70,52,34,.5)', 0.45], [6.05, 'rgba(255,248,232,.38)', 0.3]]) {
    g.strokeStyle = col; g.lineWidth = wd * S; g.beginPath(); g.roundRect(d * S, d * S, (W - 2 * d) * S, (H - 2 * d) * S, (BD.R - d + 1) * S); g.stroke();
  }
  for (const k of ['vol', 'bass']) {
    const [x, y] = KN[k], r = KN.r + 2.6, n = k === 'vol' ? 11 : 9, big = k === 'vol' ? 5 : 4;
    g.strokeStyle = '#5c4b3e'; g.lineWidth = 0.32 * S; g.lineCap = 'round';
    for (let i = 0; i < n; i++) { const a = (LY.knobDeg ? LY.knobDeg(i / (n - 1)) : 0) * D2R - Math.PI / 2, l = i % big ? 1 : 1.8;
      g.beginPath(); g.moveTo(X(x) + r * S * Math.cos(a), Y(y) + r * S * Math.sin(a)); g.lineTo(X(x) + (r + l) * S * Math.cos(a), Y(y) + (r + l) * S * Math.sin(a)); g.stroke(); }
    g.fillStyle = INKC; font(g, 2.2 * S, 600); g.textAlign = 'center';
    for (const [i, t] of [[0, k === 'vol' ? '0' : '−'], [1, k === 'vol' ? '10' : '+']]) { const a = LY.knobDeg(i) * D2R - Math.PI / 2; g.fillText(t, X(x) + (r + 4) * S * Math.cos(a), Y(y) + ((r + 4) * Math.sin(a) + 0.9) * S); }
    font(g, 2.3 * S, 800); spaced(g, k === 'vol' ? 'VOLUME' : 'BASS', X(x), Y(y + r + 3.4), 0.3 * S, 'center');
  }
  g.textAlign = 'left';
  return K.tex(c, { aniso: 8 });
}
/** The door: tan, PUSH ▲ at its top left, the window's dark frame (#695948, the reference's), DEULPERAE and AUTO STOP under it, the model line. */
function doorPic(S) {
  const DR = LY.DOOR, w = Math.round(DR.w * S), h = Math.round(DR.h * S), [c, g] = K.canvas2d(w, h);
  ground(g, w, h, S, 4111, '#dac6a4');
  const wx = (DR.w - DR.win.w) / 2 * S, wy = (DR.h / 2 - (DR.win.cy - DR.cy) - DR.win.h / 2) * S;
  g.save(); g.shadowColor = 'rgba(40,28,16,.35)'; g.shadowBlur = 1.2 * S; g.shadowOffsetY = 0.3 * S;
  g.strokeStyle = '#695948'; g.lineWidth = 3.4 * S; g.beginPath(); g.roundRect(wx, wy, DR.win.w * S, DR.win.h * S, DR.win.r * S); g.stroke(); g.restore();
  // PUSH ▲
  g.fillStyle = INKC; g.beginPath(); g.moveTo(6 * S, 7.2 * S); g.lineTo(8.6 * S, 3.6 * S); g.lineTo(11.2 * S, 7.2 * S); g.closePath(); g.fill();
  font(g, 1.8 * S, 800); spaced(g, 'PUSH', 8.6 * S, 9.9 * S, 0.15 * S, 'center');
  const y1 = h - 11 * S, y2 = h - 5.5 * S;
  g.fillStyle = TERRA; font(g, 3.2 * S, 800); spaced(g, 'DEULPERAE', 7 * S, y1, 0.5 * S);
  g.fillStyle = INKC; font(g, 2.2 * S, 700); spaced(g, '◁ AUTO STOP', w - 7 * S, y1, 0.3 * S, 'right');
  g.fillStyle = SOFT; font(g, 1.9 * S, 600); spaced(g, LY.BANDS.join('  '), w / 2, y2, 0.35 * S, 'center');
  return K.tex(c, { aniso: 8 });
}
/** The dial's paper: FM (ink), AM (terracotta) and SW (soft ink) scales, the FM ticks, the pointer's grey rail, MHz and KHz. */
function dialPic(S) {
  const D = LY.DIAL, w = Math.round(D.w * S), h = Math.round(D.h * S), [c, g] = K.canvas2d(w, h);
  ground(g, w, h, S, 3301, PAPER);
  const X = x => (x - D.cx + D.w / 2) * S, Y = y => (D.h / 2 + y) * S, at = (i, n) => D.x0 + (D.x1 - D.x0) * i / (n - 1);
  const row = (name, unit, nums, y, col) => {
    g.fillStyle = col; font(g, 2.5 * S, 800); g.textAlign = 'left'; g.fillText(name, 4 * S, Y(y));
    font(g, 2.5 * S, 600); g.textAlign = 'center'; nums.forEach((t, i) => g.fillText(t, X(at(i, nums.length)), Y(y)));
    g.textAlign = 'right'; g.fillText(unit, w - 4 * S, Y(y)); g.textAlign = 'left';
  };
  row('FM', 'MHz', ['88', '90', '94', '98', '102', '106', '108'], -4.2, INKC);
  g.strokeStyle = INKC; g.lineWidth = 0.25 * S;
  for (let i = 0; i <= 40; i++) { const x = X(D.x0 + (D.x1 - D.x0) * i / 40), t = i % 4 ? 0.7 : 1.5; g.beginPath(); g.moveTo(x, Y(-2.9 + (i % 4 ? 0.8 : 0))); g.lineTo(x, Y(-2.9 + (i % 4 ? 0.8 : 0) + t)); g.stroke(); }
  const rg = g.createLinearGradient(0, Y(-0.9), 0, Y(0.9)); rg.addColorStop(0, '#d9d3c8'); rg.addColorStop(0.5, '#a49c90'); rg.addColorStop(1, '#c9c2b6');
  g.fillStyle = rg; g.beginPath(); g.roundRect(X(D.x0 - 3), Y(-0.9), (D.x1 - D.x0 + 6) * S, 1.8 * S, 0.9 * S); g.fill();
  row('AM', 'KHz', ['530', '600', '800', '1000', '1200', '1400', '1600'], 4.6, TERRA);
  row('SW', 'MHz', ['5.9', '7.5', '9.5', '11.8', '13.4', '15.3', '18.0'], 8.0, SOFT);
  return K.tex(c, { aniso: 8 });
}
/**
 * The speaker's grille: a warm dark painted plate perforated on a 1.8 mm hex grid; through its holes the cone inside the ring
 * (lighter at its dust cap, its ridges in rings), near black outside it. Averaged by the picture's own mipmaps, so the holes
 * never shimmer at a phone's size.
 */
function grillePic(S) {
  const Gr = LY.GRILLE, w = Math.round(Gr.w * S), h = Math.round(Gr.h * S), [c, g] = K.canvas2d(w, h);
  ground(g, w, h, S, 2203, '#57473b');
  const cx = w / 2, cy = h / 2, R = Gr.cone * S;
  const cone = g.createRadialGradient(cx - 0.06 * R, cy - 0.08 * R, 0, cx, cy, R);
  cone.addColorStop(0, '#9b8774'); cone.addColorStop(0.17, '#7a6857'); cone.addColorStop(0.2, '#3a3028'); cone.addColorStop(0.26, '#4b3f35'); cone.addColorStop(0.62, '#2f2721'); cone.addColorStop(0.9, '#3c3229'); cone.addColorStop(1, '#1c1612');
  const px = 1.8 * S, py = 1.8 * S * Math.sqrt(3) / 2, hr = 0.56 * S;
  for (let j = 0, y = py / 2; y < h; j++, y += py) for (let x = (j % 2 ? px / 2 : 0) + px / 4; x < w; x += px) {
    const d = Math.hypot(x - cx, y - cy);
    g.fillStyle = d < R ? cone : '#110d0a';
    g.beginPath(); g.arc(x, y, hr, 0, 7); g.fill();
  }
  return K.tex(c, { aniso: 16 });
}
/**
 * The keys' picture: one column a key (● ▶ ◀◀ ▶▶ ■▲ Ⅱ in LAY.keys' order), its front as tall as the key's whole front (so the
 * picture is never squeezed onto it) with its sign in the top 4 mm (what still shows of a latched key: 4.5 mm), its name along
 * its top's front edge, a plain strip for its sides. S px a mm; [canvas, rows].
 */
function keyAtlas(S) {
  const KY = LY.KEYS, cw = Math.round(KY.w * S), fh = Math.round((KY.up + KY.travel + 3) * S), th = Math.round(KY.d * S), ph = Math.round(2 * S);
  const [c, g] = K.canvas2d(cw * LY.keys.length, th + fh + ph), r = K.seeded(91);
  const COL = { play: ['#b4593b', '#f8eedd'], rec: ['#efe3cc', '#c23b2a'] }, NAME = { rec: 'REC', play: 'PLAY', rew: 'REW', ff: 'F.FWD', stop: 'STOP/EJ', pause: 'PAUSE' };
  LY.keys.forEach((k, i) => {
    const [base, ink] = COL[k] || ['#efe3cc', INKC], x0 = i * cw;
    g.fillStyle = base; g.fillRect(x0, 0, cw, c.height);
    for (let n = 0; n < 160; n++) { g.fillStyle = 'rgba(' + (r() < 0.5 ? '255,255,255' : '0,0,0') + ',' + (0.02 + r() * 0.03) + ')'; g.fillRect(x0 + r() * cw, r() * c.height, 2, 2); }
    // the name, small along the top's front edge (the canvas's top row is the key's back)
    g.fillStyle = ink; g.globalAlpha = 0.85; font(g, 2.3 * S, 800); spaced(g, NAME[k], x0 + cw / 2, th - 2.2 * S, 0.2 * S, 'center'); g.globalAlpha = 1;
    // the sign on the front, 1.3 to 3.8 mm under its top edge (a latched key shows 4.5 mm of its front, its rounded edge the first 1.1)
    const s = 0.25 * S, ox = x0 + cw / 2 - 12 * s, oy = th + 0.55 * S;
    g.save(); g.translate(ox, oy); g.scale(s, s); g.fillStyle = ink;
    const p = new Path2D({ rec: 'M16.2 8a4.2 4.2 0 1 1-8.4 0a4.2 4.2 0 1 1 8.4 0z', rew: 'M11 3v10L4 8zM20 3v10l-7-5z', play: 'M8 3v10l9-5z', ff: 'M4 3v10l7-5zM13 3v10l7-5z',
      stop: 'M2.5 4h7.5v8H2.5zM13 12h9l-4.5-8z', pause: 'M7.5 3h3.2v10H7.5zM13.3 3h3.2v10h-3.2z' }[k]);
    g.fill(p); g.restore();
  });
  return { c, cw, th, fh, ph };
}
/** The top's print: the key bank's slots (dark, a little soft), on clear, S px a mm over the top's flat (w × d round its middle). */
function topPic(S, w, d) {
  const KY = LY.KEYS, [c, g] = K.canvas2d(Math.round(w * S), Math.round(d * S));
  const X = x => (x + w / 2) * S, Y = z => (d / 2 + z) * S;               // (the plane's back edge at the canvas's top)
  g.filter = 'blur(' + (0.45 * S).toFixed(1) + 'px)'; g.fillStyle = 'rgba(40,30,22,.86)';
  LY.keys.forEach((k, i) => { const [x0, x1] = LY.keyX(i); g.beginPath(); g.roundRect(X(x0 - 1), Y(KY.cz - KY.d / 2 - 1), (x1 - x0 + 2) * S, (KY.d + 2) * S, 2.6 * S); g.fill(); });
  // (the handle's sockets: its posts go into the top there)
  for (const sx of [-1, 1]) { g.beginPath(); g.roundRect(X(sx * LY.HANDLE.x - LY.HANDLE.w / 2 - 0.8), Y(LY.HANDLE.z - LY.HANDLE.d / 2 - 0.8), (LY.HANDLE.w + 1.6) * S, (LY.HANDLE.d + 1.6) * S, 2 * S); g.fill(); }
  g.filter = 'none';
  return K.tex(c, { aniso: 8 });
}

function build(T) {
  const { cRR, cCirc, cPoly, cRow, fil, wall, cap, planarXY, mergeC, latheZ, geoOf } = K;
  const LB = C.LABEL, LH = C.LHOLE, WIN = C.WIN;
  const WINC = cRR(WIN.x, WIN.y, WIN.w, WIN.h, WIN.r, 8), CAV = cRR(0, 0, 96, 58, 4, 8);   // (the inside: as big as the sheets, no edge of it under the window)
  const WELLS = C.WELLS, CWELL = C.CWELL, THRU = C.THRU, OPEN = C.OPEN;
  // (the parts by what each picture needs: the face up and its glass are G, the inside and the face down are drawn live under it)
  const parts = { floor: [], body: [], door: [], pane: [], well: [], shell: [], A: [], B: [], gA: [], gB: [], inner: [], keys: [], knobs: [], ptr: [], dglass: [], bed: [], dialbed: [] };
  const own = (list, m) => { list.push(m); return m; };

  /* ── materials ── */
  const M = {};
  M.face = new THREE.MeshPhysicalMaterial({ map: T.shellCol, roughnessMap: T.shellRgh, normalMap: T.shellNor, normalScale: new THREE.Vector2(0.5, 0.5), roughness: 1, metalness: 0,
    vertexColors: true, specularIntensity: 1.6, envMapIntensity: 1.5, clearcoat: 0.12, clearcoatRoughness: 0.42, clearcoatNormalMap: T.micro, clearcoatNormalScale: new THREE.Vector2(0.14, 0.14) });
  M.edge = patch(new THREE.MeshPhysicalMaterial({ color: SHELL, roughness: 0.42, vertexColors: true, specularIntensity: 1.6, envMapIntensity: 1.5, normalMap: T.micro, normalScale: new THREE.Vector2(0.12, 0.12) }), 'gyT-edge', sh => {
    OBJ_V(sh);
    sh.fragmentShader = sh.fragmentShader.replace('#include <common>', '#include <common>\nvarying vec3 vObj; varying vec3 vObjN;' + NOISE)
      .replace('#include <color_fragment>', `#include <color_fragment>
        float cx = smoothstep(${(W / 2 - 7).toFixed(1)}, ${(W / 2).toFixed(1)}, abs(vObj.x)), cy = smoothstep(${(H / 2 - 7).toFixed(1)}, ${(H / 2).toFixed(1)}, abs(vObj.y));
        float rim = smoothstep(0.25, 0.75, abs(vObjN.z)) * (1. - smoothstep(0.92, 0.99, abs(vObjN.z)));
        float wear = clamp(cx * cy * 1.2 + rim * 0.45, 0., 1.) * (0.6 + 0.4 * vn(vObj.xy * 0.9 + vObj.z));
        float mott = vn(vObj.xy * 0.18 + vObj.z * 0.3) * 0.06 - 0.03;
        float yel = smoothstep(${(-H / 2).toFixed(1)}, ${(H / 2).toFixed(1)}, vObj.y) * 0.045;
        float grime = (1. - smoothstep(0.08, 0.42, abs(vObj.z))) * (0.55 + 0.45 * vn(vObj.xy * 0.7)) * step(0.5, 1. - abs(vObjN.z));
        diffuseColor.rgb = mix(diffuseColor.rgb * (1. + mott), diffuseColor.rgb * 1.12 + vec3(0.03, 0.025, 0.015), wear * 0.55);
        diffuseColor.rgb *= vec3(1., 1. - yel * 0.35, 1. - yel);
        diffuseColor.rgb = mix(diffuseColor.rgb, diffuseColor.rgb * vec3(0.42, 0.34, 0.25), grime * 0.55);`)
      .replace('#include <roughnessmap_fragment>', `#include <roughnessmap_fragment>
        roughnessFactor = mix(roughnessFactor, 0.62, wear) + (vn(vObj.xy * 2.3 + vObj.zx) - 0.5) * 0.08 + grime * 0.2;`);
  });
  M.label = new THREE.MeshPhysicalMaterial({ map: T.label, roughnessMap: T.labelRgh, normalMap: T.labelNor, normalScale: new THREE.Vector2(0.4, 0.4), roughness: 1, specularIntensity: 0.5,
    sheen: 0.25, sheenRoughness: 0.8, sheenColor: new THREE.Color(0xfff6e6), envMapIntensity: 0.8 });
  M.paperEdge = new THREE.MeshPhysicalMaterial({ color: 0xf4ecdc, roughness: 0.9, specularIntensity: 0.4 });
  M.screw = new THREE.MeshPhysicalMaterial({ map: T.screwCol, roughnessMap: T.screwRgh, normalMap: T.screwNor, metalness: 0.8, roughness: 1, envMapIntensity: 3.0, vertexColors: false });
  M.hub = new THREE.MeshPhysicalMaterial({ color: 0xffffff, emissive: 0x1c1c1a, roughness: 0.48, specularIntensity: 0.7, sheen: 0.3, sheenColor: new THREE.Color(0xffffff), sheenRoughness: 0.6, vertexColors: true });
  const packM = () => patch(new THREE.MeshPhysicalMaterial({ map: T.packCol, roughnessMap: T.packRgh, roughness: 1, anisotropy: 0.7, specularIntensity: 0.85, envMapIntensity: 1.4 }), 'gyT-pack', sh => {
    // (the pack's rim is the ring's own outer edge, moved to its radius here: a real edge, smoothed by the live window's MSAA,
    // not a hard cut in the picture's pixels)
    sh.uniforms.uR = { value: 18 };
    sh.vertexShader = sh.vertexShader.replace('#include <common>', '#include <common>\nvarying vec3 vObj; varying vec3 vObjN; uniform float uR;')
      .replace('#include <begin_vertex>', '#include <begin_vertex>\n{ float rr = length(transformed.xy); if (rr > ' + (HUB_R + 0.5).toFixed(2) + ') transformed.xy *= uR / rr; }\nvObj = transformed; vObjN = normal;');
    sh.fragmentShader = sh.fragmentShader.replace('#include <common>', '#include <common>\nvarying vec3 vObj; varying vec3 vObjN; uniform float uR;')
      .replace('#include <clipping_planes_fragment>', '#include <clipping_planes_fragment>\nfloat pr = length(vObj.xy);')
      .replace('#include <color_fragment>', '#include <color_fragment>\ndiffuseColor.rgb *= 1. - smoothstep(uR - 0.6, uR, pr) * 0.3;');
  });
  M.pack = [packM(), packM()];
  M.packSide = new THREE.MeshPhysicalMaterial({ color: 0x4b2f1e, roughness: 0.3, specularIntensity: 0.9 });
  M.sheet = patch(new THREE.MeshPhysicalMaterial({ color: 0x6f5d4a, roughness: 0.42, metalness: 0.2, specularIntensity: 0.8, envMapIntensity: 1.1 }), 'gyT-sheet', sh => {
    sh.uniforms.uRL = { value: 18 }; sh.uniforms.uRR = { value: 18 }; OBJ_V(sh);
    sh.fragmentShader = sh.fragmentShader.replace('#include <common>', '#include <common>\nvarying vec3 vObj; varying vec3 vObjN; uniform float uRL, uRR;')
      .replace('#include <color_fragment>', `#include <color_fragment>
        float dl = length(vObj.xy - vec2(${HUBX[0]}, ${HUBY})) - uRL, dr = length(vObj.xy - vec2(${HUBX[1]}, ${HUBY})) - uRR;
        float occ = 1. - 0.55 * exp(-max(dl, 0.) / 1.6) - 0.55 * exp(-max(dr, 0.) / 1.6);
        float lines = 0.5 + 0.5 * sin((vObj.x + vObj.y) * 7.0);
        diffuseColor.rgb *= clamp(occ, 0.25, 1.) * (0.96 + 0.04 * lines);`);
  });
  M.cav = new THREE.MeshStandardMaterial({ color: 0xffffff, roughness: 0.75, vertexColors: true, shadowSide: THREE.DoubleSide });
  M.tape = new THREE.MeshPhysicalMaterial({ color: 0x4a2f1c, emissive: 0x2a170b, roughness: 0.3, specularIntensity: 0.9, shadowSide: THREE.DoubleSide });
  M.parts = new THREE.MeshPhysicalMaterial({ vertexColors: true, roughness: 0.55 });
  M.metal = new THREE.MeshPhysicalMaterial({ vertexColors: true, metalness: 1, roughness: 0.3 });
  // the window: a light warm smoke over what is under it (about #f6f2ec of it left: lighter than the prototype's, so the hubs
  // read white) and a reflection layer over that, adding light only (its alpha untouched: G keeps the glass see-through)
  M.tint = new THREE.MeshBasicMaterial({ color: 0x5a3c26, transparent: true, opacity: 0.06, depthWrite: false });
  M.marks = new THREE.MeshStandardMaterial({ map: T.marks, color: 0xf2ece0, transparent: true, depthWrite: false, roughness: 0.6 });
  M.refl = new THREE.MeshPhysicalMaterial({ color: 0x000000, roughness: 0.05, metalness: 0, transparent: true, depthWrite: false,
    blending: THREE.CustomBlending, blendSrc: THREE.OneFactor, blendDst: THREE.OneFactor, blendSrcAlpha: THREE.ZeroFactor, blendDstAlpha: THREE.OneFactor,
    emissive: new THREE.Color(0.1, 0.094, 0.086), emissiveMap: T.sheen, envMapIntensity: 0.75, specularIntensity: 1 });
  // (lit as the hub is: an unlit blur came out brighter than the hub it lay on)
  M.smear = new THREE.MeshStandardMaterial({ map: smearPic(HUB_R), transparent: true, opacity: 0, depthWrite: false, roughness: 0.5 });
  M.smear.userData.ownAlpha = true; // (its opacity is the hub's speed: the cassette's fading leaves it alone)

  /* ── the shell: two faces, swept edges, the plateau, holes, the label and the window ── */
  const bx = OPEN.flat();
  const OUT = cRR(0, 0, W, H, RC, 10, bx);
  const outerProf = [...fil(-Z, BEV, 6, false), [-OZ, 0], [-0.34, 0], [-0.1, 0.15], [0.1, 0.15], [0.34, 0], [OZ, 0], ...fil(Z, BEV, 6, true)];
  const kLo = outerProf.findIndex(p => p[0] === -OZ), kHi = outerProf.findIndex(p => p[0] === OZ);
  const edgeGeo = [wall(OUT, outerProf, { skip: (i, k) => i < bx.length - 1 && i % 2 === 0 && k >= kLo && k < kHi, ao: (k, z) => z < -4 ? 0.82 + 0.18 * (z + 6) / 2 : 1 })];
  const cavGeo = [];
  for (const [x, y, r] of THRU) edgeGeo.push(wall(cCirc(x, y, r, 40), [...fil(-(Z + PLAT), 0.28, 4, false), ...fil(Z + PLAT, 0.28, 4, true)], { hole: true, ao: (k, z) => 0.25 + 0.75 * Math.pow(Math.abs(z) / (Z + PLAT), 3) }));
  cavGeo.push(wall(CAV, [[-4.4, 0], [4.4, 0]], { hole: true, ao: () => 0.22 }));
  function faceSet(side) {
    const out = { face: [], edge: [], win: [], labCap: [], labSide: [], cav: [] };
    const screws = side === 'A';
    const holes = [cRow(WINC, 0.4, true)];
    if (screws) for (const [x, y] of WELLS) holes.push(cRow(cCirc(x, y, 2.15, 40), 0.3, true));
    for (const [x, y, r] of THRU) holes.push(cRow(cCirc(x, y, r, 40), 0, true));
    if (screws) holes.push(cRow(cCirc(CWELL[0], CWELL[1], 2.15, 40), 0, true));
    out.face.push(cap(cRow(OUT, BEV), holes, Z));
    // (the window's frame down to the glass and no further: below it nothing but the reels, no inner edge drawn across them)
    out.edge.push(wall(WINC, [[5.0, 0], ...fil(Z, 0.4, 5, true)], { hole: true, ao: (k, z) => 0.6 + 0.4 * (z - 5.0) }));
    out.cav.push(cap(CAV.map(p => [p[0], p[1]]), [WINC.map(p => [p[0], p[1]])], 4.4, 0.2, true));
    if (screws) for (const [x, y] of WELLS) {
      const c = cCirc(x, y, 2.15, 40);
      out.edge.push(wall(c, [[5.0, 0], ...fil(Z, 0.3, 4, true)], { hole: true, ao: (k, z) => 0.4 + 0.6 * (z - 5) }));
      out.face.push(cap(cRow(c, 0, true), [], 5.0, 0.6));
    }
    const TR = cPoly(C.TRAPV, 1.6, 6);
    out.edge.push(wall(TR, [[Z - 0.05, 0], ...fil(Z + PLAT, 0.22, 4, true)], { ao: (k, z) => z < Z + 0.1 ? 0.7 : 1 }));
    const pholes = THRU.map(([x, y, r]) => cRow(cCirc(x, y, r, 40), 0.28, true));
    if (screws) {
      const c = cCirc(CWELL[0], CWELL[1], 2.15, 40);
      pholes.push(cRow(c, 0.3, true));
      out.edge.push(wall(c, [[5.2, 0], ...fil(Z + PLAT, 0.3, 4, true)], { hole: true, ao: (k, z) => 0.4 + 0.6 * (z - 5.2) / 1.25 }));
      out.face.push(cap(cRow(c, 0, true), [], 5.2, 0.6));
    }
    out.face.push(cap(cRow(TR, 0.22), pholes, Z + PLAT));
    out.win.push(cap(WINC.map(p => [p[0], p[1]]), HUBX.map(x => cCirc(x, HUBY, 6.3, 48).map(p => [p[0], p[1]])), 5.0));
    const sh = new THREE.Shape(); cRR(LB.x0 + LB.w / 2, LB.y0 + LB.h / 2, LB.w, LB.h, LB.r, 8).forEach((p, i) => i ? sh.lineTo(p[0], p[1]) : sh.moveTo(p[0], p[1]));
    const hp = new THREE.Path(); cRR(LH.x, LH.y, LH.w, LH.h, LH.r, 8).forEach((p, i) => i ? hp.lineTo(p[0], p[1]) : hp.moveTo(p[0], p[1])); sh.holes.push(hp);
    const lg = new THREE.ExtrudeGeometry(sh, { depth: 0.12, bevelEnabled: false, curveSegments: 4 }); lg.translate(0, 0, Z);
    const [lcap, lside] = splitGroups(lg);
    planarXY(lcap, LB.x0, LB.y0, LB.w, LB.h, side === 'A' ? 0.5 : 0, 0.5);
    out.labCap.push(lcap); out.labSide.push(lside);
    for (const g of out.face) planarXY(g, -W / 2, -H / 2, W, H);
    for (const g of out.win) planarXY(g, WIN.x - WIN.w / 2, WIN.y - WIN.h / 2, WIN.w, WIN.h);
    if (side === 'B') { const m = new THREE.Matrix4().makeRotationY(Math.PI); for (const k of Object.keys(out)) for (const g of out[k]) g.applyMatrix4(m); }
    return out;
  }
  const sets = {}; for (const s of ['A', 'B']) { sets[s] = faceSet(s); cavGeo.push(...sets[s].cav); }

  // the openings along the near edge: their walls and the dark inside, the tape across them, the felt pad on its leaf spring, the shield
  const y0 = -H / 2, yD = y0 + ODEEP, shellRGB = new THREE.Color(SHELL);
  const quad = (a, b, c, d, n, ca, cb, cc, cd) => {
    const pos = [], nor = [], col = [], uv = [], V4 = [a, b, c, d], C4 = [ca, cb, cc, cd];
    const e1 = [b[0] - a[0], b[1] - a[1], b[2] - a[2]], e2 = [c[0] - a[0], c[1] - a[1], c[2] - a[2]];
    const cr = [e1[1] * e2[2] - e1[2] * e2[1], e1[2] * e2[0] - e1[0] * e2[2], e1[0] * e2[1] - e1[1] * e2[0]];
    const order = cr[0] * n[0] + cr[1] * n[1] + cr[2] * n[2] >= 0 ? [0, 1, 2, 0, 2, 3] : [0, 2, 1, 0, 3, 2];
    for (const i of order) { pos.push(...V4[i]); nor.push(...n); col.push(C4[i].r, C4[i].g, C4[i].b); uv.push(0, 0); }
    return geoOf(pos, nor, uv, col);
  };
  const sh = k => shellRGB.clone().multiplyScalar(k);
  const nearGeo = [], partsGeo = [], metalGeo = [];
  for (const [x0, x1] of OPEN) {
    nearGeo.push(quad([x0, y0, -OZ], [x0, yD, -OZ], [x0, yD, OZ], [x0, y0, OZ], [1, 0, 0], sh(0.55), sh(0.12), sh(0.12), sh(0.55)));
    nearGeo.push(quad([x1, y0, -OZ], [x1, yD, -OZ], [x1, yD, OZ], [x1, y0, OZ], [-1, 0, 0], sh(0.55), sh(0.12), sh(0.12), sh(0.55)));
    nearGeo.push(quad([x0, y0, OZ], [x1, y0, OZ], [x1, yD, OZ], [x0, yD, OZ], [0, 0, -1], sh(0.5), sh(0.5), sh(0.1), sh(0.1)));
    nearGeo.push(quad([x0, y0, -OZ], [x1, y0, -OZ], [x1, yD, -OZ], [x0, yD, -OZ], [0, 0, 1], sh(0.6), sh(0.6), sh(0.12), sh(0.12)));
    nearGeo.push(quad([x0, yD, -OZ], [x1, yD, -OZ], [x1, yD, OZ], [x0, yD, OZ], [0, -1, 0], sh(0.07), sh(0.07), sh(0.07), sh(0.07)));
  }
  const felt = new THREE.Color(0xcfc1a2), steel = new THREE.Color(0x8d8a84), bronze = new THREE.Color(0xb5884a);
  partsGeo.push(quad([-2.6, y0 + 1.36, -2.35], [2.6, y0 + 1.36, -2.35], [2.6, y0 + 1.36, 2.35], [-2.6, y0 + 1.36, 2.35], [0, -1, 0], felt, felt, felt, felt));
  metalGeo.push(quad([-6.5, y0 + 1.95, -1.6], [6.5, y0 + 1.95, -1.6], [6.5, y0 + 1.95, 1.6], [-6.5, y0 + 1.95, 1.6], [0, -1, 0], bronze, bronze, bronze, bronze));
  metalGeo.push(quad([-4.7, y0 + 2.4, -3.5], [4.7, y0 + 2.4, -3.5], [4.7, y0 + 2.4, 3.5], [-4.7, y0 + 2.4, 3.5], [0, -1, 0], steel, steel, steel.clone().multiplyScalar(1.3), steel.clone().multiplyScalar(1.3)));
  const one = new THREE.Color(1, 1, 1);
  const tapeG = quad([-31, y0 + 1.3, -TAPE / 2], [31, y0 + 1.3, -TAPE / 2], [31, y0 + 1.3, TAPE / 2], [-31, y0 + 1.3, TAPE / 2], [0, -1, 0], one, one, one, one);

  /* ── the reels: white nylon hubs (six teeth, the leader clamp), the packs (rings cut at their radius), the slip sheets ── */
  const hubShape = new THREE.Shape(); hubShape.absarc(0, 0, HUB_R, 0, Math.PI * 2, false);
  const teeth = new THREE.Path();
  { const n = 6, rIn = 4.35, rT = 3.3, half = 0.7 / rIn; let first = true;
    for (let i = 0; i < n; i++) {
      const a = i / n * Math.PI * 2;
      for (const [r, aa] of [[rIn, a - half - 0.02], [rT, a - half * 0.75], [rT, a + half * 0.75], [rIn, a + half + 0.02]]) { const x = r * Math.cos(aa), y = r * Math.sin(aa); if (first) { teeth.moveTo(x, y); first = false; } else teeth.lineTo(x, y); }
      const a0 = a + half + 0.02, a1 = (i + 1) / n * Math.PI * 2 - half - 0.02; for (let k = 1; k < 8; k++) { const aa = a0 + (a1 - a0) * k / 8; teeth.lineTo(rIn * Math.cos(aa), rIn * Math.sin(aa)); }
    }
    teeth.closePath(); }
  hubShape.holes.push(teeth);
  const hubBody = new THREE.ExtrudeGeometry(hubShape, { depth: TAPE - 0.24, bevelEnabled: true, bevelThickness: 0.12, bevelSize: 0.12, bevelSegments: 2, curveSegments: 40 });
  hubBody.translate(0, 0, -(TAPE - 0.24) / 2);
  const paint = (g, hex) => { const c = new THREE.Color(hex), n = (g.index ? g.toNonIndexed() : g); const col = new Float32Array(n.attributes.position.count * 3); for (let i = 0; i < col.length; i += 3) { col[i] = c.r; col[i + 1] = c.g; col[i + 2] = c.b; } n.setAttribute('color', new THREE.BufferAttribute(col, 3)); return n; };
  // the leader clamp: a pale wedge in the hub's rim with its dark slot (the tape's end held there)
  const clamp1 = new THREE.BoxGeometry(5.2, 1.3, TAPE - 0.3).translate(0, HUB_R - 1.0, 0), slot = new THREE.BoxGeometry(4.6, 0.45, TAPE - 0.25).translate(0, HUB_R - 1.0, 0.02);
  const hubPainted = paint(hubBody, 0xf3efe6);
  { const p = hubPainted.attributes.position, n = hubPainted.attributes.normal, c = hubPainted.attributes.color;
    for (let i = 0; i < p.count; i++) if (Math.hypot(p.getX(i), p.getY(i)) < 4.5 && Math.abs(n.getZ(i)) < 0.5) c.setXYZ(i, 0.3, 0.27, 0.24); }
  // (down the spline hole: dark, the deck's spindle would be there)
  const hole = new THREE.CircleGeometry(4.5, 24).translate(0, 0, -1.7);
  const hubG = mergeC([hubPainted, paint(clamp1, 0xd9d2c4), paint(slot, 0x5a4c40), paint(hole, 0x1c1814)]);
  const hubs = own(parts.inner, new THREE.InstancedMesh(hubG, M.hub, 2)); hubs.receiveShadow = true; hubs.castShadow = false;
  const packTopG = new THREE.RingGeometry(HUB_R - 0.05, RING, 160, 1);
  { const p = packTopG.attributes.position, uv = packTopG.attributes.uv; for (let i = 0; i < p.count; i++) { const x = p.getX(i), y = p.getY(i); uv.setXY(i, (Math.atan2(y, x) / (Math.PI * 2) + 1) % 1, Math.hypot(x, y) / RING); } }
  packTopG.translate(0, 0, TAPE / 2 - 0.01);
  const packSideG = new THREE.CylinderGeometry(1, 1, TAPE - 0.02, 120, 1, true); packSideG.rotateX(Math.PI / 2);
  const packs = HUBX.map((x, i) => {
    const top = own(parts.inner, new THREE.Mesh(packTopG, M.pack[i])), bot = own(parts.inner, new THREE.Mesh(packTopG.clone().rotateY(Math.PI), M.pack[i])), side = own(parts.inner, new THREE.Mesh(packSideG, M.packSide));
    for (const m of [top, bot, side]) { m.position.set(x, HUBY, 0); m.receiveShadow = true; m.castShadow = false; }
    return { top, bot, side };
  });
  // (as wide as the inside: no edge of it ever shows through the window)
  const sheetSh = new THREE.Shape(); cRR(0, 0, 96, 58, 4, 6).forEach((p, i) => i ? sheetSh.lineTo(p[0], p[1]) : sheetSh.moveTo(p[0], p[1]));
  for (const x of HUBX) { const h = new THREE.Path(); h.absarc(x, HUBY, 6.0, 0, Math.PI * 2, true); sheetSh.holes.push(h); }
  const sheetG = new THREE.ShapeGeometry(sheetSh, 24); sheetG.translate(0, 0, -2.25);
  const sheets = [own(parts.inner, new THREE.Mesh(sheetG, M.sheet)), own(parts.inner, new THREE.Mesh(sheetG.clone().rotateY(Math.PI), M.sheet))];
  for (const s of sheets) { s.receiveShadow = true; s.castShadow = false; }
  const smears = HUBX.map(x => { const m = own(parts.inner, new THREE.Mesh(new THREE.CircleGeometry(HUB_R, 48), M.smear.clone())); m.position.set(x, HUBY, TAPE / 2 + 0.25); m.renderOrder = 1; return m; });

  /* ── assemble: the cassette (its moves) → inner (upright, its face A toward you, its open edge down; turned for face B) ── */
  const cas = new THREE.Group(), inner = new THREE.Group();
  cas.add(inner);
  const mesh = (list, g, m, o = {}) => { const x = new THREE.Mesh(g, m); x.castShadow = o.cast !== false; x.receiveShadow = true; if (o.order != null) x.renderOrder = o.order; inner.add(x); list.push(x); return x; };
  mesh(parts.shell, mergeC(edgeGeo), M.edge);
  for (const f of ['A', 'B']) { const o = sets[f]; mesh(parts[f], mergeC(o.face), M.face); mesh(parts[f], mergeC(o.edge), M.edge); mesh(parts[f], mergeC(o.labCap), M.label); mesh(parts[f], mergeC(o.labSide), M.paperEdge); }
  mesh(parts.shell, mergeC(nearGeo), M.cav); mesh(parts.shell, tapeG, M.tape); mesh(parts.shell, mergeC(partsGeo), M.parts); mesh(parts.shell, mergeC(metalGeo), M.metal);
  mesh(parts.inner, mergeC(cavGeo), M.cav, { cast: false });
  for (const f of ['A', 'B']) {
    const winG = mergeC(sets[f].win), list = parts['g' + f];
    mesh(list, winG, M.tint, { cast: false, order: 2 });
    const marksG = winG.clone(); marksG.translate(0, 0, f === 'A' ? 0.01 : -0.01); mesh(list, marksG, M.marks, { cast: false, order: 3 });
    mesh(list, winG, M.refl, { cast: false, order: 4 });
    for (const m of list) m.receiveShadow = false;
  }
  for (const p of packs) { inner.add(p.top, p.bot, p.side); }
  inner.add(hubs, ...sheets, ...smears);
  // (the inside lit through the window without the frame's shadow on it: its soft edge read as a line drawn across the reels)
  for (const m of parts.inner) m.receiveShadow = false;
  const head = latheZ([[0, 0.6], [0.5, 0.59], [1.0, 0.55], [1.4, 0.46], [1.68, 0.3], [1.82, 0.11], [1.85, 0.0]], 40, 1.87);
  const screws = own(parts.A, new THREE.InstancedMesh(head, M.screw, 5)); screws.castShadow = true; screws.receiveShadow = true;
  { const rs = K.seeded(55), mtx = new THREE.Matrix4(), q = new THREE.Quaternion(), e = new THREE.Euler();
    [...WELLS.map(p => [...p, 5.0]), [...CWELL, 5.2]].forEach(([x, y, z], i) => {
      e.set(0, 0, rs() * Math.PI * 2); q.setFromEuler(e); mtx.compose(new THREE.Vector3(x, y, z), q, new THREE.Vector3(1, 1, 1)); screws.setMatrixAt(i, mtx);
      screws.setColorAt(i, new THREE.Color().setRGB(1, 0.97 - (i === 2 ? 0.1 : 0), 0.92 - (i === 2 ? 0.2 : 0)));      // (one tarnished)
    }); }
  inner.add(screws);

  /* ── the player: its shell, the face with its dial, grille, ring and knobs, the door with its window and pane, the well behind
        it, the keys, the handle, the feet ── */
  const BD = LY.BODY, TOPY = LY.TOP, ZF = LY.ZF, DR = LY.DOOR, DI = LY.DIAL, GR = LY.GRILLE, KN = LY.KNOBS, KY = LY.KEYS, HD = LY.HANDLE, CA = LY.CASAT, TAU = Math.PI * 2;
  const player = new THREE.Group();
  const pmesh = (list, g, m, to, o = {}) => { const x = new THREE.Mesh(g, m); x.castShadow = o.cast !== false; x.receiveShadow = o.receive !== false; if (o.order != null) x.renderOrder = o.order; to.add(x); list.push(x); return x; };
  const xy = P => P.map(p => [p[0], p[1]]);
  // the tan ABS of the body, the face, the door and the handle: one look on every part (the reference's tan, lighter up and to
  // the left, a little mottling, its edges worn lighter, a satin coat); a part's own print (map) under it, offset its place
  const bodyMat = (map, key, off = [0, 0, 0], cc = 0.14) => patch(new THREE.MeshPhysicalMaterial({ color: map ? 0xffffff : 0xd8c4a1, map: map || null, roughness: 0.5, vertexColors: true,
    specularIntensity: 1.1, envMapIntensity: 1.2, clearcoat: cc, clearcoatRoughness: 0.42, normalMap: T.micro, normalScale: new THREE.Vector2(0.13, 0.13) }), 'gyT-' + key, sh => {
    OBJ_V(sh);
    sh.fragmentShader = sh.fragmentShader.replace('#include <common>', '#include <common>\nvarying vec3 vObj; varying vec3 vObjN;' + NOISE)
      .replace('#include <color_fragment>', `#include <color_fragment>
        vec3 wo = vObj + vec3(${off.map(v => v.toFixed(2)).join(', ')});
        float mott = vn(wo.xy * 0.11 + wo.z * 0.19) * 0.05 - 0.025;
        float lit = clamp(0.5 + (wo.y - ${(TOPY / 2).toFixed(1)}) / ${TOPY.toFixed(1)} * 0.55 - wo.x / ${(BD.W * 2).toFixed(1)} * 0.45, 0., 1.);
        diffuseColor.rgb *= (1. + mott) * mix(vec3(0.9, 0.87, 0.82), vec3(1.05, 1.04, 1.02), lit);
        float edge = 1. - max(max(abs(vObjN.x), abs(vObjN.y)), abs(vObjN.z));
        diffuseColor.rgb = mix(diffuseColor.rgb, diffuseColor.rgb * 1.07 + vec3(0.025, 0.02, 0.012), smoothstep(0.08, 0.3, edge) * (0.5 + 0.5 * vn(wo.xy * 0.8)));
        float grime = (1. - smoothstep(0., 6., wo.y)) * 0.25;
        diffuseColor.rgb *= 1. - grime * 0.5;`)
      .replace('#include <roughnessmap_fragment>', `#include <roughnessmap_fragment>
        roughnessFactor += (vn(wo.xy * 1.7 + wo.zx) - 0.5) * 0.08;`);
  });
  M.body = bodyMat(null, 'body');
  M.face = bodyMat(T.face, 'face');
  M.door = bodyMat(T.door, 'door', [DR.cx, DR.cy, ZF - 0.4], 0.16);
  M.chrome = new THREE.MeshPhysicalMaterial({ color: 0xe6e0d6, metalness: 1, roughness: 0.27, envMapIntensity: 1.7, vertexColors: true });
  M.satin = new THREE.MeshPhysicalMaterial({ color: 0xd6d0c5, metalness: 1, roughness: 0.32, envMapIntensity: 1.5, vertexColors: true });
  M.dark = new THREE.MeshStandardMaterial({ color: 0x40352b, roughness: 0.82, vertexColors: true });
  M.rubber = new THREE.MeshStandardMaterial({ color: 0x2c241e, roughness: 0.9 });
  const body = new THREE.Group(); player.add(body);

  // the shell: its front-view outline swept front to back (rounded over at both edges, the parting line round it), its face
  // with the openings for the door, the dial and the grille, its back
  const yc = BD.y0 + BD.H / 2, OUTB = cRR(0, yc, BD.W, BD.H, BD.R, 12);
  const PZ = -ZF + BD.PART, bprof = [...fil(-ZF, BD.BEV, 6, false), [PZ - 0.5, 0], [PZ - 0.25, 0.35], [PZ + 0.25, 0.35], [PZ + 0.5, 0], ...fil(ZF, BD.BEV, 6, true)];
  const HOLE = cRR(DR.cx, DR.cy, DR.w + 2 * DR.gap, DR.h + 2 * DR.gap, DR.r + DR.gap, 8);
  const DOUT = cRR(DI.cx, DI.cy, DI.w + 3, DI.h + 3, DI.r + 1.5, 8), DIN = cRR(DI.cx, DI.cy, DI.w, DI.h, DI.r, 8);
  const GOUT = cRR(GR.cx, GR.cy, GR.w, GR.h, GR.r, 8);
  const faceG = cap(cRow(OUTB, BD.BEV), [xy(HOLE), xy(DOUT), cRow(GOUT, 0.7, true)], ZF); planarXY(faceG, -BD.W / 2, BD.y0, BD.W, BD.H);
  pmesh(parts.bed, mergeC([wall(OUTB, bprof, { ao: (k, z, x, y) => (y < BD.y0 + 2.5 ? 0.62 : 1) * (z < -ZF + 1.5 ? 0.85 : 1) }), cap(cRow(OUTB, BD.BEV), [], -ZF, 0.8, true)]), M.body, body);
  pmesh(parts.body, faceG, M.face, body);
  // the dial: a satin lip round its opening, its paper down in it (the scales), its glass (G-like: light added only) and the
  // red pointer between them (moved with the place in the side: drawn live in its own scissor)
  pmesh(parts.dialbed, mergeC([wall(DOUT, [[ZF - 0.3, 0], ...fil(ZF + 0.8, 0.5, 4, true)]), cap(cRow(DOUT, 0.5), [xy(DIN)], ZF + 0.8)]), M.satin, body);
  pmesh(parts.dialbed, wall(DIN, [[ZF - DI.deep, 0], [ZF + 0.8, 0]], { hole: true, ao: (k, z) => z < ZF - 1 ? 0.55 : 0.85 }), M.body, body);
  const paperG = cap(xy(DIN), [], ZF - DI.deep); planarXY(paperG, DI.cx - DI.w / 2, DI.cy - DI.h / 2, DI.w, DI.h);
  M.paper = new THREE.MeshPhysicalMaterial({ map: T.dial, roughness: 0.78, specularIntensity: 0.5, sheen: 0.2, sheenRoughness: 0.8, sheenColor: new THREE.Color(0xfff6e6), vertexColors: true });
  pmesh(parts.dialbed, paperG, M.paper, body, { cast: false });
  M.ptr = new THREE.MeshStandardMaterial({ color: 0xd0402a, emissive: 0x4a0d06, roughness: 0.4 });
  const ptr = pmesh(parts.ptr, new THREE.BoxGeometry(1.2, DI.py[1] - DI.py[0], 0.5), M.ptr, body, { cast: false, receive: false });
  ptr.position.set(DI.x0, DI.cy - (DI.py[0] + DI.py[1]) / 2, ZF - DI.deep + 0.45);
  M.dglass = new THREE.MeshPhysicalMaterial({ color: 0x000000, roughness: 0.06, metalness: 0, transparent: true, depthWrite: false,
    blending: THREE.CustomBlending, blendSrc: THREE.OneFactor, blendDst: THREE.OneFactor, blendSrcAlpha: THREE.ZeroFactor, blendDstAlpha: THREE.OneFactor,
    emissive: new THREE.Color(0.16, 0.152, 0.14), emissiveMap: T.sheen, envMapIntensity: 1.0, specularIntensity: 1 });
  const dg = cap(xy(DIN), [], ZF + 0.25); planarXY(dg, DI.cx - DI.w / 2, DI.cy - DI.h / 2, DI.w, DI.h);
  pmesh(parts.dglass, dg, M.dglass, body, { cast: false, receive: false, order: 5 });
  // the speaker: the face rounded down into the grille's recess, the perforated plate, the satin ring proud of it round the cone
  pmesh(parts.body, wall(GOUT, [[ZF - 2.2, 0], ...fil(ZF, 0.7, 4, true)], { hole: true, ao: (k, z) => z < ZF - 1.4 ? 0.6 : 1 }), M.body, body);
  const plateG = cap(xy(GOUT), [], ZF - 2.2); planarXY(plateG, GR.cx - GR.w / 2, GR.cy - GR.h / 2, GR.w, GR.h);
  M.grille = new THREE.MeshPhysicalMaterial({ map: T.grille, roughness: 0.55, metalness: 0.25, specularIntensity: 0.8, envMapIntensity: 0.9, vertexColors: true });
  pmesh(parts.body, plateG, M.grille, body);
  const ringG = latheZ([[GR.cone - 0.3, 0], [GR.cone, 0.9], [GR.cone + 0.9, 2.7], [GR.cone + 2.2, 3.6], [GR.ring - 1.3, 3.5], [GR.ring - 0.4, 2.2], [GR.ring, 0.6], [GR.ring + 0.1, 0]], 128, GR.ring);
  pmesh(parts.body, ringG, M.chrome, body).position.set(GR.cx, GR.cy, ZF - 2.2);
  // the knobs: a dark skirt on the face, the knurled body, a satin cap, a terracotta line (turned live in their own scissor)
  M.knob = new THREE.MeshPhysicalMaterial({ color: 0x3b3029, roughness: 0.42, specularIntensity: 0.9, clearcoat: 0.35, clearcoatRoughness: 0.35 });
  M.inlay = new THREE.MeshStandardMaterial({ color: 0xc8613f, roughness: 0.5 });
  const knurl = new THREE.Shape(), NKN = 40;
  for (let i = 0; i < NKN; i++) for (const [f, rr] of [[0.1, KN.r], [0.45, KN.r], [0.6, KN.r - 0.45], [0.95, KN.r - 0.45]]) { const a = (i + f) / NKN * TAU, x = rr * Math.cos(a), y = rr * Math.sin(a); if (i === 0 && f === 0.1) knurl.moveTo(x, y); else knurl.lineTo(x, y); }
  knurl.closePath();
  const kh = KN.h - 1.3 - 0.8, knurlG = new THREE.ExtrudeGeometry(knurl, { depth: kh, bevelEnabled: true, bevelThickness: 0.4, bevelSize: 0.3, bevelSegments: 2, curveSegments: 2 }); knurlG.translate(0, 0, 1.3 + 0.4);
  const skirtG = latheZ([[0, 1.35], [KN.r + 1.2, 1.35], [KN.r + 1.55, 1.0], [KN.r + 1.65, 0.3], [KN.r + 1.65, 0]], 48, KN.r + 2);
  const capG = latheZ([[0, KN.h + 0.25], [3.5, KN.h + 0.2], [5.6, KN.h + 0.05], [6.2, KN.h - 0.3], [6.3, KN.h - 0.9]], 48, 7);
  const knobs = {};
  for (const k of ['vol', 'bass']) {
    const gk = new THREE.Group(); gk.position.set(KN[k][0], KN[k][1], ZF); body.add(gk);
    for (const [g, m] of [[skirtG, M.knob], [knurlG, M.knob], [capG, M.satin]]) pmesh(parts.knobs, g, m, gk);
    const line = pmesh(parts.knobs, new THREE.BoxGeometry(1.0, 1.6, 0.4), M.inlay, gk, { cast: false }); line.position.set(0, 7.25, KN.h + 0.05);
    knobs[k] = gk;
  }
  // the well behind the door: dark, the heads and the pinch roller down in it, the spindles (seen when the door is open)
  const backZ = CA[2] - Z - 1.6;
  pmesh(parts.well, mergeC([wall(HOLE, [[backZ, 0], [ZF, 0]], { hole: true, ao: (k, z) => 0.3 + 0.7 * Math.pow((z - backZ) / (ZF - backZ), 2) }), cap(xy(HOLE), [], backZ, 0.28)]), M.dark, body, { cast: false });
  const mechY = CA[1] - H / 2 - 4;
  pmesh(parts.well, mergeC([new THREE.BoxGeometry(10, 6, 5).translate(CA[0], mechY, CA[2] - 1), new THREE.BoxGeometry(5, 5, 4).translate(CA[0] - 22, mechY + 0.5, CA[2] - 1)]), M.satin, body, { cast: false });
  pmesh(parts.well, new THREE.CylinderGeometry(2.4, 2.4, 5, 24).translate(CA[0] + 16, mechY + 0.4, CA[2] - 1), M.rubber, body, { cast: false });
  // the door: hinged along its bottom edge, its front painted (doorPic), its edges and the window's cut the body's plastic
  const doorG = new THREE.Group(); doorG.position.set(DR.cx, DR.cy - DR.h / 2, ZF - 0.4); player.add(doorG);
  const doorIn = new THREE.Group(); doorIn.position.set(0, DR.h / 2, 0); doorG.add(doorIn);
  const DC = cRR(0, 0, DR.w, DR.h, DR.r, 8), wcy = DR.win.cy - DR.cy, WC = cRR(0, wcy, DR.win.w, DR.win.h, DR.win.r, 10), WCXY = xy(WC);
  const dFront = cap(cRow(DC, 0.7), [cRow(WC, 0.5, true)], 0); planarXY(dFront, -DR.w / 2, -DR.h / 2, DR.w, DR.h);
  pmesh(parts.door, dFront, M.door, doorIn);
  M.doorEdge = bodyMat(null, 'doorEdge', [DR.cx, DR.cy, ZF - 0.4], 0.16);
  pmesh(parts.door, mergeC([wall(DC, [[-DR.t, 0], ...fil(0, 0.7, 5, true)], { ao: (k, z) => z < -DR.t + 0.6 ? 0.7 : 1 }),
    wall(WC, [[-DR.t, 0], ...fil(0, 0.5, 4, true)], { hole: true, ao: (k, z) => 0.5 + 0.5 * (z + DR.t) / DR.t })]), M.doorEdge, doorIn);
  // the pane: a light warm smoke and a reflection layer over it (light added only: G keeps it see-through)
  const paneG = cap(WCXY, [], -DR.t + 0.5); planarXY(paneG, -DR.win.w / 2, wcy - DR.win.h / 2, DR.win.w, DR.win.h);
  M.ptint = new THREE.MeshBasicMaterial({ color: 0x3a342e, transparent: true, opacity: 0.07, depthWrite: false });
  M.prefl = new THREE.MeshPhysicalMaterial({ color: 0x000000, roughness: 0.05, metalness: 0, transparent: true, depthWrite: false,
    blending: THREE.CustomBlending, blendSrc: THREE.OneFactor, blendDst: THREE.OneFactor, blendSrcAlpha: THREE.ZeroFactor, blendDstAlpha: THREE.OneFactor,
    emissive: new THREE.Color(0.3, 0.285, 0.26), emissiveMap: T.sheen, envMapIntensity: 1.1, specularIntensity: 1 });
  pmesh(parts.pane, paneG, M.ptint, doorIn, { cast: false, receive: false, order: 5 });
  pmesh(parts.pane, paneG.clone().translate(0, 0, 0.03), M.prefl, doorIn, { cast: false, receive: false, order: 6 });
  // the tape: held in the door's carrier (swung with it), at its place behind the window
  const carrier = new THREE.Group(); carrier.position.copy(doorG.position); player.add(carrier); carrier.add(cas);
  const casRest = new THREE.Vector3(CA[0] - doorG.position.x, CA[1] - doorG.position.y, CA[2] - doorG.position.z); cas.position.copy(casRest);
  // the top's print: the key bank's slots and the handle's sockets
  const tw = BD.W - 2 * BD.R - 1, td = BD.T - 2 * BD.BEV - 0.4;
  const topDec = new THREE.Mesh(new THREE.PlaneGeometry(tw, td).rotateX(-Math.PI / 2), new THREE.MeshStandardMaterial({ map: T.top, transparent: true, depthWrite: false, roughness: 0.6, polygonOffset: true, polygonOffsetFactor: -2 }));
  topDec.position.y = TOPY + 0.02; topDec.receiveShadow = true; topDec.renderOrder = 1; player.add(topDec); parts.bed.push(topDec);
  // the keys: piano keys standing up through the top (cream, ▶ terracotta, ● REC's dot red), their signs on their fronts and
  // their names on their tops from one picture painted here (keyAtlas)
  const KA = T.keyAtlas, AW = KA.cw * LY.keys.length, AH = KA.th + KA.fh + KA.ph;
  M.keys = new THREE.MeshPhysicalMaterial({ map: T.keys, roughness: 0.5, specularIntensity: 0.55, clearcoat: 0.1, clearcoatRoughness: 0.45, envMapIntensity: 0.8, normalMap: T.micro, normalScale: new THREE.Vector2(0.08, 0.08) });
  const keyGeo = i => {
    const sh = K.rrect(new THREE.Shape(), -KY.w / 2, -KY.d / 2, KY.w, KY.d, 2.2);
    const g0 = K.lift(sh, -KY.travel - 3, KY.up, 1.1), g = g0.index ? g0.toNonIndexed() : g0;
    const p = g.attributes.position, n = g.attributes.normal, uv = new Float32Array(p.count * 2), S = KA.cw / KY.w, cx = i * KA.cw;
    for (let j = 0; j < p.count; j++) {
      const x = p.getX(j), y = p.getY(j), z = p.getZ(j), u = cx + (x + KY.w / 2) * S;
      let v;
      if (n.getY(j) > 0.55) v = (z + KY.d / 2) * S;                                  // the top: its back at the picture's top
      else if (n.getZ(j) > 0.55) v = KA.th + Math.max(0, KY.up - y) * S;            // the front: its sign under its top edge
      else v = KA.th + KA.fh + KA.ph / 2;                                            // the sides and back: plain
      uv[j * 2] = Math.min(cx + KA.cw - 1, Math.max(cx + 1, u)) / AW; uv[j * 2 + 1] = 1 - Math.min(AH - 1, v) / AH;
    }
    g.setAttribute('uv', new THREE.BufferAttribute(uv, 2));
    return g;
  };
  const keysG = new THREE.Group(); keysG.position.set(0, TOPY, KY.cz); player.add(keysG);
  const keys = LY.keys.map((k, i) => {
    const [x0, x1] = LY.keyX(i), m = pmesh(parts.keys, keyGeo(i), M.keys, keysG, { receive: false });
    m.position.x = (x0 + x1) / 2; m.userData.k = k; return m;
  });
  // the handle: a rounded bar swept up from its sockets, over the top and down (the body's plastic), its sockets' bosses
  const handleG = (() => {
    const yb = TOPY + HD.h - HD.w / 2, r = HD.r, line = [], y0 = TOPY - 2;
    const post = (x, s) => { for (let i = 0; i <= 3; i++) line.push([x, y0 + (yb - r - y0) * (s > 0 ? i : 3 - i) / 3, Math.sign(x), 0]); };
    post(-HD.x, 1);
    for (let i = 1; i <= 10; i++) { const t = Math.PI - i / 10 * Math.PI / 2; line.push([-HD.x + r + r * Math.cos(t), yb - r + r * Math.sin(t), Math.cos(t), Math.sin(t)]); }
    for (let i = 1; i <= 6; i++) line.push([-HD.x + r + (2 * HD.x - 2 * r) * i / 7, yb, 0, 1]);
    for (let i = 0; i <= 10; i++) { const t = Math.PI / 2 - i / 10 * Math.PI / 2; line.push([HD.x - r + r * Math.cos(t), yb - r + r * Math.sin(t), Math.cos(t), Math.sin(t)]); }
    line.pop(); post(HD.x, -1);
    // its cross-section: a rounded rectangle w (in the bend's plane) × d (front to back)
    const cs = cRR(0, 0, HD.w, HD.d, 3.6, 4), pos = [], nor = [], col = [], uvs = [];
    const V = (i, j) => { const [x, y, nx, ny] = line[i], [a, b, ca, cb] = cs[j % cs.length]; return { p: [x + nx * a, y + ny * a, HD.z + b], n: [nx * ca, ny * ca, cb] }; };
    for (let i = 0; i < line.length - 1; i++) for (let j = 0; j < cs.length; j++) {
      const q = [V(i, j), V(i + 1, j), V(i + 1, j + 1), V(i, j + 1)];
      const e1 = q[1].p.map((v, k) => v - q[0].p[k]), e2 = q[2].p.map((v, k) => v - q[0].p[k]), cr = [e1[1] * e2[2] - e1[2] * e2[1], e1[2] * e2[0] - e1[0] * e2[2], e1[0] * e2[1] - e1[1] * e2[0]];
      const m = [0, 1, 2].map(k => q[0].n[k] + q[1].n[k] + q[2].n[k] + q[3].n[k]), ord = cr[0] * m[0] + cr[1] * m[1] + cr[2] * m[2] >= 0 ? [0, 1, 2, 0, 2, 3] : [0, 2, 1, 0, 3, 2];
      for (const o of ord) { pos.push(...q[o].p); nor.push(...q[o].n); const shade = q[o].p[1] < TOPY + 1.5 ? 0.6 : 1; col.push(shade, shade, shade); uvs.push(0, 0); }
    }
    return geoOf(pos, nor, uvs, col);
  })();
  pmesh(parts.body, handleG, M.body, player);
  pmesh(parts.body, mergeC([-1, 1].map(s => K.slab(s * HD.x, HD.z, HD.w + 6, HD.d + 5, TOPY - 1, TOPY + 2.2, 3.5, 1.0))), M.body, player);
  // the tuning knob on the top's right (the photos' radios have one; this deck tunes no station, so it stays as it is): a dark
  // knurled wheel standing on the top, its satin cap
  {
    const TU = LY.TUNE, tk = new THREE.Shape(), NT = 48;
    for (let i = 0; i < NT; i++) for (const [f, rr] of [[0.1, TU.r], [0.45, TU.r], [0.6, TU.r - 0.5], [0.95, TU.r - 0.5]]) { const a = (i + f) / NT * TAU, x = rr * Math.cos(a), y = rr * Math.sin(a); if (i === 0 && f === 0.1) tk.moveTo(x, y); else tk.lineTo(x, y); }
    tk.closePath();
    const tg = new THREE.ExtrudeGeometry(tk, { depth: TU.h - 0.8, bevelEnabled: true, bevelThickness: 0.4, bevelSize: 0.35, bevelSegments: 2, curveSegments: 2 }); tg.translate(0, 0, 0.4);
    const cg = latheZ([[0, TU.h + 0.3], [5, TU.h + 0.2], [7.6, TU.h], [8.2, TU.h - 0.5]], 48, 9);
    const gt = new THREE.Group(); gt.position.set(TU.x, TOPY, TU.z); gt.rotation.x = -Math.PI / 2; player.add(gt);
    pmesh(parts.body, tg, M.knob, gt); pmesh(parts.body, cg, M.satin, gt);
    pmesh(parts.body, latheZ([[TU.r + 1.2, 0], [TU.r + 1.2, 0.6], [TU.r + 0.6, 1.1], [0, 1.1]].reverse(), 48, TU.r + 2), M.knob, gt);
  }
  // the feet: small rubber pads under the four corners
  pmesh(parts.body, mergeC([-1, 1].flatMap(sx => [-1, 1].map(sz => K.slab(sx * (BD.W / 2 - 26), sz * (ZF - 11), 22, 12, 0, BD.y0 + 1, 4, 1)))), M.rubber, player);

  /* ── the floor: warm, matt, the lamp's pool on it falling off to the box's edges; the player's soft contact shadow ── */
  M.floor = patch(new THREE.MeshStandardMaterial({ color: 0xf0e2c8, roughness: 0.95 }), 'gyT-floor', s2 => {
    s2.uniforms.uPool = { value: new THREE.Vector4(-20, 30, 520, 340) };
    s2.vertexShader = s2.vertexShader.replace('#include <common>', '#include <common>\nvarying vec3 vWorld;').replace('#include <worldpos_vertex>', '#include <worldpos_vertex>\nvWorld = (modelMatrix * vec4(transformed, 1.0)).xyz;');
    s2.fragmentShader = s2.fragmentShader.replace('#include <common>', '#include <common>\nuniform vec4 uPool; varying vec3 vWorld;')
      .replace('#include <opaque_fragment>', 'vec2 pd = (vWorld.xz - uPool.xy) / uPool.zw; outgoingLight = outgoingLight * mix(0.86, 1.05, exp(-dot(pd, pd))) + diffuseColor.rgb * 0.26;\n#include <opaque_fragment>');
  });
  const floor = new THREE.Mesh(new THREE.PlaneGeometry(6000, 6000), M.floor); floor.rotation.x = -Math.PI / 2; floor.receiveShadow = true; parts.floor.push(floor);
  const contactM = new THREE.MeshBasicMaterial({ color: 0x2a1a0c, alphaMap: T.contact, transparent: true, depthWrite: false, opacity: 0.75 });
  const contact = new THREE.Mesh(new THREE.PlaneGeometry(BD.W + 32, BD.T + 32), contactM); contact.rotation.x = -Math.PI / 2; contact.position.y = 0.05; contact.renderOrder = 1; parts.floor.push(contact);

  /* ── light: one warm key from up and to the left, a soft front fill, a rim from behind ── */
  const key = new THREE.SpotLight(0xfff5ea, 1, 0, 48 * D2R, 0.9, 2);
  key.castShadow = true; key.shadow.mapSize.set(2048, 2048); key.shadow.camera.near = 300; key.shadow.camera.far = 2200; key.shadow.bias = -0.00012; key.shadow.normalBias = 0.03; key.shadow.radius = SHADOW_R; key.shadow.blurSamples = 12;
  key.shadow.focus = 0.5;
  const fill = new THREE.SpotLight(0xf6f4f0, 1, 0, 0.3, 1.0, 2), rim = new THREE.SpotLight(0xffe6c8, 1, 0, 0.2, 1.0, 2);
  return { M, parts, player, body, doorG, carrier, casRest, cas, inner, packs, sheets, hubs, smears, keys, keysG, knobs, ptr, contact, contactM, floor, key, fill, rim, screws };
}

/* ───────────────────────────── running it ───────────────────────────── */

const isVisible = st => !!(st.inView && !document.hidden && G.shown !== false && TP.on);

/**
 * The cassette begins once the piece's frames have kept coming for 0.7 s with it in view (only a page on screen gets them; the
 * page next to the one shown gets a few as it loads): nothing of three.js before that.
 */
function boot() {
  if (!G || !L || !TP || !box || !TP.frame) return;
  if (OPT.off) { api.css = stats.css = 'off'; return; }               // (checks of other things turn it off)
  const st = { inView: false };
  let first = 0, last = 0;
  const io = new IntersectionObserver(es => { for (const e of es) st.inView = e.isIntersecting; });
  io.observe(box);
  const unwait = G.onFrame(() => {
    const now = performance.now();
    if (!first || now - last > 400 || !isVisible(st) || !box.querySelector('.gy-tdesk')) first = now;   // a pause starts the count again
    last = now;
    if (now - first < 700 || api.started) return;
    io.disconnect(); unwait(); api.started = true; main();
  });
}

function fallback(why, own) {
  stats.css = api.css = why;
  try { box.classList.remove('gy3d'); TP.redraw(); } catch (e) {}
  if (own && K) K.release(own);
  else if (own) { try { const lc = own.gl.getExtension('WEBGL_lose_context'); if (lc) lc.loseContext(); } catch (e) {} }
  for (const k of ['probe', 'bench', 'pose', 'bakeMs', 'state', 'off', 'lost', '_']) delete api[k];
  if (own && own.gl && OPT.test) api.lost = () => own.gl.isContextLost();
  api.ready = false;
  if (G && G.report) G.report({ css: why, deck: 'tape' });
}

async function main() {
  const t0 = performance.now(), mark = k => { stats.prep[k] = Math.round(performance.now() - t0); };
  const cv = document.createElement('canvas'); cv.className = 'gy-tape3d'; cv.setAttribute('aria-hidden', 'true');
  const gl = cv.getContext('webgl2', { antialias: true, alpha: false, premultipliedAlpha: true, depth: true, stencil: false, powerPreference: 'default', preserveDrawingBuffer: false });
  if (!gl) return fallback('no webgl2');                            // (three.js is not even read then)
  try { THREE = await import('three'); K = K || (await import('./kit3d.js')).kit(THREE); }
  catch (e) { return fallback('no three', { gl, scenes: [], textures: [], observers: [], targets: () => [] }); }
  mark('three');
  const half = !!(gl.getExtension('EXT_color_buffer_half_float') || gl.getExtension('EXT_color_buffer_float'));
  if (!half) return fallback('no half float', { gl, scenes: [], textures: [], observers: [], targets: () => [] });
  let R, rtA = null, rtG = null, rtW = null, tiny = null;
  const own = { gl, cv, R: null, env: null, scenes: [], textures: [], observers: [], targets: () => [rtA, rtG, rtW, tiny] };
  let stopped = false, lost = false, hideTimer = 0;
  const BD = LY.BODY, KY = LY.KEYS, KN = LY.KNOBS, DI = LY.DIAL, CA = LY.CASAT, TOPY = LY.TOP, ZF = LY.ZF;
  // (the empty room over the floor, as the canvas shows A's clear colour 0xd9c6a4 after the tone curve: the live picture's own
  // clear, so the backdrop does not jump as a finger starts turning the player from the front or lets it go)
  const SHOWN_BG = 0xece3d0;
  const ROOM = { panels: [[0.16, 2.4, 0xfff0dc, 9, -0.2, 2.6, -1.4, 0.4], [1.6, 0.5, 0xfff3e6, 2.4, -0.35, 0.55, 2.2, 0], [2.0, 1.6, 0xffe0b8, 1.6, -1.75, 2.6, -1.1, 0]] };
  try {
    R = own.R = new THREE.WebGLRenderer({ canvas: cv, context: gl, antialias: true, alpha: false });
    R.outputColorSpace = THREE.SRGBColorSpace; R.toneMapping = K.softNeutral(0.5); R.toneMappingExposure = 1.06;
    // (PCF with a wide kernel: soft edges and no stair-steps on the floor)
    R.shadowMap.enabled = true; R.shadowMap.type = THREE.PCFShadowMap; R.shadowMap.autoUpdate = false; R.shadowMap.needsUpdate = true;
    R.setClearColor(0xd9c6a4, 1); R.autoClear = false; R.info.autoReset = false;
    const desk = box.querySelector('.gy-tdesk');
    if (desk) desk.after(cv); else box.prepend(cv);

    /* pictures: the shipped ones (painted offline), the label's handwriting and the player's print painted here */
    const lab0 = TP.label(), texts = TP.writing(lab0, 'A').concat(TP.writing(lab0, 'B')).map(w => w.text).join(' ');
    const fonts = Promise.race([document.fonts.load('40px "Nanum Pen Script"', texts).catch(() => null), new Promise(r => setTimeout(r, 3000))]);
    const P = n => ASSET + 'cassette/' + n + '.webp';
    const [shellCol, shellRgh, shellNor, labelNor, screwCol, screwRgh, screwNor, marks, micro, packCol, packRgh, sheen, labelBase] = await Promise.all([
      load(P('shell-col')), load(P('shell-rgh'), false), load(P('shell-nor'), false), load(P('label-nor'), false), load(P('screw-col')), load(P('screw-rgh'), false), load(P('screw-nor'), false),
      load(P('window')), load(P('micro-nor'), false, { wrap: true, repeat: [6, 4] }),
      load(P('pack-col'), true, { aniso: 16 }), load(P('pack-rgh'), false, { aniso: 16 }), load(P('sheen')),
      new THREE.ImageLoader().loadAsync(P('label-col'))]);
    await fonts;
    mark('pictures');
    if (stopped) return;
    let lab = TP.label(), labC = labelCanvases(labelBase, lab, null);
    const keyA = keyAtlas(10);
    const T = { shellCol, shellRgh, shellNor, labelNor, screwCol, screwRgh, screwNor, marks, micro, packCol, packRgh, sheen,
      label: K.tex(labC[0], { aniso: 8 }), labelRgh: K.tex(labC[1], { srgb: false }), contact: contactPic(BD.W, BD.T, 16, 2.5, 7, 3.2, 1),
      face: facePic(7), door: doorPic(9), dial: dialPic(12), grille: grillePic(11), keys: K.tex(keyA.c, { aniso: 8 }), keyAtlas: keyA,
      top: topPic(8, BD.W - 2 * BD.R - 1, BD.T - 2 * BD.BEV - 0.4) };
    T.micro.channel = 0;
    own.textures.push(...Object.values(T).filter(t => t && t.isTexture));
    const env = own.env = K.room(R, ROOM);
    mark('pmrem');
    const B = build(T), M = B.M;
    const S = new THREE.Scene(); S.environment = env; S.environmentIntensity = 0.38;
    S.add(B.floor, B.contact, B.player, B.key, B.key.target, B.fill, B.fill.target, B.rim, B.rim.target);
    const camera = new THREE.PerspectiveCamera(15, 1, 10, 5000);
    const bgM = K.bgM(), downM = K.downM();
    // G over the live reels, both linear (premultiplied: the glass adds its light and lets most through, the shell covers)
    const oM = new THREE.ShaderMaterial({ uniforms: { map: { value: null } }, depthTest: false, depthWrite: false, transparent: true, toneMapped: false,
      blending: THREE.CustomBlending, blendSrc: THREE.OneFactor, blendDst: THREE.OneMinusSrcAlphaFactor, blendSrcAlpha: THREE.OneFactor, blendDstAlpha: THREE.OneMinusSrcAlphaFactor,
      vertexShader: 'varying vec2 vUv; void main(){ vUv = uv; gl_Position = vec4(position.xy, 0.0, 1.0); }',
      fragmentShader: 'uniform sampler2D map; varying vec2 vUv; void main(){ gl_FragColor = texture2D(map, vUv); }' });
    const bgS = new THREE.Scene(); bgS.add(K.fsQuad(bgM));
    const gS = new THREE.Scene(); gS.add(K.fsQuad(oM));
    const downS = new THREE.Scene(); downS.add(K.fsQuad(downM));
    own.scenes.push(S, bgS, gS, downS);
    const ss = new THREE.Vector2();
    let pr = OPT.pr || Math.min(2, window.devicePixelRatio || 1), cssW = 0, cssH = 0, gValid = false, labKey = lab.key, fr = null;
    const rect = { win: [0, 0, 1, 1], keys: [0, 0, 1, 1], dial: [0, 0, 1, 1], knobs: [0, 0, 1, 1] };
    const v3 = new THREE.Vector3();
    /** CSS px of a world point (from the box's top left). */
    const toCss = (x, y, z) => { v3.set(x, y, z).project(camera); return [(v3.x + 1) / 2 * cssW, (1 - v3.y) / 2 * cssH]; };
    /** A scissor box round world points (CSS px, from the bottom left as WebGL counts), a few px of margin. */
    const scissorOf = pts => {
      let x0 = 1e9, y0 = 1e9, x1 = -1e9, y1 = -1e9;
      for (const p of pts) { const [x, y] = toCss(...p); x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y); }
      x0 = Math.max(0, Math.floor(x0 - 3)); y0 = Math.max(0, Math.floor(y0 - 3)); x1 = Math.min(cssW, Math.ceil(x1 + 3)); y1 = Math.min(cssH, Math.ceil(y1 + 3));
      return [x0, cssH - y1, Math.max(1, x1 - x0), Math.max(1, y1 - y0)];
    };
    const box3 = (xs, ys, zs) => { const o = []; for (const x of xs) for (const y of ys) for (const z of zs) o.push([x, y, z]); return o; };
    function lights() {
      B.key.position.set(-520, 760, 600); B.key.target.position.set(0, 60, 0); B.key.intensity = 2.5 * B.key.position.distanceToSquared(B.key.target.position);
      B.fill.position.set(480, 240, 1000); B.fill.target.position.set(0, 70, 0); B.fill.intensity = 2.5 * 0.32 * B.fill.position.distanceToSquared(B.fill.target.position);
      B.rim.position.set(-420, 520, -800); B.rim.target.position.set(0, 100, 0); B.rim.intensity = 2.5 * 0.35 * B.rim.position.distanceToSquared(B.rim.target.position);
      for (const l of [B.key, B.fill, B.rim]) l.target.updateMatrixWorld();
      R.shadowMap.needsUpdate = true;
    }
    /** The camera at view v (tape.js's: the one 준 turned it to), as frame() has it for this box. */
    let camKey = '', bakedView = '', orbit = false, camFront = true;
    function camAt(v) {
      fr = TP.frame(cssW, cssH, v);
      K.fitCam(camera, fr, cssW, cssH, new THREE.Vector3(...fr.target));
      camKey = TP.viewKey(v); camFront = camKey === TP.viewKey(LY.FRONT);
    }
    function size() {
      const r = box.getBoundingClientRect(); cssW = Math.max(1, Math.round(r.width)); cssH = Math.max(1, Math.round(r.height));
      R.setPixelRatio(pr); R.setSize(cssW, cssH, false);
      R.getDrawingBufferSize(ss); stats.pr = pr; stats.w = ss.x; stats.h = ss.y;
      camAt(TP.camView());
      lights();
      // the tape's window (with its packs as far as they reach) through the door's pane; the keys along the top; the dial's
      // window (its pointer); the two knobs
      const w = C.WIN;
      rect.win = scissorOf(box3([CA[0] + w.x - w.w / 2 - 3, CA[0] + w.x + w.w / 2 + 3], [CA[1] + w.y - w.h / 2 - 3, CA[1] + w.y + w.h / 2 + 3], [CA[2] - Z, CA[2] + Z, ZF + 0.4]));
      const [k0] = LY.keyX(0), [, k5] = LY.keyX(LY.keys.length - 1);
      rect.keys = scissorOf(box3([k0 - 2, k5 + 2], [TOPY + KY.up + 0.6, TOPY - 1], [KY.cz - KY.d / 2 - 1, KY.cz + KY.d / 2 + 1]));
      rect.dial = scissorOf(box3([DI.cx - DI.w / 2, DI.cx + DI.w / 2], [DI.cy - DI.h / 2, DI.cy + DI.h / 2], [ZF - DI.deep, ZF + 0.8]));
      const kr = KN.r + 2;
      rect.knobs = scissorOf(box3([KN.vol[0] - kr, KN.vol[0] + kr], [KN.bass[1] - kr, KN.vol[1] + kr], [ZF, ZF + KN.h + 0.6]));
      const share = r => +(r[2] * r[3] / (cssW * cssH)).toFixed(3);
      stats.scissor = { win: share(rect.win), keys: share(rect.keys), dial: share(rect.dial), knobs: share(rect.knobs) };
    }
    const mk = () => new THREE.WebGLRenderTarget(ss.x, ss.y, { type: THREE.HalfFloatType, depthBuffer: false });
    /** A scene into a target: at twice the size and averaged down when that is not too many pixels, else with 4× MSAA. */
    function bakeInto(scene, rt, clear, pre) {
      const k = ss.x * ss.y * 4 <= 4.5e6 ? 2 : 1;
      const tmp = new THREE.WebGLRenderTarget(ss.x * k, ss.y * k, { type: THREE.HalfFloatType, samples: k > 1 ? 0 : 4 });
      R.setScissorTest(false);
      R.setClearColor(clear[0], clear[1]); R.setRenderTarget(tmp); R.clear(); if (pre) pre(); R.render(scene, camera);
      downM.uniforms.map.value = tmp.texture; R.setRenderTarget(rt); R.clear(); R.render(downS, camera);
      R.setRenderTarget(null); tmp.dispose(); R.setClearColor(0xd9c6a4, 1);
    }
    const ALL = { floor: 1, body: 1, bed: 1, dialbed: 1, door: 1, pane: 1, well: 1, shell: 1, A: 1, B: 1, gA: 1, gB: 1, inner: 1, keys: 1, knobs: 1, ptr: 1, dglass: 1 };
    const STILL = Object.assign({}, ALL, { keys: 0, knobs: 0, ptr: 0, dglass: 0 });
    /** Which parts a picture draws: o's keys, with top/bottom the tape's face out and the face in (and their glass). */
    const show = (o) => {
      const up = restFace === 'B' ? 'B' : 'A', down = up === 'A' ? 'B' : 'A', want = Object.assign({}, o);
      if (o.top) { want[up] = 1; want['g' + up] = 1; } if (o.bottom) { want[down] = 1; want['g' + down] = 1; }
      for (const [k, list] of Object.entries(B.parts)) for (const m of list) m.visible = !!want[k];
    };
    /** Parts drawn into the depth alone (no colour): what stands in front of a scissor's own parts from a turned view, so they
     *  stay hidden behind it as in the whole picture (the door's frame over the well and the tape behind its window, the handle
     *  and the tuning knob over the top's print and the keys). Seen from steeply over the player the window's scissor drew the
     *  dark well and the tape's label over the door's frame, the keys' the print over the handle's foot. Left shown as o.
     *  From the front nothing stands there (the scissors' boxes are the parts' own), so it is not drawn: a phone's default
     *  picture as light as before. */
    const depthOnly = new THREE.MeshBasicMaterial({ colorWrite: false });
    { const keep = new THREE.Scene(); keep.add(new THREE.Mesh(new THREE.BufferGeometry(), depthOnly)); own.scenes.push(keep); }   // (let go with the rest)
    function occlude(o) { show(o); S.overrideMaterial = depthOnly; R.render(S, camera); S.overrideMaterial = null; }
    /** The lamp's shadow map drawn again (2048) with everything shown (the keys' and the knobs' shadows too). */
    function refreshShadow() {
      if (!tiny) tiny = new THREE.WebGLRenderTarget(1, 1);
      shadowSize(2048); show(ALL); R.shadowMap.needsUpdate = true;
      R.setRenderTarget(tiny); R.render(S, camera); R.setRenderTarget(null);
    }
    /** A: everything still but the keys, the knobs and the dial's pointer and glass (drawn live over it), with the lamp's 2048 shadow map of everything. */
    function bakeA() {
      const t = performance.now();
      if (!rtA || rtA.width !== ss.x || rtA.height !== ss.y) { if (rtA) rtA.dispose(); rtA = mk(); }
      poseRest(); refreshShadow(); show(STILL);
      bakeInto(S, rtA, [0xd9c6a4, 1]);
      bakedView = camKey;
      api.bakes++; stats.prep.bakeA = Math.round(performance.now() - t);
      bakeG();
    }
    /** G: the tape's face out and the door's pane, alone on a clear picture (laid over the live reels). */
    function bakeG() {
      const t = performance.now();
      if (!rtG || rtG.width !== ss.x || rtG.height !== ss.y) { if (rtG) rtG.dispose(); rtG = mk(); }
      if (!rtW || rtW.width !== ss.x || rtW.height !== ss.y) { if (rtW) rtW.dispose(); rtW = new THREE.WebGLRenderTarget(ss.x, ss.y, { type: THREE.HalfFloatType, depthBuffer: true, samples: 4 }); }
      poseRest(); show({ top: 1, pane: 1 });
      bakeInto(S, rtG, [0x000000, 0], camFront ? null : () => { occlude({ door: 1 }); show({ top: 1, pane: 1 }); });
      show(ALL);
      gValid = true; labKey = lab.key; api.bakes++; stats.prep.bakeG = Math.round(performance.now() - t);
    }
    // (the blur's radius is in the map's texels: halved with the map, so a moving picture's shadows are as soft as a still
    // one's; at 4 texels of the 1024 map they were twice as wide, in coarse steps across the face)
    function shadowSize(n) {
      const sh = B.key.shadow; if (sh.mapSize.x === n) return;
      sh.mapSize.set(n, n); sh.radius = SHADOW_R * n / 2048; if (sh.map) { sh.map.dispose(); sh.map = null; } R.shadowMap.needsUpdate = true;
    }

    /* the pose: the door and the tape (tape.js's numbers), the reels, the keys, the knobs, the dial's pointer */
    let restFace = 'A';
    const v3c = new THREE.Vector3(), XAX = new THREE.Vector3(1, 0, 0);
    function poseRest() { applyCas(Object.assign({}, TP.state().pose, { x: 0, z: 0, lift: 0, rot: 0, door: 0, tip: 0, tiltX: 0, tiltZ: 0, o: 1 }), restFace, false); }
    /** The door and the tape at a pose: rot added to the tape's face (0 A, 180 B; in a turn's second half it goes on from the face before). */
    function applyCas(p, face, inFlip) {
      const base = (face === 'B' ? 180 : 0) - (inFlip ? 180 : 0) + (p.rot || 0);
      B.inner.rotation.set(0, base * D2R, 0);
      B.doorG.rotation.x = (p.door || 0) * D2R; B.carrier.rotation.x = (p.tip || 0) * D2R;
      // (its way out of the door in the world's frame: up and toward you whatever the door's angle)
      v3c.set(p.x || 0, p.lift || 0, p.z || 0).applyAxisAngle(XAX, -(p.tip || 0) * D2R);
      B.cas.position.set(B.casRest.x + v3c.x, B.casRest.y + v3c.y, B.casRest.z + v3c.z);
      B.player.rotation.set((p.tiltX || 0) * D2R, 0, (p.tiltZ || 0) * D2R);
      const o = p.o == null ? 1 : p.o;
      for (const list of [B.parts.shell, B.parts.A, B.parts.B, B.parts.inner]) for (const m of list) { const mm = m.material; if (mm && mm !== M.tint && mm !== M.refl && mm !== M.marks && !mm.isMeshBasicMaterial && !mm.userData.ownAlpha) { mm.transparent = o < 1; mm.opacity = o; } }
    }
    const reel = { l: 0, r: 0 };
    let held3d = null;
    function sample(now) {
      const st = TP.state(), h = held3d || {};
      const p = Object.assign({}, st.pose, h.pose || {}), face = h.face || st.face;
      // (the turn's second half goes on from the face before: the pose says which half it is in)
      const inFlip = String(p.phase || '').startsWith('in:flip');
      const pk = h.packs || st.shown, angL = h.angL != null ? h.angL : st.angles.l, angR = h.angR != null ? h.angR : st.angles.r;
      const stepL = h.sl != null ? h.sl : st.angles.sl, stepR = h.sr != null ? h.sr : st.angles.sr;
      const travel = Object.assign({}, st.travel, h.travel || {}), vol = h.vol != null ? h.vol : st.vol, bass = h.bass != null ? h.bass : st.bass, dial = h.dial != null ? h.dial : st.dial;
      const posed = !!(p.x || p.z || p.lift || p.rot || p.door || p.tip || p.tiltX || p.tiltZ || (p.o != null && p.o < 1)), moving = posed || orbit;
      const tug = st.tug < 0.14 ? Math.sin(st.tug / 0.14 * Math.PI) * 4 * st.dir * -1 : 0;     // (the leader's tug: the hubs jerk back a little)
      const q = (v, k) => Math.round(v / k);
      const spin = h.spin != null ? h.spin : (st.mode === 'play' ? 1 : (st.mode === 'rew' || st.mode === 'ff' || st.mode === 'search') ? st.v : 0);
      const s = { st, p, face, inFlip, pk, spin, angL: angL + tug, angR: angR + tug, stepL, stepR, travel, vol, bass, dial, moving, posed, lab: TP.label() };
      // (the pointer by a twentieth of a millimetre, the knobs by half a degree)
      s.key = [q(s.angL, 0.5), q(s.angR, 0.5), q(pk.sup, 0.02), q(pk.take, 0.02), LY.keys.map(k => q(travel[k], 0.01)).join('.'), face, +inFlip, q(LY.knobDeg(vol), 0.5), q(LY.knobDeg(bass), 0.5), q(LY.dialX(dial), 0.05),
        q(p.x, 0.05), q(p.z || 0, 0.05), q(p.lift, 0.05), q(p.rot, 0.05), q(p.door, 0.02), q(p.tip, 0.02), q(p.tiltX, 0.01), q(p.tiltZ, 0.01), q(p.o == null ? 1 : p.o, 0.01),
        q(Math.abs(stepL), 1), q(Math.abs(stepR), 1), s.lab.key, camKey].join();
      return s;
    }
    const o3 = new THREE.Object3D();
    function pose(s) {
      // the reels: on face A the left hub is the supply; on face B (the tape turned round) the other way round
      const leftIsMinus = s.face !== 'B', sgn = s.face === 'B' ? -1 : 1;
      const R0 = leftIsMinus ? [s.pk.sup, s.pk.take] : [s.pk.take, s.pk.sup], ang = leftIsMinus ? [s.angL, s.angR] : [s.angR, s.angL];
      HUBX.forEach((x, i) => {
        // (counter-clockwise seen from the label while the tape goes forward)
        o3.position.set(x, HUBY, 0); o3.rotation.set(0, 0, sgn * ang[i] * D2R); o3.updateMatrix(); B.hubs.setMatrixAt(i, o3.matrix);
        const pk = B.packs[i], r = R0[i], sh = M.pack[i].userData.shader;
        if (sh) sh.uniforms.uR.value = r; else M.pack[i].userData.r = r;
        pk.side.scale.set(r, r, 1); pk.top.rotation.z = pk.bot.rotation.z = sgn * ang[i] * D2R;
        // (a blur over a hub turning faster than 15° a picture at 30 a second: its speed, not how far apart the pictures came)
        const f = Math.max(0, Math.min(0.85, (s.spin * 47.6 / r / D2R / 30 - 15) / 10)); B.smears[i].material.opacity = f; B.smears[i].visible = f > 0.01;
      });
      B.hubs.instanceMatrix.needsUpdate = true;
      const shs = M.sheet.userData.shader; if (shs) { shs.uniforms.uRL.value = R0[0]; shs.uniforms.uRR.value = R0[1]; }
      applyCas(s.p, s.face, s.inFlip);
      B.keys.forEach(k => { k.position.y = -(s.travel[k.userData.k] || 0) * KY.travel; });
      B.knobs.vol.rotation.z = -LY.knobDeg(s.vol) * D2R; B.knobs.bass.rotation.z = -LY.knobDeg(s.bass) * D2R;
      B.ptr.position.x = LY.dialX(s.dial);
    }
    // (the packs' and the sheet's radii before their shaders exist: set as they compile)
    for (const m of [...M.pack, M.sheet]) { const was = m.onBeforeCompile; m.onBeforeCompile = sh => { was(sh); if (m.userData.r != null && sh.uniforms.uR) sh.uniforms.uR.value = m.userData.r; }; }

    /* the label: painted again only when the face or the tape changes */
    function labelCheck(lb) {
      if (lb.key === lab.key) return;
      lab = lb; labC = labelCanvases(labelBase, lab, labC); T.label.needsUpdate = true; T.labelRgh.needsUpdate = true; gValid = false;
      const more = TP.writing(lab, 'A').concat(TP.writing(lab, 'B')).map(w => w.text).join(' ');
      if (!document.fonts.check('40px "Nanum Pen Script"', more)) document.fonts.load('40px "Nanum Pen Script"', more).then(() => { labC = labelCanvases(labelBase, lab, labC); T.label.needsUpdate = true; T.labelRgh.needsUpdate = true; gValid = false; dirty = true; }, () => {});
    }

    size();
    // (compiled before the first bake: the whole scene, then the quads)
    show(ALL);
    await R.compileAsync(S, camera); await R.compileAsync(bgS, camera); await R.compileAsync(gS, camera); await R.compileAsync(downS, camera);
    if (stopped) return;
    mark('shaders');
    restFace = TP.state().face;
    pose(sample(performance.now()));
    bakeA();
    mark('bake');

    let drawn = null, dirty = true, lastDraw = 0, lastFrameAt = 0, cont = 0, wasMoving = false, seenAt = performance.now(), resizedAt = 0, wasLive = false;
    const vis = { inView: true };
    /** One picture: A, the window live over it, the keys, the dial's pointer and the knobs live in their scissors; or all of it live while the door or the tape moves. */
    function render(s) {
      R.setRenderTarget(null); R.setScissorTest(false);
      if (s.moving) {
        // (the camera turning alone: the lamp's shadows are as they were, its 2048 map kept)
        if (s.posed) { shadowSize(1024); R.shadowMap.needsUpdate = true; }
        show(ALL);
        // (the empty room over the floor as A shows it: A's clear colour goes through the tone curve, the canvas's would not)
        R.setClearColor(SHOWN_BG, 1); R.clear(); R.setClearColor(0xd9c6a4, 1);
        if (!OPT.noRender) R.render(S, camera);
        stats.passes.live = (stats.passes.live || 0) + 1;
        return 'live';
      }
      bgM.uniforms.map.value = rtA.texture;
      if (!OPT.noRender) R.render(bgS, camera);
      // the window: in a linear picture of its own with 4× MSAA (A's patch, the reels and the well, then G over them), then shown as A is
      const [wx, wy, ww, wh] = rect.win;
      if (!OPT.noRender) {
        R.setRenderTarget(rtW); R.setScissorTest(true); R.setScissor(wx, wy, ww, wh);
        downM.uniforms.map.value = rtA.texture; R.render(downS, camera); R.clearDepth();
        if (!camFront) occlude({ door: 1 });
        show({ inner: 1, bottom: 1, well: 1 }); R.render(S, camera);
        if (gValid) { oM.uniforms.map.value = rtG.texture; R.render(gS, camera); }
        R.setRenderTarget(null); R.setScissor(wx, wy, ww, wh);
        bgM.uniforms.map.value = rtW.texture; R.render(bgS, camera);
      }
      stats.passes.window = (stats.passes.window || 0) + 1;
      // the keys (with the shell and the top's print: what hides their feet), the dial's pointer between its paper and its glass
      // (with its lip), the knobs
      R.setScissorTest(true);
      for (const [r, want, front] of [[rect.keys, { bed: 1, keys: 1 }, { body: 1 }], [rect.dial, { dialbed: 1, ptr: 1, dglass: 1 }], [rect.knobs, { knobs: 1 }]]) {
        R.setScissor(r[0], r[1], r[2], r[3]); R.clearDepth();
        if (front && !camFront && !OPT.noRender) occlude(front);
        show(want);
        if (!OPT.noRender) R.render(S, camera);
      }
      stats.passes.keys = (stats.passes.keys || 0) + 1;
      R.setScissorTest(false);
      show(ALL);
      return 'window+keys';
    }
    let lastPass = '';
    function draw(s, now) {
      const w0 = performance.now();
      R.info.reset();
      // home (again): a new face or label baked again (A and G); after a move with the same label, the 2048 shadow map again
      if (!s.moving) {
        // (the camera come to rest where 준 turned it: its scissors and the bake from there)
        if (bakedView !== camKey) { size(); restFace = s.face; bakeA(); restBaked = restFace; }
        else if (s.face !== restBaked || !gValid || labKey !== lab.key) { restFace = s.face; bakeA(); restBaked = restFace; }
        else if (wasLive) refreshShadow();
      }
      pose(s);
      lastPass = render(s);
      wasLive = s.moving;
      const w1 = performance.now();
      stats.frames++; api.draws++; drawn = s.key; dirty = false;
      stats.calls = R.info.render.calls; stats.triangles = R.info.render.triangles; stats.programs = R.info.programs ? R.info.programs.length : 0;
      const gap = now - lastDraw; lastDraw = now;
      if (s.moving || s.st.mode === 'play' || s.st.mode === 'rew' || s.st.mode === 'ff' || s.st.mode === 'search') {
        if (wasMoving && gap < 600) { cont++; stats.work.push(w1 - w0); stats.gaps.push(gap); if (stats.work.length > 240) { stats.work.shift(); stats.gaps.shift(); } }
        wasMoving = true;
      } else { cont = 0; wasMoving = false; }
      if (cont === 150 && !stats.reported) { stats.reported = true; const r = summary(); G.report({ deck: 'tape', avg: r.avg, p95: r.p95, fps: r.fps, pr: r.pr, w: r.w, h: r.h, dc: r.calls, tri: r.triangles }); }
      if (OPT.adapt && cont > 0 && cont % EVERY === 0) adapt();
    }
    let restBaked = restFace;
    function adapt() {
      // frames far apart while the reels turn: fewer pixels, then the 2D deck
      const g = stats.gaps.slice(-EVERY).sort((a, b) => a - b), p = g[Math.floor(g.length * 0.95)];
      if (p <= OPT.slow[0]) return;
      if (pr > 1.35) { pr = pr > 1.75 ? 1.6 : 1.3; size(); bakeA(); stats.work.length = stats.gaps.length = 0; dirty = true; return; }
      if (p > OPT.slow[1]) off('slow ' + Math.round(p) + 'ms');
    }
    function stop() {
      stopped = true; unFrame(); unTrack(); clearTimeout(hideTimer); clearInterval(unseen);
      document.removeEventListener('visibilitychange', onVis);
    }
    function off(why) { if (stopped) return; stop(); fallback(why, own); }
    /** Unseen for a while (the turntable chosen, the page away): everything let go; seen again, made again. */
    function sleep() {
      if (stopped || (isVisible(vis) && G.kit.framing())) { hideTimer = 0; return; }
      stop(); K.release(own); box.classList.remove('gy3d'); TP.redraw();
      for (const k of ['probe', 'bench', 'pose', 'bakeMs', 'state', 'off', '_']) delete api[k];
      api.lost = () => gl.isContextLost();
      api.ready = false; api.started = false; stats.releases++;
      boot();
    }
    function armSleep() { if (!hideTimer && !stopped) hideTimer = setTimeout(sleep, OPT.releaseMs); }
    const onVis = () => { if (document.hidden) armSleep(); else dirty = true; };
    document.addEventListener('visibilitychange', onVis);
    // (unseen with no frames at all, the launcher's next page: nothing else would ever let go, so a timer of its own looks; it
    // lets go only when two looks in a row find nothing seen since, so a long task that held the frames back is not taken for it)
    let quiet = -1;
    const unseen = setInterval(() => {
      if (stopped) return;
      const stale = performance.now() - seenAt > OPT.releaseMs;
      if (stale && quiet === seenAt) sleep();
      quiet = stale ? seenAt : -1;
    }, Math.max(250, Math.min(5000, OPT.releaseMs / 3)));
    function frame() {
      if (stopped || lost) return;
      if (!isVisible(vis)) { armSleep(); return; }
      if (hideTimer) { clearTimeout(hideTimer); hideTimer = 0; dirty = true; }
      seenAt = performance.now();
      if (resizedAt && seenAt - resizedAt > 160) {
        resizedAt = 0;
        const r = box.getBoundingClientRect();
        if (r.width >= 2 && r.height >= 2 && (Math.round(r.width) !== cssW || Math.round(r.height) !== cssH)) { size(); bakeA(); dirty = true; stats.resized = (stats.resized || 0) + 1; }
      }
      const now = performance.now();
      if (now - lastFrameAt < 1000 / OPT.fps - 2.5) return;    // at most 30 a second
      // the camera 준 is turning: drawn live from it while it moves (at most 30 a second), baked again where it comes to rest
      const v = TP.camView(), vk = TP.viewKey(v);
      if (vk !== camKey) { camAt(v); orbit = true; }
      else if (orbit && TP.viewStill()) { orbit = false; dirty = true; }
      const s = sample(now);
      labelCheck(s.lab);
      if (!dirty && s.key === drawn) return;
      lastFrameAt = now;
      draw(s, now);
    }
    const unFrame = G.onFrame(frame);
    const unTrack = G.onTrack(() => { dirty = true; });
    const io = new IntersectionObserver(es => { for (const e of es) vis.inView = e.isIntersecting; if (vis.inView) dirty = true; });
    io.observe(box); own.observers.push(io);
    const ro = new ResizeObserver(() => { resizedAt = performance.now(); dirty = true; });
    ro.observe(box); own.observers.push(ro);
    cv.addEventListener('webglcontextlost', e => { if (stopped) return; e.preventDefault(); lost = true; box.classList.remove('gy3d'); TP.redraw(); stats.css = 'context lost'; }, false);
    cv.addEventListener('webglcontextrestored', () => {
      if (stopped) return;
      lost = false; rtA = rtG = null;
      try { S.environment = own.env = K.room(R, ROOM); size(); bakeA(); dirty = true; draw(sample(performance.now()), performance.now()); box.classList.add('gy3d'); TP.redraw(); stats.css = null; }
      catch (e) { off('restore failed'); }
    }, false);

    /* the first picture, then the 3D player in place of the 2D one */
    draw(sample(performance.now()), performance.now());
    mark('first');
    box.classList.add('gy3d'); TP.redraw();
    api.ready = true;
    if (!OPT.test) return;
    // ── for checks only (tests/browser/vinyl.test.js) and the previews: not on a phone ──
    api.off = why => off(why || 'test');
    api.lost = () => gl.isContextLost();
    api.probe = pts => {
      // the canvas's colours at points (CSS px from the box's top left), drawn now (not counted as a picture)
      const s = sample(performance.now()); pose(s); render(s);
      const px = new Uint8Array(4);
      return pts.map(([x, y]) => { gl.readPixels(Math.round(x * ss.x / cssW), Math.round(ss.y - 1 - y * ss.y / cssH), 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, px); return Array.from(px); });
    };
    /** Where a point of the cassette or the desk lands (CSS px from the box's top left): mm in the world. */
    api.at = (x, y, z) => toCss(x, y, z);
    api.state = () => ({ gValid, label: labKey, face: restFace, hubs: [reel.l, reel.r], draws: api.draws, size: [ss.x, ss.y], css: [cssW, cssH], pass: lastPass, scissor: rect,
      share: stats.scissor, fr: fr && { d: fr.d, off: fr.off, offX: fr.offX, el: fr.el, az: fr.az, zoom: fr.zoom }, view: camKey, baked: bakedView, orbit });
    api.pose = over => { held3d = over || null; dirty = true; draw(sample(performance.now()), performance.now()); return true; };
    api.bench = n => {
      const s = sample(performance.now()), px = new Uint8Array(4), ms = [];
      gl.readPixels(0, 0, 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, px);
      for (let i = 0; i < n; i++) { const t = performance.now(); s.angL += 7; s.angR += 9; pose(s); render(s); gl.readPixels(0, 0, 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, px); ms.push(performance.now() - t); }
      dirty = true;
      return ms.sort((a, b) => a - b)[Math.floor(n / 2)];
    };
    api._ = { THREE, R, S, B, M, camera, stats, sample, pose, size, bakeA, rect, toCss, draw: () => draw(sample(performance.now()), performance.now()) };
  } catch (e) {
    console.warn('tape3d: ' + (e && e.message));
    stopped = true;
    fallback('init ' + String(e && e.message || e).slice(0, 30), own);
  }
}
boot();
