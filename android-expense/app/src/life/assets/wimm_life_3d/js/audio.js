// Âm thanh WIMM LIFE bằng Web Audio — tổng hợp hoàn toàn, không dùng file âm thanh.
// Nhạc hộp tự sinh (ngũ cung), âm thanh môi trường theo cảnh, hiệu ứng và giọng "bập bẹ" khi nhân vật nói.

const PENTA = [0, 2, 4, 7, 9];
const KEYS = { room: 60, garden: 62, sunset: 57, night: 55 }; // nốt gốc MIDI theo cảnh

const midi = n => 440 * Math.pow(2, (n - 69) / 12);

export class AudioEngine {
  constructor() {
    this.ctx = null;
    this.muted = false;
    this.scene = 'garden';
    this.ambience = [];
    this.timers = [];
  }

  /** Gọi trong một sự kiện chạm (trình duyệt chỉ cho phát âm thanh sau thao tác của người dùng). */
  async start(ctx = null) {
    if (this.ctx) { if (this.ctx.state === 'suspended') await this.ctx.resume(); return; }
    const AC = window.AudioContext || window.webkitAudioContext;
    this.ctx = ctx || new AC({ latencyHint: 'interactive' });
    const c = this.ctx;
    this.master = c.createGain(); this.master.gain.value = this.muted ? 0 : 0.9;
    const comp = c.createDynamicsCompressor(); comp.threshold.value = -16; comp.ratio.value = 3;
    this.master.connect(comp).connect(c.destination);
    // vang (reverb) từ xung nhiễu tắt dần
    this.reverb = c.createConvolver();
    this.reverb.buffer = this.impulse(2.4, 2.6);
    this.wet = c.createGain(); this.wet.gain.value = 0.32;
    this.reverb.connect(this.wet).connect(this.master);
    // delay cho nhạc hộp
    this.delay = c.createDelay(1); this.delay.delayTime.value = 0.36;
    const fb = c.createGain(); fb.gain.value = 0.28;
    const dl = c.createBiquadFilter(); dl.type = 'lowpass'; dl.frequency.value = 2600;
    this.delay.connect(dl).connect(fb).connect(this.delay);
    dl.connect(this.reverb);
    this.musicBus = c.createGain(); this.musicBus.gain.value = 0.5;
    this.musicBus.connect(this.master); this.musicBus.connect(this.delay); this.musicBus.connect(this.reverb);
    this.sfxBus = c.createGain(); this.sfxBus.gain.value = 0.8;
    this.sfxBus.connect(this.master); this.sfxBus.connect(this.reverb);
    this.ambBus = c.createGain(); this.ambBus.gain.value = 0.55;
    this.ambBus.connect(this.master);
    this.noise = this.noiseBuffer(3);
    this.startMusic();
    this.setScene(this.scene);
  }

  setMuted(m) {
    this.muted = m;
    if (this.master) this.master.gain.setTargetAtTime(m ? 0 : 0.9, this.ctx.currentTime, 0.08);
  }

  impulse(sec, decay) {
    const c = this.ctx, len = Math.floor(c.sampleRate * sec);
    const b = c.createBuffer(2, len, c.sampleRate);
    for (let ch = 0; ch < 2; ch++) {
      const d = b.getChannelData(ch);
      for (let i = 0; i < len; i++) d[i] = (Math.random() * 2 - 1) * Math.pow(1 - i / len, decay);
    }
    return b;
  }

  noiseBuffer(sec) {
    const c = this.ctx, len = Math.floor(c.sampleRate * sec);
    const b = c.createBuffer(1, len, c.sampleRate), d = b.getChannelData(0);
    let last = 0;
    for (let i = 0; i < len; i++) { const w = Math.random() * 2 - 1; last = (last + 0.02 * w) / 1.02; d[i] = last * 3.5; } // nhiễu nâu (êm)
    return b;
  }

  // ---------------------------------------------------------------- Nhạc hộp tự sinh

  bell(t, freq, vel = 0.3, dur = 1.6, bus = this.musicBus) {
    const c = this.ctx;
    const g = c.createGain();
    g.gain.setValueAtTime(0, t);
    g.gain.linearRampToValueAtTime(vel, t + 0.005);
    g.gain.exponentialRampToValueAtTime(0.0008, t + dur);
    // tiếng chuông: sóng sin + bồi âm không hoà âm (giống hộp nhạc)
    [[1, 1], [2.76, 0.28], [5.4, 0.08]].forEach(([ratio, amp]) => {
      const o = c.createOscillator(); o.type = 'sine'; o.frequency.value = freq * ratio;
      const og = c.createGain(); og.gain.value = amp;
      o.connect(og).connect(g); o.start(t); o.stop(t + dur + 0.05);
    });
    const pan = c.createStereoPanner(); pan.pan.value = (Math.random() - 0.5) * 0.6;
    g.connect(pan).connect(bus);
  }

  startMusic() {
    const beat = 60 / 84 / 2; // nốt móc đơn, 84 bpm
    let next = this.ctx.currentTime + 0.3, step = 0, deg = 2;
    const tick = () => {
      if (!this.ctx) return;
      while (next < this.ctx.currentTime + 0.2) {
        const root = KEYS[this.scene] ?? 60;
        if (step % 16 === 0) {               // nốt trầm đầu ô nhịp
          const prog = [0, 5, 3, 4][(step / 16) % 4];
          this.bell(next, midi(root - 12 + [0, 9, 5, 7][prog % 4]), 0.16, 3.2);
        }
        const p = step % 4 === 0 ? 0.85 : 0.42;
        if (Math.random() < p) {             // giai điệu: đi dạo ngẫu nhiên trên thang ngũ cung
          deg = Math.max(0, Math.min(9, deg + Math.round((Math.random() - 0.5) * 3)));
          const n = root + 12 * Math.floor(deg / 5) + PENTA[deg % 5];
          this.bell(next, midi(n), step % 4 === 0 ? 0.24 : 0.15, 1.4);
        }
        next += beat; step++;
      }
    };
    this.timers.push(setInterval(tick, 40));
  }

  // ---------------------------------------------------------------- Âm thanh môi trường

  setScene(id) {
    this.scene = id;
    if (!this.ctx) return;
    this.ambience.forEach(n => { try { n.stop(); } catch (e) {} });
    this.ambience = [];
    this.timers.slice(1).forEach(clearInterval);
    this.timers = this.timers.slice(0, 1);
    const wind = { garden: 0.35, sunset: 0.25, night: 0.18, room: 0.0 }[id] ?? 0.2;
    if (wind > 0) this.wind(wind);
    if (id === 'garden') this.every(1800, 0.55, () => this.bird());
    if (id === 'sunset') { this.every(4200, 0.35, () => this.bird(0.6)); this.cicadas(); }
    if (id === 'night') this.every(260, 0.8, () => this.cricket());
    if (id === 'room') this.every(5000, 0.3, () => this.bell(this.ctx.currentTime, midi(84 + PENTA[Math.floor(Math.random() * 5)]), 0.05, 2.5, this.ambBus)); // chuông gió
  }

  every(ms, chance, fn) { this.timers.push(setInterval(() => { if (Math.random() < chance) fn(); }, ms)); }

  wind(level) {
    const c = this.ctx;
    const src = c.createBufferSource(); src.buffer = this.noise; src.loop = true;
    const f = c.createBiquadFilter(); f.type = 'bandpass'; f.frequency.value = 420; f.Q.value = 0.6;
    const g = c.createGain(); g.gain.value = level;
    // gió thổi từng đợt (LFO điều tần lọc và âm lượng)
    const lfo = c.createOscillator(); lfo.frequency.value = 0.09;
    const lg = c.createGain(); lg.gain.value = 260; lfo.connect(lg).connect(f.frequency);
    const lfo2 = c.createOscillator(); lfo2.frequency.value = 0.13;
    const lg2 = c.createGain(); lg2.gain.value = level * 0.6; lfo2.connect(lg2).connect(g.gain);
    src.connect(f).connect(g).connect(this.ambBus);
    src.start(); lfo.start(); lfo2.start();
    this.ambience.push(src, lfo, lfo2);
  }

  bird(vol = 1) {
    const c = this.ctx, t = c.currentTime + 0.05;
    const pan = c.createStereoPanner(); pan.pan.value = Math.random() * 1.6 - 0.8;
    pan.connect(this.ambBus); pan.connect(this.reverb);
    const notes = 2 + Math.floor(Math.random() * 4), base = 2400 + Math.random() * 1600;
    for (let i = 0; i < notes; i++) {
      const s = t + i * (0.09 + Math.random() * 0.06);
      const o = c.createOscillator(); o.type = 'sine';
      o.frequency.setValueAtTime(base * (0.9 + Math.random() * 0.3), s);
      o.frequency.exponentialRampToValueAtTime(base * (1.2 + Math.random() * 0.4), s + 0.05);
      o.frequency.exponentialRampToValueAtTime(base * 0.85, s + 0.08);
      const g = c.createGain(); g.gain.setValueAtTime(0, s);
      g.gain.linearRampToValueAtTime(0.05 * vol, s + 0.01); g.gain.exponentialRampToValueAtTime(0.0005, s + 0.09);
      o.connect(g).connect(pan); o.start(s); o.stop(s + 0.1);
    }
  }

  cricket() {
    const c = this.ctx, t = c.currentTime + 0.02;
    const pan = c.createStereoPanner(); pan.pan.value = Math.random() * 1.8 - 0.9; pan.connect(this.ambBus);
    const f = 4300 + Math.random() * 600;
    for (let i = 0; i < 3; i++) {
      const s = t + i * 0.045;
      const o = c.createOscillator(); o.type = 'sine'; o.frequency.value = f;
      const g = c.createGain(); g.gain.setValueAtTime(0, s);
      g.gain.linearRampToValueAtTime(0.018, s + 0.008); g.gain.linearRampToValueAtTime(0, s + 0.03);
      o.connect(g).connect(pan); o.start(s); o.stop(s + 0.035);
    }
  }

  cicadas() {
    const c = this.ctx;
    const src = c.createBufferSource(); src.buffer = this.noiseBuffer(2); src.loop = true;
    const f = c.createBiquadFilter(); f.type = 'bandpass'; f.frequency.value = 5200; f.Q.value = 8;
    const g = c.createGain(); g.gain.value = 0.0;
    const am = c.createOscillator(); am.frequency.value = 28;
    const amg = c.createGain(); amg.gain.value = 0.05; am.connect(amg).connect(g.gain);
    src.connect(f).connect(g).connect(this.ambBus);
    src.start(); am.start();
    this.ambience.push(src, am);
  }

  // ---------------------------------------------------------------- Hiệu ứng

  sfx(name) {
    if (!this.ctx) return;
    const c = this.ctx, t = c.currentTime + 0.01;
    const tone = (type, f0, f1, dur, vol) => {
      const o = c.createOscillator(); o.type = type;
      o.frequency.setValueAtTime(f0, t); o.frequency.exponentialRampToValueAtTime(f1, t + dur);
      const g = c.createGain(); g.gain.setValueAtTime(vol, t); g.gain.exponentialRampToValueAtTime(0.0005, t + dur);
      o.connect(g).connect(this.sfxBus); o.start(t); o.stop(t + dur + 0.02);
    };
    const swish = (dur, from, to, vol) => {
      const s = c.createBufferSource(); s.buffer = this.noise;
      const f = c.createBiquadFilter(); f.type = 'bandpass'; f.Q.value = 1.2;
      f.frequency.setValueAtTime(from, t); f.frequency.exponentialRampToValueAtTime(to, t + dur);
      const g = c.createGain(); g.gain.setValueAtTime(0, t); g.gain.linearRampToValueAtTime(vol, t + dur * 0.3); g.gain.linearRampToValueAtTime(0, t + dur);
      s.connect(f).connect(g).connect(this.sfxBus); s.start(t); s.stop(t + dur);
    };
    const arp = (notes, gap, vol = 0.22) => notes.forEach((n, i) => this.bell(t + i * gap, midi(n), vol, 1.4, this.sfxBus));
    switch (name) {
      case 'pop': tone('sine', 880, 320, 0.12, 0.25); break;
      case 'jump': tone('sine', 300, 900, 0.22, 0.2); break;
      case 'land': tone('sine', 160, 70, 0.12, 0.25); break;
      case 'wave': swish(0.35, 900, 2400, 0.25); break;
      case 'sparkle': arp([84, 88, 91, 96], 0.06, 0.12); break;
      case 'coin': arp([88, 95], 0.08, 0.2); break;
      case 'levelup': arp([72, 76, 79, 84, 88, 91, 96], 0.09, 0.22); swish(0.9, 600, 5000, 0.12); break;
      case 'sad': arp([69, 65, 62], 0.22, 0.14); break;
      case 'think': arp([79, 83], 0.12, 0.08); break;
      case 'heart': arp([81, 86], 0.07, 0.12); break;
    }
  }

  /** Một âm tiết "giọng nói" bập bẹ: sóng vuông qua lọc formant, cao độ theo ký tự. */
  blip(ch, pitch = 1) {
    if (!this.ctx) return;
    const c = this.ctx, t = c.currentTime + 0.005;
    const code = ch.toLowerCase().charCodeAt(0) || 97;
    const f = (260 + (code % 12) * 22) * pitch;
    const o = c.createOscillator(); o.type = 'square';
    o.frequency.setValueAtTime(f, t); o.frequency.linearRampToValueAtTime(f * (0.92 + (code % 5) * 0.04), t + 0.06);
    const bp = c.createBiquadFilter(); bp.type = 'bandpass'; bp.frequency.value = 900 + (code % 7) * 180; bp.Q.value = 2.5;
    const g = c.createGain(); g.gain.setValueAtTime(0, t); g.gain.linearRampToValueAtTime(0.07, t + 0.008); g.gain.exponentialRampToValueAtTime(0.0005, t + 0.07);
    o.connect(bp).connect(g).connect(this.sfxBus); o.start(t); o.stop(t + 0.08);
  }
}
