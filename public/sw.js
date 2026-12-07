const CACHE_NAME = 'treequill-shell-v4';
const SHELL_URLS = [
  '/',
  '/trees',
  '/nature-thoughts',
  '/how-it-works',
  '/app',
  '/login',
  '/offline',
  '/manifest.webmanifest'
];

self.addEventListener('install', (event) => {
  event.waitUntil(
    caches.open(CACHE_NAME).then((cache) => cache.addAll(SHELL_URLS))
  );
  self.skipWaiting();
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches.keys().then((keys) =>
      Promise.all(keys.filter((k) => k !== CACHE_NAME).map((k) => caches.delete(k)))
    )
  );
  self.clients.claim();
});

self.addEventListener('fetch', (event) => {
  const { request } = event;
  if (request.method !== 'GET') return;

  const url = new URL(request.url);
  // Never cache Supabase API, Auth, or third-party billing endpoints
  if (url.origin !== self.location.origin || url.pathname.startsWith('/api')) {
    return;
  }

  // Network-first for HTML documents with cached fallback for offline use
  if (request.mode === 'navigate') {
    event.respondWith(
      fetch(request)
        .then((res) => {
          const isAuthSensitive =
            url.pathname === '/app' ||
            url.pathname.startsWith('/app/') ||
            url.pathname === '/login' ||
            url.pathname === '/signup' ||
            url.pathname === '/verify-email';
          if (res.ok && res.type === 'basic' && !isAuthSensitive) {
            const copy = res.clone();
            caches.open(CACHE_NAME).then((cache) => cache.put(request, copy));
          }
          return res;
        })
        .catch(async () => {
          const cached = await caches.match(request);
          if (cached) return cached;
          if (url.pathname === '/app' || url.pathname.startsWith('/app/')) {
            return (await caches.match('/app')) || (await caches.match('/offline')) || (await caches.match('/'));
          }
          return (await caches.match('/offline')) || (await caches.match('/'));
        })
    );
    return;
  }

  // Cache-first for static assets (_astro/*, images, fonts)
  if (url.pathname.startsWith('/_astro/') || url.pathname.startsWith('/images/')) {
    event.respondWith(
      caches.match(request).then(
        (cached) =>
          cached ||
          fetch(request).then((res) => {
            if (res.ok && res.type === 'basic') {
              const copy = res.clone();
              caches.open(CACHE_NAME).then((cache) => cache.put(request, copy));
            }
            return res;
          })
      )
    );
  }
});
