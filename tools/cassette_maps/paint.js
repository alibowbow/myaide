// The LP page cassette's pictures (assets/piece/cassette/*.webp), painted once here in Chromium and shipped, so the phone
// paints nothing but the label's handwriting (tape3d.js). From the look prototype "solo" (paint.js) with the grafts chosen
// for it from "portable": the moulded micro-texture, the packs' wound edges, the glass's reflection layer. Run by make.js.
// Units are millimetres of a C-type cassette (IEC 60094: 100.4 × 63.8 × 12); y up. tape3d.js holds the same numbers (CAS).
export const CAS = {
  W: 100.4, H: 63.8,
  LABEL: { x0: -43.6, y0: -18, w: 87.2, h: 46.5, r: 2.2 },
  LHOLE: { x: 0, y: 2.5, w: 64.6, h: 21.8, r: 3.4 },
  WELLS: [[-46.6, 28.3], [46.6, 28.3], [-46.6, -28.3], [46.6, -28.3]], CWELL: [0, -24.3],
  TRAPV: [[-36.2, -30.3], [36.2, -30.3], [28.8, -19.2], [-28.8, -19.2]],
};
export const INK = '#493b32', TERRA = '#bd6849', MUSTARD = '#d9a441', PAPER = '#f2e8d5', SHELL = '#d8c5a1';
export const PRINT = '"Gowun Dodum", sans-serif';

export function seeded(s) { s = s % 2147483647; if (s <= 0) s += 2147483646; return () => (s = (s * 16807) % 2147483647) / 2147483647; }
export function canvas(w, h) { const c = document.createElement('canvas'); c.width = w; c.height = h; return [c, c.getContext('2d', { willReadFrequently: true })]; }
export function rrPath(g, x, y, w, h, r) {
  g.beginPath(); g.moveTo(x + r, y); g.arcTo(x + w, y, x + w, y + h, r); g.arcTo(x + w, y + h, x, y + h, r); g.arcTo(x, y + h, x, y, r); g.arcTo(x, y, x + w, y, r); g.closePath();
}
/** A tangent-space normal map from a height canvas (white high). */
export function normalFrom(hc, strength, wrap) {
  const w = hc.width, h = hc.height, src = hc.getContext('2d').getImageData(0, 0, w, h).data;
  const [c, g] = canvas(w, h), out = g.createImageData(w, h), o = out.data;
  const H = new Float32Array(w * h); for (let i = 0; i < w * h; i++) H[i] = src[i * 4] / 255;
  const at = (x, y) => { if (wrap) { x = (x + w) % w; y = (y + h) % h; } else { x = x < 0 ? 0 : x >= w ? w - 1 : x; y = y < 0 ? 0 : y >= h ? h - 1 : y; } return H[y * w + x]; };
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) {
    const dx = (at(x + 1, y) - at(x - 1, y)) * strength, dy = (at(x, y + 1) - at(x, y - 1)) * strength;
    let nx = -dx, ny = dy, nz = 1; const l = Math.hypot(nx, ny, nz); nx /= l; ny /= l; nz /= l;
    const i = (y * w + x) * 4; o[i] = (nx * 0.5 + 0.5) * 255; o[i + 1] = (ny * 0.5 + 0.5) * 255; o[i + 2] = (nz * 0.5 + 0.5) * 255; o[i + 3] = 255;
  }
  g.putImageData(out, 0, 0);
  return c;
}
function blobs(g, rnd, w, h, n, r0, r1, col, a0, a1) {
  for (let i = 0; i < n; i++) {
    const x = rnd() * w, y = rnd() * h, r = r0 + rnd() * (r1 - r0), a = a0 + rnd() * (a1 - a0);
    const gr = g.createRadialGradient(x, y, 0, x, y, r); gr.addColorStop(0, col.replace('A', a)); gr.addColorStop(1, col.replace('A', 0));
    g.fillStyle = gr; g.fillRect(x - r, y - r, 2 * r, 2 * r);
  }
}
/** Periodic value noise on a P×P grid (tiles). */
function vnoise(seed, P) {
  const r = seeded(seed), g = new Float32Array(P * P);
  for (let i = 0; i < P * P; i++) g[i] = r();
  return (x, y) => {
    const xi = Math.floor(x), yi = Math.floor(y), fx = x - xi, fy = y - yi;
    const i0 = ((xi % P) + P) % P, j0 = ((yi % P) + P) % P, i1 = (i0 + 1) % P, j1 = (j0 + 1) % P;
    const u = fx * fx * (3 - 2 * fx), v = fy * fy * (3 - 2 * fy);
    const a = g[j0 * P + i0], b = g[j0 * P + i1], c = g[j1 * P + i0], d = g[j1 * P + i1];
    return a + (b - a) * u + (c - a) * v + (a - b - c + d) * u * v;
  };
}

/* ───────────── the shell's face (planar over the whole cassette, both faces) ───────────── */
/**
 * Yellowed tan ABS: its occlusion baked round the label, the plateau and the screw wells (grime in them), the corners worn
 * lighter and duller, about 4 % more yellow toward the top edge, fine scratches, two fingerprints only in the sheen, the
 * moulded "A" and "60". [colour, roughness, height].
 */
export function faceMaps(S) {
  const { W, H, LABEL: L, TRAPV } = CAS, w = Math.round(W * S), h = Math.round(H * S), rnd = seeded(4242);
  const wells = [...CAS.WELLS.map(p => [...p, 2.15]), [...CAS.CWELL, 2.15]];
  const marks = [[-41.2, -23.0, 'A', 3.4], [41.2, -23.0, '60', 2.6]], prints = [[30, 26, 0.5], [-38, -27, -0.6]];
  const [cc, g] = canvas(w, h), [rc, r] = canvas(w, h), [hc, hh] = canvas(w, h);
  const X = x => (x + W / 2) * S, Y = y => (H / 2 - y) * S;
  g.fillStyle = SHELL; g.fillRect(0, 0, w, h);
  blobs(g, rnd, w, h, 90, 30, 220, 'rgba(196,160,96,A)', 0.03, 0.09);
  blobs(g, rnd, w, h, 50, 20, 140, 'rgba(236,224,200,A)', 0.03, 0.08);
  // yellowing toward the top edge (the side that faced the light on a shelf for thirty years)
  { const gr = g.createLinearGradient(0, 0, 0, h); gr.addColorStop(0, 'rgba(206,164,72,.09)'); gr.addColorStop(0.55, 'rgba(206,164,72,0)'); g.fillStyle = gr; g.fillRect(0, 0, w, h); }
  const trap = c => { c.beginPath(); TRAPV.forEach(([x, y], i) => i ? c.lineTo(X(x), Y(y)) : c.moveTo(X(x), Y(y))); c.closePath(); };
  g.save(); trap(g); g.fillStyle = 'rgba(255,248,232,.05)'; g.fill(); g.restore();
  g.save(); g.filter = 'blur(' + (0.45 * S) + 'px)'; g.strokeStyle = 'rgba(70,48,24,.42)'; g.lineWidth = 0.7 * S;
  rrPath(g, X(L.x0), Y(L.y0 + L.h), L.w * S, L.h * S, L.r * S); g.stroke();
  trap(g); g.lineWidth = 0.6 * S; g.strokeStyle = 'rgba(70,48,24,.28)'; g.stroke(); g.restore();
  for (const [x, y, rad] of wells) {
    const gr = g.createRadialGradient(X(x), Y(y), rad * 0.5 * S, X(x), Y(y), rad * 1.02 * S);
    gr.addColorStop(0, 'rgba(40,28,16,.35)'); gr.addColorStop(0.75, 'rgba(40,28,16,.75)'); gr.addColorStop(1, 'rgba(40,28,16,.55)');
    g.fillStyle = gr; g.beginPath(); g.arc(X(x), Y(y), rad * 1.02 * S, 0, 7); g.fill();
    g.save(); g.filter = 'blur(' + (0.3 * S) + 'px)'; g.strokeStyle = 'rgba(90,64,34,.3)'; g.lineWidth = 0.45 * S; g.beginPath(); g.arc(X(x), Y(y), (rad + 0.25) * S, 0, 7); g.stroke(); g.restore();
  }
  r.fillStyle = 'rgb(107,107,107)'; r.fillRect(0, 0, w, h);                    // moulded gloss (0.42)
  r.save(); trap(r); r.fillStyle = 'rgb(150,150,150)'; r.fill(); r.restore();    // the plateau's spark finish duller
  blobs(r, rnd, w, h, 60, 20, 120, 'rgba(125,125,125,A)', 0.15, 0.4);
  hh.fillStyle = 'rgb(128,128,128)'; hh.fillRect(0, 0, w, h);
  hh.save(); trap(hh); hh.clip();
  for (let i = 0; i < 26000 * (S / 16) * (S / 16); i++) { const x = rnd() * w, y = rnd() * h, v = 90 + rnd() * 80 | 0; hh.fillStyle = 'rgba(' + v + ',' + v + ',' + v + ',.55)'; hh.fillRect(x, y, 1.5, 1.5); }
  hh.restore();
  for (const [x, y, t, size] of marks) {
    hh.save(); hh.filter = 'blur(1px)'; hh.font = 'bold ' + (size * S) + 'px ' + PRINT; hh.textAlign = 'center'; hh.textBaseline = 'middle'; hh.fillStyle = '#e6e6e6'; hh.fillText(t, X(x), Y(y)); hh.restore();
    g.save(); g.font = 'bold ' + (size * S) + 'px ' + PRINT; g.textAlign = 'center'; g.textBaseline = 'middle'; g.fillStyle = 'rgba(255,246,226,.10)'; g.fillText(t, X(x), Y(y)); g.restore();
  }
  const corners = [[-W / 2, -H / 2], [W / 2, -H / 2], [-W / 2, H / 2], [W / 2, H / 2]];
  for (const [cx, cy] of corners) {
    const gr = g.createRadialGradient(X(cx), Y(cy), 0, X(cx), Y(cy), 9 * S); gr.addColorStop(0, 'rgba(246,236,212,.55)'); gr.addColorStop(1, 'rgba(246,236,212,0)');
    g.fillStyle = gr; g.fillRect(X(cx) - 9 * S, Y(cy) - 9 * S, 18 * S, 18 * S);
    const gq = r.createRadialGradient(X(cx), Y(cy), 0, X(cx), Y(cy), 8 * S); gq.addColorStop(0, 'rgba(175,175,175,.9)'); gq.addColorStop(1, 'rgba(175,175,175,0)');
    r.fillStyle = gq; r.fillRect(X(cx) - 8 * S, Y(cy) - 8 * S, 16 * S, 16 * S);
  }
  g.save(); g.lineWidth = 1.6 * S; g.strokeStyle = 'rgba(240,228,204,.22)'; g.filter = 'blur(' + (0.8 * S) + 'px)'; g.strokeRect(0.4 * S, 0.4 * S, w - 0.8 * S, h - 0.8 * S); g.restore();
  for (let i = 0; i < 260; i++) {
    const edge = rnd() < 0.7; let x, y;
    if (edge) { const s2 = rnd() * 4 | 0; x = s2 < 2 ? rnd() * w : (s2 === 2 ? rnd() * 8 * S : w - rnd() * 8 * S); y = s2 >= 2 ? rnd() * h : (s2 === 0 ? rnd() * 8 * S : h - rnd() * 8 * S); }
    else { x = rnd() * w; y = rnd() * h; }
    const len = (0.6 + rnd() * 5) * S, a = rnd() * 6.283, a2 = a + (rnd() - 0.5) * 0.3, al = 0.05 + rnd() * 0.12;
    const path = c => { c.beginPath(); c.moveTo(x, y); c.quadraticCurveTo(x + Math.cos(a) * len * 0.5, y + Math.sin(a) * len * 0.5, x + Math.cos(a2) * len, y + Math.sin(a2) * len); c.stroke(); };
    g.lineWidth = 0.6 + rnd() * 0.6; g.strokeStyle = 'rgba(250,242,226,' + al + ')'; path(g);
    r.lineWidth = 1.2; r.strokeStyle = 'rgba(190,190,190,' + (al * 3) + ')'; path(r);
    hh.lineWidth = 1; hh.strokeStyle = 'rgba(70,70,70,' + (al * 2) + ')'; path(hh);
  }
  for (const [fx, fy, ang] of prints) {
    r.save(); r.translate(X(fx), Y(fy)); r.rotate(ang); r.scale(1, 1.35);
    for (let k = 0; k < 26; k++) { const rad = (0.5 + k * 0.33) * S; r.lineWidth = 0.1 * S; const v = k % 2 ? 74 : 112; r.strokeStyle = 'rgba(' + v + ',' + v + ',' + v + ',' + (0.3 - k * 0.01) + ')'; r.beginPath(); r.ellipse(0, 0, rad, rad * (0.92 + 0.08 * Math.sin(k)), 0.2 * Math.sin(k * 1.7), 0.3, 6.0); r.stroke(); }
    r.restore();
  }
  const img = g.getImageData(0, 0, w, h), d = img.data;
  for (let i = 0; i < d.length; i += 4) { const n = (rnd() - 0.5) * 5; d[i] += n; d[i + 1] += n; d[i + 2] += n; }
  g.putImageData(img, 0, 0);
  return { color: cc, rough: rc, height: hc };
}

/* ───────────── the paper label, faces A and B (A the top half): print only, the hand is the phone's ───────────── */
export function labelBase(S) {
  const L = CAS.LABEL, hole = CAS.LHOLE, w = Math.round(L.w * S), h = Math.round(L.h * S);
  const [cc, g] = canvas(w, h * 2), [hc, hh] = canvas(w, h * 2);
  [0, 1].forEach(k => paintLabel(g, hh, 0, k * h, w, h, L, hole, S, 101 + k * 37));
  return { color: cc, height: hc, w, h: h * 2, side: h };
}
function paintLabel(g, hh, ox, oy, w, h, L, hole, S, seed) {
  const rnd = seeded(seed);
  const X = x => ox + (x - L.x0) * S, Y = y => oy + (L.y0 + L.h - y) * S;
  g.save(); hh.save();
  for (const c of [g, hh]) { c.beginPath(); c.rect(ox, oy, w, h); c.clip(); }
  g.fillStyle = PAPER; g.fillRect(ox, oy, w, h);
  blobs(g, rnd, w, h, 70, 20 * S / 23, 160 * S / 23, 'rgba(214,190,140,A)', 0.04, 0.12);
  blobs(g, rnd, w, h, 40, 10, 60, 'rgba(255,250,238,A)', 0.05, 0.14);
  g.save(); g.filter = 'blur(' + (1.1 * S) + 'px)'; g.strokeStyle = 'rgba(170,135,80,.38)'; g.lineWidth = 1.2 * S;
  rrPath(g, ox, oy, w, h, 2.2 * S); g.stroke();
  rrPath(g, X(hole.x - hole.w / 2), Y(hole.y + hole.h / 2), hole.w * S, hole.h * S, hole.r * S); g.lineWidth = 0.9 * S; g.strokeStyle = 'rgba(170,135,80,.25)'; g.stroke();
  g.restore();
  blobs(g, rnd, w, h, 3, 30, 90, 'rgba(190,150,90,A)', 0.05, 0.09);
  for (let i = 0; i < 26; i++) { const x = ox + rnd() * w, y = oy + rnd() * h, rr = 0.6 + rnd() * 2.2; g.fillStyle = 'rgba(150,105,55,' + (0.08 + rnd() * 0.16) + ')'; g.beginPath(); g.arc(x, y, rr, 0, 7); g.fill(); }
  hh.fillStyle = 'rgb(128,128,128)'; hh.fillRect(ox, oy, w, h);
  for (let i = 0; i < w * h / 900; i++) { const x = ox + rnd() * w, y = oy + rnd() * h, v = 100 + rnd() * 56 | 0; hh.fillStyle = 'rgba(' + v + ',' + v + ',' + v + ',.5)'; hh.fillRect(x, y, 2 + rnd() * 3, 2 + rnd() * 3); }
  const print = fn => { g.save(); g.filter = 'blur(0.35px)'; fn(g); g.restore(); };
  const sp = (c, px) => { if ('letterSpacing' in c) c.letterSpacing = px + 'px'; };
  print(c => {
    c.font = (2.7 * S) + 'px ' + PRINT; c.textBaseline = 'alphabetic'; sp(c, 0.95 * S); c.fillStyle = TERRA;
    c.fillText('SUMMER MEMORIES', X(-40.6), Y(24.6));
    c.font = (1.45 * S) + 'px ' + PRINT; sp(c, 0.42 * S); c.fillStyle = 'rgba(189,104,73,.85)';
    c.fillText('HIGH QUALITY  ·  LOW NOISE  ·  60 MIN', X(-40.6), Y(21.9));
  });
  // the SIDE tag: a terracotta box, a cream square where the face is written by hand (tape3d.js: SIDE_BOX)
  const tx = 30.4, ty = 27.4, tw = 11.4, th = 4.8;
  print(c => { c.fillStyle = TERRA; rrPath(c, X(tx), Y(ty), tw * S, th * S, 0.7 * S); c.fill(); });
  g.save(); g.font = (2.05 * S) + 'px ' + PRINT; sp(g, 0.3 * S); g.fillStyle = '#f7eee0'; g.textBaseline = 'middle'; g.fillText('SIDE', X(tx + 0.9), Y(ty - th / 2) + 0.1 * S); g.restore();
  g.fillStyle = '#f7efe1'; rrPath(g, X(tx + tw - 4.3), Y(ty - 0.6), 3.7 * S, 3.6 * S, 0.35 * S); g.fill();
  print(c => { c.fillStyle = 'rgba(189,104,73,.9)'; c.fillRect(X(-40.6), Y(20.6), 82.2 * S, 0.22 * S); });
  print(c => { c.fillStyle = 'rgba(120,98,76,.38)'; c.fillRect(X(-40.6), Y(14.55), 82.2 * S, 0.13 * S); });
  print(c => { c.fillStyle = TERRA; c.fillRect(X(L.x0 - 1), Y(-10.0), (L.w + 2) * S, 1.05 * S); c.fillStyle = MUSTARD; c.fillRect(X(L.x0 - 1), Y(-11.45) + 0.12 * S, (L.w + 2) * S, 0.62 * S); });
  print(c => {
    c.font = (1.5 * S) + 'px ' + PRINT; sp(c, 0.36 * S); c.fillStyle = 'rgba(73,59,50,.82)'; c.textBaseline = 'alphabetic';
    c.fillText('C-60   ·   NORMAL POSITION  TYPE I', X(-40.6), Y(-15.9));
    c.fillText('NR  □ ON  ■ OFF', X(-40.6), Y(-13.6) + 0.05 * S);
  });
  for (let i = 0; i < w * h / 260; i++) {
    const x = ox + rnd() * w, y = oy + rnd() * h, len = (0.4 + rnd() * 1.3) * S, a = rnd() * 6.283, bend = (rnd() - 0.5) * len * 0.6;
    const light = rnd() < 0.55, al = 0.05 + rnd() * 0.09;
    const path = c => { c.beginPath(); c.moveTo(x, y); c.quadraticCurveTo(x + Math.cos(a) * len / 2 - Math.sin(a) * bend, y + Math.sin(a) * len / 2 + Math.cos(a) * bend, x + Math.cos(a) * len, y + Math.sin(a) * len); c.stroke(); };
    g.strokeStyle = light ? 'rgba(255,252,244,' + al + ')' : 'rgba(150,120,80,' + al * 0.8 + ')'; g.lineWidth = 0.5 + rnd() * 0.7; path(g);
    hh.strokeStyle = light ? 'rgba(190,190,190,.55)' : 'rgba(80,80,80,.35)'; hh.lineWidth = 1.2; path(hh);
  }
  const img = g.getImageData(ox, oy, w, h), d = img.data;
  for (let i = 0; i < d.length; i += 4) { const n = (rnd() - 0.5) * 7; d[i] += n; d[i + 1] += n; d[i + 2] += n * 0.9; }
  g.putImageData(img, ox, oy);
  g.restore(); hh.restore();
}

/* ───────────── a Phillips head, zinc-yellowed (top view) ───────────── */
export function screwMaps(n = 256) {
  const [cc, g] = canvas(n, n), [rc, r] = canvas(n, n), [hc, hh] = canvas(n, n), m = n / 2, rnd = seeded(91);
  const gr = g.createRadialGradient(m, m, 0, m, m, m); gr.addColorStop(0, '#cfc7b5'); gr.addColorStop(0.8, '#b3a990'); gr.addColorStop(1, '#7f7563');
  g.fillStyle = gr; g.fillRect(0, 0, n, n);
  for (let i = 0; i < 400; i++) { const a = rnd() * 6.283, rad = rnd() * m * 0.9; g.fillStyle = 'rgba(' + (rnd() < 0.5 ? '255,250,235' : '60,50,35') + ',' + (0.05 + rnd() * 0.08) + ')'; g.fillRect(m + Math.cos(a) * rad, m + Math.sin(a) * rad, 2, 2); }
  r.fillStyle = 'rgb(95,95,95)'; r.fillRect(0, 0, n, n);
  const hg = hh.createRadialGradient(m, m, 0, m, m, m); hg.addColorStop(0, '#fff'); hg.addColorStop(1, '#888'); hh.fillStyle = hg; hh.fillRect(0, 0, n, n);
  const cross = (c, wdt, len, fill) => { c.save(); c.translate(m, m); c.fillStyle = fill; for (const a of [0, Math.PI / 2]) { c.save(); c.rotate(a); c.beginPath(); c.moveTo(-len, -wdt * 0.6); c.lineTo(-wdt * 0.5, -wdt); c.lineTo(wdt * 0.5, -wdt); c.lineTo(len, -wdt * 0.6); c.lineTo(len, wdt * 0.6); c.lineTo(wdt * 0.5, wdt); c.lineTo(-wdt * 0.5, wdt); c.lineTo(-len, wdt * 0.6); c.closePath(); c.fill(); c.restore(); } c.restore(); };
  hh.save(); hh.filter = 'blur(3px)'; cross(hh, n * 0.075, n * 0.34, '#333'); hh.restore(); cross(hh, n * 0.045, n * 0.3, '#000');
  g.save(); g.filter = 'blur(1.5px)'; cross(g, n * 0.08, n * 0.35, 'rgba(70,60,45,.85)'); g.restore(); cross(g, n * 0.045, n * 0.3, 'rgba(25,20,14,.95)');
  r.save(); r.filter = 'blur(2px)'; cross(r, n * 0.08, n * 0.35, 'rgb(170,170,170)'); r.restore();
  return { color: cc, rough: rc, height: hc };
}

/* ───────────── the window's printed minute scale (white on clear: the alpha is the print) ───────────── */
export function windowMarks(Wm, Hm, S) {
  const w = Math.round(Wm * S), h = Math.round(Hm * S), [c, g] = canvas(w, h);
  g.fillStyle = '#fff';
  const y = h - 2.1 * S;
  for (let i = 0; i <= 12; i++) { const x = w * 0.5 + (i - 6) * 2.0 * S, big = i % 3 === 0; g.globalAlpha = big ? 0.9 : 0.6; g.fillRect(x - 0.09 * S, y - (big ? 1.4 : 0.8) * S, 0.18 * S, (big ? 1.4 : 0.8) * S); }
  g.globalAlpha = 0.85; g.font = (1.1 * S) + 'px ' + PRINT; g.textAlign = 'center';
  ['30', '15', '0', '15', '30'].forEach((t, i) => g.fillText(t, w * 0.5 + (i * 3 - 6) * 2.0 * S, y - 1.75 * S));
  return c;
}

/* ───────────── the keys' tops: rew, play, pause, stop, ff, and a plain cell for their sides; debossed signs ───────────── */
const KEYCELLS = 6;
function signs(g, cell, fill) {
  g.fillStyle = fill;
  const tri = (x, y, s, dir = 1) => { g.beginPath(); g.moveTo(x - s * 0.45 * dir, y - s * 0.55); g.lineTo(x + s * 0.55 * dir, y); g.lineTo(x - s * 0.45 * dir, y + s * 0.55); g.closePath(); g.fill(); };
  const cx = i => i * cell + cell / 2, cy = cell / 2, s = cell * 0.2;
  tri(cx(0) - s * 0.5, cy, s, -1); tri(cx(0) + s * 0.5, cy, s, -1);
  tri(cx(1) + s * 0.05, cy, s * 1.15);
  g.fillRect(cx(2) - s * 0.55, cy - s * 0.6, s * 0.36, s * 1.2); g.fillRect(cx(2) + s * 0.19, cy - s * 0.6, s * 0.36, s * 1.2);
  g.fillRect(cx(3) - s * 0.5, cy - s * 0.5, s, s);
  tri(cx(4) - s * 0.5, cy, s); tri(cx(4) + s * 0.5, cy, s);
}
export function keyAtlas(base, ink, cell = 256) {
  const [c, g] = canvas(cell * KEYCELLS, cell), rnd = seeded(3);
  g.fillStyle = base; g.fillRect(0, 0, c.width, c.height);
  for (let i = 0; i < 1600; i++) { g.fillStyle = 'rgba(' + (rnd() < 0.5 ? '255,255,255' : '0,0,0') + ',' + (0.02 + rnd() * 0.03) + ')'; g.fillRect(rnd() * c.width, rnd() * c.height, 2, 2); }
  // the cell's edge a shade lighter (the cap's rounded rim catching the light: the top is drawn inset of it)
  for (let i = 0; i < KEYCELLS; i++) { const gr = g.createRadialGradient(i * cell + cell / 2, cell / 2, cell * 0.3, i * cell + cell / 2, cell / 2, cell * 0.72); gr.addColorStop(0, 'rgba(255,250,240,0)'); gr.addColorStop(1, 'rgba(255,250,240,.10)'); g.fillStyle = gr; g.fillRect(i * cell, 0, cell, cell); }
  g.save(); g.filter = 'blur(0.8px)'; signs(g, cell, ink); g.restore();
  return c;
}
export function keyHeight(cell = 256) {
  const [c, g] = canvas(cell * KEYCELLS, cell);
  g.fillStyle = '#fff'; g.fillRect(0, 0, c.width, c.height);
  g.save(); g.filter = 'blur(2.2px)'; signs(g, cell, '#000'); g.restore();
  return c;
}

/* ───────────── portable's grafts: the moulded micro-texture, the packs' wound edges, the glass's reflection ───────────── */
/** An orange peel and a few tiny pits moulded into ABS: a tiling height field. */
export function microHeight(seed) {
  const W = 256, n1 = vnoise(seed, 32), n2 = vnoise(seed + 1, 64), n3 = vnoise(seed + 2, 128), h = new Float32Array(W * W), r = seeded(seed + 9);
  for (let y = 0; y < W; y++) for (let x = 0; x < W; x++) h[y * W + x] = 0.55 * n1(x / 8, y / 8) + 0.3 * n2(x / 4, y / 4) + 0.15 * n3(x / 2, y / 2);
  for (let i = 0; i < 260; i++) { const cx = r() * W | 0, cy = r() * W | 0; for (let dy = -1; dy <= 1; dy++) for (let dx = -1; dx <= 1; dx++) h[((cy + dy + W) % W) * W + (cx + dx + W) % W] -= (dx || dy ? 0.25 : 0.6); }
  let lo = 9, hi = -9; for (const v of h) { lo = Math.min(lo, v); hi = Math.max(hi, v); }
  const [c, g] = canvas(W, W), id = g.createImageData(W, W);
  for (let i = 0; i < W * W; i++) { const v = (h[i] - lo) / (hi - lo) * 255; id.data[i * 4] = id.data[i * 4 + 1] = id.data[i * 4 + 2] = v; id.data[i * 4 + 3] = 255; }
  g.putImageData(id, 0, 0);
  return c;
}
/** The packs' faces: the tape's wound edges ring by ring, warm oxide brown; [colour, roughness] in (angle, radius). */
export function packFace() {
  const W = 128, H = 512, [c, g] = canvas(W, H), [rc, rg] = canvas(W, H), id = g.createImageData(W, H), rid = rg.createImageData(W, H), r = seeded(51), n = vnoise(52, 8);   // (8 × 16 px: round the reel with no seam)
  const ring = new Float32Array(H); for (let i = 0; i < H; i++) ring[i] = r();
  const put = (a, o, R, G, B) => { a[o] = R; a[o + 1] = G; a[o + 2] = B; a[o + 3] = 255; };
  for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) {
    const rr2 = ring[y] * 0.6 + ring[(y + 1) % H] * 0.4, az = n(x / 16, y / 40), b = 0.86 + rr2 * 0.22 + (az - 0.5) * 0.08, o = (y * W + x) * 4;
    put(id.data, o, 104 * b, 68 * b, 42 * b);                                     // #683f28 … (oxide brown, warm)
    const ro = 70 + rr2 * 70 + (az - 0.5) * 40; put(rid.data, o, ro, ro, ro);
  }
  g.putImageData(id, 0, 0); rg.putImageData(rid, 0, 0);
  return { color: c, rough: rc };
}
/** The window's reflection layer: one soft light band, dust, hairline scratches (white on black: added light). */
export function sheenFace(seed, band = 1) {
  const W = 512, [c, g] = canvas(W, W), r = seeded(seed);
  g.fillStyle = '#000'; g.fillRect(0, 0, W, W);
  if (band) {
    g.save(); g.translate(W * 0.36, W * 0.5); g.rotate(-0.62);
    const gr = g.createLinearGradient(-W * 0.22, 0, W * 0.22, 0);
    gr.addColorStop(0, 'rgba(255,240,220,0)'); gr.addColorStop(0.35, 'rgba(255,240,220,' + 0.22 * band + ')'); gr.addColorStop(0.5, 'rgba(255,244,228,' + 0.34 * band + ')'); gr.addColorStop(0.62, 'rgba(255,240,220,' + 0.16 * band + ')'); gr.addColorStop(1, 'rgba(255,240,220,0)');
    g.fillStyle = gr; g.fillRect(-W * 0.22, -W, W * 0.44, W * 2);
    g.restore();
  }
  for (let i = 0; i < 420; i++) { g.fillStyle = 'rgba(255,248,236,' + (0.15 + r() * 0.45) + ')'; g.beginPath(); g.arc(r() * W, r() * W, 0.4 + r() * r() * 1.4, 0, 7); g.fill(); }
  g.lineCap = 'round';
  for (let i = 0; i < 26; i++) {
    const x = r() * W, y = r() * W, a = r() * 6.283, l = 20 + r() * 90; g.strokeStyle = 'rgba(255,248,236,' + (0.08 + r() * 0.16) + ')'; g.lineWidth = 0.5 + r() * 0.6;
    g.beginPath(); g.moveTo(x, y); g.quadraticCurveTo(x + Math.cos(a + 0.3) * l / 2, y + Math.sin(a + 0.3) * l / 2, x + Math.cos(a) * l, y + Math.sin(a) * l); g.stroke();
  }
  return c;
}

/** Every picture: { name: [canvas, kind] }, kind 'color' (lossy), 'data' (lossy, not colour) or 'exact' (lossless). */
export async function all() {
  await document.fonts.load('40px "Gowun Dodum"', 'SUMMER MEMORIES SIDE C-60 NORMAL POSITION TYPE I 0 15 30 A 60 □■·');
  await document.fonts.ready;
  const out = {};
  const face = faceMaps(10.2);                                                  // 1024 × 651
  out['shell-col'] = [face.color, 'color']; out['shell-rgh'] = [face.rough, 'data']; out['shell-nor'] = [normalFrom(face.height, 2.2), 'exact'];
  const lab = labelBase(1024 / CAS.LABEL.w);                                    // 1024 × 1092 (A over B)
  out['label-col'] = [lab.color, 'color']; out['label-nor'] = [normalFrom(lab.height, 1.6), 'data'];
  const scr = screwMaps(256);
  out['screw-col'] = [scr.color, 'color']; out['screw-rgh'] = [scr.rough, 'data']; out['screw-nor'] = [normalFrom(scr.height, 5), 'exact'];
  out['window'] = [windowMarks(60, 18, 16), 'exact'];
  out['keys-cream'] = [keyAtlas('#f1e5cf', INK), 'color']; out['keys-terra'] = [keyAtlas('#bd6849', '#f6ecdb'), 'color'];
  out['keys-nor'] = [normalFrom(keyHeight(), 2.4), 'exact'];
  out['micro-nor'] = [normalFrom(microHeight(3), 1.6, true), 'exact'];
  const pk = packFace();
  out['pack-col'] = [pk.color, 'color']; out['pack-rgh'] = [pk.rough, 'data'];
  out['sheen'] = [sheenFace(202, 0.6), 'color'];
  return out;
}
