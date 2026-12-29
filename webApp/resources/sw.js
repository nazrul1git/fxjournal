// The build replaces the placeholder with the commit id, so every release gets a fresh cache.
const CACHE = 'fxjournal-__BUILD__';

self.addEventListener('install', event => {
    event.waitUntil((async () => {
        const files = await (await fetch('precache.json', { cache: 'reload' })).json();
        const cache = await caches.open(CACHE);
        await cache.addAll(files.map(file => new Request(file, { cache: 'reload' })));
        // Releases without update.js cannot show the Update button, so they are replaced at once.
        for (const name of await caches.keys()) {
            if (!name.startsWith('fxjournal-') || name === CACHE) continue;
            const old = await caches.open(name);
            if (!(await old.match('update.js'))) await self.skipWaiting();
        }
    })());
});

// A new version waits until the user taps Update, or until every tab of the app is closed.
self.addEventListener('message', event => {
    if (event.data === 'update') self.skipWaiting();
});

self.addEventListener('activate', event => {
    event.waitUntil((async () => {
        for (const name of await caches.keys()) {
            if (name.startsWith('fxjournal-') && name !== CACHE) await caches.delete(name);
        }
        await self.clients.claim();
    })());
});

// Only this site's own files are cached.
self.addEventListener('fetch', event => {
    const request = event.request;
    if (request.method !== 'GET' || new URL(request.url).origin !== self.location.origin) return;
    event.respondWith((async () => {
        const cache = await caches.open(CACHE);
        const cached = await cache.match(request, { ignoreSearch: true });
        if (!cached) return fetch(request);
        // Some hosts redirect page addresses, and a browser rejects a stored redirected page.
        return cached.redirected ? new Response(cached.body, cached) : cached;
    })());
});
