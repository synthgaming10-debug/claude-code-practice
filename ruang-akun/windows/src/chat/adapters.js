'use strict';
// Selektor halaman chat. Bisa berubah sewaktu-waktu jika situs mengganti tampilannya.
// Sebagian diadaptasi dari multi-agent-account-manager (Apache-2.0).

const generic = {
  composer: ['textarea', '[contenteditable="true"]', '[role="textbox"]'],
  send: ['button[data-testid*="send" i]', 'button[aria-label*="Send" i]', '[aria-label*="Kirim" i]',
    'button[aria-label*="Submit" i]', 'button[type="submit"]'],
  stop: ['button[aria-label*="Stop" i]', 'button[aria-label*="Hentikan" i]', 'button[data-testid*="stop" i]'],
  reply: ['[data-message-author-role="assistant"]', '[data-role="assistant"]', '[data-testid*="assistant" i]'],
  enter: false,
};

const sites = {
  'chatgpt.com': {
    composer: ['#prompt-textarea', 'div.ProseMirror[contenteditable="true"]'],
    send: ['button[data-testid="send-button"]', '#composer-submit-button'],
    stop: ['button[data-testid="stop-button"]'],
    reply: ['[data-message-author-role="assistant"]'],
  },
  'claude.ai': {
    composer: ['div.ProseMirror[contenteditable="true"]'],
    send: ['button[aria-label="Send message"]', 'button[aria-label="Kirim pesan"]'],
    stop: ['button[aria-label="Stop response"]'],
    reply: ['.font-claude-response', '.font-claude-message'],
  },
  'gemini.google.com': {
    composer: ['rich-textarea .ql-editor', '.ql-editor[contenteditable="true"]'],
    send: ['button.send-button', 'button[aria-label*="Send" i]', 'button[aria-label*="Kirim" i]'],
    stop: ['button.stop', 'button[aria-label*="Stop" i]', 'button[aria-label*="Hentikan" i]'],
    reply: ['model-response message-content', 'model-response .markdown', 'model-response'],
  },
  'meta.ai': {
    composer: ['div[contenteditable="true"][role="textbox"]', 'textarea'],
    send: ['[aria-label="Send message"]', '[aria-label="Kirim pesan"]', '[aria-label*="Send" i]'],
    stop: ['[aria-label*="Stop" i]', '[aria-label*="Hentikan" i]'],
    reply: [],
  },
  'perplexity.ai': {
    composer: ['#ask-input', 'textarea'],
    send: ['button[aria-label="Submit"]', 'button[data-testid="submit-button"]'],
    stop: ['button[aria-label*="Stop" i]'],
    reply: ['.prose'],
  },
  'copilot.microsoft.com': {
    composer: ['textarea#userInput', 'textarea'],
    send: ['button[aria-label="Submit message"]', 'button[aria-label*="Submit" i]'],
    stop: ['button[aria-label*="Stop" i]', 'button[aria-label*="Interrupt" i]'],
    reply: ['[data-content="ai-message"]'],
  },
  'muse.ai': {
    composer: ['textarea[placeholder*="消息"]', 'textarea'],
    send: ['button[aria-label*="发送"]', 'button[title*="发送"]'],
    stop: ['button[aria-label*="停止"]'],
    reply: ['[data-message-author-role="assistant"]', '[data-testid*="assistant" i]'],
  },
};

const uniq = (a) => [...new Set(a)];

/** Selektor khusus situs lebih dulu, lalu selektor umum sebagai cadangan. */
function forKey(siteKey) {
  const s = sites[siteKey];
  if (!s) return generic;
  return {
    composer: uniq([...s.composer, ...generic.composer]),
    send: uniq([...s.send, ...generic.send]),
    stop: uniq([...s.stop, ...generic.stop]),
    reply: uniq([...s.reply, ...generic.reply]),
    enter: !!s.enter,
  };
}

// Dijalankan di halaman akun: (cfg, action, text) → string.
const SCRIPT = `
function vis(e){ return e && e.getClientRects().length > 0; }
function all(list){ for (var i=0;i<list.length;i++){ var out=[]; try { var n=document.querySelectorAll(list[i]);
  for (var j=0;j<n.length;j++) if (vis(n[j])) out.push(n[j]); } catch(e){} if (out.length) return out; } return []; }
function last(list){ var a=all(list); return a.length ? a[a.length-1] : null; }
function ok(b){ return b && !b.disabled && b.getAttribute('aria-disabled')!=='true'; }
function val(c){ return c ? ((c.value!==undefined && c.tagName!=='DIV') ? c.value : (c.innerText||'')).trim() : ''; }
var c = last(cfg.composer);
if (action==='state') {
  var r = all(cfg.reply).map(function(e){ return (e.innerText||'').trim(); }).filter(function(t){ return t.length>0; });
  var body = (document.body && document.body.innerText) || '', k = text ? body.lastIndexOf(text) : -1;
  var after = k < 0 ? '' : body.substring(k + text.length).trim().slice(0, 8000);
  return JSON.stringify({ ready: !!c, busy: !!last(cfg.stop), count: r.length, last: r.length ? r[r.length-1] : '', left: val(c).length, after: after });
}
if (action==='focus') { if (!c) return 'none'; c.focus(); return 'ok'; }
if (action==='fill') {
  if (!c) return 'none';
  c.focus();
  if (c.tagName==='TEXTAREA' || c.tagName==='INPUT') {
    var proto = c.tagName==='TEXTAREA' ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
    Object.getOwnPropertyDescriptor(proto,'value').set.call(c, text);
    c.dispatchEvent(new Event('input', {bubbles:true}));
  } else {
    var sel = window.getSelection(), rg = document.createRange();
    rg.selectNodeContents(c); sel.removeAllRanges(); sel.addRange(rg);
    if (!document.execCommand('insertText', false, text)) {
      c.textContent = text;
      c.dispatchEvent(new InputEvent('input', {bubbles:true, data:text, inputType:'insertText'}));
    }
  }
  return val(c).length > 0 ? 'ok' : 'empty';
}
if (action==='submit') { var b = last(cfg.send); if (ok(b)) { b.click(); return 'click'; } return 'nobutton'; }
if (action==='enter') {
  if (!c) return 'none';
  var o = {key:'Enter', code:'Enter', keyCode:13, which:13, bubbles:true, cancelable:true};
  c.dispatchEvent(new KeyboardEvent('keydown', o)); c.dispatchEvent(new KeyboardEvent('keypress', o));
  c.dispatchEvent(new KeyboardEvent('keyup', o));
  return 'enter';
}
if (action==='stop') { var s = last(cfg.stop); if (s) s.click(); return 'ok'; }
return '';
`;

function script(adapter, action, text) {
  return `(function(cfg,action,text){${SCRIPT}})(${JSON.stringify(adapter)},${JSON.stringify(action)},${JSON.stringify(text || '')})`;
}

module.exports = { forKey, script };
