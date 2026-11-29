/*
  들퍼레's cassette deck in three.js (준: "따뜻한 추억에 어울리는 카세트를 3d로 만들고"), drawn over tape.js's 2D deck in the same box,
  from tape.js's own table (window.__gyTape.LAY) and state (__gyTape.state()): the turntable's companion under the same lamp, in
  the same listening room, seen from the same straight-down vantage, so the two read as one hi-fi.

  What is drawn (look3d of the design, in engine/story/engine3d/GRAPHICS.md's order):
    ① light: the turntable's own lamp (deck3d.js: up and to the left, its pool fading toward the bottom right, soft VSM shadows
       baked once) and its room (kit3d.js room(): the crisp ceiling panel, the lamp's shade, the felt walls), with the ceiling
       over this machine lit softly, so its flat brushed plate and satin keys show they are metal (a flat plate seen from straight
       above mirrors only what is right over it); tone mapping the turntable's softened Neutral;
    ② parts that meet: the walnut case around a brushed aluminium top plate; the cassette's well cut into it (black flock, its
       walls catching the lamp); the smoked acrylic door over the whole well, hinged at its back (two chrome barrels), the
       deck's chrome head, its capstan and the black rubber pinch roller on its satin arm under it at the tape; five piano keys
       standing up through their slot, pivoting at their back; a three-drum counter in a chrome bezel; the amber display behind
       glass; the PLAY and PAUSE lamps; a brass nameplate on the walnut lip; a hexagonal pencil worn down, lying on the plate;
    ③ surfaces: the walnut scan under lacquer, the plate brushed along its length, satin aluminium keys with black enamel signs,
       the cassette's ivory shell (a little yellowed, lighter where hands wore it, its parting line, its window, five Phillips
       screws, one tarnished, the write-protect tabs broken out), its cream paper label with the face's songs in blue ballpoint
       (each line a little askew, each letter off its line, written twice over for the ink's weight), through the window the
       white hubs turning on the deck's dark spindles and the chocolate packs of tape, their radii from the place in the face;
    ④ nothing repeats: one picture of each surface, dust and wear where a seeded hand put them;
    ⑥ no stair-steps: the bakes at twice the size (or 4× MSAA), rounded edges, mipmaps, anisotropic filtering.

  What keeps it light on a phone (as deck3d.js):
    - nothing is made before the cassette is seen: three.js and kit3d.js are read, the light baked and the canvas made once the
      piece's frames have kept coming for 0.7 s with the cassette in view (a page out of the launcher's sight gets none) and the
      home screen not saying it is hidden;
    - the light is baked: A, the deck without its cassette (walnut, plate, print, well, slot, bezels, the head, the pen …), once,
      and O, the cassette and its door alone on a clear picture, laid over what moves under them (the packs, the hubs, the
      spindles, the pinch roller), again only when the label or the size changes; what moves over them (the keys, the counter's
      drums, the lamps) is drawn live. While the cassette or its door moves (≤ 1.2 s: a swap, a turn, the door) they are drawn
      live too. About 15 draws a frame;
    - a frame is drawn only when something drawn changes (the hubs by half a degree, a pack by a twentieth of a unit, a key, the
      door, the counter, a lamp): nothing while stopped, two a second while paused (the PAUSE lamp's blink), at most 30 while the
      tape moves; at most 2 device pixels per CSS pixel (fewer, then the 2D deck, when the phone cannot keep up);
    - nothing is drawn while the cassette is not seen (the turntable chosen, another tab, scrolled away, the page hidden or out of
      the launcher's sight), and after 30 s unseen everything it holds on the GPU is let go (the context too), on the launcher's
      next page as well, where no frames come at all (a timer of its own looks); seen again, it is made again;
    - when it gives up (no WebGL2, too slow, an error), the 2D deck under it is the deck again, and the app hears why once (d=tape);
      too slow is judged only from pictures of something moving (a paused tape's lamp blinks twice a second on purpose);
    - not yet: the 3D turntable (deck3d.js) once made keeps its own context and bakes while the cassette is chosen (it lets go
      only when it gives up); giving it the same sleep is a step of its own, behind its own checks.

  The hubs turn at the speed the tape gives them (4.76 cm/s on the radius of their pack), counter-clockwise seen from above while
  it plays or winds on, clockwise while it winds back, at most 25° a picture (six teeth never read backwards; past 15° a
  picture a blur shows them spinning). The DOM keys, the counter's reset, the door's box and the amber window's words stay
  over the canvas (see-through), so everything is pressed and read as in the 2D deck.

  Coordinates: one unit is one unit of tape.js's LAY (1000 × 780 over the box; 1 mm = 6.37 units), x = its x, z = its z (down
  the screen), y up; the top plate is y = 0. The camera looks straight down from above the box's middle with the field of view
  that makes y = 0 fill it exactly.
*/
const G = window.__gy, L = G && G.lp, TP = window.__gyTape, box = document.getElementById('gyTape');
// (test: checks' handles — probe, bench, pose, off, lost — and noRender, slow, releaseMs, adaptEvery, which only a check uses)
const OPT = Object.assign({ adapt: true, fps: 30, slow: [55, 80], releaseMs: 30000 }, window.__GY_TAPE || {});
if (!OPT.test) { delete OPT.noRender; delete OPT.adaptEvery; OPT.slow = [55, 80]; OPT.releaseMs = 30000; }
/** How many pictures in a row of moving parts before the frame times are looked at (a check makes it shorter). */
const EVERY = OPT.adaptEvery > 0 ? Math.round(OPT.adaptEvery) : 60;
const D2R = Math.PI / 180, CAM_H = 3000, ASSET = '/__gyeot/addon/';
const stats = { css: null, prep: {}, frames: 0, work: [], gaps: [], pr: 0, w: 0, h: 0, calls: 0, triangles: 0, programs: 0, reported: false, releases: 0 };
const api = window.__gyTapeDeck = { ready: false, started: false, css: null, draws: 0, bakes: 0, opt: OPT, stats: () => summary() };
export default api;

let THREE = null, K = null;
/** Heights (y): the walnut's top, the plate's, the cassette's top and bottom, the well's floor, the keys' tops, the door's. */
const Y = { wood: 6, plate: 0, casTop: -6, casBot: -82, casMid: -44, floor: -88, slot: -32, key: 22, door: 6.5, drum: -5, packs: -46, hubs: -41 };
// (a swapped tape slides out to the left, over the walnut and away: never under the amber window's words or the keys)
const MOVE = { lift: 54, eject: 34, slide: -640, doorOpen: 24 };
/** How bright the ceiling over the machine is (kit3d room's o.over): enough to show the plate is metal, not so much the lamp's pool goes. */
// (under the turntable's own lamp in its own dim room: low, the plate a satin metal there, not a bright product shot)
const OVER = OPT.test && OPT.over != null ? OPT.over : 0.12;

function summary() {
  const s = stats, w = s.work.slice().sort((a, b) => a - b), g = s.gaps.slice().sort((a, b) => a - b);
  const mean = a => a.length ? a.reduce((x, y) => x + y, 0) / a.length : 0, p95 = a => a.length ? a[Math.min(a.length - 1, Math.floor(a.length * 0.95))] : 0;
  return { css: s.css, frames: s.frames, avg: +mean(w).toFixed(2), p95: +p95(w).toFixed(2), gapAvg: +mean(g).toFixed(2), gapP95: +p95(g).toFixed(2),
    fps: g.length ? +(1000 / mean(g)).toFixed(1) : 0, pr: s.pr, w: s.w, h: s.h, resized: s.resized || 0, calls: s.calls, triangles: s.triangles, programs: s.programs,
    prep: s.prep, releases: s.releases, bakes: api.bakes };
}

/* ───────────────────────────── pictures ───────────────────────────── */

const SERIF = '"Iowan Old Style","Palatino Linotype",Palatino,P052,"Book Antiqua",Georgia,serif';
const HAND = '"Nanum Pen Script","Gamja Flower","Segoe Print","Bradley Hand","Dancing Script","Comic Sans MS",cursive,"Noto Sans CJK KR","Noto Sans KR",sans-serif';
/** Letters a phone writes in its own print, not a script (Korean, Japanese, Chinese, full width). */
const WIDE = /[ᄀ-ᇿ　-鿿가-힯＀-￯]/;

/** Brushed aluminium along x: its colour (fine streaks a shade lighter or darker) and roughness (G), one picture each. */
function brushed(W, H, seed) {
  const [c, g] = K.canvas2d(W, H), [m, h] = K.canvas2d(W, H), rnd = K.seeded(seed);
  g.fillStyle = '#a49d90'; g.fillRect(0, 0, W, H);                             // (a warm satin aluminium, a shade toward champagne)
  h.fillStyle = 'rgb(0,84,255)'; h.fillRect(0, 0, W, H);                       // G roughness 0.33, B metal 1
  for (let i = 0; i < H * 1.6; i++) {
    const y = rnd() * H, x = rnd() * W * 0.6 - W * 0.2, len = W * (0.3 + rnd() * 0.9), lt = rnd() < 0.5, a = 0.02 + rnd() * 0.07;
    g.fillStyle = lt ? 'rgba(255,255,255,' + a + ')' : 'rgba(40,44,50,' + a * 0.8 + ')'; g.fillRect(x, y, len, 0.5 + rnd() * 1.1);
    h.fillStyle = lt ? 'rgba(0,60,255,' + a * 2 + ')' : 'rgba(0,120,255,' + a * 2 + ')'; h.fillRect(x, y, len, 0.5 + rnd() * 1.1);
  }
  return [K.tex(c, { aniso: 16 }), K.tex(m, { srgb: false, aniso: 16 })];
}

/** The plate's printing in black enamel (small caps) and the walnut's shade where the plate meets it; RGB the ink, A where. */
function printLayer(W, LAY) {
  const k = W / 1000, H = Math.round(780 * k), [c, g] = K.canvas2d(W, H);
  g.scale(k, k);
  const say = (t, x, y, size, ls, align) => { g.font = size + 'px ' + SERIF; g.textAlign = align || 'left'; g.textBaseline = 'alphabetic'; if ('letterSpacing' in g) g.letterSpacing = (ls || 0) + 'px'; g.fillText(t, x, y); };
  g.fillStyle = '#0e0e10';
  // (the legends at sizes a phone can read: 18 units is 7 px on a 412 px screen)
  say('STEREO CASSETTE DECK', 60, 532, 16, 2.4); say('AUTO STOP · 4.76 cm/s', 744, 532, 16, 2.4, 'right');
  const [cx, cz] = LAY.counter;
  say('TAPE COUNTER', cx, cz - 10, 18, 1.8);
  say('RESET', LAY.reset[0] - 18, LAY.reset[1] + 6, 18, 1.4, 'right');
  say('PLAY', LAY.leds.play[0] + 15, LAY.leds.play[1] + 6, 18, 1.4); say('PAUSE', LAY.leds.pause[0] + 15, LAY.leds.pause[1] + 6, 18, 1.4);
  // thin printed rules: under the well and round the keys' slot
  g.strokeStyle = 'rgba(22,22,25,.55)'; g.lineWidth = 1.1;
  g.beginPath(); g.moveTo(60, 512); g.lineTo(744, 512); g.stroke();
  g.beginPath(); g.moveTo(LAY.display[0], 400); g.lineTo(LAY.display[0] + LAY.display[2], 400); g.stroke();
  return K.tex(c);
}
/** Soft dark where the room's light cannot reach: into the well, round the slot and the bezels, under the walnut's lip. */
function shadeLayer(W, LAY) {
  const k = W / 1000, H = Math.round(780 * k), [c, g] = K.canvas2d(W, H);
  g.scale(k, k);
  const blob = (draw, blur, a) => { g.save(); g.filter = 'blur(' + (blur * k).toFixed(1) + 'px)'; g.fillStyle = 'rgba(0,0,0,' + a + ')'; g.strokeStyle = 'rgba(0,0,0,' + a + ')'; g.beginPath(); draw(); g.restore(); };
  const [wx, wz, ww, wd] = LAY.well;
  // the plate's edge round the well and the slot (a lip the light falls past), the walnut's inner edge
  blob(() => { g.lineWidth = 9; K.rrect(g, wx - 3, wz - 3, ww + 6, wd + 6, 14); g.stroke(); }, 5, 0.35);
  blob(() => { g.lineWidth = 8; K.rrect(g, 45, 547, 710, 166, 12); g.stroke(); }, 4, 0.4);
  blob(() => { g.lineWidth = 10; K.rrect(g, 22, 28, 956, 722, 13); g.stroke(); }, 4, 0.45);
  const [cx, cz, cw, cd] = LAY.counter, [dx, dz, dw, dd] = LAY.display;
  blob(() => { g.lineWidth = 7; K.rrect(g, cx - 4, cz - 4, cw + 8, cd + 8, 9); g.stroke(); g.beginPath(); K.rrect(g, dx - 4, dz - 4, dw + 8, dd + 8, 10); g.stroke(); }, 3, 0.3);
  return K.tex(c);
}
/** The keys' tops, five in a row: satin aluminium brushed across, the sign and the word in black enamel; [colour, metal/rough]. */
const KEYSIGN = {
  rew: 'M11 3v10L4 8zM20 3v10l-7-5z', play: 'M8 3v10l9-5z', ff: 'M4 3v10l7-5zM13 3v10l7-5z',
  stop: 'M2.5 4h7.5v7.5H2.5zM13.5 9.6l4.75-6.1 4.75 6.1zM13.5 11h9.5v1.9h-9.5z', pause: 'M7.5 3h3.2v10H7.5zM13.3 3h3.2v10h-3.2z' };
const KEYWORD = { rew: ['REW'], play: ['PLAY'], ff: ['F.FWD'], stop: ['STOP', 'EJECT'], pause: ['PAUSE'] };
function keyFaces(keys) {
  const CW = 256, CH = 290, W = CW * keys.length, [c, g] = K.canvas2d(W, CH), [m, h] = K.canvas2d(W, CH), rnd = K.seeded(13);
  h.fillStyle = 'rgb(0,82,255)'; h.fillRect(0, 0, W, CH);                         // satin aluminium: rough 0.32, metal
  keys.forEach((key, i) => {
    const x0 = i * CW;
    const gr = g.createLinearGradient(0, 0, 0, CH); gr.addColorStop(0, '#b8bbbf'); gr.addColorStop(0.55, '#9b9fa5'); gr.addColorStop(1, '#7b8189');
    g.fillStyle = gr; g.fillRect(x0, 0, CW, CH);
    for (let x = 0; x < CW; x += 1.5) { g.fillStyle = rnd() < 0.5 ? 'rgba(255,255,255,' + (0.04 + rnd() * 0.07) + ')' : 'rgba(0,0,0,' + (0.02 + rnd() * 0.04) + ')'; g.fillRect(x0 + x, 0, 1, CH); }
    // the sign (a 24 × 16 drawing) and the word, black enamel (not metal: they stay black whatever the room shows in the key)
    const draw = (ctx, fill) => {
      ctx.save(); ctx.translate(x0 + CW / 2 - 52, 56); ctx.scale(4.35, 4.35); ctx.fillStyle = fill; ctx.fill(new Path2D(KEYSIGN[key])); ctx.restore();
      ctx.save(); ctx.fillStyle = fill; ctx.textAlign = 'center'; ctx.textBaseline = 'middle'; if ('letterSpacing' in ctx) ctx.letterSpacing = '5px';
      const words = KEYWORD[key];
      ctx.font = '600 ' + (words.length > 1 ? 29 : 33) + 'px ' + SERIF;
      words.forEach((w, j) => ctx.fillText(w, x0 + CW / 2 + 2, (words.length > 1 ? 172 : 190) + j * 36));
      ctx.restore();
    };
    draw(g, '#17181b'); draw(h, 'rgb(0,150,0)');
  });
  return [K.tex(c, { aniso: 8 }), K.tex(m, { srgb: false, aniso: 8 })];
}
/** The counter's drum: the ten digits round it (white on black), each drawn upside down (the drum's band runs down the picture). */
function drumFace() {
  const W = 128, H = 1280, [c, g] = K.canvas2d(W, H);
  g.fillStyle = '#121213'; g.fillRect(0, 0, W, H);
  g.font = '500 96px ' + SERIF; g.textAlign = 'center'; g.textBaseline = 'middle'; g.fillStyle = '#f2efe6';
  for (let k = 0; k < 10; k++) { g.save(); g.translate(W / 2, H * (1 - (k + 0.5) / 10)); g.scale(1, -1); g.fillText(String(k), 0, 6); g.restore(); }
  const t = K.tex(c, { aniso: 8 }); t.wrapT = THREE.RepeatWrapping;
  return t;
}
/** The amber window's glass: dark amber, lit from behind in its middle (the DOM's words stand on it). */
function amberFace() {
  const W = 256, H = 212, [c, g] = K.canvas2d(W, H);
  const gr = g.createRadialGradient(W / 2, H * 0.55, 8, W / 2, H * 0.55, W * 0.72);
  gr.addColorStop(0, '#7a420c'); gr.addColorStop(0.55, '#3a1d05'); gr.addColorStop(1, '#130802');
  g.fillStyle = gr; g.fillRect(0, 0, W, H);
  return K.tex(c);
}
/** The hub's top: white nylon, a soft ring at its rim, the leader's clamp in it, the six teeth's edge a shade darker. */
function hubFace() {
  const N = 256, [c, g] = K.canvas2d(N, N), s = N / 140, o = N / 2;
  g.fillStyle = '#f2eee5'; g.fillRect(0, 0, N, N);
  const gr = g.createRadialGradient(o, o, 20 * s, o, o, 70 * s); gr.addColorStop(0, 'rgba(0,0,0,.08)'); gr.addColorStop(0.5, 'rgba(0,0,0,0)'); gr.addColorStop(0.9, 'rgba(255,255,255,.25)'); gr.addColorStop(1, 'rgba(120,110,95,.35)');
  g.fillStyle = gr; g.fillRect(0, 0, N, N);
  g.strokeStyle = 'rgba(150,140,120,.45)'; g.lineWidth = 1.4 * s; g.beginPath(); g.arc(o, o, 63 * s, 0, Math.PI * 2); g.stroke();
  g.fillStyle = '#bdb6a6'; g.fillRect(o + 45 * s, o - 6.5 * s, 21 * s, 13 * s); g.fillStyle = '#9d9585'; g.fillRect(o + 47 * s, o - 3 * s, 17 * s, 6 * s);
  g.strokeStyle = 'rgba(110,100,85,.4)'; g.lineWidth = 1.2 * s; g.beginPath(); g.arc(o, o, 30 * s, 0, Math.PI * 2); g.stroke();
  return K.tex(c);
}
/** The cassette's shell, seen from above: ivory, a little yellowed, lighter where hands wore its corners, its parting line, a few marks. */
function shellFace(LAY) {
  const [x, z, w, d] = LAY.tape, s = 2, W = w * s, H = d * s, [c, g] = K.canvas2d(W, H), rnd = K.seeded(901);
  const gr = g.createLinearGradient(0, 0, W * 0.3, H); gr.addColorStop(0, '#e7dec7'); gr.addColorStop(0.55, '#dcd1b6'); gr.addColorStop(1, '#cdc0a0');
  g.fillStyle = gr; g.fillRect(0, 0, W, H);
  // the yellowing, deeper toward the middle of the long edges (where the sun through the case fell), the worn corners lighter
  g.globalCompositeOperation = 'multiply';
  for (const [cx, cz, r, a] of [[0.5, 0.05, 0.6, 0.06], [0.5, 0.95, 0.55, 0.05], [0.15, 0.5, 0.35, 0.04]]) {
    const yg = g.createRadialGradient(cx * W, cz * H, 0, cx * W, cz * H, r * W); yg.addColorStop(0, 'rgba(214,180,110,' + a * 4 + ')'); yg.addColorStop(1, 'rgba(214,180,110,0)');
    g.fillStyle = yg; g.fillRect(0, 0, W, H);
  }
  g.globalCompositeOperation = 'source-over';
  for (const [cx, cz] of [[0, 0], [W, 0], [0, H], [W, H]]) {
    const wg = g.createRadialGradient(cx, cz, 0, cx, cz, 46 * s); wg.addColorStop(0, 'rgba(255,251,240,.6)'); wg.addColorStop(1, 'rgba(255,251,240,0)');
    g.fillStyle = wg; g.fillRect(0, 0, W, H);
  }
  // a fine speckle (the plastic's own grain) and a few hairline scratches
  for (let i = 0; i < 2600; i++) { g.fillStyle = rnd() < 0.5 ? 'rgba(255,255,255,.08)' : 'rgba(90,70,40,.06)'; g.fillRect(rnd() * W, rnd() * H, 1 + rnd() * 1.5, 1 + rnd() * 1.5); }
  g.strokeStyle = 'rgba(120,100,70,.08)'; g.lineWidth = 0.6;
  for (let i = 0; i < 6; i++) { const sx = rnd() * W, sz = rnd() * H, a = rnd() * Math.PI, l = 20 + rnd() * 60; g.beginPath(); g.moveTo(sx, sz); g.lineTo(sx + Math.cos(a) * l, sz + Math.sin(a) * l); g.stroke(); }
  // the parting line of its two halves round the edge, and a shade of grime along the front where fingers held it
  g.strokeStyle = 'rgba(140,120,85,.35)'; g.lineWidth = 1.4; g.beginPath(); K.rrect(g, 5 * s, 5 * s, W - 10 * s, H - 10 * s, 11 * s); g.stroke();
  const fg = g.createLinearGradient(0, H - 70 * s, 0, H); fg.addColorStop(0, 'rgba(120,96,60,0)'); fg.addColorStop(1, 'rgba(120,96,60,.12)'); g.fillStyle = fg; g.fillRect(0, H - 70 * s, W, 70 * s);
  // moulded marks: the type and the arrows by the window
  g.font = 'italic ' + (12 * s) + 'px ' + SERIF; g.fillStyle = 'rgba(110,95,70,.55)'; if ('letterSpacing' in g) g.letterSpacing = (1.6 * s) + 'px';
  g.fillText('NORMAL · 120 μs', 30 * s, (d - 30) * s);
  g.fillText('TYPE I', (w - 110) * s, (d - 30) * s);
  return K.tex(c, { aniso: 8 });
}
/**
 * The label: cream paper, its printing (two stripes in the piece's burgundy and mustard, faint ruled lines, the face's box,
 * the C-length) and, in blue ballpoint, the title and the songs of the face (tape.js label(): each tape dubbed at home is
 * written on by hand). Each line a little askew, each letter a little off its line and turned, the whole written twice 0.4
 * units apart (the pen's weight). Redrawn only when the face or the tape changes.
 */
function labelCanvas(lab, LAY, old) {
  const [lx, lz, lw, ld] = LAY.label, [wx, wz, ww, wd] = LAY.window, k = 2.7, W = Math.round(lw * k), H = Math.round(ld * k);
  const [c, g] = old && old.width === W ? [old, old.getContext('2d')] : K.canvas2d(W, H);
  const rnd = K.seeded([...String(lab.key)].reduce((h, ch) => (h * 31 + ch.charCodeAt(0)) % 2147483646, 7) + 1);
  g.setTransform(k, 0, 0, k, 0, 0);
  const pg = g.createLinearGradient(0, 0, 0, ld); pg.addColorStop(0, '#efe5cf'); pg.addColorStop(1, '#e2d5b8');
  g.fillStyle = pg; g.fillRect(0, 0, lw, ld);
  // the paper's age: a warmer edge, a fibre
  const eg = g.createRadialGradient(lw / 2, ld / 2, ld * 0.35, lw / 2, ld / 2, lw * 0.62); eg.addColorStop(0, 'rgba(200,170,110,0)'); eg.addColorStop(1, 'rgba(200,165,100,.22)');
  g.fillStyle = eg; g.fillRect(0, 0, lw, ld);
  const fr = K.seeded(5);
  for (let i = 0; i < 2600; i++) { const fx = fr() * lw, fz = fr() * ld, a = fr() * Math.PI; g.strokeStyle = fr() < 0.5 ? 'rgba(255,255,255,.12)' : 'rgba(120,100,60,.08)'; g.lineWidth = 0.25;
    g.beginPath(); g.moveTo(fx, fz); g.lineTo(fx + Math.cos(a) * (1 + fr() * 3), fz + Math.sin(a) * (1 + fr() * 3)); g.stroke(); }
  // the printing
  const hz = wz - lz, below = wz + wd - lz;
  g.fillStyle = 'rgba(122,42,36,.9)'; g.fillRect(14, hz - 24, lw - 28, 5);
  g.fillStyle = 'rgba(201,162,39,.95)'; g.fillRect(14, hz - 17, lw - 28, 3);
  g.strokeStyle = 'rgba(120,150,180,.38)'; g.lineWidth = 0.9;
  for (const rz of [50, 84, below + 40, below + 68]) { g.beginPath(); g.moveTo(18, rz); g.lineTo(lw - 18, rz); g.stroke(); }
  g.strokeStyle = 'rgba(122,42,36,.95)'; g.lineWidth = 1.6; g.strokeRect(12, 12, 30, 30);
  g.fillStyle = 'rgba(122,42,36,.95)'; g.font = '22px ' + SERIF; g.textAlign = 'center'; g.textBaseline = 'alphabetic'; g.fillText(lab.face, 27, 35);
  g.textAlign = 'right'; g.font = '17px ' + SERIF; if ('letterSpacing' in g) g.letterSpacing = '1.5px'; g.fillText('C-' + lab.cLen, lw - 14, 32);
  g.font = '8.5px ' + SERIF; if ('letterSpacing' in g) g.letterSpacing = '1.4px'; g.fillStyle = 'rgba(122,42,36,.75)'; g.fillText('LOW NOISE · NORMAL BIAS', lw - 16, ld - 8);
  if ('letterSpacing' in g) g.letterSpacing = '0px';
  // the ballpoint
  const fit = (t, size, w) => { g.font = size + 'px ' + HAND; let s = String(t); if (g.measureText(s).width <= w) return s; while (s.length > 1 && g.measureText(s + '…').width > w) s = s.slice(0, -1); return s.trimEnd() + '…'; };
  const line = (text, x, z, size, w) => {
    const t = fit(text, size, w), tilt = (rnd() * 1.2 - 0.6) * D2R;
    g.save(); g.translate(x, z); g.rotate(tilt);
    g.font = size + 'px ' + HAND; g.textAlign = 'left'; g.textBaseline = 'alphabetic';
    let cx = 0, wander = 0;
    // (a letter in a hand's script wanders off its line and turns a little; one in the phone's own print, 한글 here, stays on
    // it, upright and evenly spaced: print shaken letter by letter reads as a jitter, not as a hand; the line is still askew)
    const glyphs = [...t].map(ch => {
      const print = WIDE.test(ch);
      wander = Math.max(-0.6, Math.min(0.6, wander + (rnd() * 2 - 1) * 0.35));
      const gl = { ch, x: cx, dz: print ? 0 : wander, rot: print ? 0 : (rnd() * 2 - 1) * 2.2 * D2R, a: 0.8 + rnd() * 0.18, shear: print ? 0 : /[a-zA-Z0-9.]/.test(ch) ? -0.16 : -0.05 };
      cx += g.measureText(ch).width * (print ? 1 : 0.96 + rnd() * 0.06); return gl; });
    for (const [ox, oz, al] of [[0, 0, 1], [0.4, 0.25, 0.45]]) {
      for (const q of glyphs) {
        g.save(); g.translate(q.x + ox, q.dz + oz); g.rotate(q.rot); g.transform(1, 0, q.shear, 1, 0, 0);
        g.fillStyle = 'rgba(30,48,140,' + (q.a * al).toFixed(3) + ')'; g.fillText(q.ch, 0, 0); g.restore();
      }
    }
    g.restore();
  };
  const songs = lab.lines.map((s, i) => (i + 1) + '. ' + s);
  line(lab.head, 58, 44, 30, lw - 140);
  if (songs[0]) line(songs[0], 22, 78, 23, lw - 44);
  const bz = [below + 36, below + 64];
  if (songs.length <= 3) songs.slice(1, 3).forEach((s, i) => line(s, 22, bz[i], 23, lw - 44));
  else { line(songs[1], 22, bz[0], 21, lw / 2 - 30); line(songs[2], lw / 2 + 6, bz[0], 21, lw / 2 - 30); line(songs[3], 22, bz[1], 21, lw - 44); }
  // a corner lifting a hair off the shell (its shade), a thumb's grey on the paper
  const cg = g.createLinearGradient(lw - 30, ld - 22, lw, ld); cg.addColorStop(0, 'rgba(0,0,0,0)'); cg.addColorStop(1, 'rgba(70,50,20,.16)');
  g.fillStyle = cg; g.fillRect(lw - 40, ld - 30, 40, 30);
  g.setTransform(1, 0, 0, 1, 0, 0);
  return c;
}
/**
 * The window's clear plastic, as a picture over what is under it: the lamp's shade inside its top and left edges (the shell's
 * edge between the lamp and the reels), the room's crisp panel across it as a slanting streak, a faint fingerprint.
 */
function windowFace(LAY) {
  const [, , w, d] = LAY.window, s = 2, W = w * s, H = d * s, [c, g] = K.canvas2d(W, H), rnd = K.seeded(42);
  const sh = (x0, y0, x1, y1, a) => { const gr = g.createLinearGradient(x0, y0, x1, y1); gr.addColorStop(0, 'rgba(8,5,3,' + a + ')'); gr.addColorStop(1, 'rgba(8,5,3,0)'); g.fillStyle = gr; g.fillRect(0, 0, W, H); };
  sh(0, 0, 0, 30 * s, 0.62); sh(0, 0, 26 * s, 0, 0.5); sh(0, H, 0, H - 10 * s, 0.25);
  // the streak: a broad soft band with the panel's frame bar across it, slanting down to the right
  g.save(); g.translate(W * 0.52, H / 2); g.rotate(-1.05);
  const band = g.createLinearGradient(-60 * s, 0, 60 * s, 0);
  band.addColorStop(0, 'rgba(255,255,255,0)'); band.addColorStop(0.15, 'rgba(255,255,255,.16)'); band.addColorStop(0.45, 'rgba(255,255,255,.2)'); band.addColorStop(0.47, 'rgba(255,255,255,.1)');
  band.addColorStop(0.5, 'rgba(255,255,255,.1)'); band.addColorStop(0.52, 'rgba(255,255,255,.17)'); band.addColorStop(0.85, 'rgba(255,255,255,.12)'); band.addColorStop(1, 'rgba(255,255,255,0)');
  g.fillStyle = band; g.fillRect(-60 * s, -H * 2, 120 * s, H * 4); g.restore();
  g.strokeStyle = 'rgba(255,255,255,.05)'; g.lineWidth = 1.2;
  for (let i = 0; i < 8; i++) { g.beginPath(); g.ellipse(W * 0.84, H * 0.62, (5 + i * 4) * s, (3.5 + i * 3) * s, -0.4, 0, Math.PI * 2); g.stroke(); }
  for (let i = 0; i < 14; i++) { g.fillStyle = 'rgba(255,255,255,' + (0.1 + rnd() * 0.2) + ')'; g.beginPath(); g.arc(rnd() * W, rnd() * H, (0.4 + rnd() * 0.8) * s, 0, Math.PI * 2); g.fill(); }
  return K.tex(c);
}
/** The door's smoke has the room on it: the panel as a broad slanting band with its bar, a thumb's smudge, dust. */
function doorFace(LAY) {
  const [x, z, w, d] = LAY.door, s = 1.5, W = Math.round(w * s), H = Math.round(d * s), [c, g] = K.canvas2d(W, H), rnd = K.seeded(5153);
  g.save(); g.translate(W * 0.3, H * 0.45); g.rotate(-0.42);
  const band = g.createLinearGradient(-140 * s, 0, 140 * s, 0);
  band.addColorStop(0, 'rgba(255,250,240,0)'); band.addColorStop(0.1, 'rgba(255,250,240,.1)'); band.addColorStop(0.46, 'rgba(255,250,240,.12)'); band.addColorStop(0.48, 'rgba(255,250,240,.02)');
  band.addColorStop(0.52, 'rgba(255,250,240,.02)'); band.addColorStop(0.54, 'rgba(255,250,240,.11)'); band.addColorStop(0.9, 'rgba(255,250,240,.08)'); band.addColorStop(1, 'rgba(255,250,240,0)');
  g.fillStyle = band; g.fillRect(-140 * s, -H * 2, 280 * s, H * 4); g.restore();
  const sm = g.createRadialGradient(W - 130 * s, H - 80 * s, 2, W - 130 * s, H - 80 * s, 30 * s); sm.addColorStop(0, 'rgba(255,255,255,.07)'); sm.addColorStop(1, 'rgba(255,255,255,0)');
  g.fillStyle = sm; g.fillRect(0, 0, W, H);
  for (let i = 0; i < 46; i++) { g.fillStyle = 'rgba(255,252,245,' + (0.12 + rnd() * 0.3) + ')'; g.beginPath(); g.arc(rnd() * W, rnd() * (H - 40 * s), (0.5 + rnd() * rnd() * 1.6) * s, 0, Math.PI * 2); g.fill(); }
  // a bright edge along its back, where the room's light catches the acrylic's thickness
  g.fillStyle = 'rgba(255,255,255,.18)'; g.fillRect(24 * s, 4 * s, W - 48 * s, 2.5 * s);
  return K.tex(c);
}
/** The cassette's soft shadow on the well's floor: only round its edge (the middle is under the cassette, and the reels show there). */
function shadowFrame(LAY) {
  const [, , w, d] = LAY.tape, m = 60, s = 0.75, W = Math.round((w + 2 * m) * s), H = Math.round((d + 2 * m) * s), [c, g] = K.canvas2d(W, H);
  g.filter = 'blur(' + (13 * s).toFixed(1) + 'px)'; g.fillStyle = 'rgba(0,0,0,.85)'; g.beginPath(); K.rrect(g, m * s, m * s, w * s, d * s, 16 * s); g.fill();
  g.globalCompositeOperation = 'destination-out'; g.filter = 'blur(' + (12 * s).toFixed(1) + 'px)'; g.fillStyle = '#000';
  g.beginPath(); K.rrect(g, (m + 80) * s, (m + 80) * s, (w - 160) * s, (d - 160) * s, 30 * s); g.fill();
  return K.tex(c, { srgb: false });
}

/* ───────────────────────────── the machine ───────────────────────────── */

/** A ring of n teeth: radius r with n teeth to radius rt, each w degrees wide (a hub's drive teeth, a spindle's star). */
function cogs(r, rt, w, n, path = new THREE.Path()) {
  const pts = [];
  for (let i = 0; i < n; i++) {
    const c = (i + 0.5) * 360 / n, a0 = c - w / 2, a1 = c + w / 2, next = (i + 1.5) * 360 / n - w / 2;
    pts.push([rt, a0], [rt, a1], [r, a1]);
    for (let a = a1 + 6; a < next - 1; a += 6) pts.push([r, a]);
    pts.push([r, next]);
  }
  pts.forEach(([rr, a], i) => { const x = rr * Math.cos(a * D2R), y = rr * Math.sin(a * D2R); if (i === 0) path.moveTo(x, y); else path.lineTo(x, y); });
  path.closePath();
  return path;
}

async function load(url) { const t = await new THREE.TextureLoader().loadAsync(url); t.anisotropy = 8; return t; }

function materials(T) {
  const P = o => new THREE.MeshPhysicalMaterial(o);
  const chrome = (o = {}) => P(Object.assign({ color: 0xeef0f3, metalness: 1, roughness: 0.16 }, o));
  // what is in the cassette or its door can fade (a tape lifted out goes): drawn after the deck, with an opacity
  const cas = o => P(Object.assign({ transparent: true }, o));
  return {
    wood: P({ map: T.col, color: 0xfff0dd, normalMap: T.nor, normalScale: new THREE.Vector2(0.55, 0.55), roughnessMap: T.rgh, roughness: 0.85, metalness: 0,
      clearcoat: 0.55, clearcoatRoughness: 0.16, specularIntensity: 0.6, envMapIntensity: 0.5 }),
    plate: P({ map: T.alu, metalnessMap: T.aluMR, roughnessMap: T.aluMR, metalness: 1, roughness: 1, anisotropy: 0.6, envMapIntensity: 1 }),
    print: P({ map: T.print, transparent: true, depthWrite: false, metalness: 0, roughness: 0.85, specularIntensity: 0.15, envMapIntensity: 0.3, polygonOffset: true, polygonOffsetFactor: -2, polygonOffsetUnits: -2 }),
    shade: new THREE.MeshBasicMaterial({ map: T.shade, transparent: true, depthWrite: false, polygonOffset: true, polygonOffsetFactor: -3, polygonOffsetUnits: -3 }),
    flock: P({ color: 0x0d0b0a, roughness: 0.94, sheen: 0.5, sheenRoughness: 0.8, sheenColor: 0x2a2420 }),
    slot: P({ color: 0x161719, roughness: 0.7 }),
    black: P({ color: 0x0f0f11, roughness: 0.55, clearcoat: 0.3, clearcoatRoughness: 0.4 }),
    chrome: chrome(), chromeS: chrome({ roughness: 0.3 }),
    brass: P({ map: T.plateC, metalnessMap: T.plateMR, roughnessMap: T.plateMR, metalness: 1, roughness: 1, anisotropy: 0.45 }),
    amber: P({ color: 0x0b0502, emissive: 0xffffff, emissiveMap: T.amber, emissiveIntensity: 1.15, roughness: 0.06, clearcoat: 1, clearcoatRoughness: 0.03 }),
    // the pencil: mustard paint on its six faces, the sharpened cedar, the graphite, the crimped ferrule, a worn eraser
    paint: P({ color: 0xd9a62c, roughness: 0.38, clearcoat: 0.55, clearcoatRoughness: 0.25, flatShading: true }),
    cedar: P({ color: 0xd8b98c, roughness: 0.78 }),
    lead: P({ color: 0x2c2c30, metalness: 0.35, roughness: 0.38 }),
    ferrule: P({ color: 0xd6ceb2, metalness: 1, roughness: 0.32 }),
    eraser: P({ color: 0xd88a7d, roughness: 0.9 }),
    ghost: new THREE.MeshBasicMaterial({ colorWrite: false, depthWrite: false }),
    head: chrome({ roughness: 0.22 }),
    rubber: P({ color: 0x151516, roughness: 0.82, sheen: 0.45, sheenRoughness: 0.55, sheenColor: 0x484848 }),
    spindle: P({ color: 0x2b2d31, roughness: 0.45, clearcoat: 0.3 }),
    keys: P({ map: T.keys, metalnessMap: T.keysMR, roughnessMap: T.keysMR, metalness: 1, roughness: 1, anisotropy: 0.4, anisotropyRotation: Math.PI / 2, envMapIntensity: 0.65 }),
    drums: [0, 1, 2].map(() => new THREE.MeshStandardMaterial({ map: T.drum.clone(), roughness: 0.5, vertexColors: true })),
    led: new THREE.MeshBasicMaterial({ color: 0xffffff }),
    glow: new THREE.MeshBasicMaterial({ map: K.spot(), color: 0xffffff, transparent: true, depthWrite: false, blending: THREE.AdditiveBlending }),
    // the cassette and its door
    shell: cas({ map: T.shell, roughness: 0.4, clearcoat: 0.28, clearcoatRoughness: 0.32, specularIntensity: 0.7 }),
    label: cas({ map: T.label, roughness: 0.78, specularIntensity: 0.4, polygonOffset: true, polygonOffsetFactor: -1, polygonOffsetUnits: -1 }),
    screw: cas({ color: 0xc7cace, metalness: 1, roughness: 0.34 }),
    rust: cas({ color: 0xa89c84, metalness: 0.9, roughness: 0.55 }),
    cross: cas({ color: 0x26282c, roughness: 0.5 }),
    tape: cas({ color: 0x3a281d, roughness: 0.45 }),
    felt: cas({ color: 0xd8ccae, roughness: 0.95 }),
    guide: cas({ color: 0xece8de, roughness: 0.35 }),
    win: new THREE.MeshBasicMaterial({ map: T.win, transparent: true, depthWrite: false }),
    // (white nylon inside the shell: the lamp models it, the ceiling's light reaches it only through the window)
    hub: cas({ map: T.hub, color: 0xe6e0d4, roughness: 0.5, clearcoat: 0.15, clearcoatRoughness: 0.45, envMapIntensity: 0.45 }),
    // (the tape's oxide edge: chocolate, a satin sheen of the lamp across its laps, little of the ceiling's grey in it)
    pack: cas({ color: 0x3a2418, roughness: 1, roughnessMap: T.packR, anisotropy: 1, anisotropyMap: T.packA, specularIntensity: 0.7, envMapIntensity: 0.3 }),
    smear: new THREE.MeshBasicMaterial({ color: 0xd9d3c6, transparent: true, depthWrite: false, opacity: 0 }),
    door: P({ color: 0x1e1610, transparent: true, opacity: 0.3, roughness: 0.06, metalness: 0, clearcoat: 1, clearcoatRoughness: 0.03, specularIntensity: 0.6, envMapIntensity: 0.3, depthWrite: false }),
    doorOver: new THREE.MeshBasicMaterial({ map: T.door, transparent: true, depthWrite: false }),
    shadow: new THREE.MeshBasicMaterial({ map: T.shadow, color: 0x000000, transparent: true, depthWrite: false, opacity: 0.8 })
  };
}

/** The pack of tape seen from above: its wound edges, ring by ring (rough, anisotropy): a satin sheen and a few brighter laps. */
function packRings() {
  const rnd = K.seeded(2718), laps = [...Array(34)].map(() => [0.18 + rnd() * 0.8, 0.002 + rnd() * 0.006, rnd()]);
  const fill = r => {
    let rough = 0.42, an = 0.75;
    for (const [at, wdt, k] of laps) if (Math.abs(r - at) < wdt) { rough = 0.26 + k * 0.08; an = 0.9; }
    if (r > 0.985) { rough = 0.3; an = 0.3; }                  // the outermost lap, a little glossier
    return [rough, an];
  };
  return {
    r: K.polar(512, r => { const v = Math.round(fill(r)[0] * 255); return [v, v, v, 255]; }, 1),
    a: K.polar(512, r => [128, 255, Math.round(fill(r)[1] * 255), 255], 1)
  };
}

/**
 * The machine in its groups. `A`: what never moves, baked once (with its lamp's shadows). `cas`: the cassette (its shell, label,
 * window, screws; its reels under them, drawn each frame), `door`, `shadow`: baked into O while still, drawn live while they
 * move. `deckLive`: the spindles and the pinch roller (under O). `over`: the keys, the drums, the lamps.
 */
function build(M, LAY, T) {
  const { slab, lift, rrect, planar, at, merge, ring } = K;
  const A = new THREE.Group(), deckLive = new THREE.Group(), over = new THREE.Group();
  const add = (grp, g, m, o = {}) => { const x = new THREE.Mesh(g, m); x.castShadow = o.cast !== false; x.receiveShadow = o.recv !== false; if (o.order != null) x.renderOrder = o.order; grp.add(x); return x; };
  const shape = (x, z, w, d, r, holes = []) => { const s = rrect(new THREE.Shape(), x, z, w, d, r); for (const h of holes) s.holes.push(rrect(new THREE.Path(), h[0], h[1], h[2], h[3], h[4])); return s; };
  const [px, pz, pw, pd] = LAY.plate, [wx, wz, ww, wd] = LAY.well, [cx, cz, cw, cd] = LAY.counter, [dx, dz, dw, dd] = LAY.display;
  const SLOT = [48, 550, 704, 160];

  /* the walnut case: one piece round the plate, its top edge rounded, lacquered */
  const wood = lift(shape(0, 0, 1000, 780, 28, [[px, pz, pw, pd, 12]]), -46, Y.wood, 3, 12);
  planar(wood, -160, -130, 1320, 1030); add(A, wood, M.wood, { cast: false });
  /* the top plate: brushed aluminium, the well, the keys' slot, the counter's and the display's windows cut in it */
  const plate = lift(shape(px, pz, pw, pd, 12, [[wx, wz, ww, wd, 11], [...SLOT, 10], [cx, cz, cw, cd, 6], [dx, dz, dw, dd, 7]]), -10, Y.plate, 1.4, 10);
  planar(plate, px, pz, pw, pd); add(A, plate, M.plate);
  const pr = new THREE.PlaneGeometry(1000, 780); pr.rotateX(-Math.PI / 2); add(A, at(pr, 500, 0.12, 390), M.print, { cast: false, order: 2 });
  const sd = new THREE.PlaneGeometry(1000, 780); sd.rotateX(-Math.PI / 2); add(A, at(sd, 500, 0.2, 390), M.shade, { cast: false, recv: false, order: 3 });
  /* the well: black flock walls and floor; the deck's spindle posts on it (their tops turn with the hubs: drawn live) */
  add(A, lift(shape(wx - 6, wz - 6, ww + 12, wd + 12, 14, [[wx, wz, ww, wd, 11]]), Y.floor, -1, 1.2), M.flock);
  const fl = new THREE.PlaneGeometry(ww, wd); fl.rotateX(-Math.PI / 2); add(A, at(fl, wx + ww / 2, Y.floor, wz + wd / 2), M.flock, { cast: false });
  for (const [hx, hz] of LAY.hubs) add(A, at(ring([[0, -50], [9, -50], [9, -50], [9, -86], [14, -87], [16, Y.floor]], 32, { R: 16 }), hx, 0, hz), M.chromeS);
  /* the keys' slot */
  add(A, lift(shape(SLOT[0] - 5, SLOT[1] - 5, SLOT[2] + 10, SLOT[3] + 10, 12, [[...SLOT, 10]]), Y.slot, -1, 1), M.slot);
  const sf = new THREE.PlaneGeometry(SLOT[2], SLOT[3]); sf.rotateX(-Math.PI / 2); add(A, at(sf, SLOT[0] + SLOT[2] / 2, Y.slot, SLOT[1] + SLOT[3] / 2), M.slot, { cast: false });
  // (the keys at rest only cast their shadows into the bake: they are drawn live)
  for (const k of LAY.keys) add(A, slab(k.x + k.w / 2, k.z + k.d / 2, k.w - 6, k.d, Y.slot + 2, Y.key, 8, 5), M.ghost, { recv: false });
  /* the deck's head (chrome, its gap), the capstan, the door's hinges */
  const [hx, hz, hw, hd] = LAY.head;
  add(A, slab(hx + hw / 2, hz + hd / 2 - 4, hw, hd + 8, -52, -15, 4, 1.6), M.head);
  add(A, slab(hx + hw / 2, hz + 3, 2.2, 10, -15.4, -14.6, 0.5, 0.2), M.black, { cast: false });
  add(A, slab(hx + hw / 2, hz + hd + 1, hw - 10, 6, -52, -20, 2, 0.8), M.black);
  const [qx, qz, qr] = LAY.capstan;
  add(A, at(ring([[0, -9], [qr * 0.7, -9.3], [qr, -10.4], [qr, -70]], 24, { R: qr }), qx, 0, qz), M.chromeS);
  // (two barrels at the door's back edge, half sunk in the plate, and their leaves screwed to it)
  for (const x of [150, 650]) {
    const b = new THREE.CylinderGeometry(4.2, 4.2, 44, 20); b.rotateZ(Math.PI / 2); add(A, at(b, x, 2.4, wz + 3), M.chromeS);
    add(A, slab(x, wz - 5, 40, 10, 0, 1.4, 1.5, 0.5), M.chromeS);
  }
  /* the counter: a chrome bezel, a black face with the drums' three windows, the reset */
  add(A, lift(shape(cx - 4, cz - 4, cw + 8, cd + 8, 9, [[cx, cz, cw, cd, 6]]), -2, 4, 1.3), M.chrome);
  const dw0 = 40, gap = 10, x0 = cx + (cw - 3 * dw0 - 2 * gap) / 2;
  const drumWin = [0, 1, 2].map(i => [x0 + i * (dw0 + gap), cz + 9, dw0, cd - 18, 3]);
  add(A, lift(shape(cx, cz, cw, cd, 6, drumWin), -3, -0.6, 0.6), M.black);
  const [rx, rz, rr] = LAY.reset;
  add(A, at(ring([[rr - 1, 3.6], [rr + 0.6, 3.8], [rr + 3, 3.2], [rr + 3.6, 0]], 40, { R: rr + 4 }), rx, 0, rz), M.chrome);
  add(A, at(ring([[0, 2.6], [rr - 2, 2.4], [rr - 1, 1.6], [rr - 1, 0]], 40, { R: rr }), rx, 0, rz), M.black);
  /* the amber display behind its glass, in a chrome bezel; the lamps' bezels */
  add(A, lift(shape(dx - 4, dz - 4, dw + 8, dd + 8, 10, [[dx, dz, dw, dd, 7]]), -2, 4, 1.3), M.chrome);
  const am = new THREE.PlaneGeometry(dw, dd); am.rotateX(-Math.PI / 2); add(A, at(am, dx + dw / 2, -1.6, dz + dd / 2), M.amber, { cast: false });
  for (const k of ['play', 'pause']) { const [lx, lz] = LAY.leds[k]; add(A, at(ring([[6.4, 3.6], [7.4, 4.2], [8.8, 4], [9.6, 2.6], [10, 0]], 40, { R: 10 }), lx, 0, lz), M.chrome); }
  /* the nameplate on the walnut lip */
  const [nx, nz, nw, nd] = LAY.nameplate;
  const np = slab(nx + nw / 2, nz + nd / 2, nw, nd, Y.wood, Y.wood + 2.6, 3, 1.1); planar(np, nx, nz, nw, nd); add(A, np, M.brass);
  /* a hexagonal pencil lying on the plate, worn down: its point, the sharpened wood, six painted faces, the ferrule, the eraser */
  {
    const [[ax, az], [bx, bz], dia] = LAY.pen, len = Math.hypot(bx - ax, bz - az), r = dia / 2, ang = Math.atan2(bz - az, bx - ax), flat = r * Math.cos(Math.PI / 6);
    const pen = new THREE.Group(); pen.position.set(ax, flat, az); pen.rotation.y = -ang; A.add(pen);
    const along = g => { g.rotateZ(-Math.PI / 2); return g; };          // a cylinder (along y) laid along the pencil (x)
    const tip = along(new THREE.CylinderGeometry(r * 0.3, r * 0.03, len * 0.05, 16, 1)); tip.translate(len * 0.025, 0, 0); add(pen, tip, M.lead);
    // (the cone cut round: the hexagon's corners stand past it where it meets the paint, their ends bare wood)
    const cone = along(new THREE.CylinderGeometry(flat * 0.995, r * 0.3, len * 0.15, 32, 1)); cone.translate(len * 0.125, 0, 0); add(pen, cone, M.cedar);
    const body = along(new THREE.CylinderGeometry(r, r, len * 0.62, 6, 1)); body.rotateX(Math.PI / 6); body.translate(len * 0.51, 0, 0);
    { const m = new THREE.Mesh(body, [M.paint, M.cedar, M.cedar]); m.castShadow = m.receiveShadow = true; pen.add(m); }
    const ferrule = along(new THREE.CylinderGeometry(r * 1.03, r * 1.03, len * 0.08, 32, 1)); ferrule.translate(len * 0.86, 0, 0);
    const ribs = [0.835, 0.885].map(at => { const g = along(new THREE.CylinderGeometry(r * 1.075, r * 1.075, len * 0.012, 32, 1)); g.translate(len * at, 0, 0); return g; });
    add(pen, merge([ferrule, ...ribs]), M.ferrule);
    const rub = along(new THREE.CylinderGeometry(r * 0.98, r * 0.98, len * 0.06, 32, 1)); rub.translate(len * 0.93, 0, 0);
    const dome = along(new THREE.SphereGeometry(r * 0.98, 28, 10, 0, Math.PI * 2, 0, Math.PI / 2)); dome.scale(0.42, 1, 1); dome.translate(len * 0.96, 0, 0);
    add(pen, merge([rub, dome]), M.eraser);
  }

  /* ── the cassette: a group about its middle (it rises, slides away, turns over on its short axis) ── */
  const [tx, tz, tw, td] = LAY.tape, C = { x: tx + tw / 2, z: tz + td / 2 };
  const cas = new THREE.Group(); cas.position.set(C.x, Y.casMid, C.z);
  const shellG = new THREE.Group(), reels = new THREE.Group(); cas.add(reels, shellG);
  const local = g => { g.translate(-C.x, -Y.casMid, -C.z); return g; };
  const [winx, winz, winw, wind] = LAY.window;
  const OPEN = [[124, 20], [214, 26], [384, 32], [552, 26], [656, 20]].map(([ox, ow]) => [ox, tz + td - 20, ow, 16, 3]);
  const holes = [[winx, winz, winw, wind, 10], [tx + 34, tz + 3, 26, 12, 2], [tx + tw - 60, tz + 3, 26, 12, 2], ...OPEN, [tx + 14, tz + td - 17, 14, 12, 4], [tx + tw - 28, tz + td - 17, 14, 12, 4]];
  const sg = lift(shape(tx, tz, tw, td, 14, holes), Y.casBot, Y.casTop, 2.6, 10); planar(sg, tx, tz, tw, td);
  add(shellG, local(sg), M.shell, { order: 4 });
  // the raised trapezoid along its front (where the head goes in), its openings through it too
  const tr = new THREE.Shape(); tr.moveTo(tx + 128, tz + td - 0.6); tr.lineTo(tx + 160, tz + td - 66); tr.lineTo(tx + tw - 160, tz + td - 66); tr.lineTo(tx + tw - 128, tz + td - 0.6); tr.closePath();
  for (const h of OPEN.filter(o => o[0] > tx + 150 && o[0] < tx + tw - 150)) tr.holes.push(rrect(new THREE.Path(), h[0], h[1], h[2], h[3], h[4]));
  const tg = lift(tr, Y.casTop - 1, Y.casTop + 1.8, 0.8, 6); planar(tg, tx, tz, tw, td); add(shellG, local(tg), M.shell, { order: 4 });
  // the label
  const [lx, lz, lw, ld] = LAY.label;
  const lg = lift(shape(lx, lz, lw, ld, 8, [[winx - 10, winz - 10, winw + 20, wind + 20, 14]]), Y.casTop - 0.2, Y.casTop + 0.35, 0); planar(lg, lx, lz, lw, ld);
  add(shellG, local(lg), M.label, { order: 5, cast: false });
  // five Phillips screws (one tarnished), their crosses
  const SCREWS = [[tx + 18, tz + 18, 12], [tx + tw - 18, tz + 18, 38], [tx + 18, tz + td - 46, 71], [tx + tw - 18, tz + td - 46, 23], [C.x, tz + td - 52, 55]];
  // (the middle one on the raised trapezoid)
  const onTop = sz => sz > tz + td - 66 ? Y.casTop + 1.8 : Y.casTop;
  const head = (sx, sz) => at(ring([[0, 2.3], [5, 2.1], [8.6, 1.3], [10.3, 0.3], [10.5, -0.6]], 28, { R: 10.5 }), sx, onTop(sz), sz);
  add(shellG, local(merge(SCREWS.slice(0, 4).map(([sx, sz]) => head(sx, sz)))), M.screw, { order: 5 });
  add(shellG, local(head(SCREWS[4][0], SCREWS[4][1])), M.rust, { order: 5 });
  const crosses = [];
  for (const [sx, sz, a] of SCREWS) for (const q of [0, 90]) { const b = new THREE.BoxGeometry(12, 1.2, 2.3); b.rotateY((a + q) * D2R); crosses.push(at(b, sx, onTop(sz) + 2, sz)); }
  add(shellG, local(merge(crosses)), M.cross, { order: 6, cast: false });
  // inside, seen through the openings: the tape across the front, the felt pad behind it, the corner guides
  add(shellG, local(slab(C.x, tz + td - 8, tw - 44, 3.4, -50, -26, 1, 0.4)), M.tape, { order: 2 });
  add(shellG, local(slab(C.x, tz + td - 13, 18, 7, -52, -24, 1, 0.5)), M.felt, { order: 2 });
  for (const gx of [tx + 21, tx + tw - 21]) add(shellG, local(at(ring([[0, -22], [5.6, -22.3], [6, -23], [6, -60]], 20, { R: 6 }), gx, 0, tz + td - 11)), M.guide, { order: 2 });
  // the window's clear plastic over the reels
  const wg = new THREE.PlaneGeometry(winw, wind); wg.rotateX(-Math.PI / 2);
  add(shellG, local(at(wg, winx + winw / 2, Y.casTop - 3, winz + wind / 2)), M.win, { order: 7, cast: false, recv: false });
  // the reels: two packs (one disc each, scaled to the pack's radius), two hubs with their teeth (they turn), a blur over each
  const pg = ring([[0, 0], [0.985, 0], [1, -0.6], [1, -24]], 96, { R: 1 });
  const packs = new THREE.InstancedMesh(pg, M.pack, 2); packs.renderOrder = 1; packs.frustumCulled = false; reels.add(packs);
  const hubShape = new THREE.Shape(); hubShape.absarc(0, 0, 70, 0, Math.PI * 2, false);
  hubShape.holes.push(cogs(27, 19.5, 4.5, 6));
  const hg = lift(hubShape, -8, 0, 1.1, 72); planar(hg, -70, -70, 140, 140);
  const hubs = new THREE.InstancedMesh(hg, M.hub, 2); hubs.renderOrder = 2; hubs.frustumCulled = false; reels.add(hubs);
  const smearG = ring([[19, 0.3], [68, 0.3]], 48, { R: 70 });
  const smears = LAY.hubs.map(() => { const m = new THREE.Mesh(smearG, M.smear.clone()); m.renderOrder = 3; m.visible = false; reels.add(m); return m; });
  // the deck's spindles in the hubs (dark six-pointed stars; they turn with the hubs while the cassette is home)
  const star = cogs(7.5, 17, 9, 6, new THREE.Shape());
  const spg = merge([lift(star, -10, 0, 0.8, 4), ring([[0, 2.2], [3, 2], [4.4, 1.2], [4.8, 0]], 20, { R: 5 })]);
  const spindles = new THREE.InstancedMesh(spg, M.spindle, 2); spindles.frustumCulled = false; deckLive.add(spindles);
  // the pinch roller (black rubber on its axle; it closes on the capstan while the tape plays)
  const [kx, kz, kr] = LAY.pinch;
  const pinch = new THREE.Group(); pinch.position.set(kx, 0, kz); deckLive.add(pinch);
  add(pinch, ring([[0, -13.4], [3.6, -13.6], [4.2, -14.6], [4.2, -14.6], [kr * 0.82, -15.2], [kr * 0.97, -16.3], [kr, -18], [kr, -64]], 48, { R: kr }), M.rubber);
  // (its satin arm and the collar it turns in: the black rubber seen against metal, not lost on the well's black flock)
  add(pinch, ring([[kr - 1, -20.4], [kr + 3.4, -20.6], [kr + 4, -21.6], [kr + 4, -26]], 40, { R: kr + 4 }), M.chromeS);
  add(pinch, slab(19, 0, 40, 14, -27, -21.2, 7, 1), M.chromeS);

  /* ── the door: smoked acrylic over the whole well, hinged at its back (as a top-loader's lid: the head and the roller under it;
     a notch cut in its front showed the cassette's edge unsmoked, a bright strip off its middle) ── */
  const [ox, oz, ow, od] = LAY.door;
  const door = new THREE.Group(); door.position.set(0, Y.door, oz);
  const dshape = new THREE.Shape(), r = 11, x1 = ox + 2, z1 = oz + 2, x2 = ox + ow - 2, z2 = oz + od - 2;
  dshape.moveTo(x1 + r, z1); dshape.lineTo(x2 - r, z1); dshape.quadraticCurveTo(x2, z1, x2, z1 + r); dshape.lineTo(x2, z2 - r); dshape.quadraticCurveTo(x2, z2, x2 - r, z2);
  dshape.lineTo(x1 + r, z2); dshape.quadraticCurveTo(x1, z2, x1, z2 - r); dshape.lineTo(x1, z1 + r); dshape.quadraticCurveTo(x1, z1, x1 + r, z1);
  const dg = lift(dshape, -4.6, 0, 1.2, 8); dg.translate(0, 0, -oz); add(door, dg, M.door, { order: 9, cast: false, recv: false });
  const dv = new THREE.ShapeGeometry(dshape, 8); dv.rotateX(Math.PI / 2); planar(dv, ox, oz, ow, od); dv.translate(0, 0.25, -oz);
  // (ShapeGeometry faces +z; turned about x it faces down: flip its triangles to face up)
  { const ix = dv.index.array; for (let i = 0; i < ix.length; i += 3) { const t = ix[i]; ix[i] = ix[i + 2]; ix[i + 2] = t; } const n = dv.attributes.normal; for (let i = 0; i < n.count; i++) n.setXYZ(i, 0, 1, 0); }
  add(door, dv, M.doorOver, { order: 10, cast: false, recv: false });

  /* ── the cassette's soft shadow on the well's floor ── */
  const shG = new THREE.PlaneGeometry(1, 1); shG.rotateX(-Math.PI / 2);
  const shadow = new THREE.Mesh(shG, M.shadow); shadow.renderOrder = 0.5; shadow.scale.set(tw + 120, 1, td + 120);

  /* ── what moves over the bake: the keys (pivoting at their back), the counter's drums, the lamps ── */
  // (each key a cap standing out of the slot, turning about the foot of its back: down at the front, its back edge staying put)
  const KEYFOOT = -4;
  const keys = LAY.keys.map((k, i) => {
    const g = slab(k.x + k.w / 2, k.z + k.d / 2, k.w - 6, k.d, KEYFOOT, Y.key, 8, 5);
    const uv = g.attributes.uv, p = g.attributes.position;
    for (let j = 0; j < p.count; j++) { const u = Math.max(0, Math.min(1, (p.getX(j) - k.x - 3) / (k.w - 6))), v = Math.max(0, Math.min(1, 1 - (p.getZ(j) - k.z) / k.d)); uv.setXY(j, (i + u) / LAY.keys.length, v); }
    g.translate(-(k.x + k.w / 2), -KEYFOOT, -k.z);
    const piv = new THREE.Group(); piv.position.set(k.x + k.w / 2, KEYFOOT, k.z); over.add(piv);
    add(piv, g, M.keys, { cast: false });
    return piv;
  });
  // the drums: a band of a drum of radius 64 (its axis across), only the part the window shows, shaded toward its edges
  const RD = 64, drums = drumWin.map(([x, z, w, d], i) => {
    // (only as much of the drum as its window shows: what is drawn live lies over the bake, which has no depth)
    const g = new THREE.BufferGeometry(), seg = 28, A0 = Math.asin(d / 2 / RD), pos = [], uv = [], col = [], nor = [], idx = [];
    for (let j = 0; j <= seg; j++) {
      const a = -A0 + 2 * A0 * j / seg, sh = 0.55 + 0.45 * Math.cos(a / A0 * Math.PI / 2);
      for (const u of [0, 1]) { pos.push(x + u * w, Y.drum - RD + RD * Math.cos(a), z + d / 2 + RD * Math.sin(a)); uv.push(u, a / (Math.PI * 2)); col.push(sh, sh, sh); nor.push(0, Math.cos(a), Math.sin(a)); }
      if (j < seg) { const q = j * 2; idx.push(q, q + 2, q + 1, q + 1, q + 2, q + 3); }
    }
    g.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3)); g.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2));
    g.setAttribute('color', new THREE.Float32BufferAttribute(col, 3)); g.setAttribute('normal', new THREE.Float32BufferAttribute(nor, 3)); g.setIndex(idx);
    return add(over, g, M.drums[i], { cast: false });
  });
  const ledG = ring([[0, 4.6], [2.6, 4.4], [4.6, 3.3], [5.8, 1.4], [6.2, 0]], 24, { R: 6.2 });
  const leds = new THREE.InstancedMesh(ledG, M.led, 2); leds.instanceColor = new THREE.InstancedBufferAttribute(new Float32Array(6), 3); leds.frustumCulled = false; over.add(leds);
  const glG = new THREE.PlaneGeometry(1, 1); glG.rotateX(-Math.PI / 2);
  const glows = new THREE.InstancedMesh(glG, M.glow, 2); glows.instanceColor = new THREE.InstancedBufferAttribute(new Float32Array(6), 3); glows.renderOrder = 20; glows.frustumCulled = false; over.add(glows);
  const o3 = new THREE.Object3D();
  ['play', 'pause'].forEach((k, i) => {
    const [lx2, lz2] = LAY.leds[k];
    o3.position.set(lx2, 0, lz2); o3.scale.set(1, 1, 1); o3.rotation.set(0, 0, 0); o3.updateMatrix(); leds.setMatrixAt(i, o3.matrix);
    o3.position.set(lx2, 6, lz2); o3.scale.set(54, 1, 54); o3.updateMatrix(); glows.setMatrixAt(i, o3.matrix);
  });
  return { A, deckLive, over, cas, shellG, reels, packs, hubs, smears, spindles, pinch, door, shadow, keys, drums, leds, glows, C };
}

/* ───────────────────────────── running it ───────────────────────────── */

const isVisible = st => !!(st.inView && !document.hidden && G.shown !== false && TP.on);

/**
 * The cassette begins once the piece's frames have kept coming for 0.7 s with it in view (only a page on screen gets them; the
 * page next to the one shown gets a few as it loads): nothing of three.js before that.
 */
function boot() {
  if (!G || !L || !TP || !box) return;
  if (OPT.off) { api.css = stats.css = 'off'; return; }               // (checks of other things turn it off)
  const st = { inView: false };
  let first = 0, last = 0;
  const io = new IntersectionObserver(es => { for (const e of es) st.inView = e.isIntersecting; });
  io.observe(box);
  const unwait = G.onFrame(() => {
    const now = performance.now();
    if (!first || now - last > 400 || !isVisible(st) || !box.querySelector('svg.gy-tbody')) first = now;   // a pause starts the count again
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
  const gl = cv.getContext('webgl2', { antialias: true, alpha: true, premultipliedAlpha: true, depth: true, stencil: false, powerPreference: 'default', preserveDrawingBuffer: false });
  if (!gl) return fallback('no webgl2');                            // (three.js is not even read then)
  try { THREE = await import('three'); K = K || (await import('./kit3d.js')).kit(THREE); }
  catch (e) { return fallback('no three', { gl, scenes: [], textures: [], observers: [], targets: () => [] }); }
  const LAMP = new THREE.Vector3(-500, 2000, -450), AIM = new THREE.Vector3(500, 0, 390);
  mark('three');
  const half = !!(gl.getExtension('EXT_color_buffer_half_float') || gl.getExtension('EXT_color_buffer_float'));
  if (!half) return fallback('no half float', { gl, scenes: [], textures: [], observers: [], targets: () => [] });
  const LAY = TP.LAY;
  let R, rtA = null, rtO = null;
  const own = { gl, cv, R: null, env: null, scenes: [], textures: [], observers: [], targets: () => [rtA, rtO] };
  let stopped = false, lost = false, hideTimer = 0, bakeSoon = 0;
  try {
    R = own.R = new THREE.WebGLRenderer({ canvas: cv, context: gl, antialias: true, alpha: true });
    R.outputColorSpace = THREE.SRGBColorSpace; R.toneMapping = K.softNeutral(0.5); R.toneMappingExposure = 1.0;
    R.shadowMap.enabled = true; R.shadowMap.type = THREE.VSMShadowMap; R.shadowMap.autoUpdate = false; R.shadowMap.needsUpdate = true;
    R.setClearColor(0x000000, 0);
    const body = box.querySelector('svg.gy-tbody');
    if (body) body.after(cv); else box.prepend(cv);

    /* pictures */
    const [col, nor, rgh] = await Promise.all(['walnut-col.jpg', 'walnut-nor.jpg', 'walnut-rgh.jpg'].map(n => load(ASSET + n)));
    col.colorSpace = THREE.SRGBColorSpace;
    mark('wood');
    if (stopped) return;
    const [alu, aluMR] = brushed(2048, 1024, 311);
    const [keys, keysMR] = keyFaces(LAY.keys.map(k => k.k));
    const [plateC, plateMR] = K.plateFace('HI-FI WALNUT · C-7 STEREO', { w: 1400, h: 103, size: 50, spacing: 10 });
    const rings = packRings();
    let lab = TP.label(), labCanvas = labelCanvas(lab, LAY, null);
    const T = { col, nor, rgh, alu, aluMR, keys, keysMR, plateC, plateMR, drum: drumFace(), amber: amberFace(), hub: hubFace(), shell: shellFace(LAY),
      label: K.tex(labCanvas, { aniso: 8 }), win: windowFace(LAY), door: doorFace(LAY), shadow: shadowFrame(LAY), packR: rings.r, packA: rings.a, print: null, shade: null };
    own.textures.push(...Object.values(T).filter(t => t && t.isTexture));
    mark('pictures');
    const env = own.env = K.room(R, { over: OVER });
    mark('pmrem');
    const M = materials(T);
    const B = build(M, LAY, T);

    /* the camera straight down; the bakes' scenes and the frame's */
    const camera = new THREE.PerspectiveCamera(2 * Math.atan(390 / CAM_H) / D2R, 1000 / 780, CAM_H - 400, CAM_H + 140);
    camera.position.set(500, CAM_H, 390); camera.up.set(0, 0, -1); camera.lookAt(500, 0, 390);
    const key = () => { const l = new THREE.SpotLight(0xfff3e6, 1.03e7, 0, 0.5, 0.65, 2); l.position.copy(LAMP); l.target.position.copy(AIM); return l; };
    const SA = new THREE.Scene(), SO = new THREE.Scene(), D = new THREE.Scene();
    SA.environment = SO.environment = D.environment = env;
    const kA = key(); kA.castShadow = true; kA.shadow.mapSize.set(1536, 1536); kA.shadow.radius = 7; kA.shadow.blurSamples = 16; kA.shadow.bias = -0.0003;
    kA.shadow.camera.near = 1000; kA.shadow.camera.far = 2900;
    SA.add(kA, kA.target, B.A);
    const kO = key(); SO.add(kO, kO.target);
    const kD = key(); D.add(kD, kD.target, B.deckLive, B.over, B.cas, B.door, B.shadow);
    const bgM = K.bgM(), oM = K.overM(), downM = K.downM();
    const bg = K.fsQuad(bgM); bg.renderOrder = -1000; D.add(bg);
    const oq = K.fsQuad(oM); oq.renderOrder = 3.5; D.add(oq);
    const downS = new THREE.Scene(); downS.add(K.fsQuad(downM));
    own.scenes.push(SA, SO, D, downS);
    const ss = new THREE.Vector2();
    let pr = OPT.pr || Math.min(2, window.devicePixelRatio || 1), cssW = 0, cssH = 0, oKey = '', oValid = false, labKey = lab.key;

    function size() {
      const r = box.getBoundingClientRect(); cssW = Math.max(1, Math.round(r.width)); cssH = Math.max(1, Math.round(r.height));
      R.setPixelRatio(pr); R.setSize(cssW, cssH, false);
      R.getDrawingBufferSize(ss); stats.pr = pr; stats.w = ss.x; stats.h = ss.y;
      T.print && T.print.dispose(); T.shade && T.shade.dispose();
      const W = Math.min(2048, Math.max(1024, Math.round(ss.x * 1.4)));
      M.print.map = T.print = printLayer(W, LAY); M.shade.map = T.shade = shadeLayer(Math.round(W / 2), LAY);
      M.print.needsUpdate = M.shade.needsUpdate = true;
    }
    const mk = () => new THREE.WebGLRenderTarget(ss.x, ss.y, { type: THREE.HalfFloatType, depthBuffer: false });
    /** A scene into a target: at twice the size and averaged down when that is not too many pixels, else with 4× MSAA. */
    function bakeInto(scene, rt) {
      const k = ss.x * ss.y * 4 <= 4.5e6 ? 2 : 1;
      const tmp = new THREE.WebGLRenderTarget(ss.x * k, ss.y * k, { type: THREE.HalfFloatType, samples: k > 1 ? 0 : 4 });
      R.setClearColor(0, 0); R.setRenderTarget(tmp); R.clear(); R.render(scene, camera);
      downM.uniforms.map.value = tmp.texture; R.setRenderTarget(rt); R.render(downS, camera);
      R.setRenderTarget(null); tmp.dispose();
    }
    /** A: the deck without its cassette, with the lamp's shadows (once, and again for a new size). */
    function bakeA() {
      const t = performance.now();
      if (!rtA || rtA.width !== ss.x || rtA.height !== ss.y) { if (rtA) rtA.dispose(); rtA = mk(); }
      R.shadowMap.needsUpdate = true;
      bakeInto(SA, rtA);
      kA.shadow.dispose();
      for (const t2 of [T.col, T.nor, T.rgh, T.alu, T.aluMR, T.print, T.shade, T.plateC, T.plateMR]) t2 && t2.dispose();   // (only the bake reads them)
      oValid = false; api.bakes++;
      stats.prep.bakeA = Math.round(performance.now() - t);
    }
    /** O: the cassette home and its door shut, alone on a clear picture (its reels left out: they are drawn under it). */
    function bakeO() {
      const t = performance.now();
      if (!rtO || rtO.width !== ss.x || rtO.height !== ss.y) { if (rtO) rtO.dispose(); rtO = mk(); }
      poseCassette(REST); poseDoor(0);
      SO.add(B.cas, B.door, B.shadow); B.reels.visible = false; B.shellG.visible = B.door.visible = B.shadow.visible = true;
      bakeInto(SO, rtO);
      D.add(B.cas, B.door, B.shadow); B.reels.visible = true;
      oKey = labKey; oValid = true; api.bakes++;
      stats.prep.bakeO = Math.round(performance.now() - t);
    }

    /* the cassette's poses */
    const REST = { x: 0, lift: 0, rot: 0, o: 1 };
    const casMats = [M.shell, M.label, M.screw, M.rust, M.cross, M.tape, M.felt, M.guide, M.hub, M.pack];
    function poseCassette(p) {
      B.cas.position.set(B.C.x + p.x, Y.casMid + p.lift, B.C.z); B.cas.rotation.set(0, 0, p.rot * D2R);
      for (const m of casMats) m.opacity = p.o;
      M.win.opacity = p.o;
      // its shadow: away from the lamp the higher it is, softer and fainter; narrower as it turns on its side
      const h = Y.casTop - Y.floor + p.lift, c = Math.abs(Math.cos(p.rot * D2R));
      const ox = B.C.x + p.x + 0.44 * h, oz = B.C.z + 0.35 * h;
      B.shadow.position.set(ox, Y.floor + 0.6, oz);
      B.shadow.scale.set((LAY.tape[2] + 120) * Math.max(0.2, c) + p.lift * 0.6, 1, LAY.tape[3] + 120 + p.lift * 0.6);
      M.shadow.opacity = 0.8 * p.o * (1 - Math.min(0.55, p.lift / 160));
    }
    function poseDoor(deg) { B.door.rotation.x = -deg * D2R; }
    const easeIO = u => u < 0.5 ? 4 * u * u * u : 1 - Math.pow(-2 * u + 2, 3) / 2, easeOut = u => 1 - Math.pow(1 - u, 3), cl = u => Math.max(0, Math.min(1, u));
    const reduce = !!(window.matchMedia && matchMedia('(prefers-reduced-motion: reduce)').matches);
    const casEl = box.querySelector('.gy-tcas');
    /** Where the cassette is in its move now: tape.js's phase (out or in, a swap or a turn) and how far its 2D move has run. */
    function casMove(phase) {
      if (!phase) return null;
      let u = phase.startsWith('out') ? 1 : 0;
      try {
        const a = casEl && casEl.getAnimations().find(x => !(window.CSSTransition && x instanceof CSSTransition));
        if (a) { const d = +a.effect.getComputedTiming().duration || 1; u = cl((+a.currentTime || 0) / d); }
      } catch (e) {}
      const [kind, how] = phase.split(':');
      if (reduce) return { x: 0, lift: 0, rot: 0, o: kind === 'out' ? 1 - u : u, u };
      if (how === 'flip') {
        return kind === 'out' ? { x: 0, lift: MOVE.lift * easeOut(cl(u / 0.35)), rot: 90 * easeIO(cl((u - 0.35) / 0.65)), o: 1, u }
          : { x: 0, lift: MOVE.lift * (1 - easeIO(cl((u - 0.65) / 0.35))), rot: -90 * (1 - easeOut(cl(u / 0.65))), o: 1, u };
      }
      return kind === 'out' ? { x: MOVE.slide * easeIO(cl((u - 0.3) / 0.7)), lift: MOVE.lift * easeOut(cl(u / 0.3)), rot: 0, o: 1 - cl((u - 0.45) / 0.55), u }
        : { x: MOVE.slide * (1 - easeOut(cl(u / 0.7))), lift: MOVE.lift * (1 - easeIO(cl((u - 0.7) / 0.3))), rot: 0, o: cl(u / 0.5), u };
    }
    /* what changes with time: each key's travel, the door, the cassette on its springs, the pinch roller (from when it last changed) */
    const tw = {};
    let tweening = false;                                         // (whether a key, the door, the cassette or the roller is on its way)
    function tween(id, target, now, durUp, durDown, shape) {
      let s = tw[id];
      if (!s) s = tw[id] = { from: target, to: target, at: -1e9 };
      if (s.to !== target) { s.from = tween.value(s, now, durUp, durDown, shape); s.to = target; s.at = now; }
      return tween.value(s, now, durUp, durDown, shape);
    }
    tween.value = (s, now, durUp, durDown, shape) => {
      const down = s.to > s.from, dur = (down ? durDown : durUp) * 1000, u = cl((now - s.at) / dur);
      if (u >= 1) return s.to;
      tweening = true;
      return s.from + (s.to - s.from) * (shape ? shape(u, down) : easeIO(u));
    };
    const keyCurve = (u, down) => down ? 1 - Math.pow(1 - u, 3) + 0.14 * Math.sin(Math.PI * u) * (1 - u) : easeOut(u);
    const doorCurve = (u, opening) => opening ? 1 - Math.exp(-6 * u) * Math.cos(u * 7.2) * (1 - u) - Math.exp(-6) * u : u * u;
    const held = {};
    // (declared before the keys' listeners: a key pressed while the deck is still being built marks it to draw, nothing more)
    let drawn = null, dirty = true, lastDraw = 0, lastFrameAt = 0, cont = 0, wasMoving = false, seenAt = performance.now(), resizedAt = 0;
    const keyEl = k => box.querySelector('.gy-tkey[data-k="' + k + '"]');
    const press = e => { const b = e.target.closest && e.target.closest('.gy-tkey'); if (b) { held[b.dataset.k] = e.type === 'pointerdown'; dirty = true; } };
    const unpress = () => { for (const k in held) held[k] = false; dirty = true; };
    box.addEventListener('pointerdown', press); box.addEventListener('pointerup', press); box.addEventListener('pointercancel', unpress); box.addEventListener('pointerleave', unpress);

    /* the reels: the tape that went past each hub since the picture before turns it (at most 25° a picture) */
    const reel = { x: null, face: '', l: 0, r: 0, sl: 0, sr: 0 };
    let held3d = null;
    const MM = LAY.mm, V = 47.6;
    function sample(now) {
      tweening = false;
      const st = TP.state(), A = L.ALBUMS[L.albumIdx], face = L.albumIdx + ':' + st.face + ':' + st.tape;
      const x = st.x, pk = st.packs;
      let dl = reel.x == null || reel.face !== face ? 0 : x - reel.x;
      const sl = Math.max(-25, Math.min(25, V * dl / pk.sup / D2R)), sr = Math.max(-25, Math.min(25, V * dl / pk.take / D2R));
      const move = casMove(st.anim), raised = !st.anim && st.door === 'open';
      const lift = move ? move.lift : MOVE.eject * tween('eject', raised ? 1 : 0, now, 0.3, 0.35, (u, up) => up ? easeOut(u) : easeIO(u));
      const cas = move ? Object.assign({}, move, { lift }) : { x: 0, lift, rot: 0, o: 1 };
      const doorDeg = MOVE.doorOpen * tween('door', st.door === 'open' ? 1 : 0, now, 0.25, 0.35, doorCurve);
      const down = st.keys;
      const keyDeg = LAY.keys.map(k => 11 * tween('key:' + k.k, down.includes(k.k) || held[k.k] ? 1 : 0, now, 0.12, 0.08, keyCurve));
      const playLit = down.includes('play'), pauseLit = st.mode === 'pause' && Math.floor(now / 500) % 2 === 0;
      const pinchIn = tween('pinch', playLit && st.mode !== 'search' ? 1 : 0, now, 0.1, 0.1);
      const c = st.counter, units = c % 10, uf = units - Math.floor(units);
      const roll = [Math.floor(c / 100) % 10 + (Math.floor(c / 10) % 10 === 9 && Math.floor(units) === 9 ? uf : 0), Math.floor(c / 10) % 10 + (Math.floor(units) === 9 ? uf : 0), units];
      const s = { st, x, face, dl, pk, angL: reel.l + sl, angR: reel.r + sr, sl, sr, cas, doorDeg, keyDeg, playLit, pauseLit, pinchIn, roll, lab: TP.label(), total: A.total };
      // (something drawn moving picture after picture: the reels, a wind, the cassette, the door, a key; not a lamp's blink)
      s.moving = st.mode === 'play' || st.mode === 'ff' || st.mode === 'rew' || st.mode === 'search' || !!st.anim || tweening;
      if (held3d) {                                               // (test only: a preview's frame)
        const h = held3d;
        if (h.angL != null) { s.angL = h.angL; s.angR = h.angR; s.sl = h.sl || 0; s.sr = h.sr || 0; }
        if (h.cas) s.cas = Object.assign({ x: 0, lift: 0, rot: 0, o: 1 }, h.cas);
        if (h.door != null) s.doorDeg = h.door;
        if (h.keys) s.keyDeg = LAY.keys.map((k, i) => h.keys[k.k] != null ? h.keys[k.k] : s.keyDeg[i]);
        if (h.lit) { s.playLit = h.lit[0]; s.pauseLit = h.lit[1]; }
      }
      const q = (v, k) => Math.round(v / k);
      // (whether all is home, exactly: the last few hundredths of a move round to the same picture, but the bake comes back only at rest)
      s.rest = !cas.x && !cas.lift && !cas.rot && cas.o === 1 && !doorDeg;
      s.key = [+s.rest, q(s.angL, 0.5), q(s.angR, 0.5), q(pk.sup * MM, 0.05), q(pk.take * MM, 0.05), q(cas.x, 0.1), q(cas.lift, 0.1), q(cas.rot, 0.05), q(cas.o, 0.005), q(doorDeg, 0.05),
        keyDeg.map(d => q(d, 0.05)).join('.'), +playLit, +pauseLit, q(pinchIn, 0.02), roll.map(r2 => q(r2, 0.004)).join('.'), q(Math.abs(sl), 1), q(Math.abs(sr), 1), s.lab.key].join();
      return s;
    }
    const o3 = new THREE.Object3D(), col3 = new THREE.Color(), spin = [0, 0];
    function pose(s) {
      // the reels: the packs' radii, the hubs' turns (counter-clockwise seen from above while the tape goes forward)
      const [[hlx, hlz], [hrx, hrz]] = LAY.hubs, C = B.C;
      [[hlx, hlz, s.pk.sup, s.angL], [hrx, hrz, s.pk.take, s.angR]].forEach(([hx, hz, rmm, ang], i) => {
        const r = rmm * MM;
        o3.position.set(hx - C.x, Y.packs - Y.casMid, hz - C.z); o3.rotation.set(0, 0, 0); o3.scale.set(r, 1, r); o3.updateMatrix(); B.packs.setMatrixAt(i, o3.matrix);
        o3.position.set(hx - C.x, Y.hubs - Y.casMid, hz - C.z); o3.rotation.set(0, ang * D2R, 0); o3.scale.set(1, 1, 1); o3.updateMatrix(); B.hubs.setMatrixAt(i, o3.matrix);
        // the deck's spindle turns with its hub while the cassette is home
        if (!s.cas.lift && !s.cas.x && !s.cas.rot) spin[i] = ang;
        o3.position.set(hx, Y.hubs - 1, hz); o3.rotation.set(0, (spin[i] + 30) * D2R, 0); o3.updateMatrix(); B.spindles.setMatrixAt(i, o3.matrix);
        const sm = B.smears[i]; sm.position.set(hx - C.x, Y.hubs - Y.casMid, hz - C.z);
        const f = Math.max(0, Math.min(0.85, (Math.abs(i ? s.sr : s.sl) - 15) / 10)); sm.material.opacity = f * s.cas.o; sm.visible = f > 0.01;
      });
      B.packs.instanceMatrix.needsUpdate = B.hubs.instanceMatrix.needsUpdate = B.spindles.instanceMatrix.needsUpdate = true;
      // (while it turns over, its face sweeps lower than the spindles' tops and the roller: they would show through it; seen
      // from above they are dark on the black flock, not missed for that second)
      B.spindles.visible = B.pinch.visible = !s.cas.rot;
      poseCassette(s.cas); poseDoor(s.doorDeg);
      // baked O while the cassette is home, its door shut and its label the one baked; else drawn as it is
      const rest = !s.cas.x && !s.cas.lift && !s.cas.rot && s.cas.o === 1 && !s.doorDeg;
      const useO = rest && oValid && oKey === labKey && rtO;
      oq.visible = !!useO; B.shellG.visible = B.door.visible = B.shadow.visible = !useO;
      if (useO) oM.uniforms.map.value = rtO.texture;
      bgM.uniforms.map.value = rtA && rtA.texture;
      B.pinch.position.set(LAY.pinch[0] + LAY.pinchIn[0] * s.pinchIn, 0, LAY.pinch[1] + LAY.pinchIn[1] * s.pinchIn);
      // the keys about their backs, the drums, the lamps (PLAY steady, PAUSE blinking)
      B.keys.forEach((k, i) => { k.rotation.x = s.keyDeg[i] * D2R; });
      s.roll.forEach((v, i) => { B.drums[i].material.map.offset.y = (v + 0.5) / 10; });
      const lit = [s.playLit, s.pauseLit];
      lit.forEach((on, i) => {
        B.leds.setColorAt(i, on ? col3.setHex(0xffb04a).multiplyScalar(2.3) : col3.setHex(0x3a2508));
        B.glows.setColorAt(i, on ? col3.setHex(0xff9a3c).multiplyScalar(0.6) : col3.setRGB(0, 0, 0));
      });
      B.leds.instanceColor.needsUpdate = B.glows.instanceColor.needsUpdate = true;
      B.glows.visible = lit[0] || lit[1];
      return rest;
    }
    function commit(s) { reel.x = s.x; reel.face = s.face; reel.l = s.angL % 360; reel.r = s.angR % 360; reel.sl = s.sl; reel.sr = s.sr; }

    /* the label: drawn again only when the face or the tape changes */
    function labelCheck(lb) {
      if (lb.key === labKey) return;
      labCanvas = labelCanvas(lb, LAY, labCanvas); T.label.needsUpdate = true; labKey = lb.key; oValid = false;
    }

    size();
    // (compiled before the first bake: the deck, the cassette and its door, then the frame's)
    await R.compileAsync(SA, camera);
    SO.add(B.cas, B.door, B.shadow); await R.compileAsync(SO, camera); D.add(B.cas, B.door, B.shadow);
    await R.compileAsync(D, camera); await R.compileAsync(downS, camera);
    if (stopped) return;
    mark('shaders');
    bakeA(); bakeO();
    mark('bake');

    seenAt = performance.now();
    const vis = { inView: true };
    const seen = () => performance.now() - seenAt < 250;
    function draw(s, now) {
      const w0 = performance.now();
      const rest = pose(s);
      if (!OPT.noRender) R.render(D, camera);
      commit(s);
      const w1 = performance.now();
      stats.frames++; api.draws++; drawn = s.key; dirty = false;
      stats.calls = R.info.render.calls; stats.triangles = R.info.render.triangles; stats.programs = R.info.programs ? R.info.programs.length : 0;
      // (the frame times measured only while something keeps moving: a paused tape's lamp blinks twice a second on purpose,
      // and those far-apart pictures are not a phone too slow to keep up)
      const gap = now - lastDraw; lastDraw = now;
      if (s.moving && wasMoving && gap < 600) { cont++; stats.work.push(w1 - w0); stats.gaps.push(gap); if (stats.work.length > 240) { stats.work.shift(); stats.gaps.shift(); } }
      else cont = 0;
      wasMoving = s.moving;
      if (cont === 150 && !stats.reported) { stats.reported = true; const r = summary(); G.report({ deck: 'tape', avg: r.avg, p95: r.p95, fps: r.fps, pr: r.pr, w: r.w, h: r.h, dc: r.calls, tri: r.triangles }); }
      if (OPT.adapt && cont > 0 && cont % EVERY === 0) adapt();
      // home and still with a label not yet baked: baked when the page is idle (only while seen)
      if (rest && (!oValid || oKey !== labKey) && !bakeSoon) bakeSoon = (window.requestIdleCallback || setTimeout)(() => {
        bakeSoon = 0; if (stopped || lost || !seen()) return;
        const p = sample(performance.now()); if (!pose(p)) return;
        bakeO(); dirty = true;
      }, { timeout: 400 });
    }
    function adapt() {
      // frames far apart while the reels turn: fewer pixels, then the 2D deck
      const g = stats.gaps.slice(-EVERY).sort((a, b) => a - b), p = g[Math.floor(g.length * 0.95)];
      if (p <= OPT.slow[0]) return;
      if (pr > 1.35) { pr = pr > 1.75 ? 1.6 : 1.3; size(); bakeA(); stats.work.length = stats.gaps.length = 0; dirty = true; return; }
      if (p > OPT.slow[1]) off('slow ' + Math.round(p) + 'ms');
    }
    function stop() {
      stopped = true; unFrame(); unTrack(); clearTimeout(hideTimer); clearTimeout(bakeSoon); clearInterval(unseen);
      if (bakeSoon && window.cancelIdleCallback) cancelIdleCallback(bakeSoon);
      document.removeEventListener('visibilitychange', onVis);
      box.removeEventListener('pointerdown', press); box.removeEventListener('pointerup', press); box.removeEventListener('pointercancel', unpress); box.removeEventListener('pointerleave', unpress);
    }
    function off(why) { if (stopped) return; stop(); fallback(why, own); }
    /** Unseen for a while (the turntable chosen, the page away): everything let go; seen again, made again. */
    function sleep() {
      // (seen: in view, shown, and the piece's frames coming; on the launcher's next page none come, though nothing says hidden)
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
        if (r.width >= 2 && r.height >= 2 && (Math.round(r.width) !== cssW || Math.round(r.height) !== cssH)) { size(); bakeA(); bakeO(); dirty = true; stats.resized = (stats.resized || 0) + 1; }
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
      lost = false; rtA = rtO = null;
      try { SA.environment = SO.environment = D.environment = own.env = K.room(R, { over: OVER }); size(); bakeA(); bakeO(); dirty = true; draw(sample(performance.now()), performance.now()); box.classList.add('gy3d'); stats.css = null; }
      catch (e) { off('restore failed'); }
    }, false);

    /* the first frame, then the 3D deck in place of the 2D one */
    const s0 = sample(performance.now()); labelCheck(s0.lab); draw(sample(performance.now()), performance.now());
    mark('first');
    box.classList.add('gy3d');
    api.ready = true;
    if (!OPT.test) return;
    // ── for checks only (tests/browser/vinyl.test.js) and the previews: not on a phone ──
    api.off = why => off(why || 'test');
    api.lost = () => gl.isContextLost();
    api.probe = pts => {
      // the canvas's colours at points (CSS px from the box's top left), drawn now (not counted as a frame)
      pose(sample(performance.now())); R.render(D, camera);
      const px = new Uint8Array(4);
      return pts.map(([x, y]) => { gl.readPixels(Math.round(x * ss.x / cssW), Math.round(ss.y - 1 - y * ss.y / cssH), 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, px); return Array.from(px); });
    };
    api.state = () => ({ o: !!oq.visible, oValid, label: labKey, hubs: [reel.l, reel.r], step: [reel.sl, reel.sr], draws: api.draws, size: [ss.x, ss.y] });
    api.pose = over => {
      // parts set by hand and held until pose(null) (the previews' frames): the hubs' angles, the cassette, the door, the keys
      held3d = over || null; dirty = true;
      draw(sample(performance.now()), performance.now());
      return true;
    };
    api.bench = n => {
      const s = sample(performance.now()), px = new Uint8Array(4), ms = [];
      gl.readPixels(0, 0, 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, px);
      for (let i = 0; i < n; i++) { const t = performance.now(); s.angL += 7; s.angR += 9; pose(s); R.render(D, camera); gl.readPixels(0, 0, 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, px); ms.push(performance.now() - t); }
      dirty = true;
      return ms.sort((a, b) => a - b)[Math.floor(n / 2)];
    };
    api._ = { THREE, R, SA, SO, D, B, M, camera, stats, sample, pose, size, bakeA, bakeO, draw: () => draw(sample(performance.now()), performance.now()) };
  } catch (e) {
    console.warn('tape3d: ' + (e && e.message));
    stopped = true;
    fallback('init ' + String(e && e.message || e).slice(0, 30), own);
  }
}
boot();
