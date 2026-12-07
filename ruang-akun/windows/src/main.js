'use strict';
const { app, BrowserWindow, WebContentsView, ipcMain, session, shell, clipboard, Menu, nativeImage } = require('electron');
const path = require('path');
const fs = require('fs');
const os = require('os');
const crypto = require('crypto');
const { execFileSync } = require('child_process');

const sites = require('./sites');
const proxyUtil = require('./proxy');
const licenseLib = require('./license');
const { ChatRoom } = require('./chat/room');
const config = require('../config.json');

const RAIL = 72; // lebar bilah akun di kiri (harus sama dengan ui.css)
const BAR = 56; // tinggi bilah atas
const MAX_ALIVE = 8;
const PALETTE = [0xFF0D9488, 0xFF0284C7, 0xFF7C3AED, 0xFFDB2777, 0xFFD97706, 0xFF16A34A, 0xFFEA580C, 0xFFE11D48];

if (process.platform === 'win32') app.setAppUserModelId('id.ruangakun.multi');
if (!app.requestSingleInstanceLock()) { app.quit(); process.exit(0); }

// ---------------------------------------------------------------- penyimpanan

function jsonStore(name, defaults) {
  const file = path.join(app.getPath('userData'), name);
  let data = defaults;
  try { data = Object.assign({}, defaults, JSON.parse(fs.readFileSync(file, 'utf8'))); } catch { /* baru */ }
  return {
    data,
    save(next) {
      if (next) this.data = next;
      const tmp = file + '.tmp';
      fs.writeFileSync(tmp, JSON.stringify(this.data));
      fs.renameSync(tmp, file);
    },
  };
}

let accountsStore, settingsStore, licenseStore, chatStore, license, chat;
const accounts = () => accountsStore.data.list;
const findAccount = (id) => accounts().find((a) => a.id === id) || null;
const profileName = (a) => `akun-${a.id}-${a.gen || 0}`;

function saveAccounts() { accountsStore.save(); }
let saveTimer = null;
function saveAccountsSoon() { clearTimeout(saveTimer); saveTimer = setTimeout(saveAccounts, 1500); }

// ---------------------------------------------------------------- lisensi

/** Id mesin yang stabil: MachineGuid di Windows, machine-id di Linux, cadangan acak tersimpan. */
function machineId() {
  try {
    if (process.platform === 'win32') {
      const out = execFileSync('reg', ['query', 'HKLM\\SOFTWARE\\Microsoft\\Cryptography', '/v', 'MachineGuid'],
        { encoding: 'utf8', windowsHide: true });
      const m = out.match(/MachineGuid\s+REG_SZ\s+([\w-]+)/i);
      if (m) return m[1].toLowerCase();
    } else if (process.platform === 'linux') {
      const id = fs.readFileSync('/etc/machine-id', 'utf8').trim();
      if (id) return id;
    }
  } catch { /* cadangan di bawah */ }
  if (!licenseStore.data.fallbackId) {
    licenseStore.data.fallbackId = crypto.randomUUID();
    licenseStore.save();
  }
  return licenseStore.data.fallbackId;
}

let status = { plan: 'FREE', unlimited: false };
const isLocked = (acc) => !status.unlimited && accounts().indexOf(acc) >= config.freeLimit;

function refreshLicense() {
  status = license.status();
  for (const acc of accounts()) if (isLocked(acc)) destroyView(acc.id);
  if (currentId && (!findAccount(currentId) || isLocked(findAccount(currentId)))) show('home');
  pushState();
}

// ---------------------------------------------------------------- jendela & tampilan akun

let win = null;
const views = new Map(); // id akun -> WebContentsView
let currentId = null;
let mode = 'home'; // home | browser | chat
let overlay = false;
let pinned = new Set();
let returnToChat = false;

const chromeMajor = process.versions.chrome.split('.')[0];
const DESKTOP_UA = `Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/${chromeMajor}.0.0.0 Safari/537.36`;
const MOBILE_UA = `Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/${chromeMajor}.0.0.0 Mobile Safari/537.36`;

function send(channel, payload) {
  if (win && !win.isDestroyed()) win.webContents.send(channel, payload);
}

function layout() {
  if (!win) return;
  const { width, height } = win.getContentBounds();
  const b = { x: RAIL, y: BAR, width: Math.max(0, width - RAIL), height: Math.max(0, height - BAR) };
  for (const [id, v] of views) {
    v.setBounds(b);
    v.setVisible(mode === 'browser' && id === currentId && !overlay);
  }
}

function createWindow() {
  const iconPath = path.join(__dirname, '..', 'assets', 'icon.png');
  win = new BrowserWindow({
    width: 1240, height: 820, minWidth: 880, minHeight: 600,
    title: 'Ruang Akun',
    backgroundColor: '#F4F6FA',
    icon: fs.existsSync(iconPath) ? nativeImage.createFromPath(iconPath) : undefined,
    autoHideMenuBar: true,
    webPreferences: { preload: path.join(__dirname, 'preload.js'), contextIsolation: true, sandbox: true, spellcheck: false },
  });
  win.removeMenu();
  win.loadFile(path.join(__dirname, 'ui', 'index.html'));
  win.on('resize', layout);
  win.webContents.setWindowOpenHandler(({ url }) => { openExternal(url); return { action: 'deny' }; });
  win.webContents.on('will-navigate', (e) => e.preventDefault());
  win.on('closed', () => { win = null; });
}

/** Proxy yang berlaku untuk akun: khusus akun, tanpa proxy, atau proxy aplikasi. */
function proxyFor(acc) {
  if (acc && acc.proxyMode === 'none') return null;
  if (acc && acc.proxyMode === 'custom' && acc.proxyCustom) return acc.proxyCustom;
  const p = settingsStore.data.proxy;
  return p.enabled && p.config ? p.config : null;
}

const sessionProxy = new WeakMap(); // session -> config yang dipasang (untuk login proxy)
const proxyTries = new WeakMap(); // webContents -> jumlah percobaan login proxy
const preparedSessions = new WeakSet();

async function applyProxy(ses, cfg) {
  sessionProxy.set(ses, cfg);
  if (cfg) await ses.setProxy({ mode: 'fixed_servers', proxyRules: proxyUtil.rules(cfg) });
  else await ses.setProxy({ mode: 'direct' });
  await ses.closeAllConnections();
}

function prepareSession(ses) {
  if (preparedSessions.has(ses)) return;
  preparedSessions.add(ses);
  const allowed = new Set(['notifications', 'fullscreen', 'clipboard-sanitized-write', 'media', 'pointerLock']);
  ses.setPermissionRequestHandler((_wc, perm, cb) => cb(allowed.has(perm)));
  ses.setPermissionCheckHandler((_wc, perm) => allowed.has(perm));
}

function pageInfo(id) {
  const v = views.get(id);
  if (!v) return { id, alive: false };
  const wc = v.webContents;
  return {
    id, alive: true, title: wc.getTitle(), url: wc.getURL(), loading: wc.isLoading(),
    canGoBack: wc.navigationHistory.canGoBack(), canGoForward: wc.navigationHistory.canGoForward(),
  };
}

function createView(acc) {
  // Batasi akun yang tetap terbuka di latar agar komputer tidak berat.
  while (views.size >= MAX_ALIVE) {
    const oldest = accounts().filter((a) => views.has(a.id) && a.id !== acc.id && !pinned.has(a.id))
      .sort((a, b) => (a.opened || 0) - (b.opened || 0))[0];
    if (!oldest) break;
    destroyView(oldest.id);
  }
  const partition = 'persist:' + profileName(acc);
  const ses = session.fromPartition(partition);
  prepareSession(ses);
  const view = new WebContentsView({
    webPreferences: { partition, backgroundThrottling: false, sandbox: true, contextIsolation: true, spellcheck: false },
  });
  view.setBackgroundColor('#FFFFFF');
  const wc = view.webContents;
  wc.setUserAgent(acc.desktop === false ? MOBILE_UA : DESKTOP_UA);

  wc.setWindowOpenHandler(({ url }) => {
    if (!/^https?:/i.test(url)) { openExternal(url); return { action: 'deny' }; }
    // Jendela login (Google, Facebook, dsb.) memakai sesi akun yang sama.
    return {
      action: 'allow',
      overrideBrowserWindowOptions: {
        width: 520, height: 720, autoHideMenuBar: true, parent: win,
        webPreferences: { partition, sandbox: true, contextIsolation: true },
      },
    };
  });
  wc.on('did-create-window', (child) => { child.removeMenu(); child.webContents.setUserAgent(wc.getUserAgent()); });
  wc.on('will-navigate', (e, url) => {
    if (!/^(https?|about|blob|data):/i.test(url)) { e.preventDefault(); openExternal(url); }
  });
  const notify = () => send('page', pageInfo(acc.id));
  for (const ev of ['did-start-loading', 'did-stop-loading', 'page-title-updated', 'did-navigate-in-page']) wc.on(ev, notify);
  wc.on('did-navigate', (_e, url) => {
    const a = findAccount(acc.id);
    if (a && /^https?:/i.test(url)) { a.last = url; saveAccountsSoon(); }
    notify();
  });
  wc.on('render-process-gone', () => {
    destroyView(acc.id);
    send('toast', 'Halaman akun berhenti. Buka lagi akunnya.');
    pushState();
  });
  wc.on('context-menu', (_e, p) => contextMenu(wc, p));
  wc.on('before-input-event', (e, input) => {
    if (input.type !== 'keyDown') return;
    const ctrl = input.control || input.meta;
    const k = input.key;
    let handled = true;
    if (k === 'F5' || (ctrl && k.toLowerCase() === 'r')) wc.reload();
    else if (input.alt && k === 'ArrowLeft') wc.navigationHistory.goBack();
    else if (input.alt && k === 'ArrowRight') wc.navigationHistory.goForward();
    else if (ctrl && (k === '=' || k === '+')) wc.setZoomLevel(wc.getZoomLevel() + 0.5);
    else if (ctrl && k === '-') wc.setZoomLevel(wc.getZoomLevel() - 0.5);
    else if (ctrl && k === '0') wc.setZoomLevel(0);
    else handled = false;
    if (handled) e.preventDefault();
  });

  views.set(acc.id, view);
  win.contentView.addChildView(view);
  layout();
  // Halaman baru dimuat setelah proxy terpasang, jadi tidak pernah lewat IP asli.
  applyProxy(ses, proxyFor(acc)).catch(() => {}).finally(() => {
    if (views.get(acc.id) === view) wc.loadURL(acc.last || acc.url).catch(() => {});
  });
  return view;
}

function destroyView(id) {
  const v = views.get(id);
  if (!v) return;
  views.delete(id);
  if (win && !win.isDestroyed()) win.contentView.removeChildView(v);
  if (!v.webContents.isDestroyed()) v.webContents.close();
}

function contextMenu(wc, p) {
  const t = [];
  if (p.linkURL) {
    t.push({ label: 'Buka tautan di browser', click: () => openExternal(p.linkURL) });
    t.push({ label: 'Salin tautan', click: () => clipboard.writeText(p.linkURL) }, { type: 'separator' });
  }
  if (p.isEditable) {
    t.push({ label: 'Potong', role: 'cut', enabled: p.editFlags.canCut }, { label: 'Salin', role: 'copy', enabled: p.editFlags.canCopy },
      { label: 'Tempel', role: 'paste', enabled: p.editFlags.canPaste }, { label: 'Pilih semua', role: 'selectAll' });
  } else if (p.selectionText) {
    t.push({ label: 'Salin', role: 'copy' });
  }
  if (t.length) t.push({ type: 'separator' });
  t.push({ label: 'Kembali', enabled: wc.navigationHistory.canGoBack(), click: () => wc.navigationHistory.goBack() },
    { label: 'Maju', enabled: wc.navigationHistory.canGoForward(), click: () => wc.navigationHistory.goForward() },
    { label: 'Muat ulang', click: () => wc.reload() });
  Menu.buildFromTemplate(t).popup({ window: win });
}

function openExternal(url) {
  if (/^(https?:|mailto:|tel:|whatsapp:|ms-settings:)/i.test(String(url))) shell.openExternal(url).catch(() => {});
}

function show(next) {
  mode = next;
  if (next !== 'browser') currentId = null;
  if (next === 'home') returnToChat = false;
  layout();
  pushState();
}

function openAccount(id) {
  const acc = findAccount(id);
  if (!acc) return { error: 'Akun tidak ditemukan.' };
  if (isLocked(acc)) return { error: 'locked' };
  acc.opened = Date.now();
  saveAccountsSoon();
  if (!views.has(id)) createView(acc);
  currentId = id;
  mode = 'browser';
  layout();
  pushState();
  send('page', pageInfo(id));
  return {};
}

// ---------------------------------------------------------------- cek IP & VPN

/** IP yang terlihat oleh situs lewat sesi tertentu. Memakai halaman tersembunyi agar login proxy berlaku. */
function checkIp(partition, cfg) {
  return new Promise((resolve) => {
    const ses = session.fromPartition(partition);
    const w = new BrowserWindow({ show: false, webPreferences: { partition, sandbox: true } });
    let done = false;
    const finish = (text) => { if (done) return; done = true; clearTimeout(timer); if (!w.isDestroyed()) w.destroy(); resolve(text); };
    const timer = setTimeout(() => finish('Waktu habis. Periksa koneksi atau proxy.'), 20000);
    w.webContents.on('did-fail-load', (_e, code, desc) => finish('Gagal: ' + desc + ' (' + code + ')'));
    w.webContents.on('did-finish-load', async () => {
      try {
        const txt = await w.webContents.executeJavaScript('document.body.innerText');
        const o = JSON.parse(txt);
        finish(`IP: ${o.ip}\nLokasi: ${[o.city, o.region, o.country].filter(Boolean).join(', ')}\nJaringan: ${o.org || '-'}`);
      } catch { finish('Jawaban cek IP tidak terbaca.'); }
    });
    applyProxy(ses, cfg).finally(() => w.loadURL('https://ipinfo.io/json').catch(() => {}));
  });
}

/** Adaptor jaringan yang namanya seperti VPN (Windows tidak punya penanda VPN yang pasti). */
function vpnAdapters() {
  const re = /vpn|tap|tun|wireguard|wintun|nordlynx|proton|ninja|openvpn|ppp|wg\d|zerotier|tailscale/i;
  return Object.entries(os.networkInterfaces())
    .filter(([name, addrs]) => re.test(name) && (addrs || []).some((a) => !a.internal && a.family === 'IPv4'))
    .map(([name]) => name);
}

// ---------------------------------------------------------------- state untuk UI

function publicState() {
  const p = settingsStore.data.proxy;
  return {
    version: app.getVersion(),
    config: {
      freeLimit: config.freeLimit, priceMonthly: config.priceMonthly, priceLifetime: config.priceLifetime,
      payBank: config.payBank, payAccount: config.payAccount, payHolder: config.payHolder, adminWhatsapp: config.adminWhatsapp,
    },
    presets: sites.presets,
    accounts: accounts().map((a) => ({
      ...a, locked: isLocked(a), alive: views.has(a.id), site: sites.title(a.url), key: sites.key(a.url),
      category: sites.category(a.url),
    })),
    collapsed: accountsStore.data.collapsed,
    license: { ...status, expiryText: status.expiry ? licenseLib.formatDate(status.expiry) : null, device: license.device },
    proxy: { enabled: !!(p.enabled && p.config), config: p.config },
    mode, currentId, returnToChat,
  };
}

function pushState() { send('state', publicState()); }

// ---------------------------------------------------------------- IPC

function handle(channel, fn) {
  ipcMain.handle(channel, async (e, arg) => {
    if (!win || e.sender !== win.webContents) return null; // hanya UI aplikasi
    return fn(arg);
  });
}

function registerIpc() {
  handle('state', () => publicState());
  handle('page', (id) => pageInfo(id));
  handle('show', (m) => { if (m === 'home' || m === 'chat') show(m); });
  handle('overlay', (on) => { overlay = !!on; layout(); });
  handle('copy', (t) => clipboard.writeText(String(t)));
  handle('external', (u) => openExternal(u));

  handle('account:add', ({ name, url, desktop }) => {
    const u = sites.normalize(url);
    if (!u) return { error: 'Alamat situs tidak valid.' };
    const used = new Set(accounts().map((a) => a.color));
    const color = PALETTE.find((c) => !used.has(c)) || PALETTE[accounts().length % PALETTE.length];
    const id = Date.now().toString(36) + Math.floor(Math.random() * 1296).toString(36);
    const acc = { id, name: String(name || '').trim() || sites.title(u), color, url: u, desktop: desktop !== false, gen: 0, fav: false, opened: 0, proxyMode: 'global' };
    accounts().push(acc);
    saveAccounts();
    refreshLicense();
    return { id };
  });
  handle('account:update', async (patch) => {
    const acc = findAccount(patch.id);
    if (!acc) return { error: 'Akun tidak ditemukan.' };
    if ('name' in patch && String(patch.name).trim()) acc.name = String(patch.name).trim();
    if ('color' in patch) acc.color = patch.color;
    if ('fav' in patch) acc.fav = !!patch.fav;
    const v = views.get(acc.id);
    let newUrl = null;
    if ('url' in patch) {
      newUrl = sites.normalize(patch.url);
      if (!newUrl) return { error: 'Alamat situs tidak valid.' };
      acc.url = newUrl; acc.last = '';
    }
    let reload = false;
    if ('desktop' in patch) {
      acc.desktop = !!patch.desktop;
      if (v) v.webContents.setUserAgent(acc.desktop ? DESKTOP_UA : MOBILE_UA);
      reload = true;
    }
    if ('proxyMode' in patch) {
      acc.proxyMode = patch.proxyMode;
      acc.proxyCustom = patch.proxyMode === 'custom' ? patch.proxyCustom : null;
      // Proxy dipasang dulu, baru halaman dimuat: tidak ada permintaan yang lewat IP asli.
      if (v) await applyProxy(v.webContents.session, proxyFor(acc)).catch(() => {});
      reload = true;
    }
    if (v && newUrl) v.webContents.loadURL(newUrl).catch(() => {});
    else if (v && reload) v.webContents.reload();
    saveAccounts();
    pushState();
    return {};
  });
  handle('account:logout', async (id) => {
    const acc = findAccount(id);
    if (!acc) return {};
    const old = 'persist:' + profileName(acc);
    destroyView(id);
    await session.fromPartition(old).clearStorageData().catch(() => {});
    await session.fromPartition(old).clearCache().catch(() => {});
    accountsStore.data.pendingDeletes.push(profileName(acc));
    acc.gen = (acc.gen || 0) + 1;
    acc.last = '';
    saveAccounts();
    if (currentId === id) openAccount(id); else pushState();
    return {};
  });
  handle('account:remove', async (id) => {
    const acc = findAccount(id);
    if (!acc) return {};
    destroyView(id);
    await session.fromPartition('persist:' + profileName(acc)).clearStorageData().catch(() => {});
    accountsStore.data.pendingDeletes.push(profileName(acc));
    accountsStore.data.list = accounts().filter((a) => a.id !== id);
    saveAccounts();
    chat.removeMember('acc:' + id);
    if (currentId === id) show('home');
    refreshLicense();
    return {};
  });
  handle('account:open', (id) => openAccount(id));
  handle('account:openFromChat', (id) => { const r = openAccount(id); if (!r.error) { returnToChat = true; pushState(); } return r; });
  handle('collapse', (key) => {
    const c = new Set(accountsStore.data.collapsed);
    if (c.has(key)) c.delete(key); else c.add(key);
    accountsStore.data.collapsed = [...c];
    saveAccounts();
    pushState();
  });
  handle('nav', (action) => {
    const v = views.get(currentId);
    if (!v) return;
    const wc = v.webContents;
    const acc = findAccount(currentId);
    if (action === 'back') wc.navigationHistory.goBack();
    else if (action === 'forward') wc.navigationHistory.goForward();
    else if (action === 'reload') wc.reload();
    else if (action === 'home' && acc) wc.loadURL(acc.url).catch(() => {});
    else if (action === 'browser') openExternal(wc.getURL());
  });

  handle('license:activate', (code) => {
    const err = license.activate(code);
    if (!err) refreshLicense();
    return { error: err };
  });

  handle('proxy:save', async ({ config: cfg, enabled }) => {
    settingsStore.data.proxy = { config: cfg || null, enabled: !!(enabled && cfg) };
    settingsStore.save();
    await reapplyProxies();
    pushState();
    return {};
  });
  handle('proxy:toggle', async () => {
    const p = settingsStore.data.proxy;
    if (!p.config) return {};
    p.enabled = !p.enabled;
    settingsStore.save();
    await reapplyProxies();
    pushState();
    return { enabled: p.enabled };
  });
  handle('proxy:parse', (raw) => proxyUtil.parse(raw));
  handle('net:status', () => ({ vpn: vpnAdapters() }));
  handle('net:checkIp', (accountId) => {
    const acc = accountId ? findAccount(accountId) : null;
    return acc ? checkIp('persist:' + profileName(acc), proxyFor(acc)) : checkIp('persist:ra-cek-ip', proxyFor(null));
  });

  handle('chat:snapshot', () => chat.snapshot());
  handle('chat:send', (t) => ({ error: chat.send(t) }));
  handle('chat:stop', () => chat.stop());
  handle('chat:continue', () => chat.continueDiscussion());
  handle('chat:retry', (key) => chat.retry(key));
  handle('chat:members', (keys) => ({ error: chat.setMembers(keys) }));
  handle('chat:removeMember', (key) => chat.removeMember(key));
  handle('chat:mode', (m) => chat.setMode(m));
  handle('chat:saveBot', (b) => ({ error: chat.saveBot(b) }));
  handle('chat:removeBot', (id) => chat.removeBot(id));
  handle('chat:clear', () => chat.clear());
  handle('chat:resetContext', () => chat.resetContext());
}

async function reapplyProxies() {
  for (const [id, v] of views) {
    const acc = findAccount(id);
    await applyProxy(v.webContents.session, proxyFor(acc)).catch(() => {});
    v.webContents.reload();
  }
}

// Login proxy (username/password) dijawab otomatis; berhenti setelah 2 kali ditolak.
app.on('login', (event, wc, details, authInfo, callback) => {
  if (!authInfo.isProxy || !wc) return;
  const cfg = sessionProxy.get(wc.session);
  if (!cfg || !cfg.user) return;
  event.preventDefault();
  const tries = (proxyTries.get(wc) || 0) + 1;
  proxyTries.set(wc, tries);
  if (tries > 2) {
    callback();
    send('toast', 'Login proxy ditolak. Periksa username dan password proxy.');
    return;
  }
  callback(cfg.user, cfg.pass);
});

// ---------------------------------------------------------------- mulai

function cleanupPendingProfiles() {
  const dir = path.join(app.getPath('userData'), 'Partitions');
  accountsStore.data.pendingDeletes = accountsStore.data.pendingDeletes.filter((name) => {
    try { fs.rmSync(path.join(dir, name), { recursive: true, force: true }); return false; } catch { return true; }
  });
  saveAccounts();
}

app.on('second-instance', () => { if (win) { if (win.isMinimized()) win.restore(); win.focus(); } });

app.whenReady().then(() => {
  app.userAgentFallback = DESKTOP_UA;
  accountsStore = jsonStore('accounts.json', { list: [], collapsed: [], pendingDeletes: [] });
  settingsStore = jsonStore('settings.json', { proxy: { enabled: false, config: null } });
  licenseStore = jsonStore('license.json', {});
  chatStore = jsonStore('chat.json', {});
  cleanupPendingProfiles();

  license = new licenseLib.LicenseManager({
    publicKey: config.licensePublicKey,
    device: licenseLib.deviceCode(config.deviceSalt, machineId()),
    freeLimit: config.freeLimit,
    data: licenseStore.data,
    save: () => licenseStore.save(),
  });
  status = license.status();

  chat = new ChatRoom({
    data: chatStore.data,
    save: (d) => chatStore.save(d),
    host: {
      account: findAccount,
      isLocked,
      siteKey: (acc) => sites.key(acc.url),
      webContentsFor: (acc) => {
        if (!findAccount(acc.id) || isLocked(acc)) return null;
        return (views.get(acc.id) || createView(acc)).webContents;
      },
      liveWebContents: (id) => (views.get(id) || {}).webContents,
      fetcher: (url, opts) => fetch(url, opts),
      pin: (ids) => { pinned = new Set(ids); pushState(); },
    },
  });
  let patchTimer = null;
  const patches = new Map();
  chat.on('change', () => { send('chat', chat.snapshot()); pushState(); });
  chat.on('patch', (m) => {
    patches.set(m.id, { id: m.id, text: m.text });
    if (!patchTimer) patchTimer = setTimeout(() => { patchTimer = null; for (const p of patches.values()) send('chat:patch', p); patches.clear(); }, 150);
  });

  registerIpc();
  createWindow();
  setInterval(() => { status = license.status(); refreshLicense(); }, 60 * 60 * 1000);
});

app.on('before-quit', () => {
  try { chat && chat.stop(); } catch { /* abaikan */ }
  try { saveAccounts(); } catch { /* abaikan */ }
  for (const v of views.values()) v.webContents.session.flushStorageData();
});

app.on('window-all-closed', () => app.quit());
