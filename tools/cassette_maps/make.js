// Paints the LP page cassette's pictures in Chromium (paint.js) and writes them as WebP into app/src/main/assets/piece/cassette/.
//   node tools/cassette_maps/make.js
// The label's print is set in Gowun Dodum (OFL, @fontsource/gowun-dodum 5.3.0): its CSS and woff2 files are read from
// DODUM_DIR (a folder holding dodum.css and dodum/*.woff2; the font is only painted into the pictures, never shipped).
// Needs Playwright's Chromium and Python's Pillow (with WebP).
const { chromium } = require('playwright');
const fs = require('fs'), path = require('path'), os = require('os'), { execFileSync } = require('child_process');
const ROOT = path.join(__dirname, '../..'), OUT = path.join(ROOT, 'app/src/main/assets/piece/cassette');
const DODUM = process.env.DODUM_DIR || '';
if (!DODUM || !fs.existsSync(path.join(DODUM, 'dodum.css'))) { console.error('set DODUM_DIR to a folder with dodum.css and dodum/*.woff2 (@fontsource/gowun-dodum)'); process.exit(2); }
const HOST = 'https://maps.local';
(async () => {
  const b = await chromium.launch();
  const page = await b.newPage();
  page.on('pageerror', e => console.error('page:', e.message));
  await page.route('**/*', route => {
    const u = new URL(route.request().url());
    if (u.origin !== HOST) return route.fulfill({ status: 404, body: '' });
    if (u.pathname === '/') return route.fulfill({ contentType: 'text/html', body: '<!doctype html><link rel="stylesheet" href="/fonts/dodum.css"><body></body>' });
    if (u.pathname === '/paint.js') return route.fulfill({ contentType: 'text/javascript', body: fs.readFileSync(path.join(__dirname, 'paint.js')) });
    if (u.pathname === '/fonts/dodum.css') return route.fulfill({ contentType: 'text/css', body: fs.readFileSync(path.join(DODUM, 'dodum.css')) });
    const m = u.pathname.match(/^\/fonts\/dodum\/([\w.-]+\.woff2)$/);
    if (m) return route.fulfill({ contentType: 'font/woff2', body: fs.readFileSync(path.join(DODUM, 'dodum', m[1])) });
    return route.fulfill({ status: 404, body: '' });
  });
  await page.goto(HOST + '/');
  const pics = await page.evaluate(async () => {
    const P = await import('/paint.js'), all = await P.all(), out = {};
    for (const [k, [c, kind]] of Object.entries(all)) out[k] = { kind, w: c.width, h: c.height, png: c.toDataURL('image/png') };
    return out;
  });
  await b.close();
  const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'casmaps-'));
  fs.mkdirSync(OUT, { recursive: true });
  const jobs = [];
  for (const [k, p] of Object.entries(pics)) {
    const png = path.join(tmp, k + '.png');
    fs.writeFileSync(png, Buffer.from(p.png.split(',')[1], 'base64'));
    jobs.push([png, path.join(OUT, k + '.webp'), p.kind]);
  }
  // colour lossy (q 90), data lossy at a higher quality, normal maps and the window's print exact (lossless)
  execFileSync('python3', ['-I', '-c', [
    'import sys, json',
    'from PIL import Image',
    'for src, dst, kind in json.loads(sys.argv[1]):',
    '    im = Image.open(src)',
    '    im = im.convert("RGBA") if kind == "exact" and "window" in dst else im.convert("RGB")',
    '    if kind == "exact": im.save(dst, "WEBP", lossless=True, quality=100, method=6)',
    '    else: im.save(dst, "WEBP", quality=(90 if kind == "color" else 94), method=6)',
  ].join('\n'), JSON.stringify(jobs)]);
  let total = 0;
  for (const [, dst] of jobs) { const n = fs.statSync(dst).size; total += n; console.log(path.basename(dst), pics[path.basename(dst, '.webp')].w + '×' + pics[path.basename(dst, '.webp')].h, (n / 1024).toFixed(1) + ' KB'); }
  console.log('total', (total / 1024).toFixed(0) + ' KB');
  fs.rmSync(tmp, { recursive: true, force: true });
})().catch(e => { console.error(e); process.exit(1); });
