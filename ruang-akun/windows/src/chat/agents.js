'use strict';
const prompt = require('./prompt');
const replyText = require('./reply-text');
const { script } = require('./adapters');

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
class Stop extends Error {}

/**
 * Mengetik pesan ke halaman chat akun yang sudah login, mengirimnya, lalu membaca balasan terakhir.
 * Bergantung pada tampilan situs; jika situs berubah, langkah ini bisa gagal.
 */
class WebAgent {
  constructor({ wc, adapter, text, closing, alive, onPartial }) {
    Object.assign(this, { wc, adapter, text, closing, alive, onPartial });
    this.cancelled = false;
  }

  cancel() {
    this.cancelled = true;
    if (this.alive()) this.js('stop').catch(() => {});
  }

  check() {
    if (this.cancelled) throw new Stop();
    if (!this.alive()) throw new Error('Akun ini ditutup saat menunggu jawaban.');
  }

  async js(action, text) {
    const p = this.wc.executeJavaScript(script(this.adapter, action, text), true);
    const t = new Promise((_, rej) => setTimeout(() => rej(new Error('timeout')), 10000));
    try { return String(await Promise.race([p, t]) ?? ''); } catch { return ''; }
  }

  async state() {
    try { return JSON.parse(await this.js('state', this.closing)); } catch { return {}; }
  }

  /** Enter sungguhan (bukan event tiruan), lalu cadangan event tiruan. */
  async pressEnter() {
    await this.js('focus');
    for (const type of ['keyDown', 'char', 'keyUp']) {
      this.wc.sendInputEvent({ type, keyCode: type === 'char' ? '\r' : 'Enter' });
    }
    await sleep(300);
    const st = await this.state();
    if (st.left > 0) await this.js('enter');
  }

  /** @returns {Promise<string>} teks jawaban; melempar Error dengan pesan yang ramah. */
  async run() {
    let t0 = Date.now();
    let st;
    for (;;) {
      this.check();
      st = await this.state();
      if (st.ready) break;
      if (Date.now() - t0 > 40000) {
        throw new Error('Kolom chat tidak ditemukan. Buka akun ini, pastikan sudah login dan halaman chat tampil.');
      }
      await sleep(1000);
    }
    const baseCount = st.count || 0;
    const baseLast = st.last || '';

    this.check();
    if ((await this.js('fill', this.text)) !== 'ok') {
      // Cadangan: ketik sungguhan lewat Chromium.
      await this.js('focus');
      this.wc.insertText(this.text);
      await sleep(300);
      if (!((await this.state()).left > 0)) throw new Error('Tidak bisa mengetik di halaman ini.');
    }
    await sleep(400);

    let sent = false;
    for (let i = 0; i < 2 && !sent; i++) {
      this.check();
      const useEnter = (i === 0) === this.adapter.enter;
      if (useEnter) await this.pressEnter();
      else if ((await this.js('submit')) !== 'click') await this.pressEnter();
      await sleep(1200);
      st = await this.state();
      sent = st.left === 0 || st.busy;
    }
    if (!sent) throw new Error('Pesan sudah diketik tapi tidak terkirim. Buka akun ini dan klik kirim.');

    // Tunggu balasan selesai: label status situs dibuang dulu, teks yang tersisa baru dianggap jawaban.
    t0 = Date.now();
    let candidate = '';
    let stable = 0;
    for (;;) {
      await sleep(1000);
      this.check();
      st = await this.state();
      const count = st.count || 0;
      const last = st.last || '';
      const fromList = count > baseCount || (last && last !== baseLast) ? last : '';
      let p = replyText.clean(fromList, this.text);
      if (!p.text) {
        const a = replyText.clean(st.after || '', this.text);
        p = { text: a.text, busy: p.busy || a.busy, idle: p.idle || a.idle };
      }
      const busy = !!st.busy || p.busy;
      if (p.text && p.text === candidate) stable++; else stable = 0;
      if (p.text && p.text !== candidate) { candidate = p.text; this.onPartial(candidate); }
      const finished = candidate && ((!busy && p.idle && stable >= 1) || (!busy && stable >= 3) || stable >= 15);
      if (finished) return candidate;
      if (Date.now() - t0 > 240000) {
        if (candidate) return candidate + '\n\n(dipotong: jawaban terlalu lama)';
        throw new Error('Tidak ada balasan dalam 4 menit. Buka akun ini untuk memeriksa halamannya.');
      }
    }
  }
}

/** Bot API kompatibel OpenAI, dengan streaming SSE. [fetcher] = fetch milik session (ikut proxy aplikasi). */
class ApiAgent {
  constructor({ bot, messages, fetcher, onPartial }) {
    Object.assign(this, { bot, messages, fetcher, onPartial });
    this.ctrl = new AbortController();
    this.cancelled = false;
  }

  cancel() { this.cancelled = true; this.ctrl.abort(); }

  async run() {
    let res;
    try {
      const headers = { 'Content-Type': 'application/json', Accept: 'text/event-stream, application/json' };
      if (this.bot.apiKey.trim()) headers.Authorization = 'Bearer ' + this.bot.apiKey.trim();
      res = await this.fetcher(prompt.endpoint(this.bot.baseUrl), {
        method: 'POST', headers, signal: this.ctrl.signal,
        body: JSON.stringify({ model: this.bot.model.trim(), stream: true, messages: this.messages }),
      });
    } catch (e) {
      if (this.cancelled) throw new Stop();
      throw new Error('Gagal terhubung ke API: ' + (e.message || e));
    }
    if (!res.ok) {
      const body = await res.text().catch(() => '');
      const msg = (prompt.errorMessage(body) || body.slice(0, 200)).trim();
      const code = res.status;
      const pre = code === 401 || code === 403 ? `API key ditolak (${code}).`
        : code === 404 ? 'Alamat atau model tidak ditemukan (404).'
          : code === 429 ? 'Kuota/limit API habis (429).' : `Galat API ${code}.`;
      throw new Error((pre + ' ' + msg).trim());
    }
    let out = '', raw = '', buf = '', sawData = false, lastPush = 0;
    const reader = res.body.getReader();
    const dec = new TextDecoder();
    try {
      for (;;) {
        const { value, done } = await reader.read();
        if (done) break;
        const chunk = dec.decode(value, { stream: true });
        raw += chunk;
        buf += chunk;
        let nl;
        while ((nl = buf.indexOf('\n')) >= 0) {
          const line = buf.slice(0, nl);
          buf = buf.slice(nl + 1);
          if (line.trimStart().startsWith('data:')) sawData = true;
          const piece = prompt.sseDelta(line);
          if (piece) {
            out += piece;
            if (Date.now() - lastPush > 200) { lastPush = Date.now(); this.onPartial(out); }
          }
        }
      }
    } catch (e) {
      if (this.cancelled) throw new Stop();
      throw new Error('Koneksi API terputus: ' + (e.message || e));
    }
    const piece = prompt.sseDelta(buf);
    if (piece) out += piece;
    const text = sawData ? out : (prompt.fullContent(raw) || '');
    if (!text.trim()) throw new Error('Jawaban kosong. Periksa nama model.');
    return text.trim();
  }
}

module.exports = { WebAgent, ApiAgent, Stop };
