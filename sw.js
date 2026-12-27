// 앱 화면은 새 버전을 먼저 받고, 오프라인이면 저장본을 쓴다. 글꼴은 저장본을 먼저 쓴다.
const SHELL = 'soft-schedule-shell-v2', FONTS = 'soft-schedule-fonts-v2';
const FILES = ['./', 'manifest.webmanifest', 'icons/icon-192.png', 'icons/icon-512.png', 'icons/apple-touch-icon.png'];
const isFont = url => url.pathname.includes('/fonts/');

self.addEventListener('install', e => e.waitUntil(caches.open(SHELL).then(c => c.addAll(FILES)).then(() => self.skipWaiting())));
self.addEventListener('activate', e => e.waitUntil(
  caches.keys().then(keys => Promise.all(keys.filter(k => k.startsWith('soft-schedule-') && k !== SHELL && k !== FONTS).map(k => caches.delete(k))))
    .then(() => self.clients.claim())));

self.addEventListener('fetch', e => {
  const url = new URL(e.request.url);
  if (e.request.method !== 'GET') return;
  if (url.origin === location.origin && isFont(url)) {
    e.respondWith(caches.open(FONTS).then(async c => {
      const hit = await c.match(e.request); if (hit) return hit;
      const res = await fetch(e.request); if (res.ok) c.put(e.request, res.clone()); return res;
    }));
  } else if (url.origin === location.origin) {
    e.respondWith(caches.open(SHELL).then(async c => {
      const key = e.request.mode === 'navigate' ? './' : e.request;
      try { const res = await fetch(e.request); if (res.ok) await c.put(key, res.clone()); return res; }
      catch (err) { const hit = await c.match(key); if (hit) return hit; throw err; }
    }));
  }
});
