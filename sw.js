/* Map tile cache for the Lyrics app.
   Keeps the street-map pictures you've already seen on the device, so the map draws instantly on roads you
   drive often, still shows in dead zones, and uses less data. Only map tiles are cached: live traffic,
   radar, Spotify, lyrics and the app itself always come from the network as before.
   Tiles are only stored as you view them; nothing is bulk-downloaded (OpenStreetMap's usage policy forbids that).
   Team logos for the Sports panel (from ESPN's image server) are kept the same way, in their own small cache,
   so they show at once and still appear in dead zones. Pokémon card pictures you've pulled are kept the same way.
   The app itself (this page) is kept too, so it opens straight away, also with no signal (a garage, a dead
   zone), instead of waiting for GitHub on a slow connection. Opening the app shows the saved copy at once and
   checks GitHub for a newer one in the background (usually a tiny "not changed" answer); a newer one is saved
   and the page is told, so it switches to it at the start of the next song. An address with a query (an
   update reload "?v=", "?reset", a Spotify login) still asks the network first, with the saved copy only as
   a fallback after a few seconds. */
const TILE_CACHE = "map-tiles-v1";
const MAX_TILES = 4000;                 // roughly 60-80 MB at most; the oldest tiles are dropped first
const REFRESH_AFTER = 14 * 86400000;    // tiles older than two weeks are shown, then quietly refreshed
const TILE_HOSTS = /^https:\/\/(tile\.openstreetmap\.org|server\.arcgisonline\.com)\//;
const LOGO_CACHE = "team-logos-v1";
const MAX_LOGOS = 300;                  // a few KB each: about 1.5 MB at most
const LOGO_REFRESH = 30 * 86400000;     // logos rarely change: re-check monthly
const PAGE_CACHE = "app-page-v1";
const PAGE_KEY = new URL("./", self.location).href;   // one saved copy of the app, whatever the address's ?query
const PAGE_WAIT = 4000;                 // weak signal: after this long, open the saved copy instead of waiting
const LOGO_URLS = /^https:\/\/a\.espncdn\.com\/(combiner\/i\?img=\/)?i\/teamlogos\//;
// Pokémon card pictures (the small ones) and set logos (More → Pokémon): kept once seen, so your collection shows in dead zones.
const CARD_CACHE = "pk-cards-v1";
const MAX_CARDS = 400;                  // small card pictures are 100-200 KB: about 60 MB at most
// The map's code (Leaflet, a fixed version that never changes): kept once fetched, so the map opens without the network.
const LIB_CACHE = "app-lib-v1";
const LIB_URLS = /^https:\/\/unpkg\.com\/leaflet@1\.9\.4\/dist\/leaflet\.(js|css)$/;
const CARD_URLS = /^https:\/\/(images\.pokemontcg\.io\/[^?]*\/[^/_?]+\.png|assets\.tcgdex\.net\/[^?]*\/low\.webp)$/;   // not the big _hires pictures (600 KB each)

// Save the app straight away, so the very next start can already happen offline.
self.addEventListener("install", e => e.waitUntil((async () => {
  try {
    const res = await fetch(PAGE_KEY, { cache: "no-store" });
    if (isPage(res)) await (await caches.open(PAGE_CACHE)).put(PAGE_KEY, res);
  } catch (err) { /* offline: it's saved on the next start instead */ }
  await self.skipWaiting();
})()));
self.addEventListener("activate", e => e.waitUntil((async () => {
  const names = await caches.keys();
  await Promise.all(names.filter(n => (n.startsWith("map-tiles-") && n !== TILE_CACHE) || (n.startsWith("app-page-") && n !== PAGE_CACHE) || (n.startsWith("team-logos-") && n !== LOGO_CACHE) || (n.startsWith("pk-cards-") && n !== CARD_CACHE) || (n.startsWith("app-lib-") && n !== LIB_CACHE)).map(n => caches.delete(n)));
  await self.clients.claim();
})()));

self.addEventListener("fetch", e => {
  const req = e.request;
  if (req.method !== "GET") return;
  if (req.mode === "navigate" && req.url.startsWith(PAGE_KEY) && new URL(req.url).pathname === new URL(PAGE_KEY).pathname) e.respondWith(page(e, req));
  else if (TILE_HOSTS.test(req.url)) e.respondWith(tile(e, req, TILE_CACHE, MAX_TILES, REFRESH_AFTER));
  else if (LOGO_URLS.test(req.url)) e.respondWith(tile(e, req, LOGO_CACHE, MAX_LOGOS, LOGO_REFRESH));
  else if (LIB_URLS.test(req.url)) e.respondWith(tile(e, req, LIB_CACHE, 10, 365 * 86400000));
  else if (CARD_URLS.test(req.url)) e.respondWith(tile(e, req, CARD_CACHE, MAX_CARDS, 365 * 86400000));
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

function isPage(res) {
  return res && res.ok && res.type === "basic" && /text\/html/i.test(res.headers.get("content-type") || "");
}
// The newest copy from GitHub ("no-cache" asks GitHub whether it changed, so an unchanged page costs only a short
// answer). A different one is saved for next time, and the page that just opened is told about it.
async function pageRefresh(e, cache, saved) {
  try {
    const res = await fetch(PAGE_KEY, { cache: "no-cache" });
    if (!isPage(res)) return;
    const [now, was] = await Promise.all([res.clone().text(), saved.text()]);
    if (now === was) return;
    await cache.put(PAGE_KEY, res);
    const c = e.resultingClientId ? await self.clients.get(e.resultingClientId) : null;
    (c ? [c] : await self.clients.matchAll({ type: "window" })).forEach(w => w.postMessage({ lyricsPage: "new" }));
  } catch (err) { /* offline: try again on the next start */ }
}
// Opening the app: the saved copy at once, and look for a newer one in the background (see the top).
async function page(e, req) {
  const cache = await caches.open(PAGE_CACHE);
  if (!new URL(req.url).search) {
    const hit = await cache.match(PAGE_KEY);
    if (hit) { e.waitUntil(pageRefresh(e, cache, hit.clone())); return hit; }
  }
  const net = fetch(req).then(res => {
    if (isPage(res)) e.waitUntil(cache.put(PAGE_KEY, res.clone()).catch(() => {}));
    return res;
  });
  net.catch(() => {});                                             // (it may lose the race and fail later)
  const saved = () => cache.match(PAGE_KEY);
  // Wait for the network, but not forever on a weak signal; if there's no saved copy yet, keep waiting.
  const late = new Promise(ok => setTimeout(ok, PAGE_WAIT)).then(async () => (await saved()) || net);
  try {
    const res = await Promise.race([net, late]);
    if (res.ok) return res;
    return (await saved()) || res;                                 // a server error: the saved copy is better
  } catch (err) {
    return (await saved()) || Response.error();                    // no connection at all
  }
}
