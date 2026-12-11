// Main-thread side of the browser build. Loads content and both engine instances, then exposes
// globalThis.E2 - the small synchronous API that WebEngine.kt / WebPlatform.kt call.
//
// Two instances of the same C++ engine (web/engine/e2web.cpp):
//  - main thread: exports, waveform views, kick/synth rendering, the virtual file system
//    (persisted in IndexedDB under /storage);
//  - AudioWorklet (e2worklet.mjs): real-time audio.
// State changes go to both; real-time-only commands (play, notes, ...) only to the worklet;
// queries are answered by the main instance, transport status comes from the worklet.
import createE2 from './e2engine.mjs';

// EngineCommands.kt / e2::CmdType: commands that only make sense for the real-time instance
const REALTIME_ONLY = new Set([0, 1, 6, 7, 8, 13, 21, 23, 24, 28]);
const SAMPLE_RATE = 48000;

export async function initE2(progress) {
  const m = await createE2({ print() {}, printErr: (t) => console.warn(t) });
  m._e2_init(SAMPLE_RATE);
  const ints = m._malloc(4 * 22), floats = m._malloc(4 * 19), notesBuf = m._malloc(4 * 16), info = m._malloc(4 * 5);
  const str = (s) => m.stringToNewUTF8(s);
  const withStr = (s, f) => { const p = str(s); try { return f(p); } finally { m._free(p); } };
  const withStr2 = (a, b, f) => withStr(a, (pa) => withStr(b, (pb) => f(pa, pb)));

  // persistent storage
  m.FS.mkdir('/storage');
  m.FS.mount(m.IDBFS, {}, '/storage');
  await new Promise((res) => m.FS.syncfs(true, () => res()));

  // content
  progress('Inhalte / content', 0);
  const assets = await (await fetch('assets.json')).json();
  // fallback font for symbols the default web font lacks (▶ ◀ ✕ × → ·)
  const fontB64 = await fetch('fonts/DejaVuSans.ttf').then((r) => r.arrayBuffer()).then(b64).catch(() => '');
  const pack = await fetchWithProgress('soundbank.pack', (f) => progress('Sounds', f));
  progress('Sounds dekodieren / decoding', 1);
  const p = m._malloc(pack.byteLength);
  m.HEAPU8.set(new Uint8Array(pack), p);
  const samples = m._e2_load_soundbank_pack(p, pack.byteLength);
  m._free(p);

  // audio
  let ctx = null, node = null, ready = false, workletError = '';
  let status = { ints: new Int32Array(22), floats: new Float32Array(19) };
  const queue = [];
  const post = (msg, transfer) => (node ? node.port.postMessage(msg, transfer || []) : queue.push([msg, transfer]));
  try {
    ctx = new AudioContext({ latencyHint: 'interactive' });
    await ctx.audioWorklet.addModule('e2worklet.mjs');
    node = new AudioWorkletNode(ctx, 'e2-processor', { numberOfInputs: 0, outputChannelCount: [2] });
    node.port.onmessage = (e) => {
      const d = e.data;
      if (d.type === 'status') status = d;
      else if (d.type === 'ready') ready = true;
      else if (d.type === 'error') workletError = d.message;
    };
    node.connect(ctx.destination);
    node.port.postMessage({ op: 'pack', data: pack }, [pack]);
    for (const [msg, tr] of queue) node.port.postMessage(msg, tr || []);
    // browsers start audio only after a user gesture: resume on the first click / key
    const resume = () => { if (ctx.state !== 'running') ctx.resume(); };
    for (const ev of ['pointerdown', 'keydown', 'touchstart']) window.addEventListener(ev, resume, { capture: true });
  } catch (err) {
    workletError = 'Web Audio: ' + err;
    console.error(err);
  }

  const fileExists = (path) => { try { m.FS.stat(path); return true; } catch { return false; } };
  const mkdirs = (path) => {
    let cur = '';
    for (const part of path.split('/').filter(Boolean)) {
      cur += '/' + part;
      if (!fileExists(cur)) m.FS.mkdir(cur);
    }
  };
  let persistTimer = null;

  globalThis.E2 = {
    samples,
    fontBase64() { return fontB64; },
    // ---------------------------------------------------------------- engine
    command(type, a, b, c, d, i1, f1, f2) {
      const args = [type, a, b, c, d, i1, f1, f2];
      post({ op: 'cmd', args });
      return REALTIME_ONLY.has(type) ? 1 : m._e2_command(...args);
    },
    setStep(part, step, on, notesCsv, vel, gate) {
      const notes = notesCsv ? notesCsv.split(',').map(Number).slice(0, 16) : [];
      m.HEAP32.set(notes, notesBuf >> 2);
      post({ op: 'step', part, step, on, notes, vel, gate });
      return m._e2_set_step(part, step, on, notesBuf, notes.length, vel, gate);
    },
    loadPattern(slot, json) { post({ op: 'pattern', slot, json }); return withStr(json, (s) => m._e2_load_pattern(slot, s)); },
    loadSong(json, first) { post({ op: 'song', json, first }); return withStr(json, (s) => m._e2_load_song(s, first)); },
    renderKick(n, json, seed) { post({ op: 'kick', n, json, seed }); return withStr(json, (s) => m._e2_render_kick(n, s, seed)); },
    renderSynth(n, json, note, gate) { post({ op: 'synth', n, json, note, gate }); return withStr(json, (s) => m._e2_render_synth(n, s, note, gate)); },
    loadSampleFile(n, path) {
      const ok = withStr(path, (s) => m._e2_load_sample_file(n, s));
      if (ok) { const copy = m.FS.readFile(path).slice(); post({ op: 'sample', n, data: copy.buffer }, [copy.buffer]); }
      return ok;
    },
    saveSample(n, path) { return withStr(path, (s) => m._e2_save_sample(n, s)); },
    sampleInfo(n) { m._e2_sample_info(n, info); return Array.from(m.HEAP32.subarray(info >> 2, (info >> 2) + 5)).join(','); },
    sampleWaveform(n, buckets) {
      const out = m._malloc(8 * buckets);
      m._e2_sample_waveform(n, buckets, out);
      const v = Array.from(m.HEAPF32.subarray(out >> 2, (out >> 2) + 2 * buckets), (x) => x.toFixed(4)).join(',');
      m._free(out);
      return v;
    },
    exportWav(mode, slot, loops, solo, path, fmt) { return withStr(path, (s) => m._e2_export_wav(mode, slot, loops, solo, s, fmt)); },
    exportMidi(slot, loops, path) { return withStr(path, (s) => m._e2_export_midi(slot, loops, s)); },
    lastError() { return workletError || m.UTF8ToString(m._e2_last_error()); },
    collectGarbage() { m._e2_collect_garbage(); },
    statusInt(i) { return status.ints[i] | 0; },
    statusFloat(i) { return status.floats[i] || 0; },
    audioReady() { return ready; },
    audioState() { return ctx ? ctx.state : 'none'; },
    resumeAudio() { if (ctx && ctx.state !== 'running') ctx.resume(); },
    suspendAudio() { if (ctx && ctx.state === 'running') ctx.suspend(); },
    // [sampleRate, framesPerBurst, xruns, latency*10]
    outputInfo() {
      if (!ctx) return '0,0,0,0';
      const lat = ((ctx.baseLatency || 0) + (ctx.outputLatency || 0)) * 1000;
      return [ctx.sampleRate, 128, 0, Math.round(lat * 10)].join(',');
    },
    // ---------------------------------------------------------------- content + storage
    readAsset(path) { const t = assets[path]; if (t === undefined) throw new Error('asset not found: ' + path); return t; },
    listAssets(dir) {
      const pre = dir.endsWith('/') ? dir : dir + '/';
      const names = new Set();
      for (const k of Object.keys(assets)) if (k.startsWith(pre)) names.add(k.slice(pre.length).split('/')[0]);
      return [...names].sort().join('\n');
    },
    listFiles(dir, ext) {
      if (!fileExists(dir)) return '';
      return m.FS.readdir(dir).filter((n) => n !== '.' && n !== '..' && m.FS.isFile(m.FS.stat(dir + '/' + n).mode)
        && (!ext || n.endsWith('.' + ext))).sort().join('\n');
    },
    readText(path) { return fileExists(path) ? m.FS.readFile(path, { encoding: 'utf8' }) : null; },
    writeText(path, text) { mkdirs(path.substring(0, path.lastIndexOf('/'))); m.FS.writeFile(path, text); },
    deleteFile(path) { if (fileExists(path)) m.FS.unlink(path); },
    mkdirs,
    persist() {
      clearTimeout(persistTimer);
      persistTimer = setTimeout(() => m.FS.syncfs(false, (err) => err && console.warn('IndexedDB sync failed', err)), 300);
    },
    // browser download of an exported file
    download(path, mime) {
      const bytes = m.FS.readFile(path);
      const a = document.createElement('a');
      a.href = URL.createObjectURL(new Blob([bytes], { type: mime }));
      a.download = path.substring(path.lastIndexOf('/') + 1);
      document.body.appendChild(a); a.click(); a.remove();
      setTimeout(() => URL.revokeObjectURL(a.href), 10000);
      return 'Downloads/' + a.download;
    },
    // file picker for WAV import; result is polled with takePicked()
    picked: null,
    pickWav() {
      const input = document.createElement('input');
      input.type = 'file';
      input.accept = '.wav,audio/wav,audio/x-wav';
      input.onchange = async () => {
        const f = input.files && input.files[0];
        if (!f) { E2.picked = ''; return; }
        const path = '/tmp/import/' + f.name.replace(/[^A-Za-z0-9._-]/g, '_');
        mkdirs('/tmp/import');
        m.FS.writeFile(path, new Uint8Array(await f.arrayBuffer()));
        E2.picked = path;
      };
      input.click();
    },
    takePicked() { const p = E2.picked; E2.picked = null; return p; },
    // Web MIDI (optional): first call asks the browser for access, later calls list inputs
    midi: null,
    midiInputs() {
      if (!navigator.requestMIDIAccess) return '';
      if (!E2.midi) { E2.midi = 'pending'; navigator.requestMIDIAccess().then((a) => (E2.midi = a), () => (E2.midi = 'denied')); return ''; }
      if (typeof E2.midi === 'string') return '';
      return [...E2.midi.inputs.values()].map((i) => i.name || i.id).join('\n');
    },
    midiQueue: [],
    openMidiInput(name) {
      if (!E2.midi || typeof E2.midi === 'string') return false;
      const inp = [...E2.midi.inputs.values()].find((i) => (i.name || i.id) === name);
      if (!inp) return false;
      inp.onmidimessage = (e) => E2.midiQueue.push(Array.from(e.data).join(','));
      return true;
    },
    takeMidi() { return E2.midiQueue.length ? E2.midiQueue.shift() : null; },
  };
  return globalThis.E2;
}

function b64(buf) {
  const bytes = new Uint8Array(buf);
  let s = '';
  for (let i = 0; i < bytes.length; i += 0x8000) s += String.fromCharCode.apply(null, bytes.subarray(i, i + 0x8000));
  return btoa(s);
}

async function fetchWithProgress(url, onProgress) {
  const res = await fetch(url);
  if (!res.ok) throw new Error(url + ': HTTP ' + res.status);
  const total = +res.headers.get('Content-Length') || 0;
  if (!res.body) return await res.arrayBuffer();
  const chunks = [];
  const reader = res.body.getReader();
  let got = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    chunks.push(value);
    got += value.length;
    if (total) onProgress(Math.min(1, got / total)); // Content-Length may be the compressed size
  }
  return await new Blob(chunks).arrayBuffer();
}
