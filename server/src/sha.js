// small synchronous SHA-256 (tokens, codes and card numbers are only ever stored hashed)
const K = new Uint32Array(64), H0 = new Uint32Array(8);
{ let n = 0, c = 2; const f = x => ((x - Math.floor(x)) * 4294967296) >>> 0;
  while (n < 64) { let p = true; for (let i = 2; i * i <= c; i++) if (c % i === 0) { p = false; break; }
    if (p) { if (n < 8) H0[n] = f(Math.sqrt(c)); K[n++] = f(Math.cbrt(c)); } c++; } }
export function sha(s) {
  const b = new TextEncoder().encode(s), l = b.length, n = ((l + 8 >> 6) + 1) << 6, m = new Uint8Array(n); m.set(b); m[l] = 128;
  const v = new DataView(m.buffer); v.setUint32(n - 4, l * 8); const h = H0.slice(), w = new Uint32Array(64), r = (x, k) => (x >>> k) | (x << (32 - k));
  for (let o = 0; o < n; o += 64) {
    for (let i = 0; i < 16; i++) w[i] = v.getUint32(o + i * 4);
    for (let i = 16; i < 64; i++) { const a = w[i - 15], c = w[i - 2]; w[i] = w[i - 16] + (r(a, 7) ^ r(a, 18) ^ (a >>> 3)) + w[i - 7] + (r(c, 17) ^ r(c, 19) ^ (c >>> 10)); }
    let [a, b2, c, d, e, f, g, q] = h;
    for (let i = 0; i < 64; i++) { const t = (q + (r(e, 6) ^ r(e, 11) ^ r(e, 25)) + ((e & f) ^ (~e & g)) + K[i] + w[i]) | 0, u = ((r(a, 2) ^ r(a, 13) ^ r(a, 22)) + ((a & b2) ^ (a & c) ^ (b2 & c))) | 0;
      q = g; g = f; f = e; e = (d + t) | 0; d = c; c = b2; b2 = a; a = (t + u) | 0; }
    [a, b2, c, d, e, f, g, q].forEach((x, i) => { h[i] += x; });
  }
  return [...h].map(x => x.toString(16).padStart(8, '0')).join('');
}
