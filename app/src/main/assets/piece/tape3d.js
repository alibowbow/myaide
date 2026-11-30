/*
  들퍼레's cassette in three.js (준: "이런식으로 3d로 만들고 효과음도 넣고. 퀄리티는 이것보다 훨씬 높이자"), drawn over tape.js's flat
  picture in the same box, from its table (window.__gyTape.LAY, frame()) and its state (__gyTape.state()): a C-60 alone on a
  walnut desk under one warm lamp, seen straight from in front and 58° above with a long lens (fov 22°), the reference page's
  controls under it on the same desk with a short bar of four 3D piano keys.

  What is drawn (look3d of the design, in engine/story/engine3d/GRAPHICS.md's order):
    ① light: one warm key lamp up and to the left (#ffd9a8, soft PCF shadows), a narrow rim from behind on the right that parts
       the far edge from the dark desk, a soft front fill for the tape in the openings and the keys; the turntable's listening
       room (kit3d.js room()) with a narrow tall strip light just off the mirror angle (one crisp band across the window, a soft
       sheen on the plastic); the desk's lamp pool falling off to near black at the box's edges; the desk beyond the cassette
       out of focus (its pictures read at a coarser level the farther they are from it); the turntable's softened Neutral;
    ② parts that meet: the shell swept from its profile (rounded 0.85 mm edges, the V-groove where its halves meet, a raised
       plateau round the head openings, capstan and pin holes right through), five zinc Phillips screws in their wells, the paper
       label 0.12 mm proud of the face with its hole round the window, the smoked window with its printed minute scale, under it
       the white nylon hubs (six teeth, the leader clamp) and the oxide-brown packs on the slip sheet, the five openings along the
       near edge with the tape across them, the felt pad on its bronze leaf spring behind the shield;
    ③ surfaces: the shell's yellowed ABS (assets/piece/cassette/*.webp, painted once offline: tools/cassette_maps), worn lighter
       at the corners, grime in the parting line and the wells, the moulded micro-texture in its sheen; the label's foxed paper
       with SUMMER MEMORIES, its stripes and small print, the title, face and date in blue-black ballpoint (painted here over its
       picture, in Nanum Pen Script: tape.js's writing()); the packs' wound edges with a radial sheen; the glass's reflection
       layer (a light band, dust, hairlines) over a multiply tint;
    ④ nothing repeats; ⑥ no stair-steps: the bakes at twice the size (or 4× MSAA), mipmaps, anisotropic filtering.

  What keeps it light on a phone (as deck3d.js):
    - nothing is made before the cassette is seen: three.js and kit3d.js are read, the pictures loaded and the light baked once
      the piece's frames have kept coming for 0.7 s with the cassette in view and the home screen not saying it is hidden;
    - the light is baked: A, everything still (the desk, its pool and blur, the shadows, the cassette, the key bar at rest), and
      G, the shell and the label round the window alone on a clear picture; again only for a new label, a new size or pixel ratio.
      While the tape moves only the window is drawn live, in a scissor round it (about 9 % of the canvas): the slip sheet, the
      packs, the hubs, the glass, then G over them (about 8 draws, no shadow pass); a key going down is drawn live in the key
      bar's scissor; the whole scene is drawn live only while the cassette itself moves (let go, turned over, swapped, a
      finger's lean: at most 1.2 s, its shadow map 1024);
    - a frame is drawn only when something drawn changes (a hub by half a degree, a pack by a fiftieth of a millimetre, a key, the
      cassette): nothing while stopped or paused (the LED blinks by CSS in the page), at most 30 a second while the tape moves;
      at most 2 device pixels per CSS pixel (fewer, then the 2D deck, when the phone cannot keep up);
    - nothing is drawn while the cassette is not seen, and after 30 s unseen everything it holds on the GPU is let go (the
      context too), on the launcher's next page as well (a timer of its own looks); seen again, it is made again;
    - when it gives up (no WebGL2, too slow, an error), the 2D deck under it is the deck again, and the app hears why once (d=tape).

  Coordinates: millimetres; the cassette lies on the desk (y = 0 … 12) with its face A up, its middle over the origin, its open
  edge toward the viewer (+z); x across. The camera is tape.js's frame() for the box (kit3d fitCam).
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

/* ───────────────────────────── the cassette, in mm ───────────────────────────── */

const C = TP ? TP.CAS : null;
const W = 100.4, H = 63.8, Z = 6, RC = 3.4, BEV = 0.85;
const HUBX = [-21.3, 21.3], HUBY = 2.5, HUB_R = 10.9, TAPE = 3.81, RING = 25.8;
const PLAT = 0.45, OZ = 4.1, ODEEP = 3.6;
const SHELL = 0xd8c5a1;
const HAND = '"Nanum Pen Script","Gamja Flower","Segoe Print","Bradley Hand",cursive,"Noto Sans KR",sans-serif', INK = '#23348a';
// the key bar (mm): four keys 14.4 wide, 8.9 deep on top, 3 mm proud of the bar; their gaps as the page's (6 px of 52)
const KEY = { w: 14.4, d: 8.9, h: 8.3, gap: 14.4 * 6 / 52, travel: 2.4 }, BAR = { w: 4 * 14.4 + 3 * 14.4 * 6 / 52 + 7, d: 13.8, h: 5.5 };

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

function build(T) {
  const { cRR, cCirc, cPoly, cRow, fil, wall, cap, planarXY, mergeC, latheZ, geoOf } = K;
  const LB = C.LABEL, LH = C.LHOLE, WIN = C.WIN;
  const WINC = cRR(WIN.x, WIN.y, WIN.w, WIN.h, WIN.r, 8), CAV = cRR(0, 0, 96, 58, 4, 8);   // (the inside: as big as the sheets, no edge of it under the window)
  const WELLS = C.WELLS, CWELL = C.CWELL, THRU = C.THRU, OPEN = C.OPEN;
  // (the parts by what each picture needs: the face up and its glass are G, the inside and the face down are drawn live under it)
  const parts = { desk: [], shell: [], A: [], B: [], gA: [], gB: [], inner: [], bar: [], keys: [] };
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
  M.hub = new THREE.MeshPhysicalMaterial({ color: 0xfbf7ef, emissive: 0x16140f, roughness: 0.48, specularIntensity: 0.7, sheen: 0.3, sheenColor: new THREE.Color(0xffffff), sheenRoughness: 0.6, vertexColors: true });
  const packM = () => patch(new THREE.MeshPhysicalMaterial({ map: T.packCol, roughnessMap: T.packRgh, roughness: 1, anisotropy: 0.7, specularIntensity: 0.85, envMapIntensity: 1.4 }), 'gyT-pack', sh => {
    sh.uniforms.uR = { value: 18 }; OBJ_V(sh);
    sh.fragmentShader = sh.fragmentShader.replace('#include <common>', '#include <common>\nvarying vec3 vObj; varying vec3 vObjN; uniform float uR;')
      .replace('#include <clipping_planes_fragment>', '#include <clipping_planes_fragment>\nfloat pr = length(vObj.xy); if (pr > uR) discard;')
      .replace('#include <color_fragment>', '#include <color_fragment>\ndiffuseColor.rgb *= 1. - smoothstep(uR - 0.6, uR, pr) * 0.3;');
  });
  M.pack = [packM(), packM()];
  M.packSide = new THREE.MeshPhysicalMaterial({ color: 0x4b2f1e, roughness: 0.3, specularIntensity: 0.9 });
  M.sheet = patch(new THREE.MeshPhysicalMaterial({ color: 0xcfcac0, roughness: 0.36, metalness: 0.35, specularIntensity: 0.7, envMapIntensity: 1.2 }), 'gyT-sheet', sh => {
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

  /* ── assemble: cassette → its lean about the near edge → its body → inner (lying flat: its z the world's up) ── */
  const cas = new THREE.Group(), leanG = new THREE.Group(), body = new THREE.Group(), inner = new THREE.Group();
  cas.add(leanG); leanG.add(body); body.add(inner);
  leanG.position.set(0, 0, H / 2); body.position.set(0, Z, -H / 2); inner.rotation.x = -Math.PI / 2;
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

  /* ── the desk: walnut under lacquer, the lamp's pool, out of focus away from the cassette ── */
  const deskM = patch(new THREE.MeshPhysicalMaterial({ map: T.wc, normalMap: T.wn, roughnessMap: T.wr, roughness: 0.9, normalScale: new THREE.Vector2(0.6, 0.6), color: 0xb99c80,
    clearcoat: 0.6, clearcoatRoughness: 0.3, specularIntensity: 0.5, envMapIntensity: 0.12 }), 'gyT-desk', s2 => {
    s2.uniforms.uFocus = { value: 300 }; s2.uniforms.uRange = { value: 40 }; s2.uniforms.uPool = { value: new THREE.Vector4(-6, 16, 124, 98) };
    s2.vertexShader = s2.vertexShader.replace('#include <common>', '#include <common>\nvarying vec3 vWorld;').replace('#include <worldpos_vertex>', '#include <worldpos_vertex>\nvWorld = (modelMatrix * vec4(transformed, 1.0)).xyz;');
    s2.fragmentShader = s2.fragmentShader.replace('#include <common>', '#include <common>\nuniform float uFocus, uRange; uniform vec4 uPool; varying vec3 vWorld;')
      .replace('#include <opaque_fragment>', 'vec2 pd = (vWorld.xz - uPool.xy) / uPool.zw; outgoingLight *= mix(0.03, 1.0, exp(-dot(pd, pd)));\n#include <opaque_fragment>')
      .replace('#include <clipping_planes_fragment>', '#include <clipping_planes_fragment>\nfloat dof = clamp((abs(length(vViewPosition) - uFocus) - 8.) / uRange, 0., 1.) * 4.2;')
      .replace('#include <map_fragment>', must(THREE.ShaderChunk.map_fragment, 'texture2D( map, vMapUv )', 'texture2D( map, vMapUv, dof )'))
      .replace('#include <normal_fragment_maps>', must(THREE.ShaderChunk.normal_fragment_maps, 'texture2D( normalMap, vNormalMapUv )', 'texture2D( normalMap, vNormalMapUv, dof )'))
      .replace('#include <roughnessmap_fragment>', must(THREE.ShaderChunk.roughnessmap_fragment, 'texture2D( roughnessMap, vRoughnessMapUv )', 'texture2D( roughnessMap, vRoughnessMapUv, dof )'));
  });
  const desk = own(parts.desk, new THREE.Mesh(new THREE.PlaneGeometry(1600, 1600), deskM)); desk.rotation.x = -Math.PI / 2; desk.receiveShadow = true;
  const contactM = new THREE.MeshBasicMaterial({ color: 0x000000, alphaMap: T.contact, transparent: true, depthWrite: false, opacity: 0.9 });
  const contact = own(parts.desk, new THREE.Mesh(new THREE.PlaneGeometry(W + 28, H + 28), contactM)); contact.rotation.x = -Math.PI / 2; contact.position.y = 0.05; contact.renderOrder = 1;

  /* ── the key bar: tan, satin, no print; four keys standing up through its slot ── */
  const bar = new THREE.Group();
  const barOut = cRR(0, 0, BAR.w, BAR.d, 3.0, 8), slotC = cRR(0, 0, BAR.w - 5.4, KEY.d + 1.3, 1.1, 6);
  const barM = new THREE.MeshPhysicalMaterial({ color: 0xa9875f, roughness: 0.46, vertexColors: true, specularIntensity: 0.8, clearcoat: 0.15, clearcoatRoughness: 0.4, normalMap: T.micro, normalScale: new THREE.Vector2(0.1, 0.1) });
  const barParts = [
    wall(barOut, [[0, 0], ...fil(BAR.h, 1.3, 6, true)], { ao: (k, z) => z < 1 ? 0.72 : 1 }),
    cap(cRow(barOut, 1.3), [cRow(slotC, 0.3, true)], BAR.h),
    wall(slotC, [[1.6, 0], ...fil(BAR.h, 0.3, 3, true)], { hole: true, ao: (k, z) => 0.2 + 0.8 * Math.pow((z - 1.6) / (BAR.h - 1.6), 2) }),
    cap(slotC.map(p => [p[0], p[1]]), [], 1.6, 0.12)];
  const barMesh = own(parts.bar, new THREE.Mesh(mergeC(barParts), barM)); barMesh.castShadow = true; barMesh.receiveShadow = true; bar.add(barMesh);
  const keyMat = (map, color) => new THREE.MeshPhysicalMaterial({ map, color, normalMap: T.keysNor, normalScale: new THREE.Vector2(0.9, 0.9), roughness: 0.45, specularIntensity: 0.9,
    clearcoat: 0.25, clearcoatRoughness: 0.32, vertexColors: true });
  const kM = keyMat(T.keysCream), pM = keyMat(T.keysTerra);
  const CELLS = 6, cw = 1 / CELLS;
  const keyGeo = cell => {
    const o = cRR(0, 0, KEY.w, KEY.d, 1.5, 6);
    const wl = wall(o, [[0, 0], [KEY.h - 0.9, 0], ...fil(KEY.h, 0.9, 5, true)], { ao: (k, z) => 0.55 + 0.45 * Math.min(1, z / KEY.h) });
    const tp = cap(cRow(o, 0.9), [], KEY.h); planarXY(tp, -KEY.w / 2, -KEY.d / 2, KEY.w, KEY.d);
    { const uv = tp.attributes.uv, ar = KEY.d / KEY.w; for (let i = 0; i < uv.count; i++) uv.setXY(i, cell * cw + (uv.getX(i) * 0.86 + 0.07) * cw, 0.5 + (uv.getY(i) - 0.5) * ar * 0.86); }
    { const uv = wl.attributes.uv; for (let i = 0; i < uv.count; i++) uv.setXY(i, 5.5 * cw, 0.5); }
    return mergeC([wl, tp]);
  };
  const keyCells = { rew: 0, play: 1, stop: 3, ff: 4 }, pauseGeo = keyGeo(2);
  const pitch = KEY.w + KEY.gap;
  const keys = TP.LAY.keys.map((k, i) => {
    const m = own(parts.bar, new THREE.Mesh(keyGeo(keyCells[k]), k === 'play' ? pM : kM));
    m.position.set((i - 1.5) * pitch, 0, BAR.h + 3.0 - KEY.h); m.castShadow = true; m.receiveShadow = true; m.userData.k = k; m.userData.z0 = m.position.z; bar.add(m); return m;
  });
  const playGeo = keys[1].geometry;
  bar.rotation.x = -Math.PI / 2;
  const barShadowM = new THREE.MeshBasicMaterial({ color: 0, alphaMap: T.barContact, transparent: true, depthWrite: false, opacity: 0.85 });
  const barShadow = own(parts.desk, new THREE.Mesh(new THREE.PlaneGeometry(BAR.w + 20, BAR.d + 20), barShadowM)); barShadow.rotation.x = -Math.PI / 2; barShadow.position.y = 0.05;
  const barG = new THREE.Group(); barG.add(bar, barShadow);

  /* ── light: one warm key from up and to the left, a narrow rim from behind on the right, a soft front fill ── */
  const key = new THREE.SpotLight(0xffd9a8, 1, 0, 26 * D2R, 0.6, 2);
  key.castShadow = true; key.shadow.mapSize.set(2048, 2048); key.shadow.camera.near = 150; key.shadow.camera.far = 1400; key.shadow.bias = -0.00012; key.shadow.normalBias = 0.02; key.shadow.radius = 4; key.shadow.blurSamples = 12;
  key.shadow.focus = 0.42;      // (the shadow's map over the cassette and the keys only, not the lamp's whole pool: no stair-steps on the desk)
  const fill = new THREE.SpotLight(0xffe0bc, 1, 0, 0.2, 1.0, 2), rim = new THREE.SpotLight(0xffe6c8, 1, 0, 0.14, 1.0, 2);
  return { M, parts, cas, leanG, body, inner, packs, sheets, hubs, smears, keys, playGeo, pauseGeo, bar, barG, barShadow, contact, contactM, desk, deskM, key, fill, rim, screws };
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
  try {
    R = own.R = new THREE.WebGLRenderer({ canvas: cv, context: gl, antialias: true, alpha: false });
    R.outputColorSpace = THREE.SRGBColorSpace; R.toneMapping = K.softNeutral(0.5); R.toneMappingExposure = 1.0;
    // (PCF with a wide kernel: soft edges and no stair-steps on the desk; never VSM, which streaked in the window)
    R.shadowMap.enabled = true; R.shadowMap.type = THREE.PCFShadowMap; R.shadowMap.autoUpdate = false; R.shadowMap.needsUpdate = true;
    R.setClearColor(0x0b0806, 1); R.autoClear = false; R.info.autoReset = false;
    const desk = box.querySelector('.gy-tdesk');
    if (desk) desk.after(cv); else box.prepend(cv);

    /* pictures: the shipped ones (painted offline), the label's handwriting painted here over its picture */
    const lab0 = TP.label(), texts = TP.writing(lab0, 'A').concat(TP.writing(lab0, 'B')).map(w => w.text).join(' ');
    const fonts = Promise.race([document.fonts.load('40px "Nanum Pen Script"', texts).catch(() => null), new Promise(r => setTimeout(r, 3000))]);
    const P = n => ASSET + 'cassette/' + n + '.webp';
    const [shellCol, shellRgh, shellNor, labelNor, screwCol, screwRgh, screwNor, marks, keysCream, keysTerra, keysNor, micro, packCol, packRgh, sheen, wc, wn, wr, labelBase] = await Promise.all([
      load(P('shell-col')), load(P('shell-rgh'), false), load(P('shell-nor'), false), load(P('label-nor'), false), load(P('screw-col')), load(P('screw-rgh'), false), load(P('screw-nor'), false),
      load(P('window')), load(P('keys-cream')), load(P('keys-terra')), load(P('keys-nor'), false), load(P('micro-nor'), false, { wrap: true, repeat: [6, 4] }),
      load(P('pack-col'), true, { aniso: 16 }), load(P('pack-rgh'), false, { aniso: 16 }), load(P('sheen')),
      ...['walnut-col.jpg', 'walnut-nor.jpg', 'walnut-rgh.jpg'].map((n, i) => load(ASSET + n, i === 0, { wrap: true, repeat: [1600 / 340, 1600 / 266] })),
      new THREE.ImageLoader().loadAsync(P('label-col'))]);
    await fonts;
    mark('pictures');
    if (stopped) return;
    let lab = TP.label(), labC = labelCanvases(labelBase, lab, null);
    const T = { shellCol, shellRgh, shellNor, labelNor, screwCol, screwRgh, screwNor, marks, keysCream, keysTerra, keysNor, micro, packCol, packRgh, sheen, wc, wn, wr,
      label: K.tex(labC[0], { aniso: 8 }), labelRgh: K.tex(labC[1], { srgb: false }), contact: contactPic(W, H, 14, 4, RC, 1.6, 1), barContact: contactPic(BAR.w, BAR.d, 10, 4, 3, 1.4, 1) };
    T.micro.channel = 0;
    own.textures.push(...Object.values(T).filter(t => t && t.isTexture));
    const env = own.env = K.room(R, { panels: [[0.12, 2.6, 0xfff0dc, 9, -0.16, 2.72, -1.68, 0.42], [2.0, 1.6, 0xffe0b8, 1.6, -1.75, 2.6, -1.1, 0]] });
    mark('pmrem');
    const B = build(T), M = B.M;
    const S = new THREE.Scene(); S.environment = env; S.environmentIntensity = 0.34;
    S.add(B.parts.desk[0], B.contact, B.cas, B.barG, B.key, B.key.target, B.fill, B.fill.target, B.rim, B.rim.target);
    const camera = new THREE.PerspectiveCamera(22, 1, 10, 5000);
    const bgM = K.bgM(), downM = K.downM();
    // G over the live reels, both linear (premultiplied: the glass adds its light and lets 94 % through, the shell covers)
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
    const rect = { win: [0, 0, 1, 1], bar: [0, 0, 1, 1] };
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
    /** The key bar fitted under the page's key buttons: its keys' middle on theirs, their tops as wide (two rounds of fitting). */
    function fitBar() {
      const kb = [...box.querySelectorAll('.gy-tkey')].map(b => b.getBoundingClientRect()), br = box.getBoundingClientRect();
      if (kb.length !== 4 || !kb[0].width) return;
      const cy = (kb[0].top + kb[0].bottom) / 2 - br.top, cap = box.querySelector('.gy-tcap'), wantW = cap ? cap.getBoundingClientRect().width : 52;
      const cxs = kb.map(r => (r.left + r.right) / 2 - br.left), wantPitch = (cxs[3] - cxs[0]) / 3;
      let s = 1, z = 70;
      for (let it = 0; it < 4; it++) {
        // (the middle of a key's top, seen from the camera: z on the desk puts it at the buttons' middle)
        let lo = 20, hi = 300;
        for (let i = 0; i < 40; i++) { const m = (lo + hi) / 2, [, y] = toCss(0, (BAR.h + 3) * s, m); if (y < cy) lo = m; else hi = m; }
        z = (lo + hi) / 2;
        const [xa] = toCss(-1.5 * (KEY.w + KEY.gap) * s, (BAR.h + 3) * s, z), [xb] = toCss(1.5 * (KEY.w + KEY.gap) * s, (BAR.h + 3) * s, z);
        s *= wantPitch / ((xb - xa) / 3);
      }
      const cx = (cxs[0] + cxs[3]) / 2, [x0] = toCss(0, (BAR.h + 3) * s, z), xw = toCss(1, (BAR.h + 3) * s, z)[0] - x0;
      B.barG.position.set((cx - x0) / xw, 0, z); B.barG.scale.setScalar(s);
      B.barG.updateMatrixWorld(true);
      stats.bar = { s: +s.toFixed(3), z: +z.toFixed(1), keyW: +(wantW).toFixed(1) };
    }
    function lights() {
      const kz = B.barG.position.z;
      B.key.position.set(-250, 410, -170); B.key.target.position.set(0, 0, kz * 0.35); B.key.intensity = 2.3 * B.key.position.distanceToSquared(B.key.target.position);
      B.fill.position.set(60, 330, 640); B.fill.target.position.set(0, 0, kz * 0.5); B.fill.intensity = 2.3 * 0.2 * B.fill.position.distanceToSquared(B.fill.target.position);
      B.rim.position.set(330, 190, -420); B.rim.target.position.set(0, 6, 0); B.rim.intensity = 2.3 * 0.24 * B.rim.position.distanceToSquared(B.rim.target.position);
      for (const l of [B.key, B.fill, B.rim]) l.target.updateMatrixWorld();
      R.shadowMap.needsUpdate = true;
    }
    function size() {
      const r = box.getBoundingClientRect(); cssW = Math.max(1, Math.round(r.width)); cssH = Math.max(1, Math.round(r.height));
      R.setPixelRatio(pr); R.setSize(cssW, cssH, false);
      R.getDrawingBufferSize(ss); stats.pr = pr; stats.w = ss.x; stats.h = ss.y;
      fr = TP.frame(cssW, cssH);
      K.fitCam(camera, fr, cssW, cssH, new THREE.Vector3(0, Z * 2, 0));
      const sh = B.deskM.userData.shader; if (sh) sh.uniforms.uFocus.value = fr.d; else B.deskM.userData.focus = fr.d;
      fitBar(); lights();
      const w = C.WIN, zz = -0.2;
      rect.win = scissorOf([[w.x - w.w / 2 - 3, Z * 2 + 0.2, -(w.y + w.h / 2 + 3)], [w.x + w.w / 2 + 3, Z * 2 + 0.2, -(w.y + w.h / 2 + 3)], [w.x - w.w / 2 - 3, Z * 2 + 0.2, -(w.y - w.h / 2 - 3) + zz], [w.x + w.w / 2 + 3, Z * 2 + 0.2, -(w.y - w.h / 2 - 3) + zz],
        [w.x - w.w / 2 - 3, Z, -(w.y - w.h / 2 - 3)], [w.x + w.w / 2 + 3, Z, -(w.y - w.h / 2 - 3)]]);
      const bg = B.barG, s = bg.scale.x, bz = bg.position.z, bxx = bg.position.x;
      rect.bar = scissorOf([[bxx - BAR.w / 2 * s - 2, 0, bz - BAR.d / 2 * s - 2], [bxx + BAR.w / 2 * s + 2, 0, bz - BAR.d / 2 * s - 2], [bxx - BAR.w / 2 * s - 2, (BAR.h + 3.2) * s, bz - BAR.d / 2 * s - 2],
        [bxx + BAR.w / 2 * s + 2, (BAR.h + 3.2) * s, bz - BAR.d / 2 * s - 2], [bxx - BAR.w / 2 * s - 2, 0, bz + BAR.d / 2 * s + 2], [bxx + BAR.w / 2 * s + 2, 0, bz + BAR.d / 2 * s + 2]]);
      stats.scissor = { win: +(rect.win[2] * rect.win[3] / (cssW * cssH)).toFixed(3), bar: +(rect.bar[2] * rect.bar[3] / (cssW * cssH)).toFixed(3) };
    }
    const mk = () => new THREE.WebGLRenderTarget(ss.x, ss.y, { type: THREE.HalfFloatType, depthBuffer: false });
    /** A scene into a target: at twice the size and averaged down when that is not too many pixels, else with 4× MSAA. */
    function bakeInto(scene, rt, clear) {
      const k = ss.x * ss.y * 4 <= 4.5e6 ? 2 : 1;
      const tmp = new THREE.WebGLRenderTarget(ss.x * k, ss.y * k, { type: THREE.HalfFloatType, samples: k > 1 ? 0 : 4 });
      R.setScissorTest(false);
      R.setClearColor(clear[0], clear[1]); R.setRenderTarget(tmp); R.clear(); R.render(scene, camera);
      downM.uniforms.map.value = tmp.texture; R.setRenderTarget(rt); R.clear(); R.render(downS, camera);
      R.setRenderTarget(null); tmp.dispose(); R.setClearColor(0x0b0806, 1);
    }
    const ALL = { desk: 1, shell: 1, A: 1, B: 1, gA: 1, gB: 1, inner: 1, bar: 1, keys: 1 };
    /** Which parts a picture draws: o's keys, with top/bottom the face up and the face down (and their glass). */
    const show = (o) => {
      const up = restFace === 'B' ? 'B' : 'A', down = up === 'A' ? 'B' : 'A', want = Object.assign({}, o);
      if (o.top) { want[up] = 1; want['g' + up] = 1; } if (o.bottom) { want[down] = 1; want['g' + down] = 1; }
      for (const [k, list] of Object.entries(B.parts)) for (const m of list) m.visible = !!want[k];
      B.barShadow.visible = !!want.desk;
    };
    /** A: everything still (the desk, the shadows, the cassette, the keys at rest), with the lamp's 2048 shadow map. */
    function bakeA() {
      const t = performance.now();
      if (!rtA || rtA.width !== ss.x || rtA.height !== ss.y) { if (rtA) rtA.dispose(); rtA = mk(); }
      poseRest(); show(ALL);
      shadowSize(2048); R.shadowMap.needsUpdate = true;
      bakeInto(S, rtA, [0x0b0806, 1]);
      api.bakes++; stats.prep.bakeA = Math.round(performance.now() - t);
      bakeG();
    }
    /** G: the shell, the label round the window and the window's glass, alone on a clear picture (laid over the live reels). */
    function bakeG() {
      const t = performance.now();
      if (!rtG || rtG.width !== ss.x || rtG.height !== ss.y) { if (rtG) rtG.dispose(); rtG = mk(); }
      if (!rtW || rtW.width !== ss.x || rtW.height !== ss.y) { if (rtW) rtW.dispose(); rtW = new THREE.WebGLRenderTarget(ss.x, ss.y, { type: THREE.HalfFloatType, depthBuffer: true }); }
      poseRest(); show({ top: 1 });
      bakeInto(S, rtG, [0x000000, 0]);
      show(ALL);
      gValid = true; labKey = lab.key; api.bakes++; stats.prep.bakeG = Math.round(performance.now() - t);
    }
    /** The lamp's shadow map drawn again (2048) with everything shown: the window's and the keys' live passes read it. */
    function refreshShadow() {
      if (!tiny) tiny = new THREE.WebGLRenderTarget(1, 1);
      shadowSize(2048); show(ALL); R.shadowMap.needsUpdate = true;
      R.setRenderTarget(tiny); R.render(S, camera); R.setRenderTarget(null);
    }
    function shadowSize(n) {
      const sh = B.key.shadow; if (sh.mapSize.x === n) return;
      sh.mapSize.set(n, n); if (sh.map) { sh.map.dispose(); sh.map = null; } R.shadowMap.needsUpdate = true;
    }

    /* the pose: the cassette (tape.js's numbers), the reels, the keys */
    let restFace = 'A';
    function poseRest() { applyCas(Object.assign({}, TP.state().pose, { x: 0, lift: 0, yaw: 0, rot: 0, lean: 0, roll: 0, tiltX: 0, tiltZ: 0, o: 1 }), restFace, false); }
    const e3 = new THREE.Euler();
    /** The cassette at a pose: rot added to its face (0 A, 180 B; in a turn's second half it goes on from the face before). */
    function applyCas(p, face, inFlip) {
      const base = (face === 'B' ? 180 : 0) - (inFlip ? 180 : 0) + (p.rot || 0);
      B.inner.rotation.set(-Math.PI / 2, base * D2R, 0);
      const tx = (p.tiltX || 0) * D2R, tz = (p.tiltZ || 0) * D2R;
      e3.set(tx, (p.yaw || 0) * D2R, ((p.roll || 0)) * D2R + tz, 'YZX'); B.cas.rotation.copy(e3);
      B.cas.position.set(p.x || 0, (p.lift || 0) + (Math.abs(Math.sin(tx)) * H / 2 + Math.abs(Math.sin(tz)) * W / 2) * 0.98, p.z || 0);
      B.leanG.rotation.x = (p.lean || 0) * D2R;
      const lifted = (p.lift || 0) + (p.lean || 0) * 0.6;
      B.contact.position.x = p.x || 0; B.contact.position.z = p.z || 0; B.contact.scale.setScalar(1 + lifted / 90); B.contactM.opacity = 0.9 * Math.max(0, 1 - lifted / 22) * (p.o == null ? 1 : p.o);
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
      const travel = Object.assign({}, st.travel, h.travel || {}), sign = h.sign || st.sign;
      const moving = !!(p.x || p.z || p.lift || p.rot || p.lean || p.roll || p.tiltX || p.tiltZ || p.yaw || (p.o != null && p.o < 1));
      const tug = st.tug < 0.14 ? Math.sin(st.tug / 0.14 * Math.PI) * 4 * st.dir * -1 : 0;     // (the leader's tug: the hubs jerk back a little)
      const q = (v, k) => Math.round(v / k);
      const spin = h.spin != null ? h.spin : (st.mode === 'play' ? 1 : (st.mode === 'rew' || st.mode === 'ff' || st.mode === 'search') ? st.v : 0);
      const s = { st, p, face, inFlip, pk, spin, angL: angL + tug, angR: angR + tug, stepL, stepR, travel, sign, moving, lab: TP.label(),
        keysLive: TP.LAY.keys.some(k => travel[k] > 0.004) };
      s.key = [q(s.angL, 0.5), q(s.angR, 0.5), q(pk.sup, 0.02), q(pk.take, 0.02), TP.LAY.keys.map(k => q(travel[k], 0.01)).join('.'), sign, face, +inFlip,
        q(p.x, 0.05), q(p.z || 0, 0.05), q(p.lift, 0.05), q(p.rot, 0.05), q(p.lean, 0.02), q(p.roll, 0.02), q(p.tiltX, 0.01), q(p.tiltZ, 0.01), q(p.yaw, 0.05), q(p.o == null ? 1 : p.o, 0.01),
        q(Math.abs(stepL), 1), q(Math.abs(stepR), 1), s.lab.key].join();
      return s;
    }
    const o3 = new THREE.Object3D();
    function pose(s) {
      // the reels: on face A the left hub is the supply; on face B (the cassette turned over) the other way round
      const leftIsMinus = s.face !== 'B', sgn = s.face === 'B' ? -1 : 1;
      const R0 = leftIsMinus ? [s.pk.sup, s.pk.take] : [s.pk.take, s.pk.sup], ang = leftIsMinus ? [s.angL, s.angR] : [s.angR, s.angL], stp = leftIsMinus ? [s.stepL, s.stepR] : [s.stepR, s.stepL];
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
      B.keys.forEach(k => { k.position.z = k.userData.z0 - (s.travel[k.userData.k] || 0) * 2.4; });
      const pg = s.sign === 'pause' ? B.pauseGeo : B.playGeo; if (B.keys[1].geometry !== pg) B.keys[1].geometry = pg;
    }
    // (the packs' and the sheet's radii before their shaders exist: set as they compile)
    for (const m of [...M.pack, M.sheet]) { const was = m.onBeforeCompile; m.onBeforeCompile = sh => { was(sh); if (m.userData.r != null && sh.uniforms.uR) sh.uniforms.uR.value = m.userData.r; }; }
    { const was = B.deskM.onBeforeCompile; B.deskM.onBeforeCompile = sh => { was(sh); if (B.deskM.userData.focus) sh.uniforms.uFocus.value = B.deskM.userData.focus; }; }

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
    const seen = () => performance.now() - seenAt < 250;
    /** One picture: A, then the window (and the key bar, if a key is down) live over it; or all of it live while the cassette moves. */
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
      // the window: in a linear picture of its own (A's patch, the reels, then G over them), then shown as A is
      const [wx, wy, ww, wh] = rect.win;
      if (!OPT.noRender) {
        R.setRenderTarget(rtW); R.setScissorTest(true); R.setScissor(wx, wy, ww, wh);
        downM.uniforms.map.value = rtA.texture; R.render(downS, camera); R.clearDepth();
        show({ inner: 1, bottom: 1 }); R.render(S, camera);
        if (gValid) { oM.uniforms.map.value = rtG.texture; R.render(gS, camera); }
        R.setRenderTarget(null); R.setScissor(wx, wy, ww, wh);
        bgM.uniforms.map.value = rtW.texture; R.render(bgS, camera);
      }
      stats.passes.window = (stats.passes.window || 0) + 1;
      let what = 'window';
      if (s.keysLive || s.sign === 'pause') {
        const [bx, by, bw, bh] = rect.bar;
        R.setScissor(bx, by, bw, bh); R.clearDepth();
        show({ bar: 1, keys: 1 });
        if (!OPT.noRender) R.render(S, camera);
        stats.passes.keys = (stats.passes.keys || 0) + 1; what += '+keys';
      }
      R.setScissorTest(false);
      show(ALL);
      return what;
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
      try { S.environment = own.env = K.room(R, { panels: [[0.12, 2.6, 0xfff0dc, 9, -0.16, 2.72, -1.68, 0.42], [2.0, 1.6, 0xffe0b8, 1.6, -1.75, 2.6, -1.1, 0]] }); size(); bakeA(); dirty = true; draw(sample(performance.now()), performance.now()); box.classList.add('gy3d'); stats.css = null; }
      catch (e) { off('restore failed'); }
    }, false);

    /* the first picture, then the 3D deck in place of the 2D one */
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
    api.state = () => ({ gValid, label: labKey, face: restFace, hubs: [reel.l, reel.r], draws: api.draws, size: [ss.x, ss.y], css: [cssW, cssH], pass: lastPass, scissor: rect, bar: stats.bar,
      share: stats.scissor, fr: fr && { d: fr.d, off: fr.off, cas: fr.cas } });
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
