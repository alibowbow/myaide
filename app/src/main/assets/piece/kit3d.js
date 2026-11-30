/*
  The LP page's three.js kit: what its 3D machines share (geometry, pictures, the listening room, the tone mapping, the bake's
  quads and letting everything go). An ES module with no effects of its own: kit(THREE) gives the helpers for the page's one
  three.js (the importmap's). The cassette (tape3d.js) uses it; the turntable (deck3d.js) still has its own copies of the same
  functions, each marked here "same as deck3d.js" (moving deck3d onto this kit is a later step of its own, behind its checks).
  The moulded parts' helpers (cRR … latheZ) and fitCam are the cassette's own (its look prototype's geometry, in mm).

  Coordinates as both decks have them: one unit is one unit of the piece's deck box (1000 × 780 over the box), x across, z
  down the screen, y up.
*/
export function kit(THREE) {
  const TAU = Math.PI * 2;

  /* ───────────────────────────── geometry ───────────────────────────── */

  /** A turned part: a profile [[r, y], …] swept around the y axis; a point repeated makes a crease (same as deck3d.js). */
  function ring(prof, seg, o = {}) {
    const R = o.R || 300, vOf = o.v || (r => r / R);
    const P = prof.length, n = new Array(P);
    let a = 0;
    for (let i = 1; i <= P; i++) {
      if (i < P && !(prof[i][0] === prof[i - 1][0] && prof[i][1] === prof[i - 1][1])) continue;
      const b = i - 1;
      for (let k = a; k <= b; k++) {
        const p = prof[Math.max(a, k - 1)], q = prof[Math.min(b, k + 1)];
        const dr = q[0] - p[0], dy = q[1] - p[1], l = Math.hypot(dr, dy) || 1;
        n[k] = [-dy / l, dr / l];
      }
      a = i;
    }
    const cols = seg + 1, V = P * cols;
    const pos = new Float32Array(V * 3), nor = new Float32Array(V * 3), uv = new Float32Array(V * 2), uv1 = new Float32Array(V * 2), tan = new Float32Array(V * 4);
    for (let i = 0; i < P; i++) {
      const [r, y] = prof[i], [nr, ny] = n[i];
      for (let j = 0; j <= seg; j++) {
        const f = j / seg * TAU, c = Math.cos(f), s = Math.sin(f), k = i * cols + j;
        pos.set([r * c, y, r * s], k * 3); nor.set([nr * c, ny, nr * s], k * 3); tan.set([-s, 0, c, 1], k * 4);
        uv.set([j / seg, vOf(r)], k * 2); uv1.set([0.5 + r * c / (2 * R), 0.5 - r * s / (2 * R)], k * 2);
      }
    }
    const idx = [];
    for (let i = 0; i < P - 1; i++) {
      if (prof[i][0] === prof[i + 1][0] && prof[i][1] === prof[i + 1][1]) continue;
      for (let j = 0; j < seg; j++) {
        const p = i * cols + j, q = p + cols;
        idx.push(p, p + 1, q, q, p + 1, q + 1);
      }
    }
    const g = new THREE.BufferGeometry();
    g.setAttribute('position', new THREE.BufferAttribute(pos, 3)); g.setAttribute('normal', new THREE.BufferAttribute(nor, 3));
    g.setAttribute('uv', new THREE.BufferAttribute(uv, 2)); g.setAttribute('uv1', new THREE.BufferAttribute(uv1, 2));
    g.setAttribute('tangent', new THREE.BufferAttribute(tan, 4)); g.setIndex(idx);
    return g;
  }
  /** A rounded rectangle traced into a shape or path (same as deck3d.js). */
  function rrect(s, x, y, w, h, r) {
    r = Math.max(0.01, Math.min(r, w / 2, h / 2));
    s.moveTo(x + r, y); s.lineTo(x + w - r, y); s.quadraticCurveTo(x + w, y, x + w, y + r); s.lineTo(x + w, y + h - r);
    s.quadraticCurveTo(x + w, y + h, x + w - r, y + h); s.lineTo(x + r, y + h); s.quadraticCurveTo(x, y + h, x, y + h - r);
    s.lineTo(x, y + r); s.quadraticCurveTo(x, y, x + r, y);
    return s;
  }
  /** A shape (in the deck's x, z) pushed up from y0 to y1 with rounded top and bottom edges (as deck3d.js; without a bevel its top is at y1). */
  function lift(shape, y0, y1, bev, curve = 8) {
    bev = Math.min(bev, (y1 - y0) / 2 - 0.01);
    const g = new THREE.ExtrudeGeometry(shape, { depth: Math.max(0.01, y1 - y0 - 2 * Math.max(0, bev)), bevelEnabled: bev > 0.02, bevelThickness: bev, bevelSize: bev,
      bevelSegments: 3, curveSegments: curve });
    g.rotateX(Math.PI / 2); g.translate(0, y1 - (bev > 0.02 ? bev : 0), 0);
    return g;
  }
  /** A rounded slab centred on (x, z), w across and d down the screen, from y0 to y1 (same as deck3d.js). */
  function slab(x, z, w, d, y0, y1, r, bev) {
    const b = bev == null ? Math.min(1.2, (y1 - y0) / 3) : bev;
    return lift(rrect(new THREE.Shape(), x - w / 2 + b, z - d / 2 + b, w - 2 * b, d - 2 * b, Math.max(0.01, r - b)), y0, y1, b);
  }
  /** uv over a box in the deck's plane (x0, z0, w, d), as a picture drawn with the screen's y down (same as deck3d.js). */
  function planar(g, x0, z0, w, d) {
    const p = g.attributes.position, uv = new Float32Array(p.count * 2);
    for (let i = 0; i < p.count; i++) { uv[i * 2] = (p.getX(i) - x0) / w; uv[i * 2 + 1] = 1 - (p.getZ(i) - z0) / d; }
    g.setAttribute('uv', new THREE.BufferAttribute(uv, 2));
    return g;
  }
  const at = (g, x, y, z) => { g.translate(x, y, z); return g; };
  /** Geometries of one material in one draw (positions, normals, uvs; the first's attribute set) (same as deck3d.js). */
  function merge(list) {
    const gs = list.map(g => g.index ? g.toNonIndexed() : g);
    const names = Object.keys(gs[0].attributes).filter(k => gs.every(g => g.attributes[k]));
    const out = new THREE.BufferGeometry();
    for (const k of names) {
      const size = gs[0].attributes[k].itemSize, n = gs.reduce((s, g) => s + g.attributes[k].count, 0), arr = new Float32Array(n * size);
      let o = 0; for (const g of gs) { arr.set(g.attributes[k].array, o); o += g.attributes[k].array.length; }
      out.setAttribute(k, new THREE.BufferAttribute(arr, size));
    }
    return out;
  }

  /* ─────────── moulded parts (the cassette's: from its look prototype's geo.js; x across, y up a face, z out of it, mm) ─────────── */

  /** A rounded rectangle's contour, counter-clockwise, [x, y, nx, ny]; bx adds points along its bottom edge (left to right). */
  function cRR(cx, cy, w, h, r, seg = 8, bx = []) {
    const x0 = cx - w / 2, x1 = cx + w / 2, y0 = cy - h / 2, y1 = cy + h / 2, P = [];
    const arc = (ax, ay, a0) => { for (let i = 0; i <= seg; i++) { const a = a0 + i / seg * Math.PI / 2, c = Math.cos(a), s = Math.sin(a); P.push([ax + r * c, ay + r * s, c, s]); } };
    for (const x of bx) P.push([x, y0, 0, -1]);
    arc(x1 - r, y0 + r, -Math.PI / 2); arc(x1 - r, y1 - r, 0); arc(x0 + r, y1 - r, Math.PI / 2); arc(x0 + r, y0 + r, Math.PI);
    return P;
  }
  /** A circle's contour, counter-clockwise. */
  function cCirc(cx, cy, r, n = 48) { const P = []; for (let i = 0; i < n; i++) { const a = i / n * TAU, c = Math.cos(a), s = Math.sin(a); P.push([cx + r * c, cy + r * s, c, s]); } return P; }
  /** A convex polygon (counter-clockwise corners) with its corners rounded. */
  function cPoly(V, r, seg = 6) {
    const P = [], n = V.length;
    for (let i = 0; i < n; i++) {
      const a = V[(i + n - 1) % n], b = V[i], c = V[(i + 1) % n];
      let ux = a[0] - b[0], uy = a[1] - b[1], vx = c[0] - b[0], vy = c[1] - b[1];
      const lu = Math.hypot(ux, uy), lv = Math.hypot(vx, vy); ux /= lu; uy /= lu; vx /= lv; vy /= lv;
      const ang = Math.acos(Math.max(-1, Math.min(1, ux * vx + uy * vy)));
      const t = r / Math.tan(ang / 2), bxn = ux + vx, byn = uy + vy, bl = Math.hypot(bxn, byn), dc = r / Math.sin(ang / 2);
      const Cx = b[0] + bxn / bl * dc, Cy = b[1] + byn / bl * dc;
      const T1 = [b[0] + ux * t, b[1] + uy * t], T2 = [b[0] + vx * t, b[1] + vy * t];
      const a1 = Math.atan2(T1[1] - Cy, T1[0] - Cx), a2 = Math.atan2(T2[1] - Cy, T2[0] - Cx);
      let d = a2 - a1; while (d > Math.PI) d -= TAU; while (d < -Math.PI) d += TAU;
      for (let k = 0; k <= seg; k++) { const aa = a1 + d * k / seg, cc = Math.cos(aa), ss = Math.sin(aa); P.push([Cx + r * cc, Cy + r * ss, cc, ss]); }
    }
    return P;
  }
  /** A contour pushed into its material by d (hole: the material is outside it). */
  const cRow = (P, d, hole) => { const s = hole ? -1 : 1; return P.map(([x, y, nx, ny]) => [x - d * nx * s, y - d * ny * s]); };
  /** A quarter round at z1 (top: going down to it; else up from it), [z, d] rows ascending in z. */
  function fil(z1, r, n = 5, top = true) {
    const o = [];
    for (let i = 0; i <= n; i++) { const t = i / n * Math.PI / 2; o.push([top ? z1 - r + r * Math.sin(t) : z1 + r - r * Math.sin(t), r * (1 - Math.cos(t))]); }
    return top ? o : o.reverse();
  }
  function geoOf(pos, nor, uv, col) {
    const g = new THREE.BufferGeometry();
    g.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3)); g.setAttribute('normal', new THREE.Float32BufferAttribute(nor, 3));
    g.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2)); g.setAttribute('color', new THREE.Float32BufferAttribute(col || new Array(pos.length).fill(1), 3));
    return g;
  }
  /**
   * A wall swept along a contour P through the profile [[z, d]] (ascending in z; d pushes into the material). o.hole: it faces
   * into the hole; o.skip(i, k): leave that quad open; o.ao(k, z): a shade per row (vertex colour).
   */
  function wall(P, prof, o = {}) {
    const s = o.hole ? -1 : 1, N = P.length, Kn = prof.length;
    const pn = prof.map((p, k) => { const a = prof[Math.max(0, k - 1)], b = prof[Math.min(Kn - 1, k + 1)], dz = b[0] - a[0], dd = b[1] - a[1], l = Math.hypot(dz, dd) || 1; return [dz / l, dd / l]; });
    const pos = [], nor = [], col = [], uv = [];
    const Vx = (i, k) => {
      const [x, y, nx, ny] = P[i % N], fx = nx * s, fy = ny * s, [z, d] = prof[k], [h, v] = pn[k], c = o.ao ? o.ao(k, z, x, y) : 1;
      return { p: [x - d * fx, y - d * fy, z], n: [h * fx, h * fy, v], c, uv: [i / N, k / (Kn - 1)] };
    };
    const push = (...vs) => { for (const q of vs) { pos.push(...q.p); nor.push(...q.n); col.push(q.c, q.c, q.c); uv.push(...q.uv); } };
    for (let i = 0; i < N; i++) for (let k = 0; k < Kn - 1; k++) {
      if (o.skip && o.skip(i, k)) continue;
      const a = Vx(i, k), b = Vx(i + 1, k), c = Vx(i + 1, k + 1), d = Vx(i, k + 1);
      const e1 = [b.p[0] - a.p[0], b.p[1] - a.p[1], b.p[2] - a.p[2]], e2 = [c.p[0] - a.p[0], c.p[1] - a.p[1], c.p[2] - a.p[2]];
      let cx = e1[1] * e2[2] - e1[2] * e2[1], cy = e1[2] * e2[0] - e1[0] * e2[2], cz = e1[0] * e2[1] - e1[1] * e2[0];
      if (Math.abs(cx) + Math.abs(cy) + Math.abs(cz) < 1e-12) { const e3 = [d.p[0] - a.p[0], d.p[1] - a.p[1], d.p[2] - a.p[2]]; cx = e2[1] * e3[2] - e2[2] * e3[1]; cy = e2[2] * e3[0] - e2[0] * e3[2]; cz = e2[0] * e3[1] - e2[1] * e3[0]; }
      const m = [a.n[0] + b.n[0] + c.n[0] + d.n[0], a.n[1] + b.n[1] + c.n[1] + d.n[1], a.n[2] + b.n[2] + c.n[2] + d.n[2]];
      if (cx * m[0] + cy * m[1] + cz * m[2] >= 0) push(a, b, c, a, c, d); else push(a, c, b, a, d, c);
    }
    return geoOf(pos, nor, uv, col);
  }
  /** Turn a non-indexed geometry's faces over. */
  function flipFaces(g) {
    for (const k of Object.keys(g.attributes)) {
      const a = g.attributes[k], s = a.itemSize, arr = a.array;
      for (let t = 0; t < a.count; t += 3) for (let j = 0; j < s; j++) { const x = arr[(t + 1) * s + j]; arr[(t + 1) * s + j] = arr[(t + 2) * s + j]; arr[(t + 2) * s + j] = x; }
    }
    const nn = g.attributes.normal.array; for (let i = 0; i < nn.length; i++) nn[i] = -nn[i];
    return g;
  }
  /** A flat cap at z facing +z (down: −z) over a contour with holes; shade c. */
  function cap(outer, holes, z, c = 1, down = false) {
    const sh = new THREE.Shape(outer.map(p => new THREE.Vector2(p[0], p[1])));
    for (const h of holes) sh.holes.push(new THREE.Path(h.map(p => new THREE.Vector2(p[0], p[1]))));
    const g = new THREE.ShapeGeometry(sh).toNonIndexed(); g.translate(0, 0, z);
    g.setAttribute('color', new THREE.Float32BufferAttribute(new Array(g.attributes.position.count * 3).fill(c), 3));
    if (down) flipFaces(g);
    return g;
  }
  /** uv over a box in x, y (v0, vh: a band of the picture, an atlas's half). */
  function planarXY(g, x0, y0, w, h, v0 = 0, vh = 1) {
    const p = g.attributes.position, uv = new Float32Array(p.count * 2);
    for (let i = 0; i < p.count; i++) { uv[i * 2] = (p.getX(i) - x0) / w; uv[i * 2 + 1] = v0 + (p.getY(i) - y0) / h * vh; }
    g.setAttribute('uv', new THREE.BufferAttribute(uv, 2));
    return g;
  }
  /** Geometries of one material in one draw, with a vertex colour (white where a part has none). */
  function mergeC(list) {
    const gs = list.map(g => g.index ? g.toNonIndexed() : g);
    for (const g of gs) if (!g.attributes.color) g.setAttribute('color', new THREE.Float32BufferAttribute(new Array(g.attributes.position.count * 3).fill(1), 3));
    const out = new THREE.BufferGeometry();
    for (const k of ['position', 'normal', 'uv', 'color']) {
      const size = gs[0].attributes[k].itemSize, n = gs.reduce((s, g) => s + g.attributes[k].count, 0), arr = new Float32Array(n * size);
      let o = 0; for (const g of gs) { arr.set(g.attributes[k].array, o); o += g.attributes[k].array.length; }
      out.setAttribute(k, new THREE.BufferAttribute(arr, size));
    }
    return out;
  }
  /** A turned part about the z axis: a profile [[r, h]] (h up), uv planar over radius R. */
  function latheZ(prof, seg, R) {
    const pos = [], nor = [], uv = [], col = [], P = prof.length;
    // (the normal the side the faces show: out of a profile drawn from the axis outward, up where it rises toward the axis)
    const pn = prof.map((p, i) => { const a = prof[Math.max(0, i - 1)], b = prof[Math.min(P - 1, i + 1)], dr = b[0] - a[0], dh = b[1] - a[1], l = Math.hypot(dr, dh) || 1; return [-dh / l, dr / l]; });
    const Vx = (i, j) => { const f = j / seg * TAU, c = Math.cos(f), s = Math.sin(f), [r, h] = prof[i], [nr, nh] = pn[i]; return { p: [r * c, r * s, h], n: [nr * c, nr * s, nh], uv: [0.5 + r * c / (2 * R), 0.5 + r * s / (2 * R)] }; };
    const push = (...vs) => { for (const q of vs) { pos.push(...q.p); nor.push(...q.n); uv.push(...q.uv); col.push(1, 1, 1); } };
    for (let i = 0; i < P - 1; i++) for (let j = 0; j < seg; j++) { const a = Vx(i, j), b = Vx(i, j + 1), c = Vx(i + 1, j + 1), d = Vx(i + 1, j); push(a, d, c, a, c, b); }
    return geoOf(pos, nor, uv, col);
  }
  /**
   * The camera for a picture worked out elsewhere (tape.js frame(): a pinhole in front of the target, el degrees above it and
   * az degrees round to the right, d away, rolled by roll radians about its own axis, the picture shifted offX px left and
   * off px down): the same numbers, so the 3D lands where the page's table says.
   */
  function fitCam(cam, f, cw, ch, target) {
    const el = f.el * Math.PI / 180, az = (f.az || 0) * Math.PI / 180;
    cam.fov = f.fov; cam.aspect = cw / ch;
    cam.position.set(target.x + f.d * Math.sin(az) * Math.cos(el), target.y + f.d * Math.sin(el), target.z + f.d * Math.cos(az) * Math.cos(el)); cam.up.set(0, 1, 0); cam.lookAt(target);
    if (f.roll) cam.rotateZ(f.roll);                                   // (rolled about its own axis: the face's level edges level)
    cam.setViewOffset(cw, ch, f.offX || 0, f.off, cw, ch);
    cam.near = Math.max(1, f.d * 0.25); cam.far = f.d * 6;
    cam.updateProjectionMatrix(); cam.updateMatrixWorld();
    return cam;
  }

  /* ───────────────────────────── pictures ───────────────────────────── */

  const canvas2d = (w, h) => { const c = document.createElement('canvas'); c.width = w; c.height = h; return [c, c.getContext('2d')]; };
  /** A seeded random (same as deck3d.js). */
  function seeded(s) { return () => (s = (s * 16807) % 2147483647) / 2147483647; }
  function tex(c, o = {}) {
    const t = new THREE.CanvasTexture(c);
    t.colorSpace = o.srgb === false ? THREE.NoColorSpace : THREE.SRGBColorSpace;
    t.anisotropy = o.aniso || 8; if (o.wrap) t.wrapS = t.wrapT = THREE.RepeatWrapping;
    if (o.channel) t.channel = o.channel;
    return t;
  }
  /** One row of numbers per radius (v = r / R), constant around: rings (same as deck3d.js, with the radius it spans). */
  function polar(n, fill, R = 300) {
    const d = new Uint8Array(4 * n * 4);
    const t = new THREE.DataTexture(d, 4, n, THREE.RGBAFormat);
    t.wrapS = t.wrapT = THREE.ClampToEdgeWrapping; t.magFilter = THREE.LinearFilter; t.minFilter = THREE.LinearMipmapLinearFilter;
    t.generateMipmaps = true; t.anisotropy = 8;
    t.fill = () => { for (let i = 0; i < n; i++) { const px = fill(i / (n - 1) * R, i); for (let k = 0; k < 4; k++) d.set(px, (i * 4 + k) * 4); } t.needsUpdate = true; };
    t.fill();
    return t;
  }
  const FONT = '"Iowan Old Style","Palatino Linotype",Palatino,P052,"Book Antiqua",Georgia,serif';
  /**
   * A nameplate's face: brushed brass with the name engraved and filled with black enamel, a thin bright chamfer line inside
   * its edge; [colour, metal/roughness] (deck3d.js's plateFace, with its words given).
   */
  function plateFace(words, o = {}) {
    const W = o.w || 1024, H = o.h || 128, [c, g] = canvas2d(W, H), [m, h] = canvas2d(W, H), rnd = seeded(77);
    g.fillStyle = '#b8924a'; g.fillRect(0, 0, W, H);
    for (let i = 0; i < 900; i++) { const y = rnd() * H, a = 0.03 + rnd() * 0.06; g.fillStyle = rnd() < 0.5 ? 'rgba(255,245,210,' + a + ')' : 'rgba(80,60,10,' + a + ')'; g.fillRect(0, y, W, 0.6 + rnd()); }
    g.strokeStyle = 'rgba(255,240,200,.55)'; g.lineWidth = 3; g.strokeRect(9, 9, W - 18, H - 18);
    h.fillStyle = 'rgb(0,92,255)'; h.fillRect(0, 0, W, H);                // G roughness 0.36, B metal 1
    const name = (ctx, fill) => {
      ctx.font = '600 ' + (o.size || 56) + 'px "Didot","Bodoni 72",' + FONT; ctx.textAlign = 'center'; ctx.textBaseline = 'middle'; if ('letterSpacing' in ctx) ctx.letterSpacing = (o.spacing || 13) + 'px';
      ctx.fillStyle = fill; ctx.fillText(words, W / 2 + 6, H / 2 + 3);
    };
    name(g, '#120c04'); name(h, 'rgb(0,170,0)');                            // the enamel: rough 0.67, not metal
    return [tex(c), tex(m, { srgb: false })];
  }
  /** A soft round spot (a glow, a shadow) (same as deck3d.js). */
  function spot(inner = 0.0) {
    const [c, g] = canvas2d(128, 128), gr = g.createRadialGradient(64, 64, 64 * inner, 64, 64, 64);
    gr.addColorStop(0, 'rgba(255,255,255,1)'); gr.addColorStop(0.5, 'rgba(255,255,255,.35)'); gr.addColorStop(1, 'rgba(255,255,255,0)');
    g.fillStyle = gr; g.fillRect(0, 0, 128, 128);
    return tex(c, { srgb: false });
  }

  /* ───────────────────────────── the room and the light ───────────────────────────── */

  /**
   * The listening room around the decks, in metres from the deck: what lacquer, brass, chrome, glass and vinyl reflect (same
   * as deck3d.js). o.over adds what a machine with flat metal on top needs to show it is metal: the room's ceiling over it lit
   * by a broad soft light (a flat brushed plate seen from straight above mirrors only what is right over it).
   */
  function room(renderer, o = {}) {
    const s = new THREE.Scene(), lit = (c, k) => new THREE.MeshBasicMaterial({ color: new THREE.Color(c).multiplyScalar(k), side: THREE.DoubleSide });
    const plane = (w, h, m, x, y, z, rx, ry) => { const p = new THREE.Mesh(new THREE.PlaneGeometry(w, h), m); p.position.set(x, y, z); p.rotation.set(rx || 0, ry || 0, 0); s.add(p); return p; };
    plane(8, 8, lit(0x2e3034, 0.22), 0, 2.4, 0, Math.PI / 2);            // ceiling, a neutral dark grey
    plane(8, 8, lit(0x2a1c12, 0.1), 0, -0.9, 0, -Math.PI / 2);            // floor
    plane(8, 4, lit(0x1f3b2d, 0.22), 0, 0.8, -4, 0);                       // felt walls (the piece's #1f3b2d)
    plane(8, 4, lit(0x1f3b2d, 0.18), 0, 0.8, 4, 0);
    plane(8, 4, lit(0x1f3b2d, 0.2), -4, 0.8, 0, 0, Math.PI / 2);
    plane(8, 4, lit(0x1f3b2d, 0.16), 4, 0.8, 0, 0, Math.PI / 2);
    const [c, g] = canvas2d(256, 128);
    g.fillStyle = '#000'; g.fillRect(0, 0, 256, 128);
    const gr = g.createLinearGradient(0, 0, 256, 0); gr.addColorStop(0, '#d8d8d8'); gr.addColorStop(0.5, '#fff'); gr.addColorStop(1, '#d8d8d8');
    g.fillStyle = gr; g.fillRect(6, 6, 244, 116);
    g.fillStyle = '#000'; g.fillRect(126, 6, 4, 116);                          // the frame's bar across it
    const shaped = new THREE.CanvasTexture(c);
    const panel = (k, c, map) => new THREE.MeshBasicMaterial({ color: new THREE.Color(c).multiplyScalar(k), map, side: THREE.DoubleSide });
    plane(1.05, 0.5, panel(3.2, 0xf7f5f2, shaped), -0.72, 2.38, -0.55, Math.PI / 2); // a ceiling panel up and to the left
    plane(1.2, 0.9, lit(0xffe9d2, 3.4), -1.35, 2.0, -1.15, Math.PI / 2);        // the lamp's shade, off to the side
    plane(1.6, 1.3, lit(0xd6e0ff, 2.6), 3.98, 1.25, -0.6, 0, -Math.PI / 2);   // a cool window, right
    plane(1.0, 0.6, lit(0xfff0e0, 2.0), 0.9, 2.38, 1.3, Math.PI / 2);        // a second, small panel behind
    plane(1.4, 0.8, lit(0xf2f0ec, 1.3), 1.25, 1.5, 1.6, Math.PI / 2);        // the far side's light
    const bulb = new THREE.Mesh(new THREE.SphereGeometry(0.07, 12, 8), lit(0xffe6c8, 40)); bulb.position.set(-1.7, 1.45, -1.3); s.add(bulb);
    // a machine's own lights in the room, facing it: [w, h, colour, brightness, x, y, z, its turn in its plane] (the cassette's
    // narrow tall strip just off the mirror angle: one crisp band across its window, a soft sheen on its plastic)
    for (const [w, h, c, k, x, y, z, rz] of o.panels || []) { const p = new THREE.Mesh(new THREE.PlaneGeometry(w, h), lit(c, k)); p.position.set(x, y, z); p.lookAt(0, 0, 0); p.rotateZ(rz || 0); s.add(p); }
    let over = null;
    if (o.over) {
      // a warm ceiling over the machine (lit by the room's lamps: brightest toward the lamp, up and to the left), and the edge
      // of the crisp panel just past straight up, where a flat plate's sheen catches it toward its top left
      const [c2, g2] = canvas2d(256, 256);
      const r2 = g2.createRadialGradient(70, 70, 10, 110, 110, 210);
      r2.addColorStop(0, '#ffffff'); r2.addColorStop(0.45, '#d9d2c8'); r2.addColorStop(1, '#5c5852');
      g2.fillStyle = r2; g2.fillRect(0, 0, 256, 256);
      over = new THREE.CanvasTexture(c2); over.colorSpace = THREE.SRGBColorSpace;
      plane(3.2, 3.2, panel(o.over, 0xfff6ea, over), 0, 2.3, 0, Math.PI / 2);
      plane(0.7, 0.34, panel(2.6, 0xf7f5f2, shaped), -0.34, 2.28, -0.3, Math.PI / 2);
    }
    const pm = new THREE.PMREMGenerator(renderer);
    const env = pm.fromScene(s, 0.02, 0.05, 20).texture;
    pm.dispose(); shaped.dispose(); if (over) over.dispose(); s.traverse(x => { if (x.geometry) x.geometry.dispose(); if (x.material) x.material.dispose(); });
    return env;
  }
  /**
   * Khronos PBR Neutral with its toe a fraction as deep (same as deck3d.js): patched into the page's one three.js once; whichever
   * deck patches first, the result is the same (both use the toe 0.5).
   */
  function softNeutral(toe) {
    const C = THREE.ShaderChunk, from = 'vec3 CustomToneMapping( vec3 color ) { return color; }';
    if (C.tonemapping_pars_fragment.includes(from)) C.tonemapping_pars_fragment = C.tonemapping_pars_fragment.replace(from, [
      'vec3 CustomToneMapping( vec3 color ) {',
      '  const float StartCompression = 0.8 - 0.04; const float Desaturation = 0.15;',
      '  color *= toneMappingExposure;',
      '  float x = min( color.r, min( color.g, color.b ) );',
      '  color -= ( x < 0.08 ? x - 6.25 * x * x : 0.04 ) * ' + Number(toe).toFixed(3) + ';',
      '  float peak = max( color.r, max( color.g, color.b ) );',
      '  if ( peak < StartCompression ) return color;',
      '  float d = 1. - StartCompression;',
      '  float newPeak = 1. - d * d / ( peak + d - StartCompression );',
      '  color *= newPeak / peak;',
      '  float g = 1. - 1. / ( Desaturation * ( peak - newPeak ) + 1. );',
      '  return mix( color, vec3( newPeak ), g );',
      '}'].join('\n'));
    return THREE.CustomToneMapping;
  }

  /* ───────────────────────────── the bake's quads ───────────────────────────── */

  const QUAD = 'varying vec2 vUv; void main(){ vUv = uv; gl_Position = vec4(position.xy, 0.0, 1.0); }';
  const fsQuad = m => { const q = new THREE.Mesh(new THREE.PlaneGeometry(2, 2), m); q.frustumCulled = false; return q; };
  /** The bake under what moves: one quad over the whole canvas, tone-mapped as it is shown (same as deck3d.js). */
  const bgM = () => new THREE.ShaderMaterial({ uniforms: { map: { value: null } }, depthTest: false, depthWrite: false, blending: THREE.NoBlending, toneMapped: true, vertexShader: QUAD,
    fragmentShader: 'uniform sampler2D map; varying vec2 vUv;\nvoid main(){ gl_FragColor = texture2D(map, vUv);\n#include <tonemapping_fragment>\n#include <colorspace_fragment>\n}' });
  /** A bake drawn at twice the size, each pixel the mean of its four (same as deck3d.js). */
  const downM = () => new THREE.ShaderMaterial({ uniforms: { map: { value: null } }, depthTest: false, depthWrite: false, blending: THREE.NoBlending, toneMapped: false, vertexShader: QUAD,
    fragmentShader: 'uniform sampler2D map; varying vec2 vUv; void main(){ gl_FragColor = texture2D(map, vUv); }' });
  /**
   * A bake drawn alone on a clear picture (premultiplied: the colour already times its cover), laid over what is under it as
   * it is shown: its colour tone-mapped, then covering by its alpha. deck3d.js's overM lays one bake over another; this one
   * lays a bake over the moving parts drawn this frame.
   */
  const overM = () => new THREE.ShaderMaterial({ uniforms: { map: { value: null } }, depthTest: false, depthWrite: false, transparent: true, toneMapped: true, vertexShader: QUAD,
    blending: THREE.CustomBlending, blendSrc: THREE.OneFactor, blendDst: THREE.OneMinusSrcAlphaFactor, blendSrcAlpha: THREE.OneFactor, blendDstAlpha: THREE.OneMinusSrcAlphaFactor,
    fragmentShader: 'uniform sampler2D map; varying vec2 vUv;\nvoid main(){ vec4 o = texture2D(map, vUv); if (o.a < 0.002) discard;\n'
      + 'gl_FragColor = vec4(o.rgb / o.a, 1.0);\n#include <tonemapping_fragment>\n#include <colorspace_fragment>\ngl_FragColor = vec4(gl_FragColor.rgb * o.a, o.a);\n}' });

  /**
   * Everything a deck holds on the GPU and in the page, so that giving up lets all of it go: the scenes' geometries, materials
   * and pictures, the bakes, the room's light, the observers, the renderer, and the context itself (same as deck3d.js).
   */
  function release(o) {
    const tx = t => { try { if (t && t.isTexture) t.dispose(); } catch (e) {} };
    try {
      for (const sc of o.scenes) if (sc) sc.traverse(x => {
        if (x.geometry) x.geometry.dispose();
        for (const m of x.material ? [].concat(x.material) : []) {
          for (const k of Object.keys(m)) tx(m[k]);
          if (m.uniforms) for (const u of Object.values(m.uniforms)) tx(u && u.value);
          m.dispose();
        }
      });
    } catch (e) {}
    for (const t of o.textures) tx(t);
    for (const rt of o.targets()) { try { rt && rt.dispose(); } catch (e) {} }
    tx(o.env);
    for (const ob of o.observers) { try { ob.disconnect(); } catch (e) {} }
    try { o.R && o.R.dispose(); } catch (e) {}
    try { const lc = o.gl && !o.gl.isContextLost() && o.gl.getExtension('WEBGL_lose_context'); if (lc) lc.loseContext(); } catch (e) {}
    try { o.cv && o.cv.remove(); } catch (e) {}
    o.scenes.length = 0; o.textures.length = 0; o.observers.length = 0; o.R = null; o.env = null;
  }

  return { TAU, ring, rrect, lift, slab, planar, at, merge, canvas2d, seeded, tex, polar, FONT, plateFace, spot, room, softNeutral, bgM, downM, overM, fsQuad, release,
    cRR, cCirc, cPoly, cRow, fil, geoOf, wall, flipFaces, cap, planarXY, mergeC, latheZ, fitCam };
}
