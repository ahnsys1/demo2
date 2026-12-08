// Procedurální retro PC/Arcade Web Audio engine (bez externích souborů)
class RetroAudio {
  constructor() {
    this.ctx = null;
    this.enabled = true;
    this.musicTimer = null;
    this.musicStep = 0;
  }

  ensure() {
    if (!this.enabled) return null;
    if (!this.ctx) {
      const AC = window.AudioContext || window.webkitAudioContext;
      if (!AC) return null;
      this.ctx = new AC();
    }
    if (this.ctx.state === "suspended") {
      this.ctx.resume().catch(() => {});
    }
    return this.ctx;
  }

  setEnabled(value) {
    this.enabled = value;
    if (!value) this.stopMusic();
  }

  tone(freq, duration, type = "square", volume = 0.14, slideTo = null, delay = 0) {
    const ctx = this.ensure();
    if (!ctx) return;
    const now = ctx.currentTime + delay;
    const osc = ctx.createOscillator();
    const gain = ctx.createGain();
    osc.type = type;
    osc.frequency.setValueAtTime(freq, now);
    if (slideTo !== null) {
      osc.frequency.exponentialRampToValueAtTime(Math.max(20, slideTo), now + duration);
    }
    gain.gain.setValueAtTime(volume, now);
    gain.gain.exponentialRampToValueAtTime(0.001, now + duration);
    osc.connect(gain);
    gain.connect(ctx.destination);
    osc.start(now);
    osc.stop(now + duration + 0.01);
  }

  noise(duration, volume = 0.2, filterFreq = 1200, delay = 0) {
    const ctx = this.ensure();
    if (!ctx) return;
    const now = ctx.currentTime + delay;
    const size = Math.floor(ctx.sampleRate * duration);
    const buf = ctx.createBuffer(1, size, ctx.sampleRate);
    const data = buf.getChannelData(0);
    for (let i = 0; i < size; i++) data[i] = Math.random() * 2 - 1;
    const src = ctx.createBufferSource();
    src.buffer = buf;
    const filter = ctx.createBiquadFilter();
    filter.type = "lowpass";
    filter.frequency.setValueAtTime(filterFreq, now);
    const gain = ctx.createGain();
    gain.gain.setValueAtTime(volume, now);
    gain.gain.exponentialRampToValueAtTime(0.001, now + duration);
    src.connect(filter);
    filter.connect(gain);
    gain.connect(ctx.destination);
    src.start(now);
  }

  swing() {
    this.noise(0.08, 0.1, 1800);
    this.tone(320, 0.07, "triangle", 0.06, 110);
  }

  hit(heavy = false) {
    if (heavy) {
      this.noise(0.22, 0.32, 950);
      this.tone(150, 0.22, "sawtooth", 0.24, 38);
      this.tone(95, 0.28, "square", 0.18, 28, 0.03);
    } else {
      this.noise(0.11, 0.2, 1500);
      this.tone(190, 0.1, "square", 0.15, 65);
    }
  }

  block() {
    this.tone(520, 0.06, "triangle", 0.15, 240);
    this.noise(0.06, 0.12, 2600);
  }

  uppercut() {
    this.hit(true);
    this.tone(240, 0.25, "sawtooth", 0.18, 560, 0.02);
  }

  special(kind) {
    if (kind === "ice") {
      this.tone(980, 0.18, "sine", 0.14, 1760);
      this.noise(0.16, 0.12, 4200, 0.04);
    } else if (kind === "spear") {
      this.tone(420, 0.14, "sawtooth", 0.18, 120);
      this.noise(0.14, 0.18, 2400);
    } else if (kind === "lightning") {
      this.noise(0.24, 0.24, 3800);
      this.tone(860, 0.2, "square", 0.14, 180);
    } else {
      this.tone(260, 0.2, "sawtooth", 0.16, 80);
      this.noise(0.18, 0.16, 1400);
    }
  }

  freeze() {
    this.tone(1400, 0.12, "sine", 0.14, 2200);
    this.tone(1800, 0.18, "triangle", 0.12, 900, 0.06);
  }

  gong() {
    this.tone(110, 1.1, "sawtooth", 0.18, 86);
    this.tone(164, 1.0, "triangle", 0.16, 142);
    this.tone(246, 0.85, "sine", 0.12, 210);
    this.noise(0.35, 0.14, 800);
  }

  select() {
    this.tone(480, 0.05, "square", 0.1, 660);
  }

  confirm() {
    this.tone(330, 0.09, "square", 0.14, 440);
    this.tone(660, 0.18, "sawtooth", 0.14, 520, 0.08);
  }

  finishHim() {
    this.gong();
    this.tone(120, 0.45, "sawtooth", 0.2, 70, 0.12);
    this.tone(92, 0.55, "square", 0.18, 55, 0.35);
  }

  fatality() {
    this.noise(0.45, 0.35, 700);
    this.tone(110, 0.7, "sawtooth", 0.26, 35);
    this.tone(73, 0.9, "square", 0.22, 28, 0.18);
    this.gong();
  }

  startMusic() {
    if (!this.enabled || this.musicTimer) return;
    const bass = [87.31, 87.31, 103.83, 87.31, 116.54, 103.83, 87.31, 77.78];
    const lead = [349.23, 0, 415.30, 392.00, 349.23, 0, 311.13, 349.23];
    this.musicStep = 0;
    this.musicTimer = setInterval(() => {
      if (!this.enabled) return;
      const i = this.musicStep % bass.length;
      this.tone(bass[i], 0.18, "sawtooth", 0.045);
      if (lead[i] > 0 && (this.musicStep % 16 >= 8)) {
        this.tone(lead[i], 0.16, "square", 0.028);
      }
      if (this.musicStep % 2 === 0) {
        this.noise(0.04, 0.04, 3000);
      }
      this.musicStep++;
    }, 220);
  }

  stopMusic() {
    if (this.musicTimer) {
      clearInterval(this.musicTimer);
      this.musicTimer = null;
    }
  }
}

window.retroAudio = new RetroAudio();
