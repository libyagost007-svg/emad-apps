// «دَرب» on Cloudflare: one Durable Object holds the whole city, so every price, balance and card is decided in one place, one at a time.
import { DurableObject } from 'cloudflare:workers';
import { City } from './bots.js';
class SqlStore {
  constructor(sql) { this.sql = sql; this.c = new Map(); sql.exec('CREATE TABLE IF NOT EXISTS kv (k TEXT PRIMARY KEY, v TEXT NOT NULL) WITHOUT ROWID'); this.writes = 0; this.reads = 0; this.sf = new Set(); }
  soft(k, v) { this.raw(k); this.c.set(k, JSON.stringify(v)); this.sf.add(k); }   // in memory only: where a car is now, saved for good twice a minute
  raw(k) { if (this.c.has(k)) return this.c.get(k); let v = null; for (const r of this.sql.exec('SELECT v FROM kv WHERE k = ?', k)) v = r.v; this.reads++; if (this.c.size > 4000) this.c.clear(); this.c.set(k, v); return v; }
  get(k) { const v = this.raw(k); return v === null ? null : JSON.parse(v); }
  put(k, v) { const s = JSON.stringify(v); if (this.raw(k) === s && !this.sf.has(k)) return; this.sf.delete(k); this.sql.exec('INSERT INTO kv (k, v) VALUES (?, ?) ON CONFLICT (k) DO UPDATE SET v = excluded.v', k, s); this.c.set(k, s); this.writes++; }
  del(k) { if (this.raw(k) === null) return; this.sql.exec('DELETE FROM kv WHERE k = ?', k); this.c.set(k, null); this.sf.delete(k); this.writes++; }
  span(lo, hi, limit = 100000) { const a = [...this.sql.exec('SELECT k, v FROM kv WHERE k >= ? AND k < ? ORDER BY k LIMIT ?', lo, hi, limit)]; this.reads += a.length; return a.map(r => [r.k, JSON.parse(r.v)]); }
  range(p, { rev = false, limit = 100000 } = {}) { const hi = p.slice(0, -1) + String.fromCharCode(p.charCodeAt(p.length - 1) + 1); const a = [...this.sql.exec(`SELECT k, v FROM kv WHERE k >= ? AND k < ? ORDER BY k ${rev ? 'DESC' : 'ASC'} LIMIT ?`, p, hi, limit)]; this.reads += a.length; return a.map(r => [r.k, JSON.parse(r.v)]); }
}
export class Darb extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env); this.st = new SqlStore(ctx.storage.sql); ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair('ping', 'pong'));
    this.e = new City(this.st, { key: env.BANK_KEY || undefined, isUp: id => ctx.getWebSockets(id).some(w => { const t = ctx.getWebSocketAutoResponseTimestamp(w), a = w.deserializeAttachment(); return Date.now() - Math.max(t ? t.getTime() : 0, a ? a.t : 0) < 150e3; }) });
  }
  async fetch(req) {
    const url = new URL(req.url); if (req.headers.get('Upgrade') !== 'websocket') return Response.json({ app: 'darb', v: 1, fresh: !this.e.ix.mgr });
    if (this.ctx.getWebSockets().length > 2000) return new Response('busy', { status: 503 });
    const [a, b] = Object.values(new WebSocketPair()), uid = this.e.auth(req.headers.get('X-Darb-Token') || url.searchParams.get('t')); this.accept(b, uid); this.use(); if (uid) { this.e.callHere(uid, true); await this.after(); } if (uid) b.send(JSON.stringify({ ev: 'view', v: this.e.view(uid) })); else b.send(JSON.stringify({ ev: 'hello', fresh: !this.e.ix.mgr })); return new Response(null, { status: 101, webSocket: a });
  }
  accept(w, uid) { this.ctx.acceptWebSocket(w, uid ? [uid] : ['guest']); w.serializeAttachment({ uid, t: Date.now() }); }
  use() { this.n = (this.n || 0) + 1; }
  async webSocketMessage(w, m) {
    this.use(); if (typeof m !== 'string' || m.length > 450e3) return w.close(1009, 'big'); let d; try { d = JSON.parse(m); } catch { return; } if (!d || typeof d !== 'object') return; const a = w.deserializeAttachment() || {}; let out;
    // a guest may only sign in, and gets few tries on one connection
    if (!a.uid) { a.n = (a.n || 0) + 1; if (a.n > 30) return w.close(1008, 'slow'); } a.t = Date.now(); w.serializeAttachment(a);
    if (d.op === 'ice' && a.uid) return w.send(JSON.stringify({ id: d.id, ok: true, r: { ice: await this.ice(a.uid) } }));
    try { const r = this.ctx.storage.transactionSync(() => this.e.handle(a.uid, d.op, d.a, d.cid)); out = { id: d.id, ok: true, r }; }
    catch (x) { this.st.c.clear(); this.e.take(); if (!x.code) console.error(x); out = { id: d.id, ok: false, code: x.code || 'server', data: x.data }; }
    w.send(JSON.stringify(out)); await this.after();
  }
  async after() {
    const { dirty, notes, locs, sigs, kick } = this.e.take(); for (const id of kick) for (const w of this.ctx.getWebSockets(id)) { try { w.send('{"ev":"out"}'); w.close(4001, 'other'); } catch {} } const up = new Set(dirty.includes('*') ? this.ctx.getWebSockets().map(w => (w.deserializeAttachment() || {}).uid).filter(Boolean) : dirty);
    for (const id of up) { const ws = this.ctx.getWebSockets(id); if (!ws.length) continue; const s = JSON.stringify({ ev: 'view', v: this.e.view(id) }); for (const w of ws) try { w.send(s); } catch {} }
    for (const n of notes) this.push(n.uid, { ev: 'note', n: { ...n, uid: undefined } }); for (const l of locs) this.push(l.uid, { ev: 'loc', l: { ...l, uid: undefined } }); for (const s of sigs) this.push(s.uid, { ev: 'sig', id: s.id, d: s.d });
    const at = this.e.nextAt(); if (at !== this.at) { this.at = at; if (at) await this.ctx.storage.setAlarm(Math.max(at, Date.now() + 200)); else await this.ctx.storage.deleteAlarm(); }
  }
  /** how two phones find each other: a public helper that only tells a phone its own address, and Cloudflare's relay when they cannot meet, with a key that lives one hour and only for someone in a ride whose call is open */
  async ice(uid) {
    const free = [{ urls: 'stun:stun.cloudflare.com:3478' }], { TURN_ID, TURN_KEY } = this.env, x = this.e.u(uid)?.cur && this.e.t(this.e.u(uid).cur); if (!x?.cok || !TURN_ID || !TURN_KEY) return this.env.ICE ? JSON.parse(this.env.ICE) : free;
    try { const r = await fetch(`https://rtc.live.cloudflare.com/v1/turn/keys/${TURN_ID}/credentials/generate-ice-servers`, { method: 'POST', headers: { authorization: 'Bearer ' + TURN_KEY, 'content-type': 'application/json' }, body: '{"ttl":3600}' }); if (!r.ok) return free; const j = await r.json(); return [].concat(j.iceServers); } catch { return free; }
  }
  push(id, o) { const s = JSON.stringify(o); for (const w of this.ctx.getWebSockets(id)) try { w.send(s); } catch {} }
  async alarm() { this.use(); this.at = undefined; try { this.ctx.storage.transactionSync(() => this.e.tick()); } catch (x) { this.st.c.clear(); this.e.take(); console.error(x); } await this.after(); }
  async webSocketClose(w, c) { try { w.close(c === 1005 || c === 1006 ? 1000 : c); } catch {} await this.left(w); }
  async webSocketError(w) { await this.left(w); }
  /** the app was closed or the network went: he no longer has a request open in front of him */
  async left(w) { const a = w.deserializeAttachment(); if (!a || !a.uid || this.ctx.getWebSockets(a.uid).some(o => o !== w)) return; this.use(); this.e.unsee(a.uid); this.e.callHere(a.uid, false); await this.after(); }
}
export default {
  fetch(req, env) { const u = new URL(req.url); if (u.pathname === '/ws' || u.pathname === '/') return env.CITY.get(env.CITY.idFromName('abyar')).fetch(req); return new Response('not found', { status: 404 }); }
};
