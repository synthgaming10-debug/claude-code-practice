'use strict';
const { contextBridge, ipcRenderer } = require('electron');

const EVENTS = new Set(['state', 'page', 'chat', 'chat:patch', 'toast']);

contextBridge.exposeInMainWorld('ra', {
  invoke: (channel, arg) => ipcRenderer.invoke(channel, arg),
  on: (channel, cb) => {
    if (EVENTS.has(channel)) ipcRenderer.on(channel, (_e, data) => cb(data));
  },
});
