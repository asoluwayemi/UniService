/* UniService service worker.
 *
 * Keeps only files that never hold anyone's data:
 *   - the hashed build files under /assets/ (their names change with every deploy, so a kept copy is never stale),
 *   - the offline page and the one icon it shows.
 * It never stores API responses or HTML pages: every page and every /api/ call goes to the network as usual.
 * When a page cannot be reached because there is no connection, the offline page is shown instead.
 *
 * Deploys: a new build has new /assets/ names, which are fetched and kept on first use; old ones are pruned.
 * A file that is gone from the server is passed through as the server's 404 (never kept), so the app's own
 * "reload once for the new version" logic keeps working. Change VERSION when this file's behaviour changes.
 */
const VERSION = 'v1';
const STATIC_CACHE = 'uniservice-static-' + VERSION;
const OFFLINE_URL = '/offline.html';
const SHELL = [OFFLINE_URL, '/icons/icon-192.png'];
const MAX_ASSETS = 150;

self.addEventListener('install', (event) => {
  event.waitUntil(
    caches
      .open(STATIC_CACHE)
      .then((cache) => cache.addAll(SHELL.map((url) => new Request(url, { cache: 'reload' }))))
      .then(() => self.skipWaiting()),
  );
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches
      .keys()
      .then((keys) => Promise.all(keys.filter((k) => k.startsWith('uniservice-') && k !== STATIC_CACHE).map((k) => caches.delete(k))))
      .then(() => self.clients.claim()),
  );
});

function isStaticFile(url) {
  // Other icons keep their names when the logo changes, so they are left to the browser's own cache.
  return url.pathname.startsWith('/assets/') || SHELL.includes(url.pathname);
}

async function prune(cache) {
  const keys = await cache.keys();
  const assets = keys.filter((r) => new URL(r.url).pathname.startsWith('/assets/'));
  // Oldest first (insertion order): drop the ones from long-past deploys.
  await Promise.all(assets.slice(0, Math.max(0, assets.length - MAX_ASSETS)).map((r) => cache.delete(r)));
}

async function cacheFirst(request) {
  const cache = await caches.open(STATIC_CACHE);
  const hit = await cache.match(request);
  if (hit) return hit;
  const response = await fetch(request);
  if (response.ok && response.type === 'basic') {
    await cache.put(request, response.clone());
    prune(cache);
  }
  return response;
}

async function pageOrOffline(request) {
  try {
    return await fetch(request);
  } catch (error) {
    const offline = await caches.match(OFFLINE_URL);
    if (offline) return offline;
    throw error;
  }
}

self.addEventListener('fetch', (event) => {
  const request = event.request;
  if (request.method !== 'GET') return;
  const url = new URL(request.url);
  if (url.origin !== self.location.origin) return;
  if (url.pathname.startsWith('/api/')) return; // never touched, never kept

  if (request.mode === 'navigate') {
    event.respondWith(pageOrOffline(request)); // network only; nothing is kept
    return;
  }
  if (isStaticFile(url)) {
    event.respondWith(cacheFirst(request));
  }
});
