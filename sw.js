/* Map tile cache for the Lyrics app.
   Keeps the street-map pictures you've already seen on the device, so the map draws instantly on roads you
   drive often, still shows in dead zones, and uses less data. Only map tiles are cached: live traffic,
   radar, Spotify, lyrics and the app itself always come from the network as before.
   Tiles are only stored as you view them; nothing is bulk-downloaded (OpenStreetMap's usage policy forbids that).
   Team logos for the Sports panel (from ESPN's image server) are kept the same way, in their own small cache,
   so they show at once and still appear in dead zones. */
const TILE_CACHE = "map-tiles-v1";
const MAX_TILES = 4000;                 // roughly 60-80 MB at most; the oldest tiles are dropped first
const REFRESH_AFTER = 14 * 86400000;    // tiles older than two weeks are shown, then quietly refreshed
const TILE_HOSTS = /^https:\/\/(tile\.openstreetmap\.org|server\.arcgisonline\.com)\//;
const LOGO_CACHE = "team-logos-v1";
const MAX_LOGOS = 300;                  // a few KB each: about 1.5 MB at most
const LOGO_REFRESH = 30 * 86400000;     // logos rarely change: re-check monthly
const LOGO_URLS = /^https:\/\/a\.espncdn\.com\/(combiner\/i\?img=\/)?i\/teamlogos\//;

self.addEventListener("install", () => self.skipWaiting());
self.addEventListener("activate", e => e.waitUntil((async () => {
  const names = await caches.keys();
  await Promise.all(names.filter(n => (n.startsWith("map-tiles-") && n !== TILE_CACHE) || (n.startsWith("team-logos-") && n !== LOGO_CACHE)).map(n => caches.delete(n)));
  await self.clients.claim();
})()));

self.addEventListener("fetch", e => {
  const req = e.request;
  if (req.method !== "GET") return;
  if (TILE_HOSTS.test(req.url)) e.respondWith(tile(e, req, TILE_CACHE, MAX_TILES, REFRESH_AFTER));
  else if (LOGO_URLS.test(req.url)) e.respondWith(tile(e, req, LOGO_CACHE, MAX_LOGOS, LOGO_REFRESH));
  // everything else: untouched
});

const puts = {};
async function store(cache, req, res, name, max) {
  if (!res.ok || res.type === "opaque") return;                    // only clean, readable responses
  const headers = new Headers(res.headers);
  headers.set("x-cached-at", String(Date.now()));
  await cache.put(req, new Response(await res.clone().blob(), { status: res.status, headers: headers }));
  puts[name] = (puts[name] || 0) + 1;
  if (puts[name] % Math.min(100, Math.ceil(max / 10)) === 0) {      // every so often, trim the oldest
    const keys = await cache.keys();
    const extra = keys.length - max;
    for (let i = 0; i < extra + max * 0.1 && extra > 0; i++) await cache.delete(keys[i]);
  }
}

async function tile(e, req, name, max, refresh) {
  const cache = await caches.open(name);
  const hit = await cache.match(req, { ignoreVary: true });
  const net = () => fetch(req).then(res => { e.waitUntil(store(cache, req, res.clone(), name, max).catch(() => {})); return res; });
  if (hit) {
    const age = Date.now() - Number(hit.headers.get("x-cached-at") || 0);
    if (age > refresh) e.waitUntil(net().catch(() => {}));
    return hit;
  }
  try { return await net(); } catch (err) { return Response.error(); }
}
