// Browser smoke test of the web build (headless Chromium via Playwright).
// usage: node web/tools/smoke_test.js <dist dir> <screenshot prefix>
// Drives the real UI with the mouse at a fixed 1280x720 viewport (coordinates match the panel
// layout at that size): pad -> sound, Play -> sequencer, extended mode, demo song playback,
// song WAV + MIDI export as downloads, IndexedDB persistence across a reload. Exits 1 on failure.
const http = require('http'), fs = require('fs'), path = require('path');
const { chromium } = require('playwright');
const [dir, out = 'smoke'] = process.argv.slice(2);
const types = { '.html': 'text/html', '.js': 'text/javascript', '.mjs': 'text/javascript', '.wasm': 'application/wasm', '.json': 'application/json', '.ttf': 'font/ttf' };

const failures = [];
const ci = !!process.env.GITHUB_ACTIONS;
const check = (ok, what, detail) => {
  console.log((ok ? 'PASS ' : 'FAIL ') + what + (detail ? '  ' + detail : ''));
  if (!ok) { failures.push(what); if (ci) console.log(`::error::smoke test: ${what} ${detail || ''}`.slice(0, 900)); }
};

const srv = http.createServer((req, res) => {
  let p = path.join(dir, decodeURIComponent(req.url.split('?')[0])); if (p.endsWith('/')) p += 'index.html';
  fs.readFile(p, (e, d) => {
    if (e) { res.writeHead(404); res.end(); return; }
    res.writeHead(200, { 'Content-Type': types[path.extname(p)] || 'application/octet-stream', 'Content-Length': d.length }); res.end(d);
  });
}).listen(0, async () => {
  const b = await chromium.launch();
  try {
    const pg = await b.newPage({ viewport: { width: 1280, height: 720 }, acceptDownloads: true });
    const errors = [];
    pg.on('console', (m) => { if (m.type() === 'error') errors.push(m.text().slice(0, 1500)); });
    console.log('browser', b.version());
    pg.on('pageerror', (e) => errors.push('pageerror: ' + e.message + ' ' + String(e.stack || '').slice(0, 600)));
    const loaded = () => pg.waitForFunction(() => !document.getElementById('loading'), null, { timeout: 120000 });
    const t0 = Date.now();
    await pg.goto(`http://localhost:${srv.address().port}/`);
    await loaded();
    console.log('loaded in', Date.now() - t0, 'ms');
    await pg.waitForTimeout(1500);
    // diagnostics: rendering surface, WebGL, audio, and the engine without the UI in between
    const diag = await pg.evaluate(async () => {
      const c = document.querySelector('canvas');
      const gl = document.createElement('canvas').getContext('webgl2');
      const before = E2.statusInt(4);
      E2.resumeAudio();
      E2.command(6, 0, 60, 100, 0, 0, 0, 0);   // note on, part 1
      await new Promise((r) => setTimeout(r, 300));
      const r = { canvas: c ? `${c.width}x${c.height}` : 'none', webgl2: !!gl, renderer: gl ? gl.getParameter(gl.RENDERER) : '',
        audio: E2.audioState(), ready: E2.audioReady(), voicesBefore: before, voicesAfterNoteOn: E2.statusInt(4), err: E2.lastError() };
      E2.command(8, 0, 0, 0, 0, 0, 0, 0);
      return r;
    });
    console.log('diagnostics', JSON.stringify(diag));
    if (ci) console.log('::notice::smoke diagnostics ' + JSON.stringify(diag) + ' early errors: ' + errors.join(' | ').slice(0, 2500) + ' browser ' + b.version());
    await pg.screenshot({ path: out + '_start.png' });
    const st = () => pg.evaluate(() => ({ state: E2.audioState(), playing: E2.statusInt(2), step: E2.statusInt(0), voices: E2.statusInt(4),
      peak: +E2.statusFloat(1).toFixed(3), trig1: E2.statusInt(6), section: E2.statusInt(3) }));

    // pad 1 (the first click also starts the AudioContext)
    await pg.mouse.move(404, 512); await pg.mouse.down(); await pg.waitForTimeout(150);
    let s = await st();
    check(s.state === 'running' && s.voices > 0 && s.peak > 0.01, 'pad 1 plays a sound', JSON.stringify(s));
    await pg.mouse.up();

    await pg.mouse.click(216, 362); await pg.waitForTimeout(1200);   // play
    s = await st();
    check(s.playing === 1 && s.step > 0, 'Play runs the sequencer', JSON.stringify(s));
    await pg.mouse.click(152, 362); await pg.waitForTimeout(400);    // stop
    check((await st()).playing === 0, 'Stop stops the sequencer');
    await pg.screenshot({ path: out + '_original.png' });

    await pg.mouse.click(40, 14); await pg.waitForTimeout(800);       // extended mode
    await pg.mouse.click(921, 18); await pg.waitForTimeout(400);      // Song tab
    await pg.mouse.click(839, 142); await pg.waitForTimeout(800);     // first demo song
    await pg.mouse.click(814, 103); await pg.waitForTimeout(2500);    // play
    s = await st();
    check(s.playing === 1 && s.peak > 0.01 && s.trig1 > 0, 'demo song plays with audio', JSON.stringify(s));
    await pg.screenshot({ path: out + '_song.png' });
    await pg.mouse.click(882, 103); await pg.waitForTimeout(300);     // stop

    await pg.mouse.click(1046, 18); await pg.waitForTimeout(400);     // Export tab
    for (const [label, x, y, magic, min] of [['song WAV', 825, 242, 'RIFF', 1000000], ['pattern MIDI', 830, 274, 'MThd', 20]]) {
      const dl = pg.waitForEvent('download', { timeout: 120000 });
      await pg.mouse.click(x, y);
      const d = await dl;
      const buf = fs.readFileSync(await d.path());
      check(buf.subarray(0, 4).toString('latin1') === magic && buf.length > min, label + ' export downloads', `${d.suggestedFilename()} ${buf.length} bytes`);
    }
    await pg.screenshot({ path: out + '_export.png' });

    // persistence: a file written to /storage survives a reload (IndexedDB)
    await pg.evaluate(() => { E2.writeText('/storage/projects/Smoke Test.e2sim', '{"x":1}'); E2.persist(); });
    await pg.waitForTimeout(1500);
    await pg.reload();
    await loaded();
    const files = await pg.evaluate(() => E2.listFiles('/storage/projects', 'e2sim'));
    check(files.split('\n').includes('Smoke Test.e2sim'), 'storage persists across reload', JSON.stringify(files));

    check(errors.length === 0, 'no console errors', errors.join(' | '));
  } catch (e) {
    check(false, 'test run', String(e));
  } finally {
    await b.close(); srv.close();
    console.log(failures.length ? `${failures.length} FAILED` : 'ALL PASSED');
    process.exit(failures.length ? 1 : 0);
  }
});
