/*
  The LP page's three.js kit: what its 3D machines share (geometry, pictures, the listening room, the tone mapping, the bake's
  quads and letting everything go). An ES module with no effects of its own: kit(THREE) gives the helpers for the page's one
  three.js (the importmap's). The cassette (tape3d.js) uses it; the turntable (deck3d.js) still has its own copies of the same
  functions, each marked here "same as deck3d.js" (moving deck3d onto this kit is a later step of its own, behind its checks).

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

  return { TAU, ring, rrect, lift, slab, planar, at, merge, canvas2d, seeded, tex, polar, FONT, plateFace, spot, room, softNeutral, bgM, downM, overM, fsQuad, release };
}
