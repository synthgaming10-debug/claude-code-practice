'use strict';
// Lisensi Premium. Format sama persis dengan versi Android, jadi generator-lisensi.html yang sama bisa dipakai:
//   RA1-<payload base64url>.<tanda tangan base64url>
//   payload = "1|<kode perangkat>|<M atau L>|<terbit yyyyMMdd>|<berakhir yyyyMMdd, 0 untuk lifetime>"
// Tanda tangan ECDSA P-256 + SHA-256 (r||s, 64 byte). Aplikasi hanya menyimpan kunci publik.
const crypto = require('crypto');

const PREFIX = 'RA1-';
const ALPHABET = '0123456789ABCDEFGHJKMNPQRSTVWXYZ'; // Crockford base32

function b64urlDecode(s) {
  if (!/^[A-Za-z0-9_-]*$/.test(s)) throw new Error('bad base64url');
  return Buffer.from(s, 'base64url');
}

/** @returns {{ok:true, license:{device,lifetime,issued,expiry}} | {ok:false, error:'format'|'signature'}} */
function decode(raw, publicKeyB64) {
  const code = String(raw || '').replace(/\s+/g, '');
  if (!code.toUpperCase().startsWith(PREFIX)) return { ok: false, error: 'format' };
  const parts = code.slice(PREFIX.length).split('.');
  if (parts.length !== 2) return { ok: false, error: 'format' };
  let payload, sig;
  try { payload = b64urlDecode(parts[0]); sig = b64urlDecode(parts[1]); } catch { return { ok: false, error: 'format' }; }
  if (sig.length !== 64) return { ok: false, error: 'format' };
  const f = payload.toString('utf8').split('|');
  if (f.length !== 5 || f[0] !== '1') return { ok: false, error: 'format' };
  const plan = f[2];
  const issued = /^\d+$/.test(f[3]) ? Number(f[3]) : NaN;
  const expiry = /^\d+$/.test(f[4]) ? Number(f[4]) : NaN;
  if ((plan !== 'M' && plan !== 'L') || Number.isNaN(issued) || Number.isNaN(expiry)) return { ok: false, error: 'format' };
  let ok = false;
  try {
    const key = crypto.createPublicKey({ key: Buffer.from(publicKeyB64.trim(), 'base64'), format: 'der', type: 'spki' });
    ok = crypto.verify('sha256', payload, { key, dsaEncoding: 'ieee-p1363' }, sig);
  } catch { ok = false; }
  if (!ok) return { ok: false, error: 'signature' };
  return { ok: true, license: { device: f[1], lifetime: plan === 'L', issued, expiry } };
}

/** Kode perangkat 12 karakter, contoh "7K2Q-9MXD-4TRA" (algoritme sama dengan Android). */
function deviceCode(salt, machineId) {
  const hash = crypto.createHash('sha256').update(salt + machineId).digest();
  let bits = BigInt('0x' + hash.subarray(0, 8).toString('hex'));
  let out = '';
  for (let i = 0; i < 12; i++) { out += ALPHABET[Number(bits & 31n)]; bits >>= 5n; }
  return out.match(/.{4}/g).join('-');
}

function normalizeDevice(s) {
  return (String(s).toUpperCase().replace(/[^A-Z0-9]/g, '').match(/.{1,4}/g) || []).join('-');
}

const ymd = (d) => d.getFullYear() * 10000 + (d.getMonth() + 1) * 100 + d.getDate();
const parseYmd = (n) => new Date(Math.floor(n / 10000), Math.floor(n / 100) % 100 - 1, n % 100);
const TOLERANCE_MS = 12 * 60 * 60 * 1000;

/**
 * Status & aktivasi lisensi. [data] adalah objek tersimpan {code, lastSeen}; [save] menyimpannya.
 * Pesan galat dikembalikan sebagai teks bahasa Indonesia.
 */
class LicenseManager {
  constructor({ publicKey, device, freeLimit, data, save, now = () => new Date() }) {
    Object.assign(this, { publicKey, device, freeLimit, data, save, now });
  }

  clockTampered() {
    const now = this.now().getTime();
    const last = this.data.lastSeen || 0;
    if (last && now + TOLERANCE_MS < last) return true;
    if (now > last) { this.data.lastSeen = now; this.save(); }
    return false;
  }

  stored() {
    if (!this.data.code) return null;
    const r = decode(this.data.code, this.publicKey);
    return r.ok && r.license.device === this.device ? r.license : null;
  }

  status() {
    const lic = this.stored();
    if (!lic) return { plan: 'FREE', expiry: null, expired: false, tampered: false, unlimited: false };
    if (lic.lifetime) return { plan: 'LIFETIME', expiry: null, expired: false, tampered: false, unlimited: true };
    const today = ymd(this.now());
    const issuedMinus1 = ymd(new Date(parseYmd(lic.issued).getTime() - 86400000));
    const tampered = this.clockTampered() || today < issuedMinus1;
    const expired = today > lic.expiry;
    return { plan: 'MONTHLY', expiry: lic.expiry, expired, tampered, unlimited: !expired && !tampered };
  }

  /** @returns null jika berhasil, atau pesan galat. */
  activate(code) {
    const r = decode(code, this.publicKey);
    if (!r.ok) return r.error === 'format' ? 'Format kode lisensi tidak dikenali.' : 'Kode lisensi tidak valid.';
    const lic = r.license;
    if (lic.device !== this.device) return 'Kode lisensi ini untuk perangkat lain.';
    const current = this.stored();
    if (current && current.lifetime) return 'Paket Lifetime sudah aktif di perangkat ini.';
    if (!lic.lifetime) {
      if (this.clockTampered()) return 'Perbaiki tanggal komputer terlebih dahulu.';
      if (ymd(this.now()) > lic.expiry) return 'Kode lisensi ini sudah kedaluwarsa.';
      if (current && lic.expiry <= current.expiry) return 'Kode ini lebih lama dari lisensi yang sedang aktif.';
    }
    this.data.code = String(code).replace(/\s+/g, '');
    this.save();
    return null;
  }
}

function formatDate(n) {
  return parseYmd(n).toLocaleDateString('id-ID', { day: 'numeric', month: 'short', year: 'numeric' });
}

module.exports = { decode, deviceCode, normalizeDevice, LicenseManager, formatDate, ymd };
