'use strict';

const presets = [
  { label: 'Muse AI', url: 'https://muse.ai', category: 'AI' },
  { label: 'Meta AI', url: 'https://www.meta.ai/', category: 'AI' },
  { label: 'ChatGPT', url: 'https://chatgpt.com/', category: 'AI' },
  { label: 'Gemini', url: 'https://gemini.google.com/', category: 'AI' },
  { label: 'Claude', url: 'https://claude.ai/', category: 'AI' },
  { label: 'Perplexity', url: 'https://www.perplexity.ai/', category: 'AI' },
  { label: 'Copilot', url: 'https://copilot.microsoft.com/', category: 'AI' },
  { label: 'Instagram', url: 'https://www.instagram.com/', category: 'SOCIAL' },
  { label: 'Facebook', url: 'https://www.facebook.com/', category: 'SOCIAL' },
  { label: 'Threads', url: 'https://www.threads.net/', category: 'SOCIAL' },
  { label: 'TikTok', url: 'https://www.tiktok.com/', category: 'SOCIAL' },
  { label: 'X (Twitter)', url: 'https://x.com/', category: 'SOCIAL' },
  { label: 'YouTube', url: 'https://www.youtube.com/', category: 'SOCIAL' },
  { label: 'WhatsApp Web', url: 'https://web.whatsapp.com/', category: 'SOCIAL' },
  { label: 'Telegram Web', url: 'https://web.telegram.org/', category: 'SOCIAL' },
  { label: 'Gmail', url: 'https://mail.google.com/', category: 'OTHER' },
  { label: 'Shopee', url: 'https://shopee.co.id/', category: 'OTHER' },
  { label: 'Tokopedia', url: 'https://www.tokopedia.com/', category: 'OTHER' },
];

/** Kunci pengelompokan: host tanpa awalan www./m./mobile. */
function key(url) {
  let host;
  try { host = new URL(url).hostname.toLowerCase(); } catch { return String(url); }
  return host.replace(/^www\./, '').replace(/^m\./, '').replace(/^mobile\./, '');
}

const find = (url) => presets.find((p) => key(p.url) === key(url)) || null;
const title = (url) => (find(url) || {}).label || key(url);
const category = (url) => (find(url) || {}).category || 'OTHER';

/** Terima "instagram.com" atau "https://..."; kembalikan null jika tidak valid. */
function normalize(input) {
  let s = String(input || '').trim();
  if (!s || /\s/.test(s)) return null;
  if (!/^https?:\/\//i.test(s)) s = 'https://' + s;
  try {
    const u = new URL(s);
    return u.hostname.includes('.') ? u.toString() : null;
  } catch { return null; }
}

module.exports = { presets, key, find, title, category, normalize };
