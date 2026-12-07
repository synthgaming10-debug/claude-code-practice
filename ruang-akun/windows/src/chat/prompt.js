'use strict';
// Logika Ruang Chat tanpa tampilan (port dari ChatPrompt.kt).
// Pola mode & ringkasan konteks diadaptasi dari multi-agent-account-manager (Apache-2.0).

const USER = 'user';
const LINE_MAX = 1500;
const PROMPT_MAX = 6000;
const FIRST_TURN_LINES = 8;
const API_HISTORY = 24;

function clip(s, max) {
  const t = String(s).trim();
  return t.length <= max ? t : t.slice(0, max - 1).trimEnd() + '…';
}

const isWordChar = (ch) => /[\p{L}\p{N}]/u.test(ch);

/** Id peserta yang disebut dengan @Nama (urutan peserta). Kosong = semua menjawab. */
function mentioned(text, members) {
  let masked = String(text).toLowerCase();
  const hits = new Set();
  for (const m of [...members].sort((a, b) => b.name.length - a.name.length)) {
    const tag = '@' + m.name.toLowerCase();
    let at = masked.indexOf(tag);
    while (at >= 0) {
      const end = at + tag.length;
      if (end >= masked.length || !isWordChar(masked[end])) {
        hits.add(m.id);
        masked = masked.slice(0, at) + ' '.repeat(tag.length) + masked.slice(end);
        at = masked.indexOf(tag, at);
      } else at = masked.indexOf(tag, end);
    }
  }
  return members.map((m) => m.id).filter((id) => hits.has(id));
}

/** Baris yang belum dilihat peserta (tanpa pesannya sendiri). line = {id, authorId, name, text} */
function delta(history, memberId, seenId) {
  const others = history.filter((l) => l.authorId !== memberId);
  return seenId == null ? others.slice(-FIRST_TURN_LINES) : others.filter((l) => l.id > seenId);
}

function instruction(role, me, reviewOf) {
  switch (role) {
    case 'RELAY': return 'Jawab pesan terakhir pengguna. Jika peserta lain sudah menjawab, tanggapi atau lengkapi jawaban mereka, jangan mengulang.';
    case 'REVIEW': return `Tinjau jawaban ${reviewOf || 'peserta sebelumnya'}: sebutkan yang keliru atau kurang, lalu beri perbaikan singkat.`;
    case 'DISCUSS': return `Lanjutkan diskusi: tanggapi pendapat peserta lain, katakan setuju atau tidak beserta alasannya, dan tambahkan sudut pandangmu sebagai ${me}.`;
    default: return 'Jawab pesan terakhir pengguna.';
  }
}

const closingLine = (me) => `Balas sebagai ${me} saja, langsung ke isi, tanpa menyalin percakapan di atas.`;

function webPrompt(me, others, lines, role, reviewOf) {
  let head = `[Ruang Chat] Kamu adalah "${me}" dalam obrolan grup`;
  if (others.length) head += ' bersama ' + others.join(', ');
  head += ' dan pengguna. Jawab dengan bahasa yang dipakai pengguna.';
  const tail = 'Tugasmu: ' + instruction(role, me, reviewOf) + '\n' + closingLine(me);
  const budget = PROMPT_MAX - head.length - tail.length - 40;
  const out = [];
  let used = 0;
  for (let i = lines.length - 1; i >= 0; i--) {
    const l = lines[i];
    const s = `— ${l.authorId === USER ? 'Pengguna' : l.name}: ` + clip(l.text, LINE_MAX);
    if (used + s.length > budget && out.length) break;
    out.unshift(s);
    used += s.length + 1;
  }
  let p = head + '\n\n';
  if (out.length) p += 'Percakapan terbaru:\n' + out.join('\n') + '\n\n';
  return p + tail;
}

/** Pesan untuk API kompatibel OpenAI: [{role, content}]. */
function apiMessages(meId, me, persona, others, history, role, reviewOf) {
  let system = `Kamu adalah "${me}", peserta dalam obrolan grup Ruang Chat`;
  if (others.length) system += ' bersama ' + others.join(', ');
  system += ' dan pengguna. Pesan peserta lain diawali nama mereka. Jawab ringkas dengan bahasa yang dipakai pengguna.';
  if (persona && persona.trim()) system += '\n\n' + persona.trim();
  const out = [{ role: 'system', content: system }];
  for (const l of history.slice(-API_HISTORY)) {
    const r = l.authorId === meId ? 'assistant' : 'user';
    const body = l.authorId === meId ? clip(l.text, LINE_MAX * 2)
      : (l.authorId === USER ? 'Pengguna' : l.name) + ': ' + clip(l.text, LINE_MAX * 2);
    const last = out[out.length - 1];
    // Gabungkan pesan berurutan dengan peran sama; sebagian penyedia menolak peran berulang.
    if (out.length > 1 && last.role === r) last.content += '\n\n' + body;
    else out.push({ role: r, content: body });
  }
  const task = '(' + instruction(role, me, reviewOf) + ')';
  const last = out[out.length - 1];
  if (last.role === 'user') last.content += '\n\n' + task;
  else out.push({ role: 'user', content: task });
  return out;
}

function endpoint(baseUrl) {
  const clean = String(baseUrl).trim().replace(/\/+$/, '');
  return clean.endsWith('/chat/completions') ? clean : clean + '/chat/completions';
}

function sseDelta(line) {
  const t = String(line).trim();
  if (!t.startsWith('data:')) return null;
  const payload = t.slice(5).trim();
  if (!payload || payload === '[DONE]') return null;
  try {
    const c = (JSON.parse(payload).choices || [])[0];
    const text = c && ((c.delta && c.delta.content) || (c.message && c.message.content));
    return typeof text === 'string' && text ? text : null;
  } catch { return null; }
}

function fullContent(body) {
  try { const c = JSON.parse(body).choices[0].message.content; return typeof c === 'string' ? c : null; } catch { return null; }
}

function errorMessage(body) {
  try { const o = JSON.parse(body); return (o.error && o.error.message) || o.message || null; } catch { return null; }
}

module.exports = { USER, clip, mentioned, delta, webPrompt, apiMessages, closingLine, endpoint, sseDelta, fullContent, errorMessage };
