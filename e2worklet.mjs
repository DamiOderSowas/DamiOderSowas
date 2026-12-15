// AudioWorklet side of the browser build: a second engine instance that renders audio in real
// time. It receives the same state changes as the main-thread instance (see e2bridge.mjs) and
// reports its transport status back ~60 times per second.
import createE2 from './e2engine.mjs';

class E2Processor extends AudioWorkletProcessor {
  constructor() {
    super();
    this.m = null;
    this.pending = [];
    this.blocks = 0;
    this.port.onmessage = (e) => (this.m ? this.handle(e.data) : this.pending.push(e.data));
    createE2({ print() {}, printErr() {} }).then((m) => {
      this.m = m;
      m._e2_init(sampleRate);
      this.ints = m._malloc(4 * 22);
      this.floats = m._malloc(4 * 19);
      this.notes = m._malloc(4 * 16);
      for (const msg of this.pending) this.handle(msg);
      this.pending = [];
      this.port.postMessage({ type: 'ready', sampleRate });
    }, (err) => this.port.postMessage({ type: 'error', message: String(err) }));
  }

  str(s) { return this.m.stringToNewUTF8(s); }

  handle(msg) {
    const m = this.m;
    switch (msg.op) {
      case 'pack': {
        const p = m._malloc(msg.data.byteLength);
        m.HEAPU8.set(new Uint8Array(msg.data), p);
        const n = m._e2_load_soundbank_pack(p, msg.data.byteLength);
        m._free(p);
        this.port.postMessage({ type: 'loaded', samples: n });
        break;
      }
      case 'cmd': m._e2_command(...msg.args); break;
      case 'step': {
        const notes = msg.notes.slice(0, 16);
        m.HEAP32.set(notes, this.notes >> 2);
        m._e2_set_step(msg.part, msg.step, msg.on, this.notes, notes.length, msg.vel, msg.gate);
        break;
      }
      case 'pattern': { const s = this.str(msg.json); m._e2_load_pattern(msg.slot, s); m._free(s); break; }
      case 'song': { const s = this.str(msg.json); m._e2_load_song(s, msg.first); m._free(s); break; }
      case 'kick': { const s = this.str(msg.json); m._e2_render_kick(msg.n, s, msg.seed); m._free(s); break; }
      case 'synth': { const s = this.str(msg.json); m._e2_render_synth(msg.n, s, msg.note, msg.gate); m._free(s); break; }
      case 'sample': {
        // WAV bytes of an imported / user sample: through this instance's own virtual file system
        m.FS.writeFile('/tmp/in.wav', new Uint8Array(msg.data));
        const s = this.str('/tmp/in.wav'); m._e2_load_sample_file(msg.n, s); m._free(s);
        m.FS.unlink('/tmp/in.wav');
        break;
      }
    }
  }

  process(inputs, outputs) {
    const out = outputs[0];
    const m = this.m;
    if (!m || !out || out.length === 0) return true;
    const frames = out[0].length;
    const ptr = m._e2_render(frames) >> 2;
    const h = m.HEAPF32;
    const l = out[0], r = out.length > 1 ? out[1] : null;
    for (let i = 0; i < frames; i++) {
      l[i] = h[ptr + 2 * i];
      if (r) r[i] = h[ptr + 2 * i + 1];
    }
    if (++this.blocks % 6 === 0) {
      m._e2_status(this.ints, this.floats);
      this.port.postMessage({
        type: 'status',
        ints: m.HEAP32.slice(this.ints >> 2, (this.ints >> 2) + 22),
        floats: m.HEAPF32.slice(this.floats >> 2, (this.floats >> 2) + 19),
      });
    }
    return true;
  }
}

registerProcessor('e2-processor', E2Processor);
