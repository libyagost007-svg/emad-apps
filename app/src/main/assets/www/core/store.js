// key -> JSON store kept in memory; `save(k, json|null)` is told about every change. The server has its own twin over SQLite (worker.js).
export class MemStore {
  constructor(init, save) { this.m = new Map(init || []); this.save = save || (() => {}); this.writes = 0; }
  get(k) { const s = this.m.get(k); return s === undefined ? null : JSON.parse(s); }
  put(k, v) { const s = JSON.stringify(v); if (this.m.get(k) === s && !this.sf?.has(k)) return; this.sf?.delete(k); this.m.set(k, s); this.writes++; this.save(k, s); }
  soft(k, v) { (this.sf ??= new Set()).add(k); this.m.set(k, JSON.stringify(v)); }   // kept in memory only, until the next real write of the same key
  del(k) { if (this.m.delete(k)) { this.writes++; this.save(k, null); } }
  range(p, { rev = false, limit = 1e9 } = {}) { let a = [...this.m.keys()].filter(k => k.startsWith(p)).sort(); if (rev) a.reverse(); return a.slice(0, limit).map(k => [k, JSON.parse(this.m.get(k))]); }
  span(lo, hi, limit = 1e9) { return [...this.m.keys()].filter(k => k >= lo && k < hi).sort().slice(0, limit).map(k => [k, JSON.parse(this.m.get(k))]); }   // every key from lo up to hi
}
