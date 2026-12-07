'use strict';
// Membersihkan teks balasan yang dibaca dari halaman chat: membuang label status ("Still sending",
// "Muse is idle", "Thinking…") dan tombol (Copy, Retry) di awal/akhir. Port dari ReplyText.kt.

const NAMES = 'muse|hark|meta ai|chatgpt|gemini|claude|copilot|perplexity|ai';
const BUSY = new RegExp(
  `^(?:(?:${NAMES})\\s+)?(?:is\\s+)?(?:` +
  'still\\s+sending|sending|warming\\s*up|thinking|working(?:\\s+hard)?|searching(?:\\s+[\\w\\s]{0,30})?|' +
  'researching(?:\\s+[\\w\\s]{0,30})?|replying|retrieving|loading|reading|analy[sz]ing|generating|processing|' +
  'preparing|typing|connecting|writing|thought\\s+for\\s+\\d+\\s*s(?:econds)?|' +
  'sedang\\s+[\\p{L} ]{1,30}|mengetik|berpikir|mencari|memuat|mengirim|menganalisis|menyiapkan|' +
  '仍在发送中|发送中|正在\\p{Script=Han}{1,10}|\\p{Script=Han}{1,6}中' +
  ')[….\\s]*$', 'iu');
const IDLE = new RegExp(
  `^(?:(?:${NAMES})\\s+)?(?:is\\s+)?(?:idle|connected|online|ready|done|sent|read|seen|` +
  'siap|terhubung|terkirim|dibaca|selesai|空闲中|已连接|已阅读)[….\\s]*$', 'iu');
const CHROME = new RegExp(
  `^(?:${NAMES}|message|messages|message\\s+(?:${NAMES})|pesan|copy|copy code|retry|share|edit|like|dislike|` +
  'regenerate|stop|send|salin|bagikan|coba lagi|ulangi|kirim|hentikan|消息|复制|重试|停止|发送|' +
  '\\d{1,2}[:.]\\d{2}(?:\\s*[ap]\\.?m\\.?)?|' +
  '.*(?:can make mistakes|bisa membuat kesalahan|bisa salah|ask anything|tanya apa saja).*)$', 'iu');

const norm = (s) => s.replace(/\s+/g, ' ').trim();

/** @returns {{text:string, busy:boolean, idle:boolean}} */
function clean(raw, prompt = '') {
  let busy = false, idle = false;
  const lines = String(raw || '').split(/\r?\n/).map((l) => l.trim());
  const edge = (line) => {
    if (!line) return true;
    if (BUSY.test(line)) { busy = true; return true; }
    if (IDLE.test(line)) { idle = true; return true; }
    return CHROME.test(line);
  };
  while (lines.length && edge(lines[0])) lines.shift();
  while (lines.length && edge(lines[lines.length - 1])) lines.pop();
  let text = lines.join('\n').replace(/\n{3,}/g, '\n\n').trim();
  if (text && prompt) {
    const t = norm(text), p = norm(prompt);
    if (t.includes('[Ruang Chat]') || (t.length >= 12 && p.includes(t))) text = '';
  }
  return { text, busy, idle };
}

module.exports = { clean };
