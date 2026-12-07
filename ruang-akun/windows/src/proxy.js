'use strict';

/**
 * Baca format yang umum dari penjual proxy:
 *   host:port   host:port:user:pass   user:pass@host:port   http://user:pass@host:port   socks5://host:port
 * @returns {{type,host,port,user,pass}|null}
 */
function parse(raw) {
  let s = String(raw || '').trim().split('\n')[0].trim();
  let type = 'http';
  const scheme = s.match(/^(https?|socks5h?|socks):\/\//i);
  if (scheme) { type = /^socks/i.test(scheme[1]) ? 'socks5' : 'http'; s = s.slice(scheme[0].length); }
  if (!s || /\s/.test(s)) return null;
  let user = '', pass = '', hostPart;
  const at = s.lastIndexOf('@');
  if (at >= 0) {
    const cred = s.slice(0, at);
    hostPart = s.slice(at + 1);
    const c = cred.indexOf(':');
    user = c >= 0 ? cred.slice(0, c) : cred;
    pass = c >= 0 ? cred.slice(c + 1) : '';
  } else {
    const parts = s.split(':');
    if (parts.length === 2) { /* host:port */ }
    else if (parts.length >= 4) { user = parts[2]; pass = parts.slice(3).join(':'); }
    else return null;
    hostPart = parts[0] + ':' + parts[1];
  }
  const host = hostPart.split(':')[0].trim();
  const portStr = (hostPart.split(':')[1] || '').replace(/\/+$/, '');
  const port = /^\d+$/.test(portStr) ? Number(portStr) : NaN;
  if (!host || !(port >= 1 && port <= 65535)) return null;
  return { type, host, port, user, pass };
}

/** Aturan proxy untuk session.setProxy. Tanpa "direct", jadi tidak ada jalur bocor ke IP asli. */
function rules(cfg) {
  return (cfg.type === 'socks5' ? 'socks5://' : 'http://') + cfg.host + ':' + cfg.port;
}

module.exports = { parse, rules };
