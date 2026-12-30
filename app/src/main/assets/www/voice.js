// The voice of a call, phone to phone. What the two phones need to say to each other to meet goes through the service; the voice itself is encrypted between them and is never recorded.
const lean = s => s.replace(/a=fmtp:(\d+) ([^\r\n]*useinbandfec=1[^\r\n]*)/g, (m, p, r) => /maxaveragebitrate/.test(r) ? m : `a=fmtp:${p} ${r};maxaveragebitrate=24000;usedtx=1`);   // clear speech on a weak network, and almost nothing sent while nobody speaks
export const micOf = () => navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true }, video: false });
export class Voice {
  /** `first` is the side that called: it alone offers, so the two never offer at the same moment */
  constructor({ mic, first, ice, send, on }) {
    this.mic = mic; this.first = first; this.send = o => { if (!this.over) send(JSON.stringify(o)); }; this.on = on; this.q = []; this.st = 'new'; const pc = this.pc = new RTCPeerConnection({ iceServers: ice, bundlePolicy: 'max-bundle' });
    for (const t of mic.getAudioTracks()) pc.addTrack(t, mic); this.el = new Audio(); this.el.autoplay = true;
    pc.ontrack = e => { this.el.srcObject = e.streams[0] || new MediaStream([e.track]); this.el.play().catch(() => {}); }; pc.onicecandidate = e => { if (e.candidate) this.send({ c: e.candidate.toJSON() }); };
    pc.onconnectionstatechange = () => { const s = pc.connectionState; if (this.over) return; if (s === 'connected') { clearTimeout(this.t); clearTimeout(this.dead); this.dead = 0; this.set('on'); } else if (s === 'disconnected') { this.set('weak'); this.doom(); clearTimeout(this.t); this.t = setTimeout(() => this.again(), 2000); } else if (s === 'failed') { this.set('weak'); this.doom(); this.again(); } };
    this.doom(); this.net = () => this.again(); addEventListener('online', this.net); if (first) this.offer(); this.iv = setInterval(() => this.look(), 2500);
  }
  set(s) { if (s !== this.st) { this.st = s; this.on(s); } }
  doom() { if (!this.dead) this.dead = setTimeout(() => { if (!this.over) this.on('dead'); }, 22000); }
  async offer(r) { try { const o = await this.pc.createOffer(r ? { iceRestart: true } : undefined); o.sdp = lean(o.sdp); await this.pc.setLocalDescription(o); this.send({ o: this.pc.localDescription.sdp }); } catch {} }
  again() { if (this.over || !this.st || this.st === 'new') return; if (this.first) { if (performance.now() - (this.last || -1e4) < 3000) return; this.last = performance.now(); this.offer(true); } else this.send({ r: 1 }); }
  async got(s) {
    let d; try { d = JSON.parse(s); } catch { return; } const pc = this.pc; if (this.over) return;
    try {
      if (d.r) return this.first && this.again(); if (d.c) { if (pc.remoteDescription) await pc.addIceCandidate(d.c); else this.q.push(d.c); return; }
      if (d.o) { await pc.setRemoteDescription({ type: 'offer', sdp: d.o }); await this.flush(); const a = await pc.createAnswer(); a.sdp = lean(a.sdp); await pc.setLocalDescription(a); this.send({ a: pc.localDescription.sdp }); }
      if (d.a && pc.signalingState === 'have-local-offer') { await pc.setRemoteDescription({ type: 'answer', sdp: d.a }); await this.flush(); }
    } catch {}
  }
  async flush() { for (const c of this.q.splice(0)) try { await this.pc.addIceCandidate(c); } catch {} }
  /** nothing heard for a while, or much of it lost: the network is weak, said on the screen */
  async look() { if (this.pc.connectionState !== 'connected') return; let n = 0, l = 0, rt = 0; (await this.pc.getStats()).forEach(r => { if (r.type === 'inbound-rtp' && r.kind === 'audio') { n = r.packetsReceived; l = r.packetsLost; this.energy = r.totalAudioEnergy; } if (r.type === 'candidate-pair' && r.nominated) { rt = r.currentRoundTripTime || 0; this.pair = r; } }); const dn = n - (this.n || 0), dl = l - (this.l || 0); this.n = n; this.l = l; if (this.st === 'new') return; this.set(rt > 1.2 || (dl > 4 && dl > dn * .2) ? 'weak' : 'on'); }
  mute(m) { for (const t of this.mic.getAudioTracks()) t.enabled = !m; }
  end() { if (this.over) return; this.over = true; clearInterval(this.iv); clearTimeout(this.t); clearTimeout(this.dead); removeEventListener('online', this.net); for (const t of this.mic.getTracks()) t.stop(); this.el.srcObject = null; this.pc.close(); }
}
