// the sounds he heard on the design page, made on the phone, no files from anywhere
let ac, out, rest;   // rests a moment after every sound, so silence costs no battery
 export const mute = { on: false };
export const wake = () => { ac ??= new (window.AudioContext || window.webkitAudioContext)(); if (!out) { out = ac.createDynamicsCompressor(); out.connect(ac.destination); } if (ac.state !== 'running') ac.resume(); clearTimeout(rest); rest = setTimeout(() => ac.suspend(), 3500); return ac; };
function note(c, o, f, t, d, v = .25, w = 'sine', f2) { const s = c.createOscillator(), g = c.createGain(); s.type = w; s.frequency.setValueAtTime(f, t); if (f2) s.frequency.exponentialRampToValueAtTime(f2, t + d); g.gain.setValueAtTime(.0001, t); g.gain.exponentialRampToValueAtTime(v, t + .008); g.gain.exponentialRampToValueAtTime(.0001, t + d); s.connect(g).connect(o); s.start(t); s.stop(t + d + .03); }
const bell = (c, o, f, t, d, v) => { note(c, o, f, t, d, v); note(c, o, f * 2.76, t, d * .45, v * .35); note(c, o, f * 5.4, t, d * .18, v * .18); };
export const SND = {
  req: (c, o, t) => [0, .75].forEach(k => [587, 784, 988, 784].forEach((f, i) => bell(c, o, f, t + k + i * .13, .5, .3))),
  won: (c, o, t) => [523, 659, 1047].forEach((f, i) => bell(c, o, f, t + i * .1, .6, .24)),
  arrive: (c, o, t) => [0, .19, .62, .81].forEach(k => { note(c, o, 190, t + k, .13, .6, 'triangle', 78); note(c, o, 820, t + k, .03, .16, 'square', 300); }),
  end: (c, o, t) => { [392, 494, 587, 784].forEach((f, i) => note(c, o, f, t + i * .09, 1.3, .17, 'triangle')); bell(c, o, 1568, t + .42, .9, .07); },
  coin: (c, o, t) => { bell(c, o, 1245, t, .12, .22); bell(c, o, 1865, t + .085, .75, .26); },
  low: (c, o, t) => [0, .42].forEach(k => { note(c, o, 622, t + k, .17, .24, 'triangle'); note(c, o, 440, t + k + .17, .24, .24, 'triangle'); }),
  tap: (c, o, t) => note(c, o, 1150, t, .05, .16, 'sine', 720),
  back: (c, o, t) => note(c, o, 425, t, 1, .1), ring: (c, o, t) => [0, .22, .44, .9, 1.12, 1.34].forEach((k, i) => bell(c, o, i % 3 === 1 ? 988 : 784, t + k, .4, .28)),
  offer: (c, o, t) => { bell(c, o, 880, t, .3, .2); bell(c, o, 1175, t + .09, .42, .2); } };
Object.assign(SND, { ctr: SND.offer, start: SND.won, okd: SND.won, cancel: SND.low, flag: SND.low, cmp: SND.low, msg: SND.offer, near: SND.offer, code: SND.offer, driver: SND.offer, top: SND.offer, info: SND.tap });
export function play(k) { if (mute.on || document.hidden) return; try { wake(); (SND[k] || SND.tap)(ac, out, ac.currentTime + .03); } catch {} }
