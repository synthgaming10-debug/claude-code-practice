'use strict';
const { EventEmitter } = require('events');
const crypto = require('crypto');
const prompt = require('./prompt');
const replyText = require('./reply-text');
const adapters = require('./adapters');
const { WebAgent, ApiAgent, Stop } = require('./agents');

const MAX_MESSAGES = 200;
const MAX_WEB = 4;
const STATUS_ONLY = 'Jawaban tidak terbaca (hanya label status situs). Klik Ulangi.';
const PALETTE = [0xFF0D9488, 0xFF0284C7, 0xFF7C3AED, 0xFFDB2777, 0xFFD97706, 0xFF16A34A, 0xFFEA580C, 0xFFE11D48];

/**
 * Ruang Chat: akun AI (web) dan bot API dalam satu obrolan.
 * host = { account(id), isLocked(acc), siteKey(acc), webContentsFor(acc), liveWebContents(id), fetcher, pin(ids) }
 */
class ChatRoom extends EventEmitter {
  constructor({ data, save, host }) {
    super();
    this.d = Object.assign({ members: [], bots: [], messages: [], seen: {}, mode: 'RELAY', next: 1 }, data || {});
    this.persist = save;
    this.host = host;
    this.running = false;
    this.round = 0;
    this.active = [];
    for (const m of this.d.messages) {
      if (m.state === 'PENDING') m.state = 'CANCELLED';
      if (m.state === 'DONE' && m.author !== prompt.USER && !replyText.clean(m.text).text) {
        m.state = 'ERROR'; m.text = STATUS_ONLY;
      }
    }
    this.d.next = Math.max(this.d.next, ...this.d.messages.map((m) => m.id + 1), 1);
  }

  save() {
    if (this.d.messages.length > MAX_MESSAGES) this.d.messages.splice(0, this.d.messages.length - MAX_MESSAGES);
    this.persist(this.d);
  }

  changed() { this.save(); this.emit('change'); }

  bot(id) { return this.d.bots.find((b) => b.id === id); }

  /** Peserta aktif: kunci "acc:<id>" / "bot:<id>" diterjemahkan. */
  members() {
    const out = [];
    for (const key of this.d.members) {
      const id = key.slice(4);
      if (key.startsWith('acc:')) {
        const a = this.host.account(id);
        if (a && !this.host.isLocked(a)) out.push({ key, name: a.name, color: a.color, account: a });
      } else if (key.startsWith('bot:')) {
        const b = this.bot(id);
        if (b) out.push({ key, name: b.name, color: b.color, bot: b });
      }
    }
    return out;
  }

  snapshot() {
    return {
      mode: this.d.mode,
      running: this.running,
      members: this.members().map((m) => ({ key: m.key, name: m.name, color: m.color, web: !!m.account, accountId: m.account && m.account.id })),
      memberKeys: [...this.d.members],
      bots: this.d.bots.map((b) => ({ ...b })),
      messages: this.d.messages,
    };
  }

  lines() {
    return this.d.messages.filter((m) => m.state === 'DONE' && m.text.trim())
      .map((m) => ({ id: m.id, authorId: m.author, name: m.name, text: m.text }));
  }

  // ------------------------------------------------------------ pengaturan

  setMembers(keys) {
    if (this.running) return 'Tunggu giliran selesai atau klik stop dulu.';
    const web = keys.filter((k) => k.startsWith('acc:'));
    this.d.members = keys.filter((k) => !k.startsWith('acc:') || web.indexOf(k) < MAX_WEB);
    this.changed();
    return web.length > MAX_WEB ? `Maksimal ${MAX_WEB} akun WEB dalam Ruang Chat.` : null;
  }

  setMode(mode) { if (['RELAY', 'PARALLEL', 'REVIEW'].includes(mode)) { this.d.mode = mode; this.changed(); } }

  saveBot(b) {
    const name = String(b.name || '').trim();
    const baseUrl = String(b.baseUrl || '').trim();
    const model = String(b.model || '').trim();
    if (!name) return 'Isi nama.';
    if (!/^https:\/\//i.test(baseUrl)) return 'Alamat harus diawali https://';
    if (!model) return 'Isi nama model.';
    const fields = { name, baseUrl, model, apiKey: String(b.apiKey || '').trim(), persona: String(b.persona || '').trim() };
    const existing = b.id && this.bot(b.id);
    if (existing) Object.assign(existing, fields);
    else {
      const bot = { id: crypto.randomBytes(4).toString('hex'), color: PALETTE[(this.d.bots.length + 3) % PALETTE.length], ...fields };
      this.d.bots.push(bot);
      this.d.members.push('bot:' + bot.id);
    }
    this.changed();
    return null;
  }

  removeBot(id) {
    this.d.bots = this.d.bots.filter((b) => b.id !== id);
    this.d.members = this.d.members.filter((k) => k !== 'bot:' + id);
    delete this.d.seen['bot:' + id];
    this.changed();
  }

  removeMember(key) { this.d.members = this.d.members.filter((k) => k !== key); this.changed(); }

  clear() { this.stop(); this.d.messages = []; this.d.seen = {}; this.changed(); }

  resetContext() { this.d.seen = {}; this.save(); }

  // ------------------------------------------------------------ menjalankan giliran

  send(text) {
    text = String(text || '').trim();
    if (!text || this.running) return null;
    const ms = this.members();
    if (!ms.length) return 'Pilih peserta dulu.';
    this.d.messages.push({ id: this.d.next++, author: prompt.USER, name: 'Kamu', color: 0xFF0F766E, text, time: Date.now(), state: 'DONE' });
    const picked = prompt.mentioned(text, ms.map((m) => ({ id: m.key, name: m.name })));
    const targets = picked.length ? ms.filter((m) => picked.includes(m.key)) : ms;
    if (this.d.mode === 'PARALLEL') this.runParallel(targets);
    else if (this.d.mode === 'REVIEW') {
      const first = targets[0].name;
      this.runSequence(targets, (i) => (i === 0 ? ['ANSWER'] : ['REVIEW', first]));
    } else this.runSequence(targets, (i) => [i === 0 ? 'ANSWER' : 'RELAY']);
    return null;
  }

  continueDiscussion() {
    if (!this.running) this.runSequence(this.members(), () => ['DISCUSS']);
  }

  retry(key) {
    const m = this.members().find((x) => x.key === key);
    if (m && !this.running) this.runSequence([m], () => ['ANSWER']);
  }

  begin(targets) {
    this.running = true;
    this.round++;
    this.host.pin(targets.filter((m) => m.account).map((m) => m.account.id));
    this.changed();
    return this.round;
  }

  finish(token) {
    if (token !== this.round) return;
    this.running = false;
    this.active = [];
    this.host.pin([]);
    this.changed();
  }

  async runParallel(targets) {
    const token = this.begin(targets);
    await Promise.all(targets.map((m) => this.turn(m, 'ANSWER', null, token)));
    this.finish(token);
  }

  async runSequence(targets, roleOf) {
    if (!targets.length) return;
    const token = this.begin(targets);
    for (let i = 0; i < targets.length; i++) {
      if (token !== this.round) return;
      const [role, reviewOf] = roleOf(i);
      await this.turn(targets[i], role, reviewOf, token);
    }
    this.finish(token);
  }

  async turn(m, role, reviewOf, token) {
    if (token !== this.round) return;
    const lines = this.lines();
    const upTo = lines.length ? lines[lines.length - 1].id : null;
    const others = this.members().filter((x) => x.key !== m.key).map((x) => x.name);
    const msg = { id: this.d.next++, author: m.key, name: m.name, color: m.color, text: '', time: Date.now(), state: 'PENDING' };
    this.d.messages.push(msg);
    this.changed();
    const onPartial = (s) => { if (msg.state === 'PENDING') { msg.text = s; this.emit('patch', msg); } };

    let agent = null;
    if (m.bot) {
      agent = new ApiAgent({
        bot: m.bot, fetcher: this.host.fetcher, onPartial,
        messages: prompt.apiMessages(m.key, m.name, m.bot.persona, others, lines, role, reviewOf),
      });
    } else if (m.account) {
      const acc = m.account;
      const wc = this.host.webContentsFor(acc);
      if (wc) {
        agent = new WebAgent({
          wc, onPartial,
          adapter: adapters.forKey(this.host.siteKey(acc)),
          text: prompt.webPrompt(m.name, others, prompt.delta(lines, m.key, this.d.seen[m.key]), role, reviewOf),
          closing: prompt.closingLine(m.name),
          alive: () => this.host.liveWebContents(acc.id) === wc && !wc.isDestroyed(),
        });
      }
    }
    if (!agent) {
      msg.state = 'ERROR';
      msg.text = 'Akun ini tidak bisa dibuka (terkunci atau sudah dihapus).';
      this.changed();
      return;
    }
    this.active.push(agent);
    try {
      const text = await agent.run();
      if (msg.state !== 'PENDING') return;
      msg.text = text; msg.state = 'DONE';
      if (upTo != null) this.d.seen[m.key] = upTo;
    } catch (e) {
      if (e instanceof Stop || msg.state !== 'PENDING') return;
      msg.text = e.message || String(e); msg.state = 'ERROR';
    }
    this.changed();
  }

  stop() {
    if (!this.running) return;
    for (const a of this.active) a.cancel();
    for (const m of this.d.messages) if (m.state === 'PENDING') m.state = 'CANCELLED';
    this.round++; // giliran yang masih menunggu tidak lanjut ke peserta berikutnya
    this.running = false;
    this.active = [];
    this.host.pin([]);
    this.changed();
  }
}

module.exports = { ChatRoom, MAX_WEB };
