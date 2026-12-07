'use strict';
const test = require('node:test');
const assert = require('node:assert');
const lic = require('../src/license');
const proxy = require('../src/proxy');
const prompt = require('../src/chat/prompt');
const reply = require('../src/chat/reply-text');
const sites = require('../src/sites');

// Vektor yang sama dengan LicenseCodecTest Android (kunci khusus pengujian).
const pub = 'MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE8Hd1Uqgafr7zqgcY5n1ggY1RYPtLW/RZNPg2QF1dCkDQKQkW6antGDseAOGSUSMkYo/JVaYkA65YgKHKrnmJZw==';
const monthly = 'RA1-MXxBQkNELUVGR0gtSktNTnxNfDIwMjYxMjA0fDIwMjcwMTAz.Dbj30T0yEk4sgPRLfRutOhl8o8sK1Y6MlWxhq6geWQ4e3VKhKFmVMEzpRhwBrlSzpLKX-5nYeyiJWTT5XJmx8Q';
const lifetime = 'RA1-MXxBQkNELUVGR0gtSktNTnxMfDIwMjYxMjA0fDA.4WZWDu5BL8QOuUiuHKHs0jOb4kNJ821ISYSlqFNj9l-QVDfHBM15exCliQiB3diR5HOd2E4eeO7akBv_bq-XrA';
const forged = 'RA1-MXxBQkNELUVGR0gtSktNTnxMfDIwMjYxMjA0fDIwMjcwMTAz.Dbj30T0yEk4sgPRLfRutOhl8o8sK1Y6MlWxhq6geWQ4e3VKhKFmVMEzpRhwBrlSzpLKX-5nYeyiJWTT5XJmx8Q';

test('lisensi dari generator terbaca', () => {
  const r = lic.decode(monthly, pub);
  assert.ok(r.ok);
  assert.deepStrictEqual(r.license, { device: 'ABCD-EFGH-JKMN', lifetime: false, issued: 20261204, expiry: 20270103 });
  assert.ok(lic.decode(lifetime, pub).license.lifetime);
  assert.ok(lic.decode(monthly.match(/.{1,30}/g).join('\n '), pub).ok);
  assert.strictEqual(lic.decode(forged, pub).error, 'signature');
  assert.strictEqual(lic.decode('halo', pub).error, 'format');
  assert.strictEqual(lic.decode('RA1-abc', pub).error, 'format');
});

test('kode perangkat sama dengan algoritme Android', () => {
  const a = lic.deviceCode('salt', 'android-id-1');
  assert.match(a, /^[0-9A-Z]{4}-[0-9A-Z]{4}-[0-9A-Z]{4}$/);
  assert.strictEqual(a, lic.deviceCode('salt', 'android-id-1'));
  assert.notStrictEqual(a, lic.deviceCode('salt', 'android-id-2'));
  assert.strictEqual(lic.normalizeDevice('abcd efgh jkmn'), 'ABCD-EFGH-JKMN');
});

test('aktivasi, perangkat lain, kedaluwarsa, dan jam mundur', () => {
  let saved = 0;
  const mk = (now, device = 'ABCD-EFGH-JKMN') => new lic.LicenseManager({ publicKey: pub, device, freeLimit: 2, data: {}, save: () => saved++, now: () => now });
  const m = mk(new Date(2026, 11, 10));
  assert.strictEqual(m.activate(monthly), null);
  assert.deepStrictEqual([m.status().plan, m.status().unlimited], ['MONTHLY', true]);
  assert.strictEqual(mk(new Date(2026, 11, 10), 'ZZZZ-ZZZZ-ZZZZ').activate(monthly), 'Kode lisensi ini untuk perangkat lain.');
  assert.strictEqual(mk(new Date(2027, 1, 1)).activate(monthly), 'Kode lisensi ini sudah kedaluwarsa.');
  const late = new lic.LicenseManager({ publicKey: pub, device: 'ABCD-EFGH-JKMN', freeLimit: 2, data: { code: monthly }, save() {}, now: () => new Date(2027, 1, 1) });
  assert.deepStrictEqual([late.status().expired, late.status().unlimited], [true, false]);
  const data = { code: monthly, lastSeen: new Date(2026, 11, 20).getTime() };
  const back = new lic.LicenseManager({ publicKey: pub, device: 'ABCD-EFGH-JKMN', freeLimit: 2, data, save() {}, now: () => new Date(2026, 11, 10) });
  assert.strictEqual(back.status().tampered, true);
  assert.ok(saved > 0);
});

test('format proxy dari penjual', () => {
  assert.deepStrictEqual(proxy.parse('gate.example.net:8080:res-sg:rahasia123'), { type: 'http', host: 'gate.example.net', port: 8080, user: 'res-sg', pass: 'rahasia123' });
  assert.deepStrictEqual(proxy.parse('http://u:p:x@1.2.3.4:3128'), { type: 'http', host: '1.2.3.4', port: 3128, user: 'u', pass: 'p:x' });
  assert.deepStrictEqual(proxy.parse('socks5://10.0.0.1:1080'), { type: 'socks5', host: '10.0.0.1', port: 1080, user: '', pass: '' });
  assert.strictEqual(proxy.parse('host:99999'), null);
  assert.strictEqual(proxy.parse('cuma-host'), null);
  assert.strictEqual(proxy.rules({ type: 'http', host: 'h', port: 1 }), 'http://h:1');
});

test('@sebut, delta, prompt web & API', () => {
  const members = [{ id: 'acc:1', name: 'Gemini' }, { id: 'acc:2', name: 'Gemini 2' }, { id: 'bot:x', name: 'Analis' }];
  assert.deepStrictEqual(prompt.mentioned('@Gemini 2 tolong cek', members), ['acc:2']);
  assert.deepStrictEqual(prompt.mentioned('@analis dan @gemini, pendapat?', members), ['acc:1', 'bot:x']);
  assert.deepStrictEqual(prompt.mentioned('@Geminikan', members), []);
  const h = [
    { id: 1, authorId: 'user', name: 'Kamu', text: 'Q1' }, { id: 2, authorId: 'acc:1', name: 'Gemini', text: 'A1' },
    { id: 3, authorId: 'bot:x', name: 'Analis', text: 'B1' }, { id: 4, authorId: 'user', name: 'Kamu', text: 'Q2' },
  ];
  assert.deepStrictEqual(prompt.delta(h, 'acc:1', 1).map((l) => l.id), [3, 4]);
  const p = prompt.webPrompt('Gemini', ['Analis'], prompt.delta(h, 'acc:1', 1), 'RELAY');
  assert.ok(p.includes('— Analis: B1') && p.includes('— Pengguna: Q2'));
  assert.ok(p.trimEnd().endsWith(prompt.closingLine('Gemini')));
  const m = prompt.apiMessages('bot:x', 'Analis', '', ['Gemini'], h, 'RELAY');
  assert.deepStrictEqual(m.map((x) => x.role), ['system', 'user', 'assistant', 'user']);
  assert.strictEqual(prompt.endpoint('https://api.openai.com/v1/'), 'https://api.openai.com/v1/chat/completions');
  assert.strictEqual(prompt.sseDelta('data: {"choices":[{"delta":{"content":"Hal"}}]}'), 'Hal');
  assert.strictEqual(prompt.sseDelta('data: [DONE]'), null);
});

test('label status situs bukan jawaban', () => {
  const p = reply.clean('Still sending\nMessage\nMuse\nIdle\nMuse is idle');
  assert.deepStrictEqual(p, { text: '', busy: true, idle: true });
  const q = reply.clean('Muse\nThinking…\nNarasi: Di Hanyang tahun 1592,\nseorang dayang menyimpan rahasia.\nCopy\nRetry\nMuse is idle\n16:45');
  assert.strictEqual(q.text, 'Narasi: Di Hanyang tahun 1592,\nseorang dayang menyimpan rahasia.');
  assert.strictEqual(reply.clean('Tugasmu: jawab.', '[Ruang Chat] x\nTugasmu: jawab.\nBalas').text, '');
});

test('situs', () => {
  assert.strictEqual(sites.key('https://m.facebook.com/x'), 'facebook.com');
  assert.strictEqual(sites.title('https://www.instagram.com/'), 'Instagram');
  assert.strictEqual(sites.normalize('shopee.co.id'), 'https://shopee.co.id/');
  assert.strictEqual(sites.normalize('bukan url'), null);
});
