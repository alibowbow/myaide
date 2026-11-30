/*
  들퍼레's cassette player in three.js (준: "이런식으로 3d로 만들고 효과음도 넣고. 퀄리티는 이것보다 훨씬 높이자", "가로로 길쭉하게
  만들어야지", "내가 소스코드 줬자나. 그거처럼", "카세트플레이어 찾아봐 인터넷에서"), drawn over tape.js's flat picture in the same box,
  from its table (window.__gyTape.LAY, frame()) and its state (__gyTape.state()): a portable cassette player as the first ones
  with a window door were (its keys on top, the tape seen whole through the door), in the reference page's warm tan, standing on
  a warm floor under one lamp, seen from in front, 24° above and a little to the right with a long lens (fov 15°).

  What is drawn (in engine/story/engine3d/GRAPHICS.md's order):
    ① light: one warm key lamp up and to the left (soft PCF shadows: the player's on the floor, the keys' on its top, the door
       frame's on the tape), a soft front fill, a rim from behind; the turntable's listening room (kit3d.js room()) with a
       panel in front that lays one soft band across the door's window; the floor's lamp pool falling off toward the edges;
    ② parts that meet: the body swept from its profile (rounded edges, the parting line round its middle), the door in its
       recess with its own rounded edges, the window cut through it and the clear pane inside, four screws; behind the window
       the well (dark, the head and the pinch roller down in it) and the tape itself: the C-60 of before (its shell, its screws,
       the paper label 0.12 mm proud of the face, its smoked window, the white nylon hubs with six teeth and the leader clamp,
       the packs of tape); the keys standing up through slots in the top, the jack, the knurled wheel through the side;
    ③ surfaces: the body's tan ABS (the reference's gradient, a little mottling, lighter worn edges, a satin coat), the door's
       print painted here (its rails, DULPERE, STEREO CASSETTE PLAYER DP-2, the window's dark frame as the reference has it), the
       top's print (the keys' names, PHONES); the tape's own pictures (assets/piece/cassette/*.webp, painted once offline:
       tools/cassette_maps) and its writing in ballpoint (tape.js's writing(), in Nanum Pen Script);
    ⑥ no stair-steps: the bakes at twice the size (or 4× MSAA), the live window and keys with 4× MSAA, the packs' rims real edges.

  What keeps it light on a phone (as deck3d.js):
    - nothing is made before the player is seen: three.js and kit3d.js are read, the pictures loaded and the light baked once
      the piece's frames have kept coming for 0.7 s with the player in view and the home screen not saying it is hidden;
    - the light is baked: A, everything still but the keys and the wheel (the floor, its pool, the shadows, the body, the door,
      the tape), and G, the tape's face up and the door's pane alone on a clear picture; again only for a new label, a new size
      or pixel ratio. While the tape moves only its window is drawn live, in a scissor round it: the slip sheet, the packs, the
      hubs and the well, then G over them; the keys and the wheel are drawn live in their own scissor along the top; the whole
      scene is drawn live only while the door or the tape moves (eject, a swap, a turn, a finger's lean: about a second);
    - a frame is drawn only when something drawn changes (a hub by half a degree, a pack by a fiftieth of a millimetre, a key, the
      wheel, the door): nothing while stopped or paused (the LED blinks by CSS in the page), at most 30 a second while it moves;
      at most 2 device pixels per CSS pixel (fewer, then the 2D player, when the phone cannot keep up);
    - nothing is drawn while the player is not seen, and after 30 s unseen everything it holds on the GPU is let go (the
      context too), on the launcher's next page as well (a timer of its own looks); seen again, it is made again;
    - when it gives up (no WebGL2, too slow, an error), the 2D player under it is the player again, and the app hears why once
      (d=tape).

  Coordinates: millimetres; the player stands on the floor (y up from it), its middle over the origin, its door toward the
  viewer (+z), x across. The tape inside keeps its own (x across, y up its face, z out of face A). The camera is tape.js's
  frame() for the box (kit3d fitCam).
*/
const G = window.__gy, L = G && G.lp, TP = window.__gyTape, box = document.getElementById('gyTape');
// (test: checks' handles — probe, bench, pose, off, lost — and noRender, slow, releaseMs, adaptEvery, which only a check uses)
const OPT = Object.assign({ adapt: true, fps: 30, slow: [55, 80], releaseMs: 30000 }, window.__GY_TAPE || {});
if (!OPT.test) { delete OPT.noRender; delete OPT.adaptEvery; OPT.slow = [55, 80]; OPT.releaseMs = 30000; }
/** How many pictures in a row of moving parts before the frame times are looked at (a check makes it shorter). */
const EVERY = OPT.adaptEvery > 0 ? Math.round(OPT.adaptEvery) : 60;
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
/**
 * The door's face: the reference's .cassette background (linear-gradient 145deg #e4d2b1 → #d8c4a1 55% → #c9b28e), a little
 * mottling and wear, its two darker rails, the window's dark frame (#695948, 1.6 mm), the print under the window, the screws'
 * wells. S px a millimetre; its colour picture.
 */
function doorPic(S) {
  const DR = LY.DOOR, w = Math.round(DR.w * S), h = Math.round(DR.h * S), [c, g] = K.canvas2d(w, h), r = K.seeded(4111);
  const a = 145 * D2R, dx = Math.sin(a), dy = -Math.cos(a), half = (Math.abs(w * dx) + Math.abs(h * dy)) / 2;
  const gr = g.createLinearGradient(w / 2 - dx * half, h / 2 - dy * half, w / 2 + dx * half, h / 2 + dy * half);
  gr.addColorStop(0, '#e4d2b1'); gr.addColorStop(0.55, '#d8c4a1'); gr.addColorStop(1, '#c9b28e');
  g.fillStyle = gr; g.fillRect(0, 0, w, h);
  for (let i = 0; i < 260; i++) { g.fillStyle = 'rgba(' + (r() < 0.5 ? '255,250,240' : '120,95,60') + ',' + (0.025 + r() * 0.04) + ')'; g.beginPath(); g.arc(r() * w, r() * h, (0.6 + r() * 4) * S, 0, 7); g.fill(); }
  const rail = y => { g.fillStyle = 'rgba(154,132,100,.55)'; g.beginPath(); g.roundRect(6 * S, y, w - 12 * S, 1.1 * S, 0.55 * S); g.fill(); g.fillStyle = 'rgba(255,248,232,.35)'; g.fillRect(6.4 * S, y + 1.1 * S, w - 12.8 * S, 0.25 * S); };
  rail(2.2 * S); rail(h - 3.3 * S);
  const wx = (DR.w - DR.win.w) / 2 * S, wy = (DR.h / 2 - (DR.win.cy - DR.cy) - DR.win.h / 2) * S;
  g.save(); g.shadowColor = 'rgba(40,28,16,.35)'; g.shadowBlur = 1.2 * S; g.shadowOffsetY = 0.3 * S;
  g.strokeStyle = '#695948'; g.lineWidth = 3.2 * S; g.beginPath(); g.roundRect(wx, wy, DR.win.w * S, DR.win.h * S, DR.win.r * S); g.stroke(); g.restore();
  g.fillStyle = '#bd6849'; g.font = '800 ' + (3.0 * S) + 'px ' + PRINT; g.textBaseline = 'alphabetic';
  spaced(g, 'DULPERE', 7.5 * S, h - 6.4 * S, 0.5 * S);
  g.fillStyle = '#6f5d4d'; g.font = '600 ' + (1.9 * S) + 'px ' + PRINT;
  const t2 = 'STEREO CASSETTE PLAYER', tw = [...t2].reduce((s, ch) => s + g.measureText(ch).width + 0.3 * S, -0.3 * S);
  g.font = '800 ' + (1.9 * S) + 'px ' + PRINT; const mw = g.measureText('DP-2').width;
  spaced(g, 'DP-2', w - 7.5 * S - mw, h - 6.4 * S, 0);
  g.font = '600 ' + (1.9 * S) + 'px ' + PRINT; spaced(g, t2, w - 7.5 * S - mw - 1.6 * S - tw, h - 6.4 * S, 0.3 * S);
  for (const [sx, sy] of [[-1, -1], [1, -1], [1, 1], [-1, 1]]) {
    const x = (DR.w / 2 + sx * (DR.w / 2 - 4.6)) * S, y = (DR.h / 2 + sy * (DR.h / 2 - 4.6)) * S, gg = g.createRadialGradient(x, y, 1.6 * S, x, y, 2.9 * S);
    gg.addColorStop(0, 'rgba(60,44,28,.75)'); gg.addColorStop(1, 'rgba(60,44,28,0)'); g.fillStyle = gg; g.beginPath(); g.arc(x, y, 2.9 * S, 0, 7); g.fill();
  }
  return K.tex(c, { aniso: 8 });
}
/** The top's print: the keys' slots (dark, a little soft), their names behind them, PHONES by the jack. On clear, S px a mm. */
function topPic(S, w, d) {
  const BD = LY.BODY, KY = LY.KEYS, [c, g] = K.canvas2d(Math.round(w * S), Math.round(d * S));
  const X = x => (x + w / 2) * S, Y = z => (d / 2 + z) * S;               // (the plane's back edge at the canvas's top)
  g.filter = 'blur(' + (0.35 * S).toFixed(1) + 'px)'; g.fillStyle = 'rgba(46,34,24,.82)';
  LY.keys.forEach((k, i) => { const [x0, x1] = LY.keyX(i); g.beginPath(); g.roundRect(X(x0 - 0.8), Y(KY.cz - KY.d / 2 - 0.8), (x1 - x0 + 1.6) * S, (KY.d + 1.6) * S, 2.2 * S); g.fill(); });
  g.filter = 'none';
  g.fillStyle = '#6f5d4d'; g.font = '600 ' + (1.9 * S) + 'px ' + PRINT; g.textBaseline = 'alphabetic';
  ['REW', 'PLAY / PAUSE', 'STOP / EJECT', 'FF'].forEach((t, i) => { const [x0, x1] = LY.keyX(i); spaced(g, t, X((x0 + x1) / 2), Y(KY.cz - KY.d / 2 - 2.6), 0.25 * S, 'center'); });
  spaced(g, 'PHONES', X(LY.JACK[0]), Y(LY.JACK[1] - 4.8), 0.25 * S, 'center');
  return K.tex(c, { aniso: 8 });
}

function build(T) {
  const { cRR, cCirc, cPoly, cRow, fil, wall, cap, planarXY, mergeC, latheZ, geoOf } = K;
  const LB = C.LABEL, LH = C.LHOLE, WIN = C.WIN;
  const WINC = cRR(WIN.x, WIN.y, WIN.w, WIN.h, WIN.r, 8), CAV = cRR(0, 0, 96, 58, 4, 8);   // (the inside: as big as the sheets, no edge of it under the window)
  const WELLS = C.WELLS, CWELL = C.CWELL, THRU = C.THRU, OPEN = C.OPEN;
  // (the parts by what each picture needs: the face up and its glass are G, the inside and the face down are drawn live under it)
  const parts = { floor: [], body: [], door: [], pane: [], well: [], shell: [], A: [], B: [], gA: [], gB: [], inner: [], keys: [], wheel: [] };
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

  /* ── the player: its body, the door with its window and pane, the well behind it, the keys, the jack and the wheel ── */
  const BD = LY.BODY, DR = LY.DOOR, KY = LY.KEYS, WH = LY.WHEEL, CA = LY.CASAT, TAU = Math.PI * 2;
  const player = new THREE.Group();
  const pmesh = (list, g, m, to, o = {}) => { const x = new THREE.Mesh(g, m); x.castShadow = o.cast !== false; x.receiveShadow = o.receive !== false; if (o.order != null) x.renderOrder = o.order; to.add(x); list.push(x); return x; };
  // the body's tan ABS: the reference's gradient (lighter up and to the left), a little mottling, its edges worn lighter
  M.body = patch(new THREE.MeshPhysicalMaterial({ color: 0xd8c4a1, roughness: 0.5, vertexColors: true, specularIntensity: 1.1, envMapIntensity: 1.2, clearcoat: 0.14, clearcoatRoughness: 0.42,
    normalMap: T.micro, normalScale: new THREE.Vector2(0.13, 0.13) }), 'gyT-body', sh => {
    OBJ_V(sh);
    sh.fragmentShader = sh.fragmentShader.replace('#include <common>', '#include <common>\nvarying vec3 vObj; varying vec3 vObjN;' + NOISE)
      .replace('#include <color_fragment>', `#include <color_fragment>
        float mott = vn(vObj.xy * 0.13 + vObj.z * 0.21) * 0.06 - 0.03;
        float lit = clamp(0.5 + vObj.y / ${BD.H.toFixed(1)} * 0.6 - vObj.x / ${(BD.W * 2).toFixed(1)} * 0.5, 0., 1.);
        diffuseColor.rgb *= (1. + mott) * mix(vec3(0.9, 0.87, 0.82), vec3(1.05, 1.04, 1.02), lit);
        float edge = 1. - max(max(abs(vObjN.x), abs(vObjN.y)), abs(vObjN.z));
        diffuseColor.rgb = mix(diffuseColor.rgb, diffuseColor.rgb * 1.07 + vec3(0.025, 0.02, 0.012), smoothstep(0.08, 0.3, edge) * (0.5 + 0.5 * vn(vObj.xy * 0.8)));`)
      .replace('#include <roughnessmap_fragment>', `#include <roughnessmap_fragment>
        roughnessFactor += (vn(vObj.xy * 1.7 + vObj.zx) - 0.5) * 0.08;`);
  });
  const body = new THREE.Group(); body.position.y = BD.H / 2; player.add(body);
  const OUTB = cRR(0, 0, BD.W, BD.H, BD.R, 10);
  const bprof = [...fil(-BD.T / 2, BD.BEV, 6, false), [-3.4, 0], [-3.1, 0.3], [-2.6, 0.3], [-2.3, 0], ...fil(BD.T / 2, BD.BEV, 6, true)];
  const dcy = DR.cy - BD.H / 2, HOLE = cRR(0, dcy, DR.w + 2 * DR.gap, DR.h + 2 * DR.gap, DR.r + DR.gap, 8), HOLEXY = HOLE.map(p => [p[0], p[1]]);
  pmesh(parts.body, mergeC([
    wall(OUTB, bprof, { ao: (k, z, x, y) => (y < -BD.H / 2 + 2 ? 0.6 : 1) * (z < -BD.T / 2 + 1.5 ? 0.85 : 1) }),
    cap(cRow(OUTB, BD.BEV), [HOLEXY], BD.T / 2),
    cap(cRow(OUTB, BD.BEV), [], -BD.T / 2, 0.8, true)]), M.body, body);
  // the side's slot round the wheel, dark
  pmesh(parts.body, new THREE.BoxGeometry(0.8, WH.r * 1.9, WH.t + 1.4).translate(BD.W / 2 - 0.3, WH.y - BD.H / 2, WH.z), new THREE.MeshStandardMaterial({ color: 0x2a221b, roughness: 0.8 }), body, { cast: false });
  // the well behind the door: dark, the head and the pinch roller down in it (seen when the door is open)
  M.well = new THREE.MeshStandardMaterial({ color: 0x40352b, roughness: 0.82, vertexColors: true });
  const backZ = CA[2] - Z - 1.6;
  pmesh(parts.well, mergeC([wall(HOLE, [[backZ, 0], [BD.T / 2, 0]], { hole: true, ao: (k, z) => 0.3 + 0.7 * Math.pow((z - backZ) / (BD.T / 2 - backZ), 2) }), cap(HOLEXY, [], backZ, 0.28)]), M.well, body, { cast: false });
  const mech = [new THREE.BoxGeometry(9, 5, 5).translate(0, CA[1] - H / 2 - 4 - BD.H / 2, CA[2] - 1)];
  pmesh(parts.well, mergeC(mech), M.metal, body, { cast: false });
  pmesh(parts.well, new THREE.CylinderGeometry(2.3, 2.3, 4.5, 24).translate(15, CA[1] - H / 2 - 3.6 - BD.H / 2, CA[2] - 1), new THREE.MeshStandardMaterial({ color: 0x1d1a18, roughness: 0.6 }), body, { cast: false });
  // the door: hinged along its bottom edge, its front painted (doorPic), its edges and the window's cut the body's plastic
  const doorG = new THREE.Group(); doorG.position.set(0, DR.cy - DR.h / 2, BD.T / 2 + 0.3); player.add(doorG);
  const doorIn = new THREE.Group(); doorIn.position.set(0, DR.h / 2, 0); doorG.add(doorIn);
  const DC = cRR(0, 0, DR.w, DR.h, DR.r, 8), wcy = DR.win.cy - DR.cy, WC = cRR(0, wcy, DR.win.w, DR.win.h, DR.win.r, 10), WCXY = WC.map(p => [p[0], p[1]]);
  const dFront = cap(cRow(DC, 0.7), [WCXY], 0); planarXY(dFront, -DR.w / 2, -DR.h / 2, DR.w, DR.h);
  M.door = new THREE.MeshPhysicalMaterial({ map: T.door, roughness: 0.46, specularIntensity: 1.1, envMapIntensity: 1.2, clearcoat: 0.16, clearcoatRoughness: 0.4, normalMap: T.micro, normalScale: new THREE.Vector2(0.11, 0.11), vertexColors: true });
  pmesh(parts.door, dFront, M.door, doorIn);
  pmesh(parts.door, mergeC([wall(DC, [[-DR.t, 0], ...fil(0, 0.7, 5, true)], { ao: (k, z) => z < -DR.t + 0.6 ? 0.7 : 1 }),
    wall(WC, [[-DR.t, 0], ...fil(0, 0.5, 4, true)], { hole: true, ao: (k, z) => 0.5 + 0.5 * (z + DR.t) / DR.t })]), M.body, doorIn);
  const dScrews = new THREE.InstancedMesh(head, M.screw, 4); dScrews.castShadow = true; dScrews.receiveShadow = true;
  { const mtx = new THREE.Matrix4(), q = new THREE.Quaternion(), e = new THREE.Euler();
    [[-1, -1], [1, -1], [1, 1], [-1, 1]].forEach(([sx, sy], i) => { e.set(0, 0, [0.35, 1.1, 0.2, 0.7][i]); q.setFromEuler(e); mtx.compose(new THREE.Vector3(sx * (DR.w / 2 - 4.6), sy * (DR.h / 2 - 4.6), -0.25), q, new THREE.Vector3(1.05, 1.05, 1.05)); dScrews.setMatrixAt(i, mtx); }); }
  doorIn.add(dScrews); parts.door.push(dScrews);
  // the pane: a light warm smoke and a reflection layer over it (light added only: G keeps it see-through)
  const paneG = cap(WCXY, [], -DR.t + 0.5); planarXY(paneG, -DR.win.w / 2, wcy - DR.win.h / 2, DR.win.w, DR.win.h);
  M.ptint = new THREE.MeshBasicMaterial({ color: 0x3a342e, transparent: true, opacity: 0.06, depthWrite: false });
  M.prefl = new THREE.MeshPhysicalMaterial({ color: 0x000000, roughness: 0.05, metalness: 0, transparent: true, depthWrite: false,
    blending: THREE.CustomBlending, blendSrc: THREE.OneFactor, blendDst: THREE.OneFactor, blendSrcAlpha: THREE.ZeroFactor, blendDstAlpha: THREE.OneFactor,
    emissive: new THREE.Color(0.3, 0.285, 0.26), emissiveMap: T.sheen, envMapIntensity: 1.1, specularIntensity: 1 });
  pmesh(parts.pane, paneG, M.ptint, doorIn, { cast: false, receive: false, order: 5 });
  pmesh(parts.pane, paneG.clone().translate(0, 0, 0.03), M.prefl, doorIn, { cast: false, receive: false, order: 6 });
  // the tape: held in the door's carrier (swung with it), at its place behind the window
  const carrier = new THREE.Group(); carrier.position.copy(doorG.position); player.add(carrier); carrier.add(cas);
  const casRest = new THREE.Vector3(CA[0], CA[1] - doorG.position.y, CA[2] - doorG.position.z); cas.position.copy(casRest);
  // the top: its print (the keys' slots and names, PHONES), the jack
  const tw = BD.W - 2 * BD.R - 1, td = BD.T - 2 * BD.BEV - 0.4;
  const topDec = new THREE.Mesh(new THREE.PlaneGeometry(tw, td).rotateX(-Math.PI / 2), new THREE.MeshStandardMaterial({ map: T.top, transparent: true, depthWrite: false, roughness: 0.6, polygonOffset: true, polygonOffsetFactor: -2 }));
  topDec.position.y = BD.H + 0.02; topDec.receiveShadow = true; topDec.renderOrder = 1; player.add(topDec); parts.body.push(topDec);
  M.chrome = new THREE.MeshPhysicalMaterial({ color: 0xe3ddd2, metalness: 1, roughness: 0.2, envMapIntensity: 1.6 });
  const jackG = latheZ([[1.95, -2.5], [1.95, 0.2], [2.25, 0.55], [3.2, 0.6], [3.5, 0.3], [3.55, 0]], 40, 3.6).rotateX(-Math.PI / 2);
  pmesh(parts.body, jackG, M.chrome, player).position.set(LY.JACK[0], BD.H, LY.JACK[1]);
  pmesh(parts.body, new THREE.CircleGeometry(2.0, 28).rotateX(-Math.PI / 2), new THREE.MeshBasicMaterial({ color: 0x0d0a08 }), player, { cast: false }).position.set(LY.JACK[0], BD.H - 0.6, LY.JACK[1]);
  // the keys: cream, ▶ terracotta, their signs on their tops (the offline atlas), standing up through their slots
  const keyMat = (map, color) => new THREE.MeshPhysicalMaterial({ map, color, normalMap: T.keysNor, normalScale: new THREE.Vector2(0.9, 0.9), roughness: 0.45, specularIntensity: 0.9,
    clearcoat: 0.25, clearcoatRoughness: 0.32, vertexColors: true });
  const kM = keyMat(T.keysCream), pM = keyMat(T.keysTerra);
  const CELLS = 6, cw = 1 / CELLS;
  const keyGeo = (w, cell) => {
    const o = cRR(0, 0, w, KY.d, 1.7, 6);
    const wl = wall(o, [[-2.6, 0], [KY.up - 1.0, 0], ...fil(KY.up, 1.0, 5, true)], { ao: (k, z) => 0.45 + 0.55 * Math.min(1, Math.max(0, z) / KY.up) });
    const tp = cap(cRow(o, 1.0), [], KY.up); planarXY(tp, -w / 2, -KY.d / 2, w, KY.d);
    { const uv = tp.attributes.uv, ar = KY.d / w; for (let i = 0; i < uv.count; i++) uv.setXY(i, cell * cw + (uv.getX(i) * 0.86 + 0.07) * cw, 0.5 + (uv.getY(i) - 0.5) * ar * 0.86); }
    { const uv = wl.attributes.uv; for (let i = 0; i < uv.count; i++) uv.setXY(i, 5.5 * cw, 0.5); }
    return mergeC([wl, tp]).rotateX(-Math.PI / 2);
  };
  const keyCells = { rew: 0, play: 1, stop: 3, ff: 4 };
  const keysG = new THREE.Group(); keysG.position.set(0, BD.H, KY.cz); player.add(keysG);
  let playW = 0;
  const keys = LY.keys.map((k, i) => {
    const [x0, x1] = LY.keyX(i), w = x1 - x0; if (k === 'play') playW = w;
    const m = pmesh(parts.keys, keyGeo(w, keyCells[k]), k === 'play' ? pM : kM, keysG);
    m.position.x = (x0 + x1) / 2; m.userData.k = k; return m;
  });
  const playGeo = keys[1].geometry, pauseGeo = keyGeo(playW, 2);
  // the volume wheel: knurled, through its slot in the right side
  const ws = new THREE.Shape(), NK = 64;
  for (let i = 0; i < NK; i++) for (const [f, rr] of [[0.08, WH.r], [0.42, WH.r], [0.58, WH.r - 0.42], [0.92, WH.r - 0.42]]) {
    const a = (i + f) / NK * TAU, x = rr * Math.cos(a), y = rr * Math.sin(a); if (i === 0 && f === 0.08) ws.moveTo(x, y); else ws.lineTo(x, y);
  }
  ws.closePath();
  const wg = new THREE.ExtrudeGeometry(ws, { depth: WH.t - 0.5, bevelEnabled: true, bevelThickness: 0.25, bevelSize: 0.2, bevelSegments: 2, curveSegments: 2 }); wg.translate(0, 0, -(WH.t - 0.5) / 2);
  M.wheel = new THREE.MeshPhysicalMaterial({ color: 0xb39a74, roughness: 0.48, specularIntensity: 1, clearcoat: 0.1, clearcoatRoughness: 0.5 });
  const wheel = pmesh(parts.wheel, wg, M.wheel, player); wheel.position.set(WH.x, WH.y, WH.z);

  /* ── the floor: warm, matt, the lamp's pool on it falling off to the box's edges; the player's soft contact shadow ── */
  M.floor = patch(new THREE.MeshStandardMaterial({ color: 0xf0e2c8, roughness: 0.95 }), 'gyT-floor', s2 => {
    s2.uniforms.uPool = { value: new THREE.Vector4(-10, 20, 300, 220) };
    s2.vertexShader = s2.vertexShader.replace('#include <common>', '#include <common>\nvarying vec3 vWorld;').replace('#include <worldpos_vertex>', '#include <worldpos_vertex>\nvWorld = (modelMatrix * vec4(transformed, 1.0)).xyz;');
    s2.fragmentShader = s2.fragmentShader.replace('#include <common>', '#include <common>\nuniform vec4 uPool; varying vec3 vWorld;')
      .replace('#include <opaque_fragment>', 'vec2 pd = (vWorld.xz - uPool.xy) / uPool.zw; outgoingLight = outgoingLight * mix(0.8, 1.05, exp(-dot(pd, pd))) + diffuseColor.rgb * 0.2;\n#include <opaque_fragment>');
  });
  const floor = new THREE.Mesh(new THREE.PlaneGeometry(4000, 4000), M.floor); floor.rotation.x = -Math.PI / 2; floor.receiveShadow = true; parts.floor.push(floor);
  const contactM = new THREE.MeshBasicMaterial({ color: 0x2a1a0c, alphaMap: T.contact, transparent: true, depthWrite: false, opacity: 0.75 });
  const contact = new THREE.Mesh(new THREE.PlaneGeometry(BD.W + 32, BD.T + 32), contactM); contact.rotation.x = -Math.PI / 2; contact.position.y = 0.05; contact.renderOrder = 1; parts.floor.push(contact);

  /* ── light: one warm key from up and to the left, a soft front fill, a rim from behind ── */
  const key = new THREE.SpotLight(0xfff5ea, 1, 0, 40 * D2R, 0.85, 2);
  key.castShadow = true; key.shadow.mapSize.set(2048, 2048); key.shadow.camera.near = 150; key.shadow.camera.far = 1400; key.shadow.bias = -0.00012; key.shadow.normalBias = 0.02; key.shadow.radius = 4; key.shadow.blurSamples = 12;
  key.shadow.focus = 0.5;
  const fill = new THREE.SpotLight(0xf6f4f0, 1, 0, 0.3, 1.0, 2), rim = new THREE.SpotLight(0xffe6c8, 1, 0, 0.2, 1.0, 2);
  return { M, parts, player, body, doorG, carrier, casRest, cas, inner, packs, sheets, hubs, smears, keys, keysG, playGeo, pauseGeo, wheel, contact, contactM, floor, key, fill, rim, screws };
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
  const BD = LY.BODY, KY = LY.KEYS, WH = LY.WHEEL, CA = LY.CASAT;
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
    const [shellCol, shellRgh, shellNor, labelNor, screwCol, screwRgh, screwNor, marks, keysCream, keysTerra, keysNor, micro, packCol, packRgh, sheen, labelBase] = await Promise.all([
      load(P('shell-col')), load(P('shell-rgh'), false), load(P('shell-nor'), false), load(P('label-nor'), false), load(P('screw-col')), load(P('screw-rgh'), false), load(P('screw-nor'), false),
      load(P('window')), load(P('keys-cream')), load(P('keys-terra')), load(P('keys-nor'), false), load(P('micro-nor'), false, { wrap: true, repeat: [6, 4] }),
      load(P('pack-col'), true, { aniso: 16 }), load(P('pack-rgh'), false, { aniso: 16 }), load(P('sheen')),
      new THREE.ImageLoader().loadAsync(P('label-col'))]);
    await fonts;
    mark('pictures');
    if (stopped) return;
    let lab = TP.label(), labC = labelCanvases(labelBase, lab, null);
    const T = { shellCol, shellRgh, shellNor, labelNor, screwCol, screwRgh, screwNor, marks, keysCream, keysTerra, keysNor, micro, packCol, packRgh, sheen,
      label: K.tex(labC[0], { aniso: 8 }), labelRgh: K.tex(labC[1], { srgb: false }), contact: contactPic(BD.W, BD.T, 16, 4, 5, 2.6, 1),
      door: doorPic(9), top: topPic(10, BD.W - 2 * BD.R - 1, BD.T - 2 * BD.BEV - 0.4) };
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
    const rect = { win: [0, 0, 1, 1], keys: [0, 0, 1, 1], wheel: [0, 0, 1, 1] };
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
      B.key.position.set(-300, 430, 330); B.key.target.position.set(0, 30, 0); B.key.intensity = 2.5 * B.key.position.distanceToSquared(B.key.target.position);
      B.fill.position.set(260, 140, 600); B.fill.target.position.set(0, 40, 0); B.fill.intensity = 2.5 * 0.32 * B.fill.position.distanceToSquared(B.fill.target.position);
      B.rim.position.set(-240, 300, -460); B.rim.target.position.set(0, 60, 0); B.rim.intensity = 2.5 * 0.35 * B.rim.position.distanceToSquared(B.rim.target.position);
      for (const l of [B.key, B.fill, B.rim]) l.target.updateMatrixWorld();
      R.shadowMap.needsUpdate = true;
    }
    function size() {
      const r = box.getBoundingClientRect(); cssW = Math.max(1, Math.round(r.width)); cssH = Math.max(1, Math.round(r.height));
      R.setPixelRatio(pr); R.setSize(cssW, cssH, false);
      R.getDrawingBufferSize(ss); stats.pr = pr; stats.w = ss.x; stats.h = ss.y;
      fr = TP.frame(cssW, cssH);
      K.fitCam(camera, fr, cssW, cssH, new THREE.Vector3(0, BD.H / 2, 0));
      lights();
      // the tape's window (with its packs as far as they reach) through the door's pane; the keys, the jack and the wheel along the top
      const w = C.WIN;
      rect.win = scissorOf(box3([CA[0] + w.x - w.w / 2 - 3, CA[0] + w.x + w.w / 2 + 3], [CA[1] + w.y - w.h / 2 - 3, CA[1] + w.y + w.h / 2 + 3], [CA[2] - Z, CA[2] + Z, BD.T / 2 + 0.4]));
      // (each clear of the door: the keys above its top edge, the wheel only where it stands out of the side)
      const [k0] = LY.keyX(0), [, k3] = LY.keyX(3);
      rect.keys = scissorOf(box3([k0 - 2, k3 + 2], [BD.H + KY.up + 0.6, BD.H - 3], [-BD.T / 2, BD.T / 2]));
      rect.wheel = scissorOf(box3([BD.W / 2 - 0.6, WH.x + WH.r + 0.5], [WH.y - WH.r - 0.5, WH.y + WH.r + 0.5], [WH.z - WH.t / 2 - 0.5, WH.z + WH.t / 2 + 0.5]));
      const share = r => +(r[2] * r[3] / (cssW * cssH)).toFixed(3);
      stats.scissor = { win: share(rect.win), keys: share(rect.keys), wheel: share(rect.wheel) };
    }
    const mk = () => new THREE.WebGLRenderTarget(ss.x, ss.y, { type: THREE.HalfFloatType, depthBuffer: false });
    /** A scene into a target: at twice the size and averaged down when that is not too many pixels, else with 4× MSAA. */
    function bakeInto(scene, rt, clear) {
      const k = ss.x * ss.y * 4 <= 4.5e6 ? 2 : 1;
      const tmp = new THREE.WebGLRenderTarget(ss.x * k, ss.y * k, { type: THREE.HalfFloatType, samples: k > 1 ? 0 : 4 });
      R.setScissorTest(false);
      R.setClearColor(clear[0], clear[1]); R.setRenderTarget(tmp); R.clear(); R.render(scene, camera);
      downM.uniforms.map.value = tmp.texture; R.setRenderTarget(rt); R.clear(); R.render(downS, camera);
      R.setRenderTarget(null); tmp.dispose(); R.setClearColor(0xd9c6a4, 1);
    }
    const ALL = { floor: 1, body: 1, door: 1, pane: 1, well: 1, shell: 1, A: 1, B: 1, gA: 1, gB: 1, inner: 1, keys: 1, wheel: 1 };
    const STILL = Object.assign({}, ALL, { keys: 0, wheel: 0 });
    /** Which parts a picture draws: o's keys, with top/bottom the tape's face out and the face in (and their glass). */
    const show = (o) => {
      const up = restFace === 'B' ? 'B' : 'A', down = up === 'A' ? 'B' : 'A', want = Object.assign({}, o);
      if (o.top) { want[up] = 1; want['g' + up] = 1; } if (o.bottom) { want[down] = 1; want['g' + down] = 1; }
      for (const [k, list] of Object.entries(B.parts)) for (const m of list) m.visible = !!want[k];
    };
    /** The lamp's shadow map drawn again (2048) with everything shown (the keys' and the wheel's shadows too). */
    function refreshShadow() {
      if (!tiny) tiny = new THREE.WebGLRenderTarget(1, 1);
      shadowSize(2048); show(ALL); R.shadowMap.needsUpdate = true;
      R.setRenderTarget(tiny); R.render(S, camera); R.setRenderTarget(null);
    }
    /** A: everything still but the keys and the wheel (drawn live over it), with the lamp's 2048 shadow map of everything. */
    function bakeA() {
      const t = performance.now();
      if (!rtA || rtA.width !== ss.x || rtA.height !== ss.y) { if (rtA) rtA.dispose(); rtA = mk(); }
      poseRest(); refreshShadow(); show(STILL);
      bakeInto(S, rtA, [0xd9c6a4, 1]);
      api.bakes++; stats.prep.bakeA = Math.round(performance.now() - t);
      bakeG();
    }
    /** G: the tape's face out and the door's pane, alone on a clear picture (laid over the live reels). */
    function bakeG() {
      const t = performance.now();
      if (!rtG || rtG.width !== ss.x || rtG.height !== ss.y) { if (rtG) rtG.dispose(); rtG = mk(); }
      if (!rtW || rtW.width !== ss.x || rtW.height !== ss.y) { if (rtW) rtW.dispose(); rtW = new THREE.WebGLRenderTarget(ss.x, ss.y, { type: THREE.HalfFloatType, depthBuffer: true, samples: 4 }); }
      poseRest(); show({ top: 1, pane: 1 });
      bakeInto(S, rtG, [0x000000, 0]);
      show(ALL);
      gValid = true; labKey = lab.key; api.bakes++; stats.prep.bakeG = Math.round(performance.now() - t);
    }
    function shadowSize(n) {
      const sh = B.key.shadow; if (sh.mapSize.x === n) return;
      sh.mapSize.set(n, n); if (sh.map) { sh.map.dispose(); sh.map = null; } R.shadowMap.needsUpdate = true;
    }

    /* the pose: the door and the tape (tape.js's numbers), the reels, the keys, the wheel */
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
      const travel = Object.assign({}, st.travel, h.travel || {}), sign = h.sign || st.sign, vol = h.vol != null ? h.vol : st.vol;
      const moving = !!(p.x || p.z || p.lift || p.rot || p.door || p.tip || p.tiltX || p.tiltZ || (p.o != null && p.o < 1));
      const tug = st.tug < 0.14 ? Math.sin(st.tug / 0.14 * Math.PI) * 4 * st.dir * -1 : 0;     // (the leader's tug: the hubs jerk back a little)
      const q = (v, k) => Math.round(v / k);
      const spin = h.spin != null ? h.spin : (st.mode === 'play' ? 1 : (st.mode === 'rew' || st.mode === 'ff' || st.mode === 'search') ? st.v : 0);
      const s = { st, p, face, inFlip, pk, spin, angL: angL + tug, angR: angR + tug, stepL, stepR, travel, sign, vol, moving, lab: TP.label() };
      s.key = [q(s.angL, 0.5), q(s.angR, 0.5), q(pk.sup, 0.02), q(pk.take, 0.02), LY.keys.map(k => q(travel[k], 0.01)).join('.'), sign, face, +inFlip, q(vol * 270, 0.5),
        q(p.x, 0.05), q(p.z || 0, 0.05), q(p.lift, 0.05), q(p.rot, 0.05), q(p.door, 0.02), q(p.tip, 0.02), q(p.tiltX, 0.01), q(p.tiltZ, 0.01), q(p.o == null ? 1 : p.o, 0.01),
        q(Math.abs(stepL), 1), q(Math.abs(stepR), 1), s.lab.key].join();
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
      const pg = s.sign === 'pause' ? B.pauseGeo : B.playGeo; if (B.keys[1].geometry !== pg) B.keys[1].geometry = pg;
      B.wheel.rotation.z = -s.vol * 270 * D2R;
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
    /** One picture: A, the window live over it, the keys and the wheel live along the top; or all of it live while the door or the tape moves. */
    function render(s) {
      R.setRenderTarget(null); R.setScissorTest(false);
      if (s.moving) {
        shadowSize(1024); R.shadowMap.needsUpdate = true;
        show(ALL);
        R.clear(); if (!OPT.noRender) R.render(S, camera);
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
        show({ inner: 1, bottom: 1, well: 1 }); R.render(S, camera);
        if (gValid) { oM.uniforms.map.value = rtG.texture; R.render(gS, camera); }
        R.setRenderTarget(null); R.setScissor(wx, wy, ww, wh);
        bgM.uniforms.map.value = rtW.texture; R.render(bgS, camera);
      }
      stats.passes.window = (stats.passes.window || 0) + 1;
      // the keys, then the wheel (the body with each, for what it hides of them)
      R.setScissorTest(true);
      for (const [r, part] of [[rect.keys, 'keys'], [rect.wheel, 'wheel']]) {
        R.setScissor(r[0], r[1], r[2], r[3]); R.clearDepth();
        show({ body: 1, [part]: 1 });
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
        if (s.face !== restBaked || !gValid || labKey !== lab.key) { restFace = s.face; bakeA(); restBaked = restFace; }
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
    cv.addEventListener('webglcontextlost', e => { if (stopped) return; e.preventDefault(); lost = true; box.classList.remove('gy3d'); stats.css = 'context lost'; }, false);
    cv.addEventListener('webglcontextrestored', () => {
      if (stopped) return;
      lost = false; rtA = rtG = null;
      try { S.environment = own.env = K.room(R, ROOM); size(); bakeA(); dirty = true; draw(sample(performance.now()), performance.now()); box.classList.add('gy3d'); stats.css = null; }
      catch (e) { off('restore failed'); }
    }, false);

    /* the first picture, then the 3D player in place of the 2D one */
    draw(sample(performance.now()), performance.now());
    mark('first');
    box.classList.add('gy3d');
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
      share: stats.scissor, fr: fr && { d: fr.d, off: fr.off, offX: fr.offX } });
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
