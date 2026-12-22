// Randomized full-app simulation of the Lyrics page: one worker. Normally started by run.js (see README.md here).
// Usage: node sim.js <firstSeed> <count> <outJson>
// Debug env: STEPS (actions per run, default 40), DBG=1 (print each action, screenshot the end),
// SHOT=1 (screenshot when an issue is first seen), PROBE=<step[,step…]> PROBE_JS=<js> (evaluate JS after that step),
// TRACE0=<js> TN=<count> TS=<ms> (evaluate JS repeatedly while the page starts).
const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');
const FIRST = +process.argv[2] || 1, COUNT = +process.argv[3] || 1, OUT = process.argv[4] || 'sim-out.json';
const STEPS = process.env.STEPS ? +process.env.STEPS : 40;
const PAGE = 'file://' + path.resolve(__dirname, '../../index.html');
const SHOTS = process.env.SIM_OUT || path.join(__dirname, 'out');
const LEAFLET = path.dirname(require.resolve('leaflet/dist/leaflet.js'));
// Album art: a plain gradient (served for every artwork URL)
const ART = Buffer.from('<svg xmlns="http://www.w3.org/2000/svg" width="300" height="300"><defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#ff7a59"/><stop offset=".5" stop-color="#c04bd6"/><stop offset="1" stop-color="#3b6fe0"/></linearGradient></defs><rect width="300" height="300" fill="url(#g)"/></svg>');
const PNG1 = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=', 'base64');

function rng(seed) { let s = seed >>> 0 || 1; return () => { s ^= s << 13; s >>>= 0; s ^= s >>> 17; s ^= s << 5; s >>>= 0; return s / 4294967296; }; }

const TRACKS = [
  { id: 't1', name: 'Midnight Highway', artist: 'The Long Roads', dur: 234000, lyr: 'synced' },
  { id: 't2', name: 'A Very Long Song Title That Keeps Going (Live From The Old Barn Session, Remastered 2024 Deluxe Edition)', artist: 'Somebody & The Extremely Lengthy Band Name Orchestra', dur: 412000, lyr: 'synced' },
  { id: 't3', name: '夜に駆ける', artist: 'YOASOBI', dur: 261000, lyr: 'plain', words: 'ja' },
  { id: 't4', name: 'Instrumental Thing', artist: 'Quiet Band', dur: 180000, lyr: 'none' },
  { id: 't5', name: 'No Art Here', artist: 'Plain Artist', dur: 200000, lyr: 'synced', noArt: true },
  { id: 't6', name: 'Short', artist: 'X', dur: 45000, lyr: 'synced' },
  { id: 'e1', name: 'Episode 212: Talking About Trucks', artist: 'Truck Talk', dur: 3600000, lyr: 'none', episode: true },
  { id: 't7', name: 'Ünïcödé "Quotes" <b>&amp;</b>', artist: "O'Brien & Sons", dur: 222000, lyr: 'slow' },
  { id: 't8', name: 'Only On Lyrics.ovh', artist: 'Back Road Band', dur: 198000, lyr: 'ovh' },
  { id: 't9', name: 'Camino de Noche', artist: 'Los del Camino', dur: 210000, lyr: 'synced', words: 'es' },   // Spanish: translated under each line
];
const WORDS_DEF = ['Headlights painting lines across the dark', 'Radio humming every word I know', 'Miles of quiet, nowhere left to go', 'Keep on rolling till the morning glow', 'a', 'This is a much longer lyric line that should wrap onto more than one line on a small screen to test layout'];
const WORDS_BY = {
  es: ['Quiero ver la luz de la mañana', 'Tu amor es todo lo que tengo', 'No me dejes solo en el camino', 'Yo te espero en la noche', 'a', 'Por la carretera larga con las luces de la ciudad y mi corazón que no se cansa de cantar'],
  ja: ['沈むように溶けてゆくように', '二人だけの空が広がる夜に', 'さよならだけだった', 'その一言で全てが分かった', 'a', '日が沈み出した空と君の姿 フェンス越しに重なっていた'],
};
function lrcFor(t) {
  const WORDS = WORDS_BY[t.words] || WORDS_DEF;
  const n = Math.floor(t.dur / 1000 / 5); const out = [];
  for (let i = 0; i < n; i++) { const s = 3 + i * 5; out.push('[' + String(Math.floor(s / 60)).padStart(2, '0') + ':' + String(s % 60).padStart(2, '0') + '.00]' + (i % 9 === 8 ? '' : WORDS[i % WORDS.length])); }
  return out.join('\n');
}

const SAFE_SKIP = new Set(['logout', 'storeClear', 'updBtn', 'bkOpen', 'bkaPick', 'fullscreen', 'plPhoto', 'startBtn', 'loginBtn', 'bkFile', 'reqAllow', 'voiceTest', 'micBtn', 'voiceBtn', 'edShare', 'bkSave', 'bkaNow', 'bkaLocal', 'mtOdoBtn']);

async function runOne(seed, browser, issues) {
  const R = rng(seed * 2654435761);
  const pick = a => a[Math.floor(R() * a.length)];
  const VP = [[800, 480], [960, 540], [1024, 600], [1280, 720]];
  let [W, H] = pick(VP);
  const ctx = await browser.newContext({ viewport: { width: W, height: H } });
  const p = await ctx.newPage();
  // Links that open a new window (Google Maps in a browser) would leave this tab in the background: close them
  ctx.on('page', pg => { if (pg !== p) pg.close().catch(() => {}); });
  const trail = [];
  let trSeen = '';
  const st = { mode: 'ok', track: pick(TRACKS), playing: R() < .8, pos: Math.floor(R() * 60000), at: Date.now(), net: true, slowSp: false, shuffle: false, vol: 50 };
  if (process.env.TRACK) { st.track = TRACKS.find(t => t.id === process.env.TRACK) || st.track; st.playing = true; st.pos = +(process.env.POS || 0); }   // start on one song
  const layout = pick(['dock', 'dock', 'dock', 'split', 'centered']);
  const store = { refresh: 'x', access: 'x', expires: String(Date.now() + 3600e3), layout, layoutDock: '1' };
  if (R() < .3) store.mapStyle = pick(['standard', 'satellite', 'medieval', 'dark']);
  if (R() < .3) store.dayNight = pick(['day', 'night', 'auto', 'dusk']);
  if (R() < .2) store.karaoke = '1';
  if (R() < .15) store.dayLook = '0';
  if (R() < .5) Object.assign(store, { sgId: 'x', tmZip: '40507' });   // Shows: SeatGeek set up
  const native = R() < .85;
  const start = [38.04 + R() * .1, -84.5 + R() * .1];
  await p.addInitScript(([store, native, start]) => {
    if (!sessionStorage.getItem('seeded')) { for (const k in store) localStorage.setItem(k, store[k]); sessionStorage.setItem('seeded', '1'); }
    window.__errs = [];
    window.addEventListener('unhandledrejection', e => window.__errs.push('unhandledrejection: ' + (e.reason && (e.reason.stack || e.reason.message) || e.reason)));
    window.nat = [];
    if (native) {
      const rec = n => (...a) => { window.nat.push(n + '(' + a.map(x => String(x).slice(0, 40)).join(',') + ')'); return ''; };
      window.LyricsNative = new Proxy({ radioVolume: () => JSON.stringify({ cur: 5, max: 40 }), setRadioVolume() {}, clipText: () => window.__clip || '' },
        { get: (t, k) => k in t ? t[k] : (typeof k === 'string' ? rec(k) : undefined), has: () => true });
    }
    // Fake GPS the test drives with window.__geo(lat, lon, speed, heading)
    const watchers = new Map(); let wid = 0, last = null;
    const mk = (lat, lon, speed, heading) => ({ coords: { latitude: lat, longitude: lon, accuracy: 8, speed: speed, heading: heading, altitude: null, altitudeAccuracy: null }, timestamp: Date.now() });
    window.__geo = (lat, lon, speed, heading) => { last = mk(lat, lon, speed, heading); watchers.forEach(f => { try { f(last); } catch (e) { window.__errs.push('geo cb: ' + e.stack); } }); };
    const geo = { getCurrentPosition: (ok) => setTimeout(() => ok(last || mk(start[0], start[1], 0, null)), 50),
      watchPosition: (ok) => { const id = ++wid; watchers.set(id, ok); setTimeout(() => ok(last || mk(start[0], start[1], 0, null)), 50); return id; },
      clearWatch: id => watchers.delete(id) };
    Object.defineProperty(navigator, 'geolocation', { get: () => geo });
    // let the test fake the page going to the background
    let hid = false; Object.defineProperty(document, 'hidden', { get: () => hid }); Object.defineProperty(document, 'visibilityState', { get: () => hid ? 'hidden' : 'visible' });
    window.__vis = h => { hid = h; document.dispatchEvent(new Event('visibilitychange')); };
  }, [store, native, start]);

  const now = () => st.pos + (st.playing ? Date.now() - st.at : 0);
  const playerJson = () => {
    const t = st.track, pos = Math.min(now(), t.dur - 500);
    const item = t.episode
      ? { id: t.id, type: 'episode', name: t.name, duration_ms: t.dur, show: { name: t.artist, publisher: t.artist }, images: [{ url: 'https://art.example/e.png' }] }
      : { id: t.id, type: 'track', name: t.name, duration_ms: t.dur, uri: 'spotify:track:' + t.id, artists: [{ name: t.artist, id: 'ar1' }], album: { name: 'Album', id: 'al1', images: t.noArt ? [] : [{ url: 'https://art.example/a.png' }] } };
    return { is_playing: st.playing, progress_ms: pos, shuffle_state: st.shuffle, repeat_state: 'off', currently_playing_type: t.episode ? 'episode' : 'track', device: { id: 'd1', name: 'iPhone', type: 'Smartphone', volume_percent: st.vol, supports_volume: false, is_active: true }, item, context: null };
  };
  const meteo = u => {
    const lats = (/latitude=([^&]*)/.exec(u) || [, '0'])[1].split(',');
    const one = () => { const t0 = Math.floor(Date.now() / 3600e3) * 3600; const time = Array.from({ length: 48 }, (_, i) => /unixtime/.test(u) ? t0 + i * 3600 : new Date((t0 + i * 3600) * 1000).toISOString().slice(0, 16));
      return { current: { temperature_2m: 61.3, weather_code: pick([0, 2, 3, 61, 63, 65, 71, 73, 75, 82, 95]), is_day: 1, precipitation: pick([0, 0.4, 1.2, 3, 6]), snowfall: pick([0, 0.3, 1, 2, 4]) }, hourly: { time, temperature_2m: time.map(() => 60), weather_code: time.map((_, i) => i % 7 ? 1 : 63), precipitation_probability: time.map((_, i) => i % 5 * 20), is_day: time.map(() => 1) }, daily: { temperature_2m_max: [70], temperature_2m_min: [50] },
        minutely_15: (() => { const q0 = Math.floor(Date.now() / 900e3) * 900, k = pick([0, 1, 2, 3]); const time = Array.from({ length: 10 }, (_, i) => q0 + (i - 1) * 900);
          return { time, precipitation: time.map((_, i) => k === 0 ? 0 : k === 1 ? (i >= 4 ? 1.2 : 0) : k === 2 ? (i < 5 ? 0.8 : 0) : 0.5), snowfall: time.map((_, i) => k === 3 && i % 2 ? 0.2 : 0) }; })() }; };
    if (u.includes('/elevation')) return { elevation: [312] };
    return lats.length > 1 ? lats.map(one) : one();
  };
  const photon = u => {
    if (/reverse/.test(u)) return { features: [{ properties: { name: 'Main Street', street: 'Main Street', city: 'Lexington', state: 'Kentucky' }, geometry: { coordinates: [start[1], start[0]] } }] };
    return { features: Array.from({ length: R() < .2 ? 0 : 4 }, (_, i) => ({ properties: { name: ['Shell', 'Kroger', 'Some Very Long Place Name That Will Not Fit In A Row At All', 'Home Depot'][i], street: 'Rd', housenumber: '1' + i, city: 'Lexington', state: 'KY', osm_key: 'amenity', osm_value: 'fuel' }, geometry: { coordinates: [start[1] + .02 * (i + 1), start[0] + .015 * (i + 1)] } })) };
  };
  const osrm = u => {
    const pts = /driving\/([^?]*)/.exec(u)[1].split(';').map(s => s.split(',').map(Number));
    const coords = []; for (let k = 0; k < pts.length - 1; k++) for (let i = 0; i <= 20; i++) coords.push([pts[k][0] + (pts[k + 1][0] - pts[k][0]) * i / 20, pts[k][1] + (pts[k + 1][1] - pts[k][1]) * i / 20]);
    const legs = pts.slice(1).map((q, k) => ({ duration: 600, distance: 8000, steps: [
      { maneuver: { type: 'depart', location: pts[k], bearing_after: 90 }, name: 'Main Street', distance: 2000, duration: 150, geometry: { coordinates: [pts[k], q] } },
      { maneuver: { type: 'turn', modifier: 'left', location: coords[10 + k * 21] }, name: 'Some Extremely Long Road Name Parkway Northbound', ref: 'US 60', distance: 6000, duration: 450, geometry: { coordinates: [pts[k], q] } },
      { maneuver: { type: 'arrive', location: q }, name: '', distance: 0, duration: 0, geometry: { coordinates: [q] } }] }));
    return { code: 'Ok', routes: [{ geometry: { coordinates: coords, type: 'LineString' }, legs, duration: 600 * legs.length, distance: 8000 * legs.length, weight: 1 }] };
  };

  // ESPN (sports): every team is mid-game, with a last play the page turns into a cartoon
  const ESPN_PLAYS = {
    football: [{ text: 'J.Allen pass short right to K.Shakir to BUF 47 for 12 yards (J.Holland).', type: 'Pass Reception', statYardage: 12 }, { text: 'J.Cook up the middle to MIA 32 for 6 yards (Z.Sieler).', type: 'Rush', statYardage: 6 },
      { text: 'J.Allen pass deep left to D.Kincaid for 38 yards, TOUCHDOWN.', type: 'Passing Touchdown', statYardage: 38 }, { text: 'J.Allen sacked at BUF 28 for -7 yards (J.Phillips).', type: 'Sack', statYardage: -7 },
      { text: 'T.Bass 44 yard field goal is GOOD, Center-R.Ferguson, Holder-S.Martin.', type: 'Field Goal Good' }, { text: 'J.Allen pass incomplete short middle to K.Coleman.', type: 'Pass Incompletion', statYardage: 0 },
      { text: 'S.Martin punts 47 yards to MIA 18, Center-R.Ferguson. M.Washington to MIA 26 for 8 yards.', type: 'Punt' }, { text: 'Timeout #2 by BUF at 08:42.', type: 'Timeout' }],
    basketball: [{ text: 'Tre Johnson makes 26-foot three point jumper (Chendall Weaver assists)', type: 'Jump Shot', scoreValue: 3 }, { text: 'Arthur Kaluma makes dunk', type: 'Dunk Shot', scoreValue: 2 },
      { text: 'Jordan Pope misses 15-foot jumper', type: 'Jump Shot' }, { text: 'Tramon Mark defensive rebound', type: 'Defensive Rebound' }, { text: 'Kadin Shedrick makes free throw 1 of 2', type: 'Free Throw - 1 of 2', scoreValue: 1 },
      { text: 'Bad pass by Julian Larry (Dylan Disu steals)', type: 'Lost Ball Turnover' }, { text: 'Substitution: Ithiel Horton enters the game for Chris Johnson', type: 'Substitution' }],
    baseball: [{ text: 'Acuña Jr. homered to left center (412 feet), Albies scored.', type: 'Play Result', scoreValue: 2 }, { text: 'Riley singled to center, Harris II to second.', type: 'Play Result' },
      { text: 'Olson grounded out to second.', type: 'Play Result' }, { text: 'Murphy struck out swinging.', type: 'Play Result' }, { text: 'Ozuna doubled to right, Riley scored.', type: 'Play Result', scoreValue: 1 },
      { text: 'Harris II flied out to center.', type: 'Play Result' }, { text: 'Arcia walked.', type: 'Play Result' }, { text: 'Strike Looking', type: 'Strike Looking' }, { text: 'Fried relieved Sale', type: 'Play Result' }],
  };
  const espn = u => {
    const m = /sports\/(\w+)\/([\w.-]+)\/(?:teams\/(\w+)\/)?(schedule|scoreboard|news|standings)/.exec(u); if (!m) return {};
    const [, sport, league, tid, what] = m;
    if (what === 'news') return { articles: [{ headline: 'Team news headline', published: new Date().toISOString() }] };
    if (what === 'standings') {             // two groups of four, with every followed team in one of them
      const ent = (id, i) => ({ team: { id, abbreviation: 'T' + id, displayName: 'Team ' + id, shortDisplayName: 'Team ' + id, logos: [] },
        stats: [{ name: 'wins', value: 10 - i, displayValue: String(10 - i) }, { name: 'losses', value: i + 2, displayValue: String(i + 2) }, { name: 'winPercent', displayValue: '.500' },
          { name: 'streak', displayValue: 'W1' }, { name: 'points', value: 30 - i, displayValue: String(30 - i) }, { name: 'overall', displayValue: (10 - i) + '-' + (i + 2) }, { name: 'vs. Conf.', displayValue: '3-1' }] });
      const grp = (name, ids) => ({ name, standings: { entries: ids.map(ent) } });
      return { name: 'League', children: [{ name: 'Big Conference', children: [grp('North', ['251', '290', '15', '1']), grp('South', ['2', '3', '4', '5'])] },
        grp('Other', ['6', '7', '8'])].concat(R() < .5 ? [] : [grp('Extra', ['9'])]) };
    }
    const team = (id, ab) => ({ id, abbreviation: ab, displayName: 'Team ' + ab, shortDisplayName: ab, color: pick(['bf5700', '011e41', 'a71930', '13274f', '00338d']), alternateColor: 'ffffff', logos: R() < .7 ? [{ href: 'https://a.espncdn.com/i/teamlogos/ncaa/500/' + id + '.png' }] : [] });
    const game = id => { const me = team(id, 'ME'), opp = team('999', 'OPP');
    const lp = Object.assign({ id: String(Math.floor(R() * 1e9)), team: { id: R() < .5 ? me.id : opp.id }, athletesInvolved: [{ jersey: '7' }, { jersey: '11' }, { jersey: '21' }] }, pick(ESPN_PLAYS[sport] || ESPN_PLAYS.football));
    lp.type = { text: lp.type };
    return { id: 'g' + league + id, date: new Date(Date.now() - 3600e3).toISOString(), weather: R() < .5 ? { displayValue: pick(['Rain', 'Partly sunny', 'Snow', 'Cloudy']) } : undefined, competitions: [{ venue: { fullName: 'Stadium', address: { city: pick(['Austin', 'Statesboro', '']), state: 'TX' }, indoor: R() < .3 }, competitors: [{ homeAway: 'home', team: me, score: '14' }, { homeAway: 'away', team: opp, score: '10' }],
      status: { type: { state: 'in', shortDetail: '3rd 8:42' } }, situation: { lastPlay: lp, possession: me.id, downDistanceText: '2nd & 7 at OPP 40', onFirst: R() < .5 ? {} : null, outs: 1, balls: 1, strikes: 2 } }] }; };
    if (what === 'schedule') { const ev = game(tid); return { team: ev.competitions[0].competitors[0].team, events: [ev] }; }
    return { events: ['251', '290', '15', '1'].map(game) };
  };

  await ctx.route('**/*', async r => {
    const req = r.request(), u = req.url(), m = req.method();
    if (u.startsWith('file:')) return r.continue();
    const lf = /unpkg\.com\/leaflet@1\.9\.4\/dist\/(.*)$/.exec(u);
    if (lf) { const f = path.join(LEAFLET, lf[1].split('?')[0]); if (fs.existsSync(f)) return r.fulfill({ body: fs.readFileSync(f), headers: { 'access-control-allow-origin': '*' }, contentType: f.endsWith('.css') ? 'text/css' : f.endsWith('.png') ? 'image/png' : 'application/javascript' }); }
    if (!st.net) return r.abort('internetdisconnected');
    const cors = { 'access-control-allow-origin': '*' };
    if (u.includes('art.example')) return r.fulfill({ body: ART, contentType: 'image/svg+xml' });
    if (u.includes('espncdn.com')) return R() < .8 ? r.fulfill({ body: PNG1, contentType: 'image/png', headers: cors }) : r.abort();
    if (/tile|arcgisonline|rainviewer\.com\/.*png/.test(u) && !u.includes('json')) return r.fulfill({ body: PNG1, contentType: 'image/png', headers: cors });
    if (u.includes('accounts.spotify.com/api/token')) return r.fulfill({ json: { access_token: 'x2', expires_in: 3600, refresh_token: 'x' }, headers: cors });
    if (u.includes('api.spotify.com')) {
      if (st.slowSp) await new Promise(f => setTimeout(f, 2500));
      if (st.mode === '401') return r.fulfill({ status: 401, json: { error: { status: 401, message: 'The access token expired' } }, headers: cors });
      if (st.mode === '429') return r.fulfill({ status: 429, json: { error: { status: 429 } }, headers: Object.assign({ 'retry-after': '2' }, cors) });
      if (st.mode === '500') return r.fulfill({ status: 502, body: 'Bad gateway', headers: cors });
      const path = u.replace(/^.*\/v1/, '');
      if (m === 'GET') {
        if (/^\/me\/player(\/currently-playing)?(\?|$)/.test(path)) return st.mode === 'idle' ? r.fulfill({ status: 204, body: '', headers: cors }) : r.fulfill({ json: playerJson(), headers: cors });
        if (path.startsWith('/me/player/devices')) return r.fulfill({ json: { devices: [{ id: 'd1', name: 'iPhone', type: 'Smartphone', is_active: true }] }, headers: cors });
        if (path.startsWith('/me/player/queue')) return r.fulfill({ json: { currently_playing: playerJson().item, queue: TRACKS.filter(t => !t.episode).map(t => ({ id: t.id, name: t.name, type: 'track', uri: 'spotify:track:' + t.id, duration_ms: t.dur, artists: [{ name: t.artist }], album: { images: t.noArt ? [] : [{ url: 'https://art.example/q.png' }] } })) }, headers: cors });
        if (path.startsWith('/me/player/recently-played')) return r.fulfill({ json: { items: TRACKS.slice(0, 4).map((t, i) => ({ played_at: new Date(Date.now() - i * 4e5).toISOString(), track: { id: t.id, name: t.name, uri: 'spotify:track:' + t.id, duration_ms: t.dur, artists: [{ name: t.artist }], album: { images: [] } } })) }, headers: cors });
        if (path.startsWith('/me/tracks')) return r.fulfill({ json: { items: TRACKS.slice(0, 5).map(t => ({ added_at: new Date().toISOString(), track: { id: t.id, name: t.name, uri: 'spotify:track:' + t.id, duration_ms: t.dur, artists: [{ name: t.artist }], album: { name: 'A', images: [] } } })), next: null, total: 5 }, headers: cors });
        if (path.startsWith('/me/tracks/contains') || path.startsWith('/me/library/contains')) return r.fulfill({ json: [R() < .5], headers: cors });
        if (path.startsWith('/me/top/')) return r.fulfill({ json: { items: TRACKS.slice(0, 4).map(t => ({ id: t.id, name: path.includes('artists') ? t.artist : t.name, uri: 'spotify:x:' + t.id, images: [], artists: [{ name: t.artist }], album: { images: [] }, duration_ms: t.dur, genres: [] })) }, headers: cors });
        if (path.startsWith('/me/playlists')) return r.fulfill({ json: { items: [{ id: 'pl1', name: 'Road Trip', uri: 'spotify:playlist:pl1', images: [], tracks: { total: 12 }, owner: { id: 'me' } }], next: null }, headers: cors });
        if (path.startsWith('/me')) return r.fulfill({ json: { id: 'me', display_name: 'Driver', product: 'premium', country: 'US' }, headers: cors });
        if (/^\/artists\/[^/]+\/albums/.test(path)) {   // New from your artists: a release or two from the last few weeks, some with only a year
          const d = n => new Date(Date.now() - n * 864e5).toISOString().slice(0, 10), single = /single/.test(path), aid = path.split('/')[2];
          return r.fulfill({ json: { items: R() < .3 ? [] : [{ id: 'nr' + aid + (single ? 's' : 'a'), uri: 'spotify:album:nr' + aid + (single ? 's' : 'a'), name: single ? 'A New Single With A Rather Long Title (Radio Edit)' : 'New Album', album_type: single ? 'single' : 'album', total_tracks: single ? 1 : 11, release_date: d(Math.floor(R() * 40)), release_date_precision: 'day', images: R() < .8 ? [{ url: 'https://art.example/nr.png', width: 300 }] : [], artists: [{ id: aid, name: 'Back Road Band' }] }, { id: 'old' + aid, uri: 'spotify:album:old' + aid, name: 'Old One', album_type: 'album', total_tracks: 9, release_date: '2019', release_date_precision: 'year', images: [], artists: [{ id: aid, name: 'Back Road Band' }] }] }, headers: cors });
        }
        if (/^\/albums\/[^/]+\/tracks/.test(path)) return r.fulfill({ json: { items: TRACKS.slice(0, 3).map(t => ({ id: t.id, name: t.name, uri: 'spotify:track:' + t.id, duration_ms: t.dur, artists: [{ name: t.artist }] })) }, headers: cors });
        if (path.startsWith('/search')) return r.fulfill({ json: { tracks: { items: TRACKS.slice(0, 3).map(t => ({ id: t.id, name: t.name, uri: 'spotify:track:' + t.id, duration_ms: t.dur, artists: [{ name: t.artist }], album: { images: [] } })) }, artists: { items: [] }, playlists: { items: [null] }, albums: { items: [] }, shows: { items: /show/.test(u) ? [null, { uri: 'spotify:show:s1', id: 's1', type: 'show', name: 'Truck Talk', publisher: 'Truck Talk Media', images: [{ url: 'https://art.example/s.png' }] }] : [] }, episodes: { items: /episode/.test(u) ? [{ uri: 'spotify:episode:e1', id: 'e1', type: 'episode', name: 'Episode 212: Talking About Trucks', release_date: '2026-12-01', images: [] }] : [] } }, headers: cors });
        return r.fulfill({ json: { items: [], tracks: { items: [] } }, headers: cors });
      }
      if (/\/pause/.test(path)) { st.pos = now(); st.playing = false; }
      else if (/\/play(\?|$)/.test(path)) { st.pos = now(); st.at = Date.now(); st.playing = true; }
      else if (/\/next/.test(path)) { st.track = pick(TRACKS); st.pos = 0; st.at = Date.now(); }
      else if (/\/previous/.test(path)) { st.pos = 0; st.at = Date.now(); }
      else if (/\/seek/.test(path)) { st.pos = +(/position_ms=(\d+)/.exec(path) || [, 0])[1]; st.at = Date.now(); }
      else if (/\/shuffle/.test(path)) st.shuffle = /state=true/.test(path);
      return r.fulfill({ status: 204, body: '', headers: cors });
    }
    if (u.includes('lrclib.net')) {   // the song asked for (the page also fetches the next songs' lyrics ahead of time)
      const qn = new URL(u).searchParams.get('track_name') || '';
      const t = TRACKS.find(x => x.name === qn) || TRACKS.find(x => qn && x.name.startsWith(qn)) || st.track;
      if (t.lyr === 'slow') await new Promise(f => setTimeout(f, 3000));
      if (t.lyr === 'none' || t.lyr === 'ovh' || t.episode) return r.fulfill({ status: 404, json: { code: 404, message: 'Failed to find specified track' }, headers: cors });
      const o = { id: 1, trackName: t.name, artistName: t.artist, albumName: 'Album', duration: t.dur / 1000, instrumental: false, syncedLyrics: t.lyr === 'plain' ? null : lrcFor(t), plainLyrics: lrcFor(t).replace(/\[[^\]]*\]/g, '') };
      return r.fulfill({ json: u.includes('/search') ? [o] : o, headers: cors });
    }
    if (u.includes('api.lyrics.ovh')) {   // words only, in its messy shape: Windows line ends, French heading, a blank after every line
      const ot = TRACKS.find(x => u.includes(encodeURIComponent(x.name))) || st.track;
      if (ot.lyr !== 'ovh') return r.fulfill({ status: 404, json: { error: 'No lyrics found' }, headers: cors });
      const words = ['Paroles de la chanson Only On Lyrics.ovh par Back Road Band'].concat(Array.from({ length: 24 }, (_, i) => ['Gravel under tires', 'Radio low and warm', 'Fields go by in silver', 'Riding out the storm'][i % 4] + (i % 8 === 7 ? '\r\n' : '')));
      return r.fulfill({ json: { lyrics: words.join('\r\n\r\n') }, headers: cors });
    }
    if (u.includes('api.mymemory.translated.net')) {   // lyric translation: one English line per line sent
      const q = new URL(u).searchParams.get('q') || '';
      return r.fulfill({ json: { responseStatus: 200, responseData: { translatedText: q.split('\n').map(l => 'EN ' + l.length + ' chars').join('\n') } }, headers: cors });
    }
    if (u.includes('api.rss2json.com')) {   // News: world feeds and local Bing / Google results; sometimes fails, empty or messy
      if (R() < .1) return r.abort();
      const feed = new URL(u).searchParams.get('rss_url') || '', g = /news\.google/.test(feed), bing = /bing\.com/.test(feed);
      const now = Date.now();
      const items = Array.from({ length: R() < .1 ? 0 : 10 }, (_, i) => ({
        title: (i % 4 === 0 ? 'A Very Long Headline About Something Happening Somewhere That Goes On And On Past The Edge Of The Card' : 'Headline ' + i + ' about town') + (g ? ' - ' + pick(['Statesboro Herald', 'WTOC', 'Associated Press', 'Fox News']) : ''),
        description: g ? '<a href="https://news.google.com/x">Headline</a>' : i % 3 === 0 ? '<p>First <b>paragraph</b> summary.</p><p>Second paragraph.</p>' : i % 3 === 1 ? '<img src="x.jpg"> ' + 'Long summary text '.repeat(40) : 'Short summary.',
        pubDate: new Date(now - i * 37 * 60e3).toISOString().slice(0, 19).replace('T', ' '),
        link: bing ? 'http://www.bing.com/news/apiclick.aspx?url=' + encodeURIComponent(pick(['https://www.msn.com/a', 'https://www.griceconnect.com/b'])) : 'https://example.com/' + i
      }));
      return r.fulfill({ json: { status: 'ok', items }, headers: cors });
    }
    if (u.includes('api.seatgeek.com')) {   // Shows: concerts for the artist asked about, sometimes another act, no time or a bad ID
      if (R() < .05) return r.fulfill({ status: 403, json: { status: 403 }, headers: cors });
      const q = new URL(u).searchParams.get('q') || '';
      const events = Array.from({ length: Math.floor(R() * 3) }, (_, i) => ({ datetime_utc: new Date(Date.now() + (i ? i * 9 * 864e5 : (1 + R() * 20) * 3600e3)).toISOString().slice(0, 19),
        id: 900 + i + q.length * 10, title: q + ' with Special Guests', url: 'https://seatgeek.com/e/' + i, time_tbd: R() < .2,
        datetime_local: new Date(Date.now() + (i ? i * 9 * 864e5 : (1 + R() * 20) * 3600e3)).toISOString().slice(0, 19),   // the first one today or tomorrow (leave-by line)
        venue: { name: 'Rupp Arena', city: 'Lexington', state: 'KY', location: R() < .7 ? { lat: start[0] + .03, lon: start[1] - .02 } : undefined },
        performers: [{ name: i === 2 ? q + ' Tribute' : q, image: R() < .7 ? 'https://art.example/p.png' : null }]
      }));
      return r.fulfill({ json: { events, meta: { total: events.length } }, headers: cors });
    }
    if (u.includes('raw.githubusercontent.com/PokemonTCG/')) {   // Pokémon: the set list and one set's cards; sometimes slow or failing
      if (R() < .08) return r.abort();
      if (u.endsWith('/sets/en.json')) return r.fulfill({ json: [['sv3pt5', '151', 'Scarlet & Violet', '2023/09/22'], ['base1', 'Base', 'Base', '1999/01/09'], ['swsh7', 'Evolving Skies', 'Sword & Shield', '2021/08/27'], ['svp', 'SV Black Star Promos', 'Scarlet & Violet', '2023/01/01'], ['odd', 'A Set With A Very Long Name That Wraps', 'Other', '2010/05/05']]
        .map(([id, name, series, releaseDate]) => ({ id, name, series, releaseDate, printedTotal: 40, total: 44, images: { logo: R() < .8 ? 'https://images.pokemontcg.io/' + id + '/logo.png' : undefined, symbol: 'https://images.pokemontcg.io/' + id + '/symbol.png' } })), headers: cors });
      const id = (/cards\/en\/([^/.]+)\.json/.exec(u) || [])[1] || 'x';
      const rar = id === 'odd' ? ['Promo'] : ['Common', 'Common', 'Common', 'Uncommon', 'Uncommon', 'Rare', 'Rare Holo', 'Double Rare', 'Illustration Rare', 'Special Illustration Rare', 'Hyper Rare', undefined];
      return r.fulfill({ json: Array.from({ length: 44 }, (_, i) => ({ id: id + '-' + (i + 1), name: i % 9 === 0 ? 'Pokémon With A Long Name ex' : 'Card ' + (i + 1), number: String(i + 1), rarity: rar[i % rar.length],
        supertype: i === 43 ? 'Energy' : 'Pokémon', subtypes: i === 43 ? ['Basic'] : ['Stage 1'], images: { small: 'https://images.pokemontcg.io/' + id + '/' + (i + 1) + '.png', large: 'https://images.pokemontcg.io/' + id + '/' + (i + 1) + '_hires.png' } })), headers: cors });
    }
    if (u.includes('api.tcgdex.net/v2/')) {   // Pokémon, Japanese sets: set list (GraphQL), a set's cards, rarities, one card, English matches
      if (R() < .08) return r.abort();
      const pth = new URL(u).pathname.replace('/v2/', ''), q = new URL(u).searchParams;
      const img = id => 'https://assets.tcgdex.net/ja/SV/' + id.split('-')[0] + '/' + id.split('-')[1];
      const cards = sid => Array.from({ length: 48 }, (_, i) => ({ id: sid + '-' + String(i + 1).padStart(3, '0'), localId: String(i + 1).padStart(3, '0'), name: i % 7 === 0 ? 'リザードンex' : i % 5 === 0 ? 'ハイパーボール' : 'ピカチュウ', image: i === 47 ? undefined : img(sid + '-' + String(i + 1).padStart(3, '0')) }));
      const RAR = ['Common', 'Uncommon', 'Rare', 'Double rare', 'Special illustration rare', 'None'];
      if (pth === 'graphql') return r.fulfill({ json: { data: { sets: [['SV2a', 'ポケモンカード151', '2023-06-16'], ['SV8a', 'テラスタルフェスex', '2024-12-06'], ['PMCG1', '拡張パック', '1996-10-20']].map(([id, name, releaseDate]) => ({ id, name, releaseDate, serie: { id: id[0] === 'S' ? 'SV' : 'PMCG' }, cardCount: { total: 48, official: 40 }, cards: id === 'PMCG1' ? cards(id).map(() => ({ image: null })) : cards(id).map(c => ({ image: c.image || null })) })) } }, headers: cors });
      if (pth === 'ja/rarities') return r.fulfill({ json: RAR, headers: cors });
      if (/^ja\/sets\//.test(pth)) { const sid = pth.split('/')[2]; return r.fulfill({ json: { id: sid, name: 'x', cardCount: { official: 40, total: 48 }, cards: cards(sid) }, headers: cors }); }
      if (pth === 'ja/cards') { const sid = (q.get('set.id') || '').replace('eq:', ''), rr = (q.get('rarity') || '').replace('eq:', ''); return r.fulfill({ json: cards(sid).filter((c, i) => RAR[sid === 'SV8a' && i % 2 ? 5 : i % 5] === rr), headers: cors }); }
      if (/^ja\/cards\//.test(pth)) { const id = decodeURIComponent(pth.split('/')[2]); return r.fulfill({ json: { id, localId: id.split('-')[1], name: 'ピカチュウ', category: R() < .7 ? 'Pokemon' : 'Trainer', dexId: R() < .8 ? [25] : undefined, hp: 60, attacks: [{ name: 'でんき', damage: 20, effect: 'コインを1回投げる。' }], effect: 'カードを2枚引く。' }, headers: cors }); }
      if (pth === 'en/cards') return r.fulfill({ json: R() < .2 ? [] : [{ id: 'sv03.5-025', localId: '025', name: 'Pikachu' }, { id: 'sv01-063', localId: '063', name: 'Pikachu ex' }], headers: cors });
      if (/^en\/cards\//.test(pth)) return r.fulfill({ json: { name: 'Pikachu', hp: 60, attacks: [{ name: 'Gnaw', damage: R() < .5 ? 20 : 30, effect: '' }], set: { name: '151' } }, headers: cors });
      return r.fulfill({ status: 404, json: {}, headers: cors });
    }
    if (u.includes('db.ygoprodeck.com/api/v7/')) {   // Yu-Gi-Oh!: the set list and one set's cards (old style, new style, all foil)
      if (R() < .08) return r.abort();
      if (u.includes('cardsets.php')) return r.fulfill({ json: [['Phantom Nightmare', 'PHNI', '2024-02-08'], ['Legend of Blue Eyes White Dragon', 'LOB', '2002-03-08'], ['Battles of Legend: Monstrous Revenge', 'BLMR', '2023-06-22'], ['Structure Deck: Test', 'SDT', '2020-01-01'], ['Future Set', 'FUT', '2099-01-01']]
        .map(([set_name, set_code, tcg_date]) => ({ set_name, set_code, tcg_date, num_of_cards: 60, set_image: R() < .8 ? 'https://images.ygoprodeck.com/images/sets/' + set_code + '.jpg' : undefined })), headers: cors });
      const set = decodeURIComponent((/cardset=([^&]+)/.exec(u) || [])[1] || ''), code = set === 'Phantom Nightmare' ? 'PHNI' : set.startsWith('Legend') ? 'LOB' : 'BLMR';
      const rar = code === 'PHNI' ? ['Common', 'Common', 'Common', 'Super Rare', 'Ultra Rare', 'Secret Rare', 'Quarter Century Secret Rare'] : code === 'LOB' ? ['Common', 'Common', 'Short Print', 'Rare', 'Super Rare', 'Ultra Rare', 'Secret Rare'] : ['Ultra Rare', 'Ultra Rare', 'Secret Rare'];
      return r.fulfill({ json: { data: Array.from({ length: 60 }, (_, i) => ({ id: 1000 + i, name: i % 8 === 0 ? 'A Monster With A Really Long Card Name' : 'Card ' + i, type: i % 3 ? 'Effect Monster' : 'Spell Card',
        humanReadableCardType: i % 3 ? 'Effect Monster' : 'Quick-Play Spell', desc: 'If this card is Summoned: you can draw 1 card. '.repeat(1 + i % 6), atk: i % 3 ? 1800 : undefined, def: i % 3 ? 1200 : undefined, level: i % 3 ? 4 : undefined, race: i % 3 ? 'Dragon' : 'Quick-Play', attribute: i % 3 ? 'DARK' : undefined,
        card_sets: [{ set_name: set, set_code: code + '-EN' + String(i).padStart(3, '0'), set_rarity: rar[i % rar.length], set_rarity_code: '(' + rar[i % rar.length].replace(/[^A-Z]/g, '') + ')' }, { set_name: 'Other Set', set_code: 'OTH-EN001', set_rarity: 'Common' }],
        card_images: [{ image_url: 'https://images.ygoprodeck.com/images/cards/' + (1000 + i) + '.jpg', image_url_small: 'https://images.ygoprodeck.com/images/cards_small/' + (1000 + i) + '.jpg' }] })) }, headers: cors });
    }
    if (u.includes('images.ygoprodeck.com')) return R() < .9 ? r.fulfill({ body: PNG1, contentType: 'image/png' }) : r.abort();
    if (u.includes('assets.tcgdex.net')) return R() < .9 ? r.fulfill({ body: PNG1, contentType: 'image/png', headers: cors }) : r.abort();
    if (u.includes('images.pokemontcg.io')) return R() < .9 ? r.fulfill({ body: PNG1, contentType: 'image/png', headers: cors }) : r.abort();
    if (u.includes('site.api.espn.com')) return r.fulfill({ json: espn(u), headers: cors });
    if (u.includes('open-meteo.com')) return r.fulfill({ json: meteo(u), headers: cors });
    if (u.includes('photon.komoot.io')) return r.fulfill({ json: photon(u), headers: cors });
    if (u.includes('router.project-osrm.org')) return r.fulfill({ json: osrm(u), headers: cors });
    if (/overpass/.test(u) && /amenity%3Dparking|amenity=parking/.test(r.request().postData() || '')) {   // parking near a destination: a garage, a lot, a customers-only lot, street parking
      const m = /around(?::|%3A)\d+(?:,|%2C)([-\d.]+)(?:,|%2C)([-\d.]+)/.exec(r.request().postData()) || [0, start[0], start[1]], a = +m[1], b = +m[2];
      return r.fulfill({ json: { elements: [{ type: 'way', id: 7, center: { lat: a + .002, lon: b + .001 }, tags: { amenity: 'parking', parking: 'multi-storey', name: 'Main Street Garage With A Long Name', fee: 'yes', capacity: '400' } },
        { type: 'node', id: 8, lat: a + .001, lon: b - .001, tags: { amenity: 'parking', parking: 'surface' } }, { type: 'node', id: 9, lat: a - .0005, lon: b, tags: { amenity: 'parking', access: 'customers', name: 'Kroger' } },
        { type: 'node', id: 10, lat: a, lon: b + .0003, tags: { amenity: 'parking', parking: 'street_side' } }] }, headers: cors });
    }
    if (/overpass/.test(u)) return r.fulfill({ json: { elements: [{ type: 'node', id: 1, lat: start[0] + .01, lon: start[1] + .01, tags: { amenity: 'fuel', name: 'Shell' } }] }, headers: cors });
    if (u.includes('geocoding.geo.census.gov') && /callback=([\w]+)/.test(u)) { const cb = /callback=([\w]+)/.exec(u)[1]; return r.fulfill({ body: cb + '(' + JSON.stringify({ result: { addressMatches: R() < .5 ? [] : [{ matchedAddress: '123 MAIN ST, LEXINGTON, KY, 40507', coordinates: { x: start[1] + .03, y: start[0] + .02 } }] } }) + ')', contentType: 'application/javascript' }); }
    if (u.includes('geocoding.geo.census.gov')) return r.fulfill({ json: { result: { geographies: { Counties: [{ NAME: 'Fayette County' }], States: [{ NAME: 'Kentucky' }] } } }, headers: cors });
    return r.abort();
  });

  const errs = [];
  p.on('pageerror', e => errs.push('pageerror: ' + (e.stack || e.message).split('\n').slice(0, 3).join(' | ')));
  p.on('console', msg => { if (msg.type() === 'error') { const t = msg.text(); if (!/Failed to load resource|net::ERR|status of 4\d\d|status of 5\d\d|ERR_INTERNET|ERR_FAILED/.test(t)) errs.push('console.error: ' + t.slice(0, 200)); } });
  p.on('dialog', d => { errs.push('dialog: ' + d.message().slice(0, 100)); d.dismiss().catch(() => {}); });

  const add = (kind, detail, ctxInfo) => {
    const key = kind + ' :: ' + detail;
    const it = issues[key] || (issues[key] = { kind, detail, count: 0, seeds: [], first: null });
    it.count++; if (!it.seeds.includes(seed)) it.seeds.push(seed);
    if (!it.first && process.env.SHOT) p.screenshot({ path: path.join(SHOTS, 'shot-' + seed + '-' + trail.length + '.png') }).catch(() => {});
    if (!it.first) it.first = { seed, W, H, layout, trail: trail.slice(-6), ctx: ctxInfo };
  };

  await p.goto(PAGE);
  if (process.env.TRACE0) { for (let i = 0; i < (+process.env.TN || 12); i++) { console.log('T', i * (+process.env.TS || 250), await p.evaluate(new Function(process.env.TRACE0))); await p.waitForTimeout(+process.env.TS || 250); } }
  else await p.waitForTimeout(2500);

  const visibleButtons = () => p.evaluate(skip => {
    const out = [];
    document.querySelectorAll('button, [role=button], .tile, #sideBtns > *').forEach(b => {
      if (!b.id || skip.includes(b.id) || b.disabled) return;
      const r = b.getBoundingClientRect(); if (r.width < 4 || r.height < 4) return;
      const x = r.left + r.width / 2, y = r.top + r.height / 2;
      if (x < 0 || y < 0 || x > innerWidth || y > innerHeight) return;
      const hit = document.elementFromPoint(x, y); if (!hit || !(hit === b || b.contains(hit))) return;
      out.push(b.id);
    });
    return out;
  }, [...SAFE_SKIP]);

  const geo = { lat: start[0], lon: start[1] };
  const actions = [
    [30, 'tap', async () => { const ids = await visibleButtons(); if (!ids.length) return 'none'; const id = pick(ids); await p.click('#' + id, { timeout: 2000 }); return id; }],
    [6, 'dock', async () => { const id = pick(['dkMap', 'dkHome', 'dkTruck', 'dkMore', 'playBtn', 'nextBtn', 'prevBtn', 'likeBtn']); const ok = await p.isVisible('#' + id); if (ok) await p.click('#' + id, { timeout: 2000 }).catch(e => 'blocked'); return id + (ok ? '' : ' (hidden)'); }],
    [5, 'closeAll', async () => { await p.evaluate(() => { for (const id of ['moreClose', 'queueClose', 'homeClose', 'histClose', 'likedClose', 'topClose', 'showClose', 'jamClose', 'sportsClose', 'tripsClose', 'truckClose', 'gridX', 'ytX', 'mapClose', 'edClose', 'alertClose', 'rpCancel']) { const b = document.getElementById(id); if (b && b.getClientRects().length) b.click(); } }); return ''; }],
    [4, 'drive', async () => { const sp = pick([0, 0, 5, 15, 28]); const hd = R() * 360; for (let i = 0; i < 4; i++) { geo.lat += sp * 1e-5 * Math.cos(hd * Math.PI / 180); geo.lon += sp * 1e-5 * Math.sin(hd * Math.PI / 180); await p.evaluate(([a, b, s, h]) => window.__geo(a, b, s, h), [geo.lat, geo.lon, sp, hd]); await p.waitForTimeout(250); } return 'speed ' + sp; }],
    [4, 'destination', async () => { if (!(await p.isVisible('#destInput'))) { if (await p.isVisible('#dkMap')) await p.click('#dkMap'); else return 'no map'; await p.waitForTimeout(600); } if (!(await p.isVisible('#destInput'))) return 'no dest box'; await p.fill('#destInput', pick(['Shell', 'Kroger', 'home', 'zzzz', '123 Main St'])); await p.press('#destInput', 'Enter'); await p.waitForTimeout(900); const res = await p.$$('#destResults button, .destRes, #destList button'); if (res.length) await res[0].click().catch(() => {}); return 'results ' + res.length; }],
    [3, 'track', async () => { st.track = pick(TRACKS); st.pos = R() < .3 ? Math.max(0, st.track.dur - 25000 + Math.floor(R() * 8000)) : Math.floor(R() * 30000); st.at = Date.now(); st.playing = R() < .85; return st.track.id + (st.pos > 30000 ? ' near end' : ''); }],
    [3, 'spotify', async () => { st.mode = pick(['ok', 'ok', 'ok', '401', '429', '500', 'idle']); st.slowSp = R() < .2; return st.mode + (st.slowSp ? ' slow' : ''); }],
    [2, 'net', async () => { st.net = !st.net; await ctx.setOffline(!st.net); return st.net ? 'online' : 'offline'; }],
    [3, 'resize', async () => { [W, H] = pick(VP); await p.setViewportSize({ width: W, height: H }); return W + 'x' + H; }],
    [2, 'background', async () => { await p.evaluate(() => window.__vis(true)); await p.waitForTimeout(400); await p.evaluate(() => window.__vis(false)); return ''; }],
    [3, 'wait', async () => { const ms = 800 + Math.floor(R() * 3000); await p.waitForTimeout(ms); return ms + 'ms'; }],
    [2, 'search', async () => { if (!(await p.isVisible('#searchInput'))) return 'hidden'; await p.fill('#searchInput', pick(['high', 'yoasobi', 'x', '', 'truck talk'])); await p.press('#searchInput', 'Enter'); return ''; }],
    [2, 'clip', async () => { await p.evaluate(c => { window.__clip = c; window.dispatchEvent(new Event('focus')); }, pick(['https://open.spotify.com/socialsession/abc123', 'https://open.spotify.com/track/xyz', 'hello'])); return ''; }],
    [1, 'reload', async () => { await p.reload(); await p.waitForTimeout(2000); return ''; }],
  ];
  const total = actions.reduce((a, x) => a + x[0], 0);

  for (let step = 0; step < STEPS; step++) {
    let r = R() * total, act = actions[0];
    for (const a of actions) { if ((r -= a[0]) < 0) { act = a; break; } }
    let what = '';
    try { what = await act[2](); } catch (e) { what = 'FAILED ' + e.message.split('\n')[0].slice(0, 120); }
    trail.push(act[1] + ' ' + what);
    if (process.env.DBG) console.log('  ', step, act[1], what);
    if (process.env.PROBE && process.env.PROBE.split(',').some(x => +x === step)) console.log('PROBE', step, JSON.stringify(await p.evaluate(new Function(process.env.PROBE_JS))));
    await p.waitForTimeout(150 + Math.floor(R() * 350));
    for (const e of errs.splice(0)) add('error', e.replace(/file:\/\/\/home\/user\/lyrics\/index\.html/g, 'index.html'), {});
    let s;
    try {
      s = await p.evaluate(() => {
        const out = {}, b = document.body, cl = b.classList, vw = innerWidth, vh = innerHeight;
        out.errs = window.__errs.splice(0);
        const vis = e => e && e.getClientRects().length && getComputedStyle(e).visibility !== 'hidden';
        const rect = e => { const r = e.getBoundingClientRect(); return [Math.round(r.left), Math.round(r.top), Math.round(r.right), Math.round(r.bottom)]; };
        out.state = { dock: cl.contains('dock'), map: cl.contains('mapOn'), grid: cl.contains('gridOn'), kar: cl.contains('karaoke'), yt: !document.getElementById('ytBox').hidden, more: document.getElementById('more').classList.contains('show'), panels: [...document.querySelectorAll('.show')].map(e => e.id).filter(Boolean) };
        const d = document.documentElement;
        if (scrollY || scrollX || d.scrollTop) out.pageScrolled = scrollY || d.scrollTop;
        if (d.scrollWidth > vw + 1) out.docScrollX = d.scrollWidth - vw;
        if (b.scrollHeight > vh + 2 && getComputedStyle(b).overflow !== 'hidden') out.docScrollY = b.scrollHeight - vh;
        const side = document.getElementById('side');
        if (cl.contains('dock') && vis(side) && !cl.contains('mapOn')) {
          if (side.scrollWidth > side.clientWidth + 1) out.dockOverX = side.scrollWidth - side.clientWidth;
          if (side.scrollHeight > side.clientHeight + 1) out.dockOverY = side.scrollHeight - side.clientHeight;
          const r = rect(side); if (r[2] > vw + 1 || r[3] > vh + 1 || r[0] < -1) out.dockOff = r;
        }
        // key controls inside the viewport
        out.off = [];
        for (const id of ['playBtn', 'nextBtn', 'prevBtn', 'likeBtn', 'dkMap', 'dkHome', 'dkTruck', 'dkMore', 'moreBtn', 'mlPlay', 'mlSkip', 'mlPrev', 'mapClose', 'recenterBtn', 'gridX', 'ytX', 'moreClose']) {
          const e = document.getElementById(id); if (!vis(e)) continue;
          const r = rect(e); if (r[2] - r[0] < 2) continue;
          const sc = !cl.contains('dock') && side.contains(e) && side.scrollHeight > side.clientHeight;   // reachable by scrolling the player column
          if (!sc && (r[0] < -1 || r[1] < -1 || r[2] > vw + 1 || r[3] > vh + 1)) out.off.push(id + ' ' + r.join(','));
        }
        // open panels must not run off screen or sit under the dock
        out.panelOff = [];
        document.querySelectorAll('.show').forEach(e => {
          if (!e.id || !vis(e)) return; const r = rect(e); if (r[2] - r[0] < 10) return;
          if (r[0] < -1 || r[2] > vw + 1 || r[3] > vh + 1 || r[1] < -1) out.panelOff.push(e.id + ' ' + r.join(','));
          if (cl.contains('dock') && vis(side) && !cl.contains('mapOn') && e.id !== 'more' && e.id !== 'side' && !side.contains(e)) { const sr = rect(side); if (r[3] > sr[1] + 2 && r[1] < sr[1]) out.panelOff.push(e.id + ' overlaps dock by ' + (r[3] - sr[1])); }
        });
        // a tappable control that something else is covering (only with nothing open on top)
        out.covered = [];
        const nothingOpen = !out.state.panels.filter(x => x !== 'side').length && !out.state.grid && !out.state.yt && document.getElementById('lyrEd').hidden && document.getElementById('results').hidden && document.getElementById('alertPanel').hidden && !(document.getElementById('rpBox') && !document.getElementById('rpBox').hidden);
        if (nothingOpen) for (const id of cl.contains('mapOn') ? ['mlPlay', 'mlSkip', 'mapClose'] : ['playBtn', 'nextBtn', 'dkMap', 'dkMore', 'moreBtn']) {
          const e = document.getElementById(id); if (!vis(e)) continue; const r = e.getBoundingClientRect(); if (r.width < 2) continue;
          const h = document.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2);
          if (h && h !== e && !e.contains(h)) out.covered.push(id + ' under ' + (h.id || h.className || h.tagName));
        }
        // the current lyric line should be on screen when lyrics are showing
        const ly = document.getElementById('lyrics'), cur = ly && ly.querySelector('p.current');
        if (vis(ly) && !cl.contains('mapOn')) { const lr = ly.getBoundingClientRect(); if (lr.bottom > vh + 2 && lr.height > 0) out.lyricsBoxOff = Math.round(lr.bottom - vh); }
        // (not while timing with Time them: the app keeps the next line to tap in the middle then, on purpose)
        if (cur && vis(ly) && !cl.contains('mapOn') && nothingOpen && typeof S !== 'undefined' && S.playing !== false && !(typeof TA !== 'undefined' && TA.on)) {
          const lr = ly.getBoundingClientRect(), r = cur.getBoundingClientRect();
          if (r.bottom < lr.top - 4 || r.top > lr.bottom + 4 || r.top > vh || r.bottom < 0) out.lyricOff = Math.round(r.top) + ' vs box ' + Math.round(lr.top) + '-' + Math.round(lr.bottom);
        }
        // text clipped in buttons in the dock
        out.clip = [];
        if (cl.contains('dock')) document.querySelectorAll('#side button, #dockApps button').forEach(e => { if (vis(e) && e.scrollWidth > e.clientWidth + 2 && getComputedStyle(e).overflow === 'hidden') out.clip.push(e.id); });
        // map: the lyric strip and the map should be on screen
        if (cl.contains('mapOn')) {
          const ml = document.getElementById('mapLyric'); if (vis(ml)) { const r = rect(ml); if (r[3] > vh + 1 || r[0] < -1 || r[2] > vw + 1) out.mapLyricOff = r.join(','); }
          const mv = document.getElementById('mapView'); if (vis(mv)) { const r = rect(mv); const bp = parseFloat(getComputedStyle(b).paddingBottom) || 0; if (r[3] < vh - 2 - bp || r[2] < vw - 2) out.mapNotFull = r.join(','); }
        }
        // the song shown should match what's playing
        out.title = (document.getElementById('title') || {}).textContent;
        return out;
      });
    } catch (e) { add('harness', 'evaluate failed: ' + e.message.split('\n')[0].slice(0, 100), {}); continue; }
    const stS = JSON.stringify(s.state);
    for (const e of s.errs) add('error', e.split('\n').slice(0, 3).join(' | ').replace(/file:\/\/\/home\/user\/lyrics\/index\.html/g, 'index.html'), {});
    if (s.docScrollX) add('layout', 'page scrolls sideways', { px: s.docScrollX, state: stS });
    if (s.dockOverX || s.dockOff) {   // gone 0.7 s later: a one-off flash while the layout re-fits, not a stuck layout
      const again = await p.evaluate(() => { const sd = document.getElementById('side'); return [sd.scrollWidth - sd.clientWidth, typeof fitK !== 'undefined' && fitK, typeof fitPending !== 'undefined' && fitPending]; });
      await p.waitForTimeout(700);
      const later = await p.evaluate(() => { const sd = document.getElementById('side'); return sd.scrollWidth - sd.clientWidth; });
      if (later <= 1) { add('layout', 'dock briefly too wide (fixed itself within 0.7 s)', { px: s.dockOverX, fitK: again[1], pending: again[2], state: stS }); s.dockOverX = 0; s.dockOff = null; s.off = s.off.filter(o => !/^dk/.test(o)); }
    }
    if (s.dockOverX) add('layout', 'dock content wider than dock', { px: s.dockOverX, state: stS });
    if (s.dockOverY) add('layout', 'dock content taller than dock', { px: s.dockOverY, state: stS });
    if (s.dockOff) add('layout', 'dock runs off screen', { r: s.dockOff, state: stS });
    for (const o of s.off) add('layout', 'control off screen: ' + o.split(' ')[0], { r: o, state: stS });
    for (const o of s.panelOff) add('layout', 'panel off screen/overlap: ' + o.split(' ')[0] + (o.includes('overlaps') ? ' overlaps dock' : ''), { r: o, state: stS });
    for (const o of s.covered) add('layout', 'control covered: ' + o, { state: stS });
    if (s.pageScrolled) add('layout', 'whole page scrolled', { px: s.pageScrolled, state: stS });
    if (s.lyricsBoxOff) add('lyrics', 'lyrics box runs past bottom of screen', { px: s.lyricsBoxOff, state: stS });
    if (s.lyricOff) { await p.waitForTimeout(700); s.lyricOff = await p.evaluate(() => { const ly = document.getElementById('lyrics'), c = ly.querySelector('p.current'); if (!c || document.body.classList.contains('mapOn')) return null; const lr = ly.getBoundingClientRect(), r = c.getBoundingClientRect(); return (r.bottom < lr.top - 4 || r.top > lr.bottom + 4) ? Math.round(r.top) + ' vs box ' + Math.round(lr.top) + '-' + Math.round(lr.bottom) + ' (after 700ms)' : null; }); }
    if (s.lyricOff) add('lyrics', 'current lyric line not on screen', { r: s.lyricOff, state: stS });
    for (const o of s.clip) add('layout', 'button text clipped: ' + o, { state: stS });
    if (s.mapLyricOff) add('map', 'map lyric strip off screen', { r: s.mapLyricOff });
    if (s.mapNotFull) add('map', 'map not full screen', { r: s.mapNotFull, state: stS });
    // Translation: a Spanish or Japanese song whose lyrics have been up for a step should show English under its lines
    const tr = await p.evaluate(id => { const ps = [...document.querySelectorAll('#lyrics p')]; return { id: S.id, on: XL.on, n: ps.length, tr: document.querySelectorAll('#lyrics p .tr').length, wrongSong: id !== S.id }; }, st.track.id).catch(() => null);
    if (tr && st.track.words && st.net && tr.on && tr.id === st.track.id && tr.n > 6) {
      if (trSeen === tr.id && !tr.tr) add('lyrics', 'no translation under a ' + st.track.words + ' song', { state: stS });
      trSeen = tr.id;
    } else trSeen = '';
  }
  if (process.env.DBG) { await p.screenshot({ path: path.join(SHOTS, 'sim-last-' + seed + '.png') }); console.log(await p.evaluate(() => [document.body.className, document.getElementById('title').textContent, S.lines.length, window.nat.slice(-5).join(' ')])); }
  await ctx.close();
}

(async () => {
  if (process.env.SHOT || process.env.DBG) fs.mkdirSync(SHOTS, { recursive: true });
  // CHROMIUM: path to a Chrome/Chromium to use instead of Playwright's own download (npx playwright install chromium)
  const browser = await chromium.launch(process.env.CHROMIUM ? { executablePath: process.env.CHROMIUM } : {});
  const issues = {};
  for (let s = FIRST; s < FIRST + COUNT; s++) {
    const t = Date.now();
    try { await runOne(s, browser, issues); } catch (e) { (issues['harness :: run crashed: ' + e.message.slice(0, 80)] = { kind: 'harness', detail: e.message.slice(0, 200), count: 1, seeds: [s] }); }
    console.log('seed', s, 'done', ((Date.now() - t) / 1000).toFixed(0) + 's', Object.keys(issues).length, 'issue kinds');
    fs.writeFileSync(OUT, JSON.stringify(issues, null, 1));
  }
  await browser.close();
})();
