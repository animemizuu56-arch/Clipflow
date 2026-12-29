// Naikkan versi ini setiap kali daftar file berubah.
const CACHE_NAME = "clipflow-v5";
const APP_SHELL = ["/", "/styles.css", "/app.js", "/pwa.js", "/theme.js", "/profile.js", "/liquid.js", "/fonts/grotesk.woff2", "/supabase-client.js", "/vendor/supabase.js", "/fonts/jakarta.woff2", "/manifest.webmanifest", "/icons/icon.svg", "/icons/icon-192.png"];
self.addEventListener("install", event => {
  event.waitUntil(caches.open(CACHE_NAME).then(cache => cache.addAll(APP_SHELL)).then(() => self.skipWaiting()));
});
self.addEventListener("activate", event => {
  event.waitUntil(caches.keys()
    .then(keys => Promise.all(keys.filter(key => key !== CACHE_NAME).map(key => caches.delete(key))))
    .then(() => self.clients.claim()));
});
// Ambil dari jaringan dulu agar pembaruan langsung terlihat; cache dipakai saat offline.
self.addEventListener("fetch", event => {
  const { request } = event;
  if (request.method !== "GET" || new URL(request.url).origin !== self.location.origin) return;
  event.respondWith(fetch(request).then(response => {
    if (response.ok) {
      const copy = response.clone();
      event.waitUntil(caches.open(CACHE_NAME).then(cache => cache.put(request, copy)));
    }
    return response;
  }).catch(async () => (await caches.match(request, { ignoreSearch: true }))
    || (request.mode === "navigate" ? caches.match("/") : Response.error())));
});
