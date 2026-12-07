/* Map tile cache for the Lyrics app.
   Keeps the street-map pictures you've already seen on the device, so the map draws instantly on roads you
   drive often, still shows in dead zones, and uses less data. Only map tiles are cached: live traffic,
   radar, Spotify, lyrics and the app itself always come from the network as before.
   Tiles are only stored as you view them; nothing is bulk-downloaded (OpenStreetMap's usage policy forbids that). */
const TILE_CACHE = "map-tiles-v1";
const MAX_TILES = 4000;                 // roughly 60-80 MB at most; the oldest tiles are dropped first
const REFRESH_AFTER = 14 * 86400000;    // tiles older than two weeks are shown, then quietly refreshed
const TILE_HOSTS = /^https:\/\/(tile\.openstreetmap\.org|server\.arcgisonline\.com)\//;

self.addEventListener("install", () => self.skipWaiting());
self.addEventListener("activate", e => e.waitUntil((async () => {
  const names = await caches.keys();
  await Promise.all(names.filter(n => n.startsWith("map-tiles-") && n !== TILE_CACHE).map(n => caches.delete(n)));
  await self.clients.claim();
})()));

self.addEventListener("fetch", e => {
  const req = e.request;
  if (req.method !== "GET" || !TILE_HOSTS.test(req.url)) return;   // everything else: untouched
  e.respondWith(tile(e, req));
});

let puts = 0;
async function store(cache, req, res) {
  if (!res.ok || res.type === "opaque") return;                    // only clean, readable responses
  const headers = new Headers(res.headers);
  headers.set("x-cached-at", String(Date.now()));
  await cache.put(req, new Response(await res.clone().blob(), { status: res.status, headers: headers }));
  if (++puts % 100 === 0) {                                         // every 100 new tiles, trim the oldest
    const keys = await cache.keys();
    const extra = keys.length - MAX_TILES;
    for (let i = 0; i < extra + MAX_TILES * 0.1 && extra > 0; i++) await cache.delete(keys[i]);
  }
}

async function tile(e, req) {
  const cache = await caches.open(TILE_CACHE);
  const hit = await cache.match(req);
  const net = () => fetch(req).then(res => { e.waitUntil(store(cache, req, res.clone()).catch(() => {})); return res; });
  if (hit) {
    const age = Date.now() - Number(hit.headers.get("x-cached-at") || 0);
    if (age > REFRESH_AFTER) e.waitUntil(net().catch(() => {}));
    return hit;
  }
  try { return await net(); } catch (err) { return Response.error(); }
}
