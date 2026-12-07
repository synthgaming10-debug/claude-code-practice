'use strict';
/* Tampilan Ruang Akun untuk Windows. Semua aksi lewat window.ra (preload). */

const ICONS = {
  menu: 'M3,18h18v-2H3V18zM3,13h18v-2H3V13zM3,6v2h18V6H3z',
  search: 'M15.5,14h-0.79l-0.28,-0.27C15.41,12.59 16,11.11 16,9.5 16,5.91 13.09,3 9.5,3S3,5.91 3,9.5 5.91,16 9.5,16c1.61,0 3.09,-0.59 4.23,-1.57l0.27,0.28v0.79l5,4.99L20.49,19l-4.99,-5zM9.5,14C7.01,14 5,11.99 5,9.5S7.01,5 9.5,5 14,7.01 14,9.5 11.99,14 9.5,14z',
  close: 'M19,6.41L17.59,5 12,10.59 6.41,5 5,6.41 10.59,12 5,17.59 6.41,19 12,13.41 17.59,19 19,17.59 13.41,12z',
  add: 'M19,13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z',
  more: 'M6,10c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2zM18,10c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2zM12,10c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2z',
  star: 'M12,17.27L18.18,21l-1.64,-7.03L22,9.24l-7.19,-0.61L12,2 9.19,8.63 2,9.24l5.46,4.73L5.82,21z',
  starBorder: 'M22,9.24l-7.19,-0.62L12,2 9.19,8.63 2,9.24l5.46,4.73L5.82,21 12,17.27 18.18,21l-1.63,-7.03L22,9.24zM12,15.4l-3.76,2.27 1,-4.28 -3.32,-2.88 4.38,-0.38L12,6.1l1.71,4.04 4.38,0.38 -3.32,2.88 1,4.28L12,15.4z',
  expandMore: 'M16.59,8.59L12,13.17 7.41,8.59 6,10l6,6 6,-6z',
  expandLess: 'M12,8l-6,6 1.41,1.41L12,10.83l4.59,4.58L18,14z',
  lock: 'M18,8h-1V6c0,-2.76 -2.24,-5 -5,-5S7,3.24 7,6v2H6c-1.1,0 -2,0.9 -2,2v10c0,1.1 0.9,2 2,2h12c1.1,0 2,-0.9 2,-2V10c0,-1.1 -0.9,-2 -2,-2zM12,17c-1.1,0 -2,-0.9 -2,-2s0.9,-2 2,-2 2,0.9 2,2 -0.9,2 -2,2zM15.1,8H8.9V6c0,-1.71 1.39,-3.1 3.1,-3.1 1.71,0 3.1,1.39 3.1,3.1v2z',
  home: 'M10,20v-6h4v6h5v-8h3L12,3 2,12h3v8z',
  back: 'M20,11H7.83l5.59,-5.59L12,4l-8,8 8,8 1.41,-1.41L7.83,13H20v-2z',
  forward: 'M12,4l-1.41,1.41L16.17,11H4v2h12.17l-5.58,5.59L12,20l8,-8z',
  reload: 'M17.65,6.35C16.2,4.9 14.21,4 12,4c-4.42,0 -7.99,3.58 -7.99,8s3.57,8 7.99,8c3.73,0 6.84,-2.55 7.73,-6h-2.08c-0.82,2.33 -3.04,4 -5.65,4 -3.31,0 -6,-2.69 -6,-6s2.69,-6 6,-6c1.66,0 3.14,0.69 4.22,1.78L13,11h7V4l-2.35,2.35z',
  chat: 'M20,2H4c-1.1,0 -1.99,0.9 -1.99,2L2,22l4,-4h14c1.1,0 2,-0.9 2,-2V4c0,-1.1 -0.9,-2 -2,-2zM6,9h12v2H6V9zM14,14H6v-2h8v2zM18,8H6V6h12v2z',
  group: 'M16,11c1.66,0 2.99,-1.34 2.99,-3S17.66,5 16,5c-1.66,0 -3,1.34 -3,3s1.34,3 3,3zM8,11c1.66,0 2.99,-1.34 2.99,-3S9.66,5 8,5C6.34,5 5,6.34 5,8s1.34,3 3,3zM8,13c-2.33,0 -7,1.17 -7,3.5L1,19h14v-2.5c0,-2.33 -4.67,-3.5 -7,-3.5zM16,13c-0.29,0 -0.62,0.02 -0.97,0.05 1.16,0.84 1.97,1.97 1.97,3.45L17,19h6v-2.5c0,-2.33 -4.67,-3.5 -7,-3.5z',
  send: 'M2.01,21L23,12 2.01,3 2,10l15,2 -15,2z',
  stop: 'M6,6h12v12H6z',
  open: 'M19,19H5V5h7V3H5c-1.11,0 -2,0.9 -2,2v14c0,1.1 0.89,2 2,2h14c1.1,0 2,-0.9 2,-2v-7h-2v7zM14,3v2h3.59l-9.83,9.83 1.41,1.41L19,6.41V10h2V3h-7z',
  people: 'M16.5,13c-1.2,0 -3.07,0.34 -4.5,1 -1.43,-0.67 -3.3,-1 -4.5,-1C5.33,13 1,14.08 1,16.25V19h22v-2.75c0,-2.17 -4.33,-3.25 -6.5,-3.25zM7.5,12C9.43,12 11,10.43 11,8.5S9.43,5 7.5,5 4,6.57 4,8.5 5.57,12 7.5,12zM16.5,12c1.93,0 3.5,-1.57 3.5,-3.5S18.43,5 16.5,5 13,6.57 13,8.5s1.57,3.5 3.5,3.5z',
};
const PALETTE = [0xFF0D9488, 0xFF0284C7, 0xFF7C3AED, 0xFFDB2777, 0xFFD97706, 0xFF16A34A, 0xFFEA580C, 0xFFE11D48];
const TABS = [['ALL', 'Semua'], ['FAV', '★ Favorit'], ['AI', 'AI'], ['SOCIAL', 'Media Sosial'], ['OTHER', 'Lainnya']];
const MODES = {
  RELAY: ['Bergiliran', 'satu per satu, saling menanggapi'],
  PARALLEL: ['Serentak', 'semua menjawab sendiri-sendiri'],
  REVIEW: ['Tinjau', 'yang pertama menjawab, lainnya mengoreksi'],
};
const DISCLAIMER = 'Aplikasi tidak resmi dan tidak berafiliasi dengan situs yang dibuka.';

let S = null; // state dari proses utama
let C = null; // snapshot Ruang Chat
const pages = {}; // info halaman per akun
let tab = 'ALL';
let query = '';
let licenseDraft = '';

// ------------------------------------------------------------ helper DOM

function h(tag, props, ...kids) {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(props || {})) {
    if (v == null || v === false) continue;
    if (k === 'class') el.className = v;
    else if (k === 'text') el.textContent = v;
    else if (k === 'style') el.setAttribute('style', v);
    else if (k === 'value') el.value = v;
    else if (k.startsWith('on')) el.addEventListener(k.slice(2), v);
    else if (k in el && typeof v !== 'string') el[k] = v;
    else el.setAttribute(k, v === true ? '' : v);
  }
  for (const c of kids.flat()) if (c != null && c !== false) el.append(c.nodeType ? c : document.createTextNode(String(c)));
  return el;
}

function icon(name, size) {
  const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  svg.setAttribute('viewBox', '0 0 24 24');
  svg.setAttribute('class', 'i');
  svg.setAttribute('aria-hidden', 'true');
  if (size) { svg.style.width = size + 'px'; svg.style.height = size + 'px'; }
  const p = document.createElementNS('http://www.w3.org/2000/svg', 'path');
  p.setAttribute('d', ICONS[name]);
  svg.append(p);
  return svg;
}

const hex = (c) => '#' + ((Number(c) >>> 0) & 0xFFFFFF).toString(16).padStart(6, '0');
const initial = (s) => (String(s).trim()[0] || '?').toUpperCase();

function avatar(name, color, size, soft) {
  const el = h('div', { class: 'av', text: initial(name) });
  el.style.width = el.style.height = size + 'px';
  el.style.fontSize = Math.round(size * 0.42) + 'px';
  if (soft) { el.style.background = hex(color) + '1F'; el.style.color = hex(color); el.style.borderRadius = '30%'; }
  else el.style.background = hex(color);
  return el;
}

function iconBtn(name, label, onclick, cls = '') {
  return h('button', { class: 'icon-btn ' + cls, title: label, 'aria-label': label, onclick }, icon(name));
}

function groupColor(key) {
  let x = 0;
  for (const ch of key) x = (x * 31 + ch.charCodeAt(0)) | 0;
  return PALETTE[(x & 0x7fffffff) % PALETTE.length];
}

function sinceText(t) {
  const min = Math.max(0, Math.floor((Date.now() - t) / 60000));
  if (min < 1) return 'baru saja';
  if (min < 60) return `${min} menit lalu`;
  if (min < 1440) return `${Math.floor(min / 60)} jam lalu`;
  if (min < 2880) return 'kemarin';
  if (min < 43200) return `${Math.floor(min / 1440)} hari lalu`;
  return `${Math.floor(min / 43200)} bulan lalu`;
}

let toastTimer;
function toast(msg) {
  const t = document.getElementById('toast');
  t.textContent = msg;
  t.classList.remove('hidden');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => t.classList.add('hidden'), 3200);
}

async function copy(text) { await ra.invoke('copy', text); toast('Disalin.'); }

// ------------------------------------------------------------ dialog & menu

const layers = [];

function pushLayer(el) {
  layers.push(el);
  document.getElementById('layers').append(el);
  if (layers.length === 1) ra.invoke('overlay', true);
}

function popLayer(el) {
  const i = layers.indexOf(el);
  if (i < 0) return;
  layers.splice(i, 1);
  el.remove();
  if (!layers.length) ra.invoke('overlay', false);
}

document.addEventListener('keydown', (e) => {
  if (e.key === 'Escape' && layers.length) popLayer(layers[layers.length - 1]);
});

/** Dialog. buttons: [{label, kind:'primary'|'ghost'|'danger', left, onclick(close) → false untuk tetap terbuka}] */
function modal(title, body, buttons, { wide } = {}) {
  const layer = h('div', { class: 'layer backdrop' });
  const close = () => popLayer(layer);
  const actions = h('div', { class: 'ma' });
  for (const b of buttons || []) {
    actions.append(h('button', {
      class: (b.kind === 'primary' ? 'primary' : 'ghost') + (b.kind === 'danger' ? ' danger' : '') + (b.left ? ' left' : ''),
      text: b.label,
      onclick: async () => { const keep = b.onclick ? await b.onclick(close) : undefined; if (keep !== false) close(); },
    }));
  }
  const box = h('div', { class: 'modal' + (wide ? ' wide' : ''), role: 'dialog', 'aria-modal': 'true', 'aria-label': title },
    title ? h('h3', { text: title }) : null, h('div', { class: 'mb' }, body), buttons && buttons.length ? actions : null);
  layer.append(box);
  layer.addEventListener('mousedown', (e) => { if (e.target === layer) close(); });
  pushLayer(layer);
  const first = box.querySelector('input, textarea, select');
  if (first) setTimeout(() => first.focus(), 30);
  return close;
}

/** Menu kecil di bawah tombol. items: [[label, fn, {danger}] | 'sep'] */
function menu(anchor, items) {
  const layer = h('div', { class: 'layer' });
  const close = () => popLayer(layer);
  const box = h('div', { class: 'menu', role: 'menu' });
  for (const it of items) {
    if (it === 'sep') { box.append(h('hr')); continue; }
    const [label, fn, opt] = it;
    box.append(h('button', { role: 'menuitem', class: opt && opt.danger ? 'danger' : '', text: label, onclick: () => { close(); fn(); } }));
  }
  layer.append(box);
  layer.addEventListener('mousedown', (e) => { if (e.target === layer) close(); });
  pushLayer(layer);
  const r = anchor.getBoundingClientRect();
  const bw = box.offsetWidth, bh = box.offsetHeight;
  let left = Math.min(r.left, innerWidth - bw - 8);
  let top = r.bottom + 4;
  if (top + bh > innerHeight - 8) top = Math.max(8, r.top - bh - 4);
  box.style.left = Math.max(8, left) + 'px';
  box.style.top = top + 'px';
  box.querySelector('button').focus();
}

function confirmBox(title, text, okLabel, fn, danger = true) {
  modal(title, h('p', { text, style: 'margin:4px 0; line-height:1.5; color:var(--muted)' }), [
    { label: 'Batal' }, { label: okLabel, kind: danger ? 'danger' : 'primary', onclick: fn },
  ]);
}

function field(label, input) { return h('label', { class: 'field' }, h('span', { text: label }), input); }

// ------------------------------------------------------------ render utama

function render() {
  if (!S) return;
  const home = document.getElementById('home');
  const shell = document.getElementById('shell');
  if (S.mode === 'home') {
    shell.classList.add('hidden');
    home.classList.remove('hidden');
    renderHome(home);
  } else {
    home.classList.add('hidden');
    shell.classList.remove('hidden');
    renderShell(shell);
  }
}

function statusText() {
  const l = S.license;
  const free = S.config.freeLimit;
  let t, cls = '';
  if (l.tampered) { t = 'Lisensi: periksa tanggal komputer'; cls = 'warn'; }
  else if (l.expired) { t = 'Lisensi: Premium habis'; cls = 'warn'; }
  else if (l.plan === 'LIFETIME') { t = 'Lisensi: Premium Lifetime'; cls = 'ok'; }
  else if (l.plan === 'MONTHLY') { t = 'Lisensi: Premium s/d ' + l.expiryText; cls = 'ok'; }
  else t = `Lisensi: Gratis · ${Math.min(S.accounts.length, free)}/${free} akun`;
  t += ' · v' + S.version;
  if (S.proxy.enabled) t += ' · Proxy aktif';
  return [t, cls];
}

function matchesTab(a) {
  if (tab === 'FAV') return a.fav;
  if (tab === 'ALL') return true;
  return a.category === tab;
}

function renderHome(root) {
  const scrollTop = root.scrollTop;
  const hadFocus = document.activeElement && document.activeElement.id === 'search';
  root.textContent = '';
  const col = h('div', { class: 'home-col' });
  const [st, stCls] = statusText();
  col.append(h('div', { class: 'head' },
    h('div', { class: 'logo' }, icon('people')),
    h('div', {},
      h('div', { class: 'brand', text: 'Ruang Akun' }),
      h('div', { class: 'tagline', text: 'Banyak akun, satu aplikasi.' }),
      h('button', { class: 'status ' + stCls, text: st, onclick: () => showPremium() }))));

  const input = h('input', {
    id: 'search', placeholder: 'Cari akun…', value: query, 'aria-label': 'Cari akun',
    oninput: (e) => { query = e.target.value; renderHome(root); },
  });
  col.append(h('div', { class: 'search' },
    iconBtn('menu', 'Menu', (e) => appMenu(e.currentTarget), 'accent'), input,
    query ? iconBtn('close', 'Hapus pencarian', () => { query = ''; renderHome(root); }) : null,
    h('span', { class: 'icon-btn accent' }, icon('search'))));

  col.append(h('div', { class: 'tabs', role: 'tablist' }, TABS.map(([k, label]) =>
    h('button', { class: 'tab' + (k === tab ? ' on' : ''), role: 'tab', 'aria-selected': String(k === tab), text: label,
      onclick: () => { tab = k; renderHome(root); } }))));

  const l = S.license;
  if (l.tampered) col.append(notice('⏰', 'Tanggal komputer tidak sesuai', 'Jam/tanggal komputer mundur dari sebelumnya. Perbaiki pengaturan tanggal otomatis, lalu buka ulang aplikasi.', true, showPremium));
  else if (l.expired) col.append(notice('⏳', 'Premium sudah habis', `Sekarang hanya ${S.config.freeLimit} akun pertama yang bisa dibuka. Klik untuk perpanjang.`, true, showPremium));
  if (!query.trim()) col.append(notice('💬', 'Ruang Chat', 'Satukan akun AI dan bot API dalam satu obrolan. Mereka bisa saling menanggapi.', false, () => ra.invoke('show', 'chat')));

  if (!S.accounts.length) {
    col.append(h('div', { class: 'empty' }, h('div', { class: 'big', text: '👋' }), h('h2', { text: 'Belum ada akun' }),
      h('p', { text: 'Tambahkan akun pertamamu, pilih situsnya, lalu login seperti biasa. Tiap akun punya login sendiri.' }),
      h('button', { class: 'primary', style: 'margin-top:18px', text: '+ Tambah akun', onclick: () => addAccountDialog() })));
  } else {
    const q = query.trim().toLowerCase();
    const list = S.accounts.filter((a) => matchesTab(a) && (!q || a.name.toLowerCase().includes(q) || a.site.toLowerCase().includes(q)));
    if (!list.length) {
      col.append(h('div', { class: 'muted-center', text: tab === 'FAV' && !q ? 'Belum ada favorit. Klik ☆ di kartu akun untuk menandainya.' : 'Tidak ada akun yang cocok.' }));
    } else {
      const groups = new Map();
      for (const a of list) { if (!groups.has(a.key)) groups.set(a.key, []); groups.get(a.key).push(a); }
      for (const [key, items] of groups) col.append(groupCard(key, items.sort((x, y) => Number(y.fav) - Number(x.fav)), !!q));
      col.append(h('div', { class: 'disclaimer', text: DISCLAIMER }));
    }
  }
  root.append(col);
  root.append(h('button', { class: 'fab', onclick: () => addAccountDialog() }, icon('add'), 'Tambah akun'));
  root.scrollTop = scrollTop;
  if (hadFocus) { const s = document.getElementById('search'); s.focus(); s.setSelectionRange(s.value.length, s.value.length); }
}

function notice(em, title, body, warn, onclick) {
  return h('button', { class: 'notice' + (warn ? ' warn' : ''), onclick }, h('div', { class: 'em', text: em }),
    h('div', {}, h('b', { text: title }), h('span', { text: body })));
}

function groupCard(key, items, forceOpen) {
  const first = items[0];
  const preset = S.presets.find((p) => siteKey(p.url) === key);
  const title = preset ? preset.label : key;
  const collapsed = !forceOpen && S.collapsed.includes(key);
  const head = h('div', { class: 'group-head', role: 'button', tabindex: '0', 'aria-expanded': String(!collapsed),
    onclick: () => ra.invoke('collapse', key), onkeydown: (e) => { if (e.key === 'Enter') ra.invoke('collapse', key); } },
  avatar(title, groupColor(key), 44, true),
  h('div', { style: 'flex:1; min-width:0' }, h('div', { class: 'gname', text: title }), h('div', { class: 'gcount', text: items.length + ' akun' })),
  h('button', { class: 'add-round', title: 'Tambah akun ' + title, 'aria-label': 'Tambah akun ' + title,
    onclick: (e) => { e.stopPropagation(); addAccountDialog(first.url, first.desktop !== false); } }, icon('add')),
  h('span', { class: 'icon-btn', style: 'color:var(--muted)' }, icon(collapsed ? 'expandMore' : 'expandLess')));
  const box = h('div', { class: 'group' }, head);
  if (!collapsed) box.append(h('div', { class: 'cards' }, items.map(accountCard)));
  return box;
}

function siteKey(url) {
  try { return new URL(url).hostname.toLowerCase().replace(/^www\./, '').replace(/^m\./, '').replace(/^mobile\./, ''); } catch { return url; }
}

function accountCard(a) {
  const open = () => openAccount(a);
  const stateText = a.locked ? 'Terkunci (versi gratis)' : a.alive ? '● Sedang terbuka' : !a.opened ? 'Belum pernah dibuka' : 'Dibuka ' + sinceText(a.opened);
  return h('div', { class: 'card', onclick: open, oncontextmenu: (e) => { e.preventDefault(); accountMenu(e.currentTarget, a); } },
    h('div', { class: 'card-top' }, avatar(a.name, a.locked ? 0xFF64748B : a.color, 36),
      h('button', { class: 'star-btn' + (a.fav ? ' on' : ''), title: 'Favorit', 'aria-label': 'Favorit', 'aria-pressed': String(!!a.fav),
        onclick: (e) => { e.stopPropagation(); ra.invoke('account:update', { id: a.id, fav: !a.fav }); } }, icon(a.fav ? 'star' : 'starBorder', 20))),
    h('div', { class: 'cname', text: a.name, title: a.name }),
    h('div', { class: 'cstate' + (a.alive && !a.locked ? ' live' : ''), text: stateText }),
    h('div', { class: 'card-bottom' },
      a.locked
        ? h('button', { class: 'open-btn locked', onclick: (e) => { e.stopPropagation(); open(); } }, icon('lock'), 'Premium')
        : h('button', { class: 'open-btn', text: 'BUKA', onclick: (e) => { e.stopPropagation(); open(); } }),
      h('button', { class: 'more-btn', title: 'Pilihan akun', 'aria-label': 'Pilihan akun ' + a.name,
        onclick: (e) => { e.stopPropagation(); accountMenu(e.currentTarget, a); } }, icon('more'))));
}

async function openAccount(a) {
  const r = await ra.invoke('account:open', a.id);
  if (r && r.error === 'locked') showPremium(`Versi gratis hanya membuka ${S.config.freeLimit} akun pertama. Upgrade ke Premium untuk membuka "${a.name}".`);
  else if (r && r.error) toast(r.error);
}

// ------------------------------------------------------------ rangka: bilah akun + browser / chat

function renderShell(root) {
  root.textContent = '';
  const rail = h('nav', { class: 'rail', 'aria-label': 'Akun' },
    h('button', { class: 'rail-btn', title: 'Daftar akun', 'aria-label': 'Daftar akun', onclick: () => ra.invoke('show', 'home') }, icon('home')),
    h('button', { class: 'rail-btn' + (S.mode === 'chat' ? ' on' : ''), title: 'Ruang Chat', 'aria-label': 'Ruang Chat', onclick: () => ra.invoke('show', 'chat') }, icon('chat')),
    h('div', { class: 'rail-sep' }));
  const usable = S.accounts.filter((a) => !a.locked).sort((x, y) => Number(y.fav) - Number(x.fav));
  for (const a of usable) {
    rail.append(h('button', { class: 'rail-acc' + (S.mode === 'browser' && S.currentId === a.id ? ' on' : ''), title: `${a.name} · ${a.site}`,
      'aria-label': `${a.name} · ${a.site}`, onclick: () => openAccount(a), oncontextmenu: (e) => { e.preventDefault(); accountMenu(e.currentTarget, a); } },
    avatar(a.name, a.color, 40), a.alive ? h('span', { class: 'dot' }) : null));
  }
  rail.append(h('button', { class: 'rail-btn', title: 'Tambah akun', 'aria-label': 'Tambah akun', onclick: () => addAccountDialog() }, icon('add')));
  root.append(rail);
  root.append(S.mode === 'chat' ? chatMain() : browserMain());
}

function browserMain() {
  const a = S.accounts.find((x) => x.id === S.currentId);
  if (!a) return h('div', { class: 'main' });
  const p = pages[a.id] || {};
  const sub = p.title && p.title !== a.name ? p.title : a.site;
  const bar = h('div', { class: 'bar' },
    iconBtn('back', 'Kembali (Alt+←)', () => ra.invoke('nav', 'back')),
    iconBtn('forward', 'Maju (Alt+→)', () => ra.invoke('nav', 'forward')),
    iconBtn('reload', 'Muat ulang (F5)', () => ra.invoke('nav', 'reload')),
    iconBtn('home', 'Halaman awal akun', () => ra.invoke('nav', 'home')),
    h('div', { class: 'who' }, avatar(a.name, a.color, 34),
      h('div', {}, h('div', { class: 'who-t', text: a.name }), h('div', { class: 'who-s', text: sub, title: p.url || '' }))),
    S.returnToChat ? h('button', { class: 'pill', text: '← Ruang Chat', onclick: () => ra.invoke('show', 'chat') }) : null,
    iconBtn('open', 'Buka di browser', () => ra.invoke('nav', 'browser')),
    iconBtn('more', 'Pilihan akun', (e) => accountMenu(e.currentTarget, a)),
    h('div', { class: 'progress' + (p.loading ? ' on' : ''), id: 'progress' }));
  bar.children[0].disabled = !p.canGoBack;
  bar.children[1].disabled = !p.canGoForward;
  return h('div', { class: 'main' }, bar, h('div', { class: 'web-hole' }));
}

// ------------------------------------------------------------ menu aplikasi & akun

function appMenu(anchor) {
  const items = [
    ['Ruang Chat (akun AI ngobrol bareng)', () => ra.invoke('show', 'chat')],
    ['Premium & lisensi', () => showPremium()],
    'sep',
    ['Pengaturan proxy', () => proxyDialog()],
  ];
  if (S.proxy.config) items.push([S.proxy.enabled ? 'Proxy: AKTIF (klik untuk matikan)' : 'Proxy: MATI (klik untuk nyalakan)', async () => {
    const r = await ra.invoke('proxy:toggle');
    toast(r.enabled ? 'Proxy aktif. Akun yang terbuka dimuat ulang.' : 'Proxy dimatikan.');
  }]);
  items.push(['VPN & cek IP', () => vpnDialog()], 'sep',
    ['Salin kode perangkat', () => copy(S.license.device)],
    ['Tentang aplikasi', () => modal('Ruang Akun', h('p', { class: 'help', text: `Versi ${S.version} untuk Windows.\n\nBuka banyak akun di satu komputer: tiap akun punya login, cookie, dan penyimpanan sendiri.\n\n${DISCLAIMER}` }), [{ label: 'Tutup', kind: 'primary' }])]);
  menu(anchor, items);
}

function accountMenu(anchor, a) {
  const items = [
    [a.fav ? 'Hapus dari favorit' : 'Jadikan favorit', () => ra.invoke('account:update', { id: a.id, fav: !a.fav })],
    ['Ganti nama', () => renameDialog(a)],
    ['Ganti situs', () => siteDialog(a)],
    ['Ganti warna', () => colorDialog(a)],
    [a.desktop === false ? 'Tampilan komputer (desktop)' : 'Tampilan HP (mobile)', () => ra.invoke('account:update', { id: a.id, desktop: a.desktop === false })],
    ['Proxy akun ini…', () => accountProxyDialog(a)],
    ['Cek IP akun ini', () => ipDialog(a)],
    'sep',
    ['Keluar (hapus login)', () => confirmBox(`Keluar dari ${a.name}?`, 'Login, cookie, dan data situs akun ini dihapus. Akunnya tetap ada di daftar dan bisa login lagi.', 'Keluar', () => ra.invoke('account:logout', a.id)), { danger: true }],
    ['Hapus akun', () => confirmBox(`Hapus ${a.name}?`, 'Akun dan data loginnya dihapus dari aplikasi ini.', 'Hapus', () => ra.invoke('account:remove', a.id)), { danger: true }],
  ];
  menu(anchor, items);
}

function presetSelect(currentUrl) {
  const sel = h('select', {});
  const cur = currentUrl ? siteKey(currentUrl) : null;
  let matched = false;
  for (const p of S.presets) {
    const on = cur === siteKey(p.url);
    matched = matched || on;
    sel.append(h('option', { value: p.url, text: p.label, selected: on }));
  }
  sel.append(h('option', { value: '', text: 'Situs lain (isi alamat)…', selected: !!currentUrl && !matched }));
  return sel;
}

function addAccountDialog(presetUrl, presetDesktop = true) {
  const sel = presetSelect(presetUrl || S.presets[0].url);
  const url = h('input', { placeholder: 'contoh: shopee.co.id', value: presetUrl && !S.presets.some((p) => siteKey(p.url) === siteKey(presetUrl)) ? presetUrl : '' });
  const urlField = field('Alamat situs', url);
  const autoName = (u) => {
    const k = siteKey(u);
    const p = S.presets.find((x) => siteKey(x.url) === k);
    const base = p ? p.label : k;
    const n = S.accounts.filter((a) => a.key === k).length + 1;
    return `${base} ${n}`;
  };
  const name = h('input', { value: autoName(presetUrl || S.presets[0].url) });
  let lastAuto = name.value;
  const mobile = h('input', { type: 'checkbox', checked: !presetDesktop });
  const err = h('div', { class: 'err-text' });
  const sync = () => {
    urlField.classList.toggle('hidden', !!sel.value);
    const u = sel.value || url.value;
    if (name.value === lastAuto && u) { name.value = lastAuto = autoName(u.includes('://') ? u : 'https://' + u); }
  };
  sel.onchange = sync; url.oninput = sync;
  sync();
  modal('Tambah akun', h('div', {}, field('Situs', sel), urlField, field('Nama akun', name),
    h('label', { class: 'check' }, mobile, 'Tampilan HP (mobile)'), err,
    h('p', { class: 'note', text: 'Tiap akun punya login sendiri. Setelah ditambah, halaman situs terbuka dan kamu bisa login seperti biasa.' })), [
    { label: 'Batal' },
    { label: 'Tambah & buka', kind: 'primary', onclick: async () => {
      const r = await ra.invoke('account:add', { name: name.value, url: sel.value || url.value, desktop: !mobile.checked });
      if (r.error) { err.textContent = r.error; return false; }
      openAccount({ id: r.id, name: name.value });
    } },
  ]);
}

function renameDialog(a) {
  const name = h('input', { value: a.name });
  modal('Ganti nama', field('Nama akun', name), [{ label: 'Batal' },
    { label: 'Simpan', kind: 'primary', onclick: () => { if (name.value.trim()) ra.invoke('account:update', { id: a.id, name: name.value }); } }]);
  setTimeout(() => name.select(), 40);
}

function siteDialog(a) {
  const sel = presetSelect(a.url);
  const url = h('input', { value: a.url });
  const urlField = field('Alamat situs', url);
  const err = h('div', { class: 'err-text' });
  const sync = () => urlField.classList.toggle('hidden', !!sel.value);
  sel.onchange = sync; sync();
  modal('Ganti situs', h('div', {}, field('Situs', sel), urlField, err), [{ label: 'Batal' },
    { label: 'Simpan', kind: 'primary', onclick: async () => {
      const r = await ra.invoke('account:update', { id: a.id, url: sel.value || url.value });
      if (r.error) { err.textContent = r.error; return false; }
    } }]);
}

function colorDialog(a) {
  let close;
  const pal = h('div', { class: 'palette' }, PALETTE.map((c) => h('button', {
    class: 'swatch' + (((c >>> 0) & 0xFFFFFF) === ((a.color >>> 0) & 0xFFFFFF) ? ' on' : ''), style: `background:${hex(c)}`,
    'aria-label': 'Warna ' + hex(c), onclick: () => { ra.invoke('account:update', { id: a.id, color: c }); close(); },
  })));
  close = modal('Ganti warna', pal, [{ label: 'Batal' }]);
}

// ------------------------------------------------------------ Premium

function showPremium(message) {
  const l = S.license, cfg = S.config;
  let lifetime = false;
  const body = h('div', {});
  let close;
  const draw = () => {
    const keep = body.querySelector('textarea');
    if (keep) licenseDraft = keep.value;
    body.textContent = '';
    const lifeActive = l.plan === 'LIFETIME';
    const [title, sub] = lifeActive ? ['Premium Lifetime aktif', 'Terima kasih! Semua akun terbuka selamanya di komputer ini.']
      : l.tampered ? ['Perpanjang Premium', 'Jam/tanggal komputer mundur dari sebelumnya. Perbaiki pengaturan tanggal otomatis, lalu buka ulang aplikasi.']
        : l.expired ? ['Perpanjang Premium', `Premium habis sejak ${l.expiryText}. Sekarang kembali ke versi gratis (${cfg.freeLimit} akun pertama). Akun lain tetap tersimpan.`]
          : l.plan === 'MONTHLY' ? ['Premium Bulanan aktif', `Berlaku sampai ${l.expiryText}. Perpanjang atau upgrade ke Lifetime kapan saja.`]
            : ['Upgrade ke Premium', message || `Versi gratis: ${cfg.freeLimit} akun. Premium: akun tanpa batas.`];
    body.append(h('h3', { text: title, style: 'padding:0; margin:6px 0 4px' }), h('p', { text: sub, style: 'color:var(--muted); margin:0 0 10px; line-height:1.45' }));
    const device = h('div', { class: 'copybox' }, h('div', {}, h('div', { class: 'cb-cap', text: 'Kode perangkat' }), h('div', { class: 'cb-main', text: l.device })),
      h('button', { class: 'ghost', text: 'Salin', onclick: () => copy(l.device) }));
    if (lifeActive) { body.append(device); return; }
    const plan = (on, name, price, period, tag, fn) => h('button', { class: 'plan' + (on ? ' on' : ''), onclick: fn },
      h('div', { class: 'pn' }, name, tag ? h('span', { class: 'tag', text: tag }) : null), h('div', { class: 'pp', text: price }), h('div', { class: 'pd', text: period }));
    body.append(h('div', { class: 'plans' },
      plan(!lifetime, 'Bulanan', cfg.priceMonthly, 'per 30 hari', null, () => { lifetime = false; draw(); }),
      plan(lifetime, 'Lifetime', cfg.priceLifetime, 'sekali bayar', 'HEMAT', () => { lifetime = true; draw(); })));
    const price = lifetime ? cfg.priceLifetime : cfg.priceMonthly;
    const planName = lifetime ? 'Lifetime' : 'Bulanan';
    body.append(h('div', { class: 'step', text: `1. Kirim ${price} ke:` }),
      h('div', { class: 'copybox' }, h('div', {}, h('div', { class: 'cb-cap', text: 'a.n. ' + cfg.payHolder }), h('div', { class: 'cb-main', text: `${cfg.payBank}  ${cfg.payAccount}` })),
        h('button', { class: 'ghost', text: 'Salin', onclick: () => copy(cfg.payAccount) })),
      h('div', { class: 'step', text: '2. Kirim bukti transfer & kode perangkat ke admin' }), device);
    const msg = `Halo admin Ruang Akun, saya sudah transfer ${price} untuk paket ${planName} (Windows).\nKode perangkat: ${l.device}`;
    body.append(h('button', { class: 'primary full', text: 'Kirim lewat WhatsApp', onclick: () => ra.invoke('external', `https://wa.me/${cfg.adminWhatsapp}?text=${encodeURIComponent(msg)}`) }));
    const input = h('textarea', { class: 'license-in', placeholder: 'Tempel kode lisensi (RA1-…)', value: licenseDraft, spellcheck: false });
    const err = h('div', { class: 'err-text' });
    body.append(h('div', { class: 'step', text: '3. Masukkan kode lisensi dari admin' }), input, err,
      h('button', { class: 'primary full', text: 'Aktifkan Premium', onclick: async () => {
        licenseDraft = input.value;
        const r = await ra.invoke('license:activate', input.value);
        if (r.error) { err.textContent = r.error; return; }
        licenseDraft = '';
        close();
        toast('Premium aktif. Terima kasih!');
      } }),
      h('p', { class: 'note', text: DISCLAIMER, style: 'text-align:center' }));
  };
  draw();
  close = modal('', body, [{ label: 'Tutup' }], { wide: true });
}

// ------------------------------------------------------------ proxy & jaringan

function proxyFields(cfg) {
  const type = h('select', {}, h('option', { value: 'http', text: 'HTTP / HTTPS', selected: !cfg || cfg.type !== 'socks5' }),
    h('option', { value: 'socks5', text: 'SOCKS5 (tanpa login)', selected: !!cfg && cfg.type === 'socks5' }));
  const host = h('input', { placeholder: 'contoh: proxy.penyedia.com', value: cfg ? cfg.host : '' });
  const port = h('input', { placeholder: 'contoh: 8080', value: cfg ? String(cfg.port) : '', inputmode: 'numeric' });
  const user = h('input', { placeholder: 'kosongkan jika tanpa login', value: cfg ? cfg.user : '', autocomplete: 'off' });
  const pass = h('input', { type: 'password', value: cfg ? cfg.pass : '', autocomplete: 'off' });
  const show = h('input', { type: 'checkbox', onchange: () => { pass.type = show.checked ? 'text' : 'password'; } });
  const err = h('div', { class: 'err-text' });
  const paste = h('button', { class: 'pill', text: 'Tempel dari clipboard', onclick: async () => {
    const c = await ra.invoke('proxy:parse', await navigator.clipboard.readText().catch(() => ''));
    if (!c) { err.textContent = 'Format tidak dikenali. Contoh: host:port:user:pass atau user:pass@host:port'; return; }
    type.value = c.type; host.value = c.host; port.value = c.port; user.value = c.user; pass.value = c.pass; err.textContent = '';
  } });
  const el = h('div', {}, paste, field('Jenis', type), field('Host proxy', host), field('Port', port), field('Username', user), field('Password', pass),
    h('label', { class: 'check' }, show, 'Tampilkan password'), err);
  const read = () => {
    const ho = host.value.trim().replace(/^https?:\/\//i, '').replace(/\/+$/, '');
    const po = Number(port.value.trim());
    if (!ho || /\s/.test(ho)) { err.textContent = 'Isi host proxy.'; return null; }
    if (!(Number.isInteger(po) && po >= 1 && po <= 65535)) { err.textContent = 'Port harus angka 1–65535.'; return null; }
    return { type: type.value, host: ho, port: po, user: user.value.trim(), pass: pass.value };
  };
  return { el, read };
}

function proxyDialog() {
  const cur = S.proxy.config;
  const f = proxyFields(cur);
  const enable = h('input', { type: 'checkbox', checked: S.proxy.enabled || !cur });
  const btns = [{ label: 'Batal' }, { label: 'Simpan', kind: 'primary', onclick: async () => {
    const c = f.read();
    if (!c) return false;
    await ra.invoke('proxy:save', { config: c, enabled: enable.checked });
    toast(enable.checked ? 'Proxy aktif. Akun yang terbuka dimuat ulang.' : 'Proxy disimpan (mati).');
  } }];
  if (cur) btns.unshift({ label: 'Hapus', kind: 'danger', left: true, onclick: () => ra.invoke('proxy:save', { config: null, enabled: false }) });
  modal('Pengaturan Proxy', h('div', {}, f.el, h('label', { class: 'check' }, enable, 'Aktifkan proxy'),
    h('p', { class: 'note', text: 'Berlaku untuk semua akun, kecuali akun yang diberi proxy khusus. Jika proxy mati atau salah, halaman gagal dimuat dan tidak diam-diam memakai IP asli. Bot API di Ruang Chat tidak lewat proxy.' })), btns);
}

function accountProxyDialog(a) {
  const modeSel = h('select', {},
    h('option', { value: 'global', text: 'Ikuti proxy aplikasi', selected: !a.proxyMode || a.proxyMode === 'global' }),
    h('option', { value: 'custom', text: 'Proxy khusus akun ini', selected: a.proxyMode === 'custom' }),
    h('option', { value: 'none', text: 'Tanpa proxy', selected: a.proxyMode === 'none' }));
  const f = proxyFields(a.proxyCustom);
  const sync = () => f.el.classList.toggle('hidden', modeSel.value !== 'custom');
  modeSel.onchange = sync; sync();
  modal('Proxy: ' + a.name, h('div', {}, field('Pengaturan', modeSel), f.el,
    h('p', { class: 'note', text: 'Di Windows tiap akun bisa punya proxy sendiri, misalnya satu IP per akun.' })), [
    { label: 'Batal' },
    { label: 'Simpan', kind: 'primary', onclick: async () => {
      let custom = null;
      if (modeSel.value === 'custom') { custom = f.read(); if (!custom) return false; }
      await ra.invoke('account:update', { id: a.id, proxyMode: modeSel.value, proxyCustom: custom });
      toast('Proxy akun disimpan.');
    } },
  ]);
}

function ipDialog(a) {
  const out = h('div', { class: 'ipbox', text: 'Mengecek…' });
  modal('Cek IP: ' + a.name, out, [{ label: 'Tutup', kind: 'primary' }]);
  ra.invoke('net:checkIp', a.id).then((t) => { out.textContent = t; });
}

async function vpnDialog() {
  const net = await ra.invoke('net:status');
  const vpnOn = net.vpn.length > 0;
  const pc = S.proxy.config;
  const out = h('div', { class: 'ipbox', text: 'Klik "Cek IP sekarang" untuk melihat IP dan lokasi yang terlihat oleh situs.' });
  const btn = h('button', { class: 'primary full', text: 'Cek IP sekarang', onclick: async () => {
    btn.disabled = true; out.textContent = 'Mengecek…';
    out.textContent = await ra.invoke('net:checkIp', null);
    btn.disabled = false;
  } });
  modal('VPN & cek IP', h('div', {},
    h('div', { class: 'stat' }, h('span', { text: 'VPN di komputer' }), h('b', { class: vpnOn ? 'good' : '', text: vpnOn ? 'Terdeteksi: ' + net.vpn.join(', ') : 'Tidak terdeteksi' })),
    h('div', { class: 'stat' }, h('span', { text: 'Proxy aplikasi' }), h('b', { class: S.proxy.enabled ? 'good' : '', text: S.proxy.enabled && pc ? `${pc.host}:${pc.port}` : 'Mati' })),
    h('div', { class: 'step', text: 'IP yang terlihat oleh situs' }), out, btn,
    h('button', { class: 'ghost full', text: 'Buka pengaturan VPN Windows', onclick: () => ra.invoke('external', 'ms-settings:network-vpn') }),
    h('p', { class: 'note', text: 'Aplikasi VPN (mis. Ninja VPN) dinyalakan dari aplikasinya sendiri dan berlaku untuk seluruh komputer. Deteksi VPN berdasarkan nama adaptor jaringan, jadi bisa saja tidak terdeteksi walaupun aktif: pakai Cek IP untuk memastikan.' })),
  [{ label: 'Tutup' }]);
}

// ------------------------------------------------------------ Ruang Chat

function chatMembersText() {
  if (!C || !C.members.length) return 'Belum ada peserta';
  return `${C.members.length} peserta · ${MODES[C.mode][0]}`;
}

function chatMain() {
  const main = h('div', { class: 'main' });
  if (!C) { ra.invoke('chat:snapshot').then((s) => { C = s; render(); }); return main; }
  main.append(h('div', { class: 'bar' },
    h('div', { class: 'who' }, h('div', { class: 'chat-logo' }, icon('chat')),
      h('div', {}, h('div', { class: 'who-t', text: 'Ruang Chat' }), h('div', { class: 'who-s', text: chatMembersText() }))),
    iconBtn('group', 'Atur peserta', () => membersDialog()),
    iconBtn('more', 'Menu Ruang Chat', (e) => chatMenu(e.currentTarget))));

  const chips = h('div', { class: 'chips' });
  for (const m of C.members) {
    chips.append(h('button', { class: 'chip', title: 'Klik untuk @sebut, klik kanan untuk pilihan',
      onclick: () => mention(m), oncontextmenu: (e) => { e.preventDefault(); memberMenu(e.currentTarget, m); } },
    avatar(m.name, m.color, 24), h('b', { text: m.name }), h('small', { text: m.web ? 'WEB' : 'API' })));
  }
  chips.append(h('button', { class: 'chip add', text: '+ Peserta', onclick: () => membersDialog() }));
  main.append(chips);

  const list = h('div', { class: 'msgs', id: 'msgs' });
  const col = h('div', { class: 'msgs-col' });
  if (!C.messages.length) {
    col.append(h('div', { class: 'empty' }, h('div', { class: 'big', text: '💬' }), h('h2', { text: 'Obrolan bareng akun AI' }),
      h('p', { text: 'Pilih peserta: akun AI yang sudah login (WEB) atau bot API. Kirim satu pesan, semua peserta menjawab dan bisa saling menanggapi.' }),
      !C.members.length ? h('button', { class: 'primary', style: 'margin-top:18px', text: 'Pilih peserta', onclick: () => membersDialog() }) : null));
  }
  for (const m of C.messages) col.append(messageRow(m));
  list.append(col);
  main.append(list);

  const replies = C.messages.filter((m) => m.author !== 'user' && m.state === 'DONE').length;
  if (!C.running && replies > 0 && C.members.length >= 2) {
    main.append(h('div', { class: 'continue-wrap' }, h('button', { class: 'pill', text: '↻ Lanjutkan diskusi', onclick: () => ra.invoke('chat:continue') })));
  }

  const input = h('textarea', { id: 'chat-input', rows: 1, placeholder: 'Tulis pesan… (@nama untuk peserta tertentu, Shift+Enter baris baru)', value: chatDraft });
  const grow = () => { input.style.height = 'auto'; input.style.height = Math.min(160, input.scrollHeight) + 'px'; };
  input.addEventListener('input', () => { chatDraft = input.value; grow(); });
  input.addEventListener('keydown', (e) => { if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) { e.preventDefault(); sendChat(); } });
  main.append(h('div', { class: 'composer' }, h('div', { class: 'composer-in' }, input,
    h('button', { class: 'send', title: C.running ? 'Hentikan' : 'Kirim', 'aria-label': C.running ? 'Hentikan' : 'Kirim',
      onclick: () => (C.running ? ra.invoke('chat:stop') : sendChat()) }, icon(C.running ? 'stop' : 'send')))));
  requestAnimationFrame(() => { list.scrollTop = list.scrollHeight; grow(); });
  return main;
}

let chatDraft = '';

async function sendChat() {
  const text = chatDraft.trim();
  if (!text) return;
  if (!C.members.length) { membersDialog(); return; }
  chatDraft = '';
  const r = await ra.invoke('chat:send', text);
  if (r && r.error) { toast(r.error); chatDraft = text; }
  const el = document.getElementById('chat-input');
  if (el) { el.value = chatDraft; el.focus(); }
}

function messageRow(m) {
  if (m.author === 'user') return h('div', { class: 'row me' }, h('div', { class: 'bubble', text: m.text }));
  const member = C.members.find((x) => x.key === m.author);
  const pending = m.state === 'PENDING';
  const text = pending ? (m.text || 'sedang menulis…') : m.state === 'CANCELLED' ? (m.text || '(dibatalkan)') : m.text;
  const cls = 'bubble' + (m.state === 'ERROR' ? ' err' : '') + ((pending && !m.text) || m.state === 'CANCELLED' ? ' dim' : '');
  const acts = h('div', { class: 'acts' });
  if (m.state === 'DONE') acts.append(h('button', { text: 'Salin', onclick: () => copy(m.text) }));
  if (member && member.web) acts.append(h('button', { text: 'Lihat', onclick: () => ra.invoke('account:openFromChat', member.accountId) }));
  if (member && !C.running && (m.state === 'ERROR' || m.state === 'CANCELLED')) acts.append(h('button', { text: 'Ulangi', onclick: () => ra.invoke('chat:retry', member.key) }));
  const name = h('div', { class: 'mname', text: m.name });
  name.style.color = hex(m.color);
  return h('div', { class: 'row' }, avatar(m.name, m.color, 30),
    h('div', { class: 'mcol' }, name, h('div', { class: cls, 'data-id': String(m.id), text }), acts.childElementCount ? acts : null));
}

function mention(m) {
  const el = document.getElementById('chat-input');
  const tag = '@' + m.name;
  if (!chatDraft.includes(tag)) chatDraft = tag + ' ' + chatDraft;
  if (el) { el.value = chatDraft; el.focus(); el.setSelectionRange(el.value.length, el.value.length); }
}

function memberMenu(anchor, m) {
  const items = [];
  if (m.web) items.push(['Buka halaman akun', () => ra.invoke('account:openFromChat', m.accountId)]);
  else items.push(['Ubah bot API', () => botDialog(C.bots.find((b) => 'bot:' + b.id === m.key))]);
  items.push(['Keluarkan dari Ruang Chat', () => ra.invoke('chat:removeMember', m.key), { danger: true }]);
  menu(anchor, items);
}

function chatMenu(anchor) {
  menu(anchor, [
    ['Mode: ' + MODES[C.mode][0], () => modeDialog()],
    ['Atur peserta', () => membersDialog()],
    ['+ Bot API', () => botDialog(null)],
    ['Kirim ulang konteks ke semua peserta', async () => { await ra.invoke('chat:resetContext'); toast('Giliran berikutnya akan menyertakan pesan-pesan terakhir.'); }],
    'sep',
    ['Hapus percakapan', () => confirmBox('Hapus percakapan', 'Riwayat di Ruang Chat dihapus. Percakapan di situs masing-masing akun tetap ada.', 'Hapus', () => ra.invoke('chat:clear')), { danger: true }],
    ['Cara kerja', () => modal('Cara kerja', h('div', { class: 'help', text: HELP }), [{ label: 'Tutup', kind: 'primary' }], { wide: true })],
  ]);
}

const HELP = 'Peserta WEB adalah akun AI yang sudah login di aplikasi ini. Ruang Chat mengetik pesan ke halaman chat akun itu di latar, menunggu jawabannya, lalu menampilkannya di sini. Tiap peserta juga diberi tahu apa yang dikatakan peserta lain.\n\n' +
  'Peserta API memakai API key milikmu sendiri (OpenAI, OpenRouter, Groq, Gemini, DeepSeek, atau layanan lain yang kompatibel OpenAI).\n\n' +
  'Mode:\n• Bergiliran: menjawab satu per satu, yang belakangan melihat jawaban sebelumnya.\n• Serentak: semua menjawab sekaligus tanpa melihat jawaban lain.\n• Tinjau: peserta pertama menjawab, sisanya mengoreksi.\n\n' +
  'Tulis @nama untuk bertanya ke peserta tertentu. Klik "Lanjutkan diskusi" agar mereka saling menanggapi lagi.\n\n' +
  'Peserta WEB masih eksperimental: bergantung pada tampilan situs. Jika situs berubah, pesan bisa gagal terkirim atau jawabannya tidak terbaca. Klik "Lihat" untuk membuka halamannya. Maksimal 4 akun WEB sekaligus.';

function modeDialog() {
  let close;
  const list = h('div', { class: 'opt-list' }, Object.entries(MODES).map(([k, [label, desc]]) =>
    h('label', {}, h('input', { type: 'radio', name: 'mode', checked: C.mode === k, onchange: () => { ra.invoke('chat:mode', k); close(); } }),
      h('div', {}, h('b', { text: label }), h('small', { text: desc })))));
  close = modal('Mode obrolan', list, [{ label: 'Tutup' }]);
}

function membersDialog() {
  if (C.running) { toast('Tunggu giliran selesai atau klik stop dulu.'); return; }
  const accs = S.accounts.filter((a) => !a.locked).sort((x, y) => (x.category === 'AI' ? 0 : 1) - (y.category === 'AI' ? 0 : 1));
  const rows = [...accs.map((a) => ({ key: 'acc:' + a.id, label: a.name, sub: a.site + ' · WEB' })),
    ...C.bots.map((b) => ({ key: 'bot:' + b.id, label: b.name, sub: 'API · ' + b.model }))];
  const boxes = rows.map((r) => h('input', { type: 'checkbox', checked: C.memberKeys.includes(r.key), value: r.key }));
  const body = rows.length
    ? h('div', { class: 'opt-list' }, rows.map((r, i) => h('label', {}, boxes[i], h('div', {}, h('b', { text: r.label }), h('small', { text: r.sub })))))
    : h('p', { class: 'note', text: 'Belum ada akun yang bisa dipakai. Tambahkan akun AI (mis. ChatGPT, Gemini, Meta AI) di beranda, atau tambah bot API.' });
  modal('Atur peserta', body, [
    { label: '+ Bot API', left: true, onclick: () => botDialog(null) },
    { label: 'Batal' },
    { label: 'Simpan', kind: 'primary', onclick: async () => {
      const chosen = new Set(boxes.filter((b) => b.checked).map((b) => b.value));
      const order = [...C.memberKeys.filter((k) => chosen.has(k)), ...[...chosen].filter((k) => !C.memberKeys.includes(k))];
      const r = await ra.invoke('chat:members', order);
      if (r && r.error) toast(r.error);
    } },
  ]);
}

const PROVIDERS = [
  ['OpenAI', 'https://api.openai.com/v1', 'gpt-4o-mini'],
  ['OpenRouter', 'https://openrouter.ai/api/v1', 'openai/gpt-4o-mini'],
  ['Groq', 'https://api.groq.com/openai/v1', 'llama-3.3-70b-versatile'],
  ['Google Gemini', 'https://generativelanguage.googleapis.com/v1beta/openai', 'gemini-2.0-flash'],
  ['DeepSeek', 'https://api.deepseek.com', 'deepseek-chat'],
  ['Lainnya (isi sendiri)', '', 'nama model'],
];

function botDialog(bot) {
  const idx = bot ? Math.max(0, PROVIDERS.findIndex((p) => p[1] && p[1] === bot.baseUrl)) : 0;
  const provider = h('select', {}, PROVIDERS.map((p, i) => h('option', { value: String(i), text: p[0], selected: bot ? (PROVIDERS[idx][1] === bot.baseUrl ? i === idx : i === PROVIDERS.length - 1) : i === 0 })));
  const name = h('input', { value: bot ? bot.name : PROVIDERS[0][0] + ' bot', placeholder: 'contoh: Analis' });
  const url = h('input', { value: bot ? bot.baseUrl : PROVIDERS[0][1], placeholder: 'https://…/v1' });
  const key = h('input', { type: 'password', value: bot ? bot.apiKey : '', placeholder: 'sk-…', autocomplete: 'off' });
  const model = h('input', { value: bot ? bot.model : '', placeholder: PROVIDERS[0][2] });
  const persona = h('textarea', { rows: 3, value: bot ? bot.persona : '', placeholder: 'contoh: Kamu kritis dan suka mencari celah argumen.' });
  const err = h('div', { class: 'err-text' });
  provider.onchange = () => {
    const p = PROVIDERS[Number(provider.value)];
    if (p[1]) url.value = p[1];
    model.placeholder = p[2];
    if (!name.value.trim() || PROVIDERS.some((x) => x[0] + ' bot' === name.value)) name.value = p[1] ? p[0] + ' bot' : '';
  };
  const btns = [{ label: 'Batal' }, { label: 'Simpan', kind: 'primary', onclick: async () => {
    const r = await ra.invoke('chat:saveBot', { id: bot && bot.id, name: name.value, baseUrl: url.value, apiKey: key.value, model: model.value, persona: persona.value });
    if (r.error) { err.textContent = r.error; return false; }
  } }];
  if (bot) btns.unshift({ label: 'Hapus', kind: 'danger', left: true, onclick: () => ra.invoke('chat:removeBot', bot.id) });
  modal(bot ? 'Ubah bot API' : 'Tambah bot API', h('div', {}, field('Penyedia', provider), field('Nama di Ruang Chat', name),
    field('Base URL (kompatibel OpenAI)', url), field('API key', key), field('Model', model), field('Peran/kepribadian (opsional)', persona), err,
    h('p', { class: 'note', text: 'API key disimpan di komputer ini saja dan hanya dikirim ke alamat di atas. Biaya pemakaian ditagih penyedia API.' })), btns);
}

// ------------------------------------------------------------ event dari proses utama

ra.on('state', (s) => { S = s; render(); });
ra.on('page', (p) => {
  pages[p.id] = p;
  if (S && S.mode === 'browser' && S.currentId === p.id) render();
});
ra.on('chat', (c) => {
  C = c;
  if (S && S.mode === 'chat') {
    const input = document.getElementById('chat-input');
    const focused = document.activeElement === input;
    render();
    if (focused) document.getElementById('chat-input')?.focus();
  }
});
ra.on('chat:patch', (p) => {
  if (!C) return;
  const m = C.messages.find((x) => x.id === p.id);
  if (m) m.text = p.text;
  const el = document.querySelector(`.bubble[data-id="${p.id}"]`);
  if (el) {
    el.textContent = p.text;
    el.classList.remove('dim');
    const list = document.getElementById('msgs');
    if (list) list.scrollTop = list.scrollHeight;
  }
});
ra.on('toast', toast);

ra.invoke('state').then((s) => { S = s; render(); });
ra.invoke('chat:snapshot').then((c) => { C = c; if (S && S.mode === 'chat') render(); });
