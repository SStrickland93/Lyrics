// A month in the life of the app: persona-driven journeys (see README.md here, "Month of drives").
// Each persona gets its own browser profile (so storage builds up for the whole month), a screen, a layout,
// habits and music taste, and drives on a fake clock across 30 days. Every drive is a real page load with a
// list of goals (play a song by searching, navigate, talk to it, time lyrics, ...). Each goal is checked
// from what's on screen and what was sent to Spotify, and timed. Friction is written down as "pain".
// Usage: node month.js <firstPersona> <count> <outJson>      Env: CHROMIUM, DBG=1, DAYS (default 30), OKONLY=1, GOALS=name:weight,...
const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');
const FIRST = +process.argv[2] || 1, COUNT = +process.argv[3] || 1, OUT = process.argv[4] || 'month-out.json';
const DAYS = +process.env.DAYS || 30;
const PAGE = 'file://' + path.resolve(__dirname, '../../index.html');
const LEAFLET = path.dirname(require.resolve('leaflet/dist/leaflet.js'));
const ART = Buffer.from('<svg xmlns="http://www.w3.org/2000/svg" width="64" height="64"><rect width="64" height="64" fill="#c04bd6"/></svg>');
const PNG1 = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=', 'base64');
const DBG = !!process.env.DBG;
function rng(seed) { let s = seed >>> 0 || 1; return () => { s ^= s << 13; s >>>= 0; s ^= s >>> 17; s ^= s << 5; s >>>= 0; return s / 4294967296; }; }

/* ---------- people ---------- */
const TASTES = {
  country: ['Cody Range', 'Dusty Miles', 'Prairie Line', 'Hay Bale', 'Gravel Road Band', 'Tin Roof Choir'],
  rock: ['Iron Grave', 'The Long Roads', 'Static Kings', 'Brick & Mortar', 'Voltage Saints', 'Rust Belt'],
  hiphop: ['Lil Gravel', 'MC Asphalt', 'Big Beat Boys', 'Concrete Poet', 'Young Tollroad', 'DJ Exit 9'],
  pop: ['Neon Hearts', 'Sunny Vale', 'Bubble Gum Club', 'Mirror Ball', 'Glitter Lane', 'Candy Static'],
  latin: ['Los Caminos', 'Sol y Ruta', 'La Carretera', 'Mar Azul', 'Corazón Diesel', 'Noche Larga'],
  jpop: ['YOASOBI', 'Kaze Line', 'Sakura Drive', 'Tokyo Lights', 'Hoshi Road', 'Neon Kyoto'],
  podcast: ['Truck Talk', 'History Hour', 'True Crime Daily', 'Sports Pod', 'Tech Weekly', 'Comedy Hour'],
};
const TAGS = { country: 'country', rock: 'rock', hiphop: 'hip hop', pop: 'pop', latin: 'latin pop', jpop: 'j-pop', podcast: '' };
// Archetypes; 30 personas are drawn from these with different screens, settings and quirks.
const ARCH = [
  { kind: 'commuter', drives: [2, 0], wkend: .3, taste: ['rock', 'pop'], goals: { search: 3, controls: 4, home: 2, voice: 1, nav: 1, lyrics: 3, settings: .5 } },
  { kind: 'delivery driver', drives: [5, 2], wkend: .8, taste: ['hiphop', 'pop'], goals: { nav: 6, voice: 3, gas: 2, controls: 3, search: 1, settings: .3 } },
  { kind: 'road tripper', drives: [1, 1], wkend: 1, taste: ['country', 'rock'], goals: { nav: 4, stops: 2, weather: 1, offline: 2, controls: 2, home: 2, voice: 1 } },
  { kind: 'night shift', drives: [2, 0], wkend: .5, night: true, taste: ['rock', 'hiphop'], goals: { controls: 3, lyrics: 2, parked: 2, voice: 2, settings: .5 } },
  { kind: 'tinkerer', drives: [1, 1], wkend: .6, taste: ['pop', 'jpop'], goals: { settings: 3, explore: 4, lyrics: 3, timeThem: 2, wheel: 2, search: 2, home: 2 } },
  { kind: 'low-tech', drives: [1, 0], wkend: .4, taste: ['country'], slow: true, goals: { voice: 4, controls: 3, search: 1 } },
  { kind: 'sports fan', drives: [2, 0], wkend: .6, taste: ['rock', 'podcast'], goals: { sports: 3, controls: 2, search: 1, home: 1 } },
  { kind: 'podcast listener', drives: [2, 0], wkend: .2, taste: ['podcast'], goals: { controls: 3, home: 2, search: 2, voice: 1 } },
  { kind: 'karaoke singer', drives: [1, 1], wkend: .7, taste: ['pop', 'latin'], goals: { lyrics: 5, timeThem: 2, search: 3, controls: 2 } },
  { kind: 'truck owner', drives: [1, 1], wkend: .7, taste: ['country', 'rock'], goals: { truck: 4, nav: 1, controls: 2, home: 1 } },
];
function makePersona(n) {
  const R = rng(n * 7919 + 17), pick = a => a[Math.floor(R() * a.length)];
  const a = ARCH[(n - 1) % ARCH.length];
  const scr = pick([[800, 480], [960, 540], [960, 540], [1024, 600], [1280, 720]]);
  const p = {
    n, kind: a.kind, arch: a, W: scr[0], H: scr[1],
    layout: pick(['dock', 'dock', 'dock', 'split', 'centered']),
    native: R() < .85, // the Android app; otherwise a browser on a tablet
    voiceOk: R() < .75, // radio has a speech recognizer
    kb: Math.round(scr[1] * (.45 + R() * .2)), kbReports: R() < .6, // keyboard height; whether the radio reports it
    tz: pick(['America/New_York', 'America/Chicago', 'America/Denver', 'America/Los_Angeles']),
    free: n === 8 || n === 23, // Spotify Free: no remote control
    net: pick(['good', 'good', 'good', 'spotty', 'hotspot']),
    phoneDelay: Math.floor(R() * 12000), // phone takes this long to connect after the radio starts
    autoResume: R() < .7, // Spotify resumes on its own when the phone connects
    taste: a.taste, slow: !!a.slow, night: !!a.night,
    seed: n,
  };
  p.artists = [].concat(...p.taste.map(t => TASTES[t]));
  return p;
}

/* ---------- voice phrasings, by intent (natural ways people say things) ---------- */
const PHRASES = {
  next: ['next', 'skip', 'skip this song', 'next song please', 'play the next song', 'skip it', 'next track', 'change the song'],
  prev: ['previous', 'go back', 'play that again', 'last song', 'back one song', 'replay that song'],
  pause: ['pause', 'stop the music', 'pause the music', 'stop', 'hold on pause it'],
  play: ['play', 'resume', 'play music', 'start the music', 'keep playing'],
  like: ['like this song', 'save this song', 'i love this song', 'add this to my liked songs', 'like it'],
  what: ["what's playing", 'what song is this', 'who sings this', "what's this song called", 'who is this'],
  playSong: ['play {song}', 'play {song} by {artist}', 'put on {song}', 'play some {artist}', 'i want to hear {song}', 'play {artist}'],
  nav: ['navigate to kroger', 'take me to walmart', 'directions to the nearest gas station', 'go to home depot', 'take me home', 'navigate home', 'find a gas station', 'where is the closest walmart'],
  eta: ['how long until i get there', "what's my eta", 'when will i get there', 'how far is it'],
  vol: ['turn it up', 'volume down', 'turn the volume up', 'louder', 'turn it down a little'],
  more: ['more like this', 'play something like this', 'play similar songs'],
  mix: ['play my daily mix', 'play my {genre} mix', 'play my mix'],
  sleep: ['stop the music in 20 minutes', 'sleep timer 30 minutes', 'set a sleep timer for 15 minutes'],
  gas: ['find gas', 'gas station', 'i need gas', 'find food', 'coffee nearby'],
  speed: ["what's the speed limit", 'speed limit'],
};

/* ---------- one persona's month ---------- */
async function runPersona(P, browser, out) {
  const R = rng(P.seed * 2654435761), pick = a => a[Math.floor(R() * a.length)];
  const res = { persona: P.n, kind: P.kind, screen: P.W + 'x' + P.H, layout: P.layout, native: P.native, drives: 0, goals: {}, pain: [], errors: [], messages: {}, storage: [] };
  const shotDone = new Set();
  const pain = (cat, detail, extra) => { res.pain.push(Object.assign({ cat, detail, day: day.n, at: day.when }, extra || {})); if (DBG) console.log('    PAIN', cat, detail);
    const key = cat + detail.replace(/[^a-z]/gi, '').slice(0, 30);
    if (process.env.SHOT && !shotDone.has(key)) { shotDone.add(key); fs.mkdirSync(path.join(__dirname, 'out'), { recursive: true }); p.screenshot({ path: path.join(__dirname, 'out', 'm' + P.n + '-' + key + '.png') }).catch(() => {}); } };
  const goal = (g, ok, ms, note) => { const x = res.goals[g] || (res.goals[g] = { tries: 0, ok: 0, ms: [], notes: [] }); x.tries++; if (ok) x.ok++; if (ms != null) x.ms.push(ms); if (note) x.notes.push(note); };
  const day = { n: 0, when: '' };
  const ctx = await browser.newContext({ viewport: { width: P.W, height: P.H }, timezoneId: P.tz, userAgent: P.native ? 'Mozilla/5.0 (Linux; Android 10; Radio) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Mobile Safari/537.36 LyricsApp/58' : undefined });
  const p = await ctx.newPage();
  ctx.on('page', pg => { if (pg !== p) pg.close().catch(() => {}); });

  // what Spotify would say: the phone, its player and this person's library
  const mkTrack = (artist, i, extra) => Object.assign({ id: (artist + i).replace(/\W/g, '').toLowerCase(), name: (P.taste[0] === 'podcast' ? 'Episode ' + (100 + i) + ': ' : '') + ['Open Road', 'Night Drive', 'Hometown', 'Gasoline Heart', 'Mile Marker', 'Back Roads', 'Neon Sky', 'Static Love', 'Long Way Home', 'Rearview'][i % 10] + (i >= 10 ? ' ' + Math.floor(i / 10) : ''), artist, dur: 150000 + ((i * 37) % 120) * 1000, lyr: P.taste.includes('jpop') && i % 3 === 0 ? 'plain' : i % 9 === 0 ? 'none' : 'synced' }, extra || {});
  const LIB = []; P.artists.forEach((a, k) => { for (let i = 0; i < 8; i++) LIB.push(mkTrack(a, i + k, P.taste[0] === 'podcast' && TASTES.podcast.includes(a) ? { episode: true, lyr: 'none', dur: 2400000 } : null)); });
  const st = { track: pick(LIB), playing: true, pos: 0, at: Date.now(), net: true, mode: 'ok', device: true, bootAt: 0, vol: 50, calls: [], queue: [], liked: new Set(), playlists: {} };
  const now = () => st.pos + (st.playing ? Date.now() - st.at : 0);
  const advance = () => { if (now() >= st.track.dur) { st.track = st.queue.shift() || pick(LIB); st.pos = 0; st.at = Date.now(); } };
  const itemJson = t => t.episode
    ? { id: t.id, type: 'episode', uri: 'spotify:episode:' + t.id, name: t.name, duration_ms: t.dur, show: { name: t.artist, publisher: t.artist }, images: [{ url: 'https://art.example/e.png' }] }
    : { id: t.id, type: 'track', uri: 'spotify:track:' + t.id, name: t.name, duration_ms: t.dur, popularity: 60, artists: [{ name: t.artist, id: 'ar_' + t.artist.replace(/\W/g, '') }], album: { name: 'Album', id: 'al1', images: [{ url: 'https://art.example/a.png', width: 64, height: 64 }] } };
  const phoneUp = () => Date.now() - st.bootAt >= P.phoneDelay;
  const findTrack = q => {
    q = q.toLowerCase().replace(/\+/g, ' ').replace(/(track|artist):/g, '').replace(/"/g, '');
    const hits = LIB.filter(t => q.split(/\s+/).filter(w => w.length > 2).some(w => (t.name + ' ' + t.artist).toLowerCase().includes(w)));
    return (hits.length ? hits : LIB.slice(0, 0)).slice(0, 10);
  };
  const cors = { 'access-control-allow-origin': '*' };
  const MBTAG = name => { const k = Object.keys(TASTES).find(t => TASTES[t].includes(name)); return k && TAGS[k] ? [{ name: TAGS[k], count: 9 }] : []; };

  await ctx.route('**/*', async r => {
    const req = r.request(), u = decodeURIComponent(req.url()), m = req.method();
    if (u.startsWith('file:') || u.startsWith('data:')) return r.continue();
    const lf = /unpkg\.com\/leaflet@1\.9\.4\/dist\/(.*)$/.exec(u);
    if (lf) { const f = path.join(LEAFLET, lf[1].split('?')[0]); if (fs.existsSync(f)) return r.fulfill({ body: fs.readFileSync(f), headers: { 'access-control-allow-origin': '*' }, contentType: f.endsWith('.css') ? 'text/css' : f.endsWith('.png') ? 'image/png' : 'application/javascript' }); }
    if (!st.net) return r.abort('internetdisconnected');
    if (P.net === 'spotty' && R() < .04) return r.abort('timedout');
    if (u.includes('art.example')) return r.fulfill({ body: ART, contentType: 'image/svg+xml' });
    if (/tile|arcgisonline|basemaps|rainviewer\.com\/.*png/.test(u) && !u.includes('json')) return r.fulfill({ body: PNG1, contentType: 'image/png', headers: cors });
    if (u.includes('accounts.spotify.com/api/token')) return r.fulfill({ json: { access_token: 'x' + Date.now(), expires_in: 3600, refresh_token: 'x' }, headers: cors });
    if (u.includes('api.spotify.com')) {
      const sp = u.replace(/^.*\/v1/, '');
      st.calls.push(m + ' ' + sp.slice(0, 120));
      if (P.net === 'hotspot') await new Promise(f => setTimeout(f, 400 + R() * 900));
      if (st.mode === '429') return r.fulfill({ status: 429, json: { error: { status: 429 } }, headers: Object.assign({ 'retry-after': '20' }, cors) });
      if (st.mode === '500') return r.fulfill({ status: 503, body: 'upstream', headers: cors });
      advance();
      if (m === 'GET') {
        if (/^\/me\/player(\/currently-playing)?(\?|$)/.test(sp)) {
          if (!phoneUp() || !st.device) return r.fulfill({ status: 204, body: '', headers: cors });
          const t = st.track;
          return r.fulfill({ json: { is_playing: st.playing, progress_ms: Math.min(now(), t.dur - 500), shuffle_state: false, repeat_state: 'off', currently_playing_type: t.episode ? 'episode' : 'track', device: { id: 'd1', name: 'iPhone', type: 'Smartphone', volume_percent: st.vol, supports_volume: false, is_active: true }, item: itemJson(t), context: null }, headers: cors });
        }
        if (sp.startsWith('/me/player/devices')) return r.fulfill({ json: { devices: phoneUp() ? [{ id: 'd1', name: 'iPhone', type: 'Smartphone', is_active: st.device }] : [] }, headers: cors });
        if (sp.startsWith('/me/player/queue')) return r.fulfill({ json: { currently_playing: itemJson(st.track), queue: (st.queue.length ? st.queue : LIB.slice(0, 6)).map(itemJson) }, headers: cors });
        if (sp.startsWith('/me/player/recently-played')) return r.fulfill({ json: { items: LIB.slice(0, 12).map((t, i) => ({ played_at: new Date(Date.now() - i * 4e5).toISOString(), track: itemJson(t) })) }, headers: cors });
        if (sp.startsWith('/me/tracks/contains') || sp.startsWith('/me/library/contains')) { const ids = ((/(?:ids|uris)=([^&]*)/.exec(sp) || [, ''])[1]).split(','); return r.fulfill({ json: ids.map(i => st.liked.has(i.replace(/^spotify:\w+:/, ''))), headers: cors }); }
        if (sp.startsWith('/me/tracks')) return r.fulfill({ json: { items: LIB.filter(t => !t.episode).slice(0, 20).map(t => ({ added_at: new Date().toISOString(), track: itemJson(t) })), next: null, total: 20 }, headers: cors });
        if (sp.startsWith('/me/top/artists')) return r.fulfill({ json: { items: P.artists.slice(0, 10).map(a => ({ id: 'ar_' + a.replace(/\W/g, ''), name: a, uri: 'spotify:artist:ar_' + a.replace(/\W/g, ''), images: [], genres: [] })) }, headers: cors });
        if (sp.startsWith('/me/top/tracks')) return r.fulfill({ json: { items: LIB.filter(t => !t.episode).slice(0, 20).map(itemJson) }, headers: cors });
        if (sp.startsWith('/me/following')) return r.fulfill({ json: { artists: { items: [] } }, headers: cors });
        if (sp.startsWith('/me/playlists')) return r.fulfill({ json: { items: [{ id: 'pl1', name: 'Road Trip', uri: 'spotify:playlist:pl1', images: [], tracks: { total: 12 }, owner: { id: 'me' } }].concat(Object.keys(st.playlists).map(id => ({ id, name: st.playlists[id], uri: 'spotify:playlist:' + id, images: [], tracks: { total: 25 }, owner: { id: 'me' } }))), next: null }, headers: cors });
        if (sp.startsWith('/me/shows') || sp.startsWith('/me/episodes')) return r.fulfill({ json: { items: [] }, headers: cors });
        if (sp.startsWith('/me')) return r.fulfill({ json: { id: 'me', display_name: 'Driver', product: P.free ? 'free' : 'premium', country: 'US' }, headers: cors });
        if (sp.startsWith('/search')) { const q = (/q=([^&]*)/.exec(sp) || [, ''])[1]; const hits = findTrack(q); return r.fulfill({ json: { tracks: { items: hits.filter(t => !t.episode).map(itemJson) }, artists: { items: [] }, playlists: { items: [] }, albums: { items: [] }, shows: { items: [] }, episodes: { items: hits.filter(t => t.episode).map(itemJson) } }, headers: cors }); }
        if (sp.startsWith('/playlists/')) return r.fulfill({ json: { id: 'x', name: 'Mix', uri: 'spotify:playlist:x', images: [], owner: { id: 'me' }, tracks: { items: LIB.slice(0, 10).map(t => ({ track: itemJson(t) })), total: 10 }, items: { items: LIB.slice(0, 10).map(t => ({ item: itemJson(t), track: itemJson(t) })), total: 10 } }, headers: cors });
        if (sp.startsWith('/artists/') || sp.startsWith('/albums/')) return r.fulfill({ json: { id: 'a', name: 'Thing', images: [], items: [], tracks: { items: [] }, followers: { total: 100 } }, headers: cors });
        return r.fulfill({ json: { items: [], tracks: { items: [] } }, headers: cors });
      }
      // player commands
      if (/^\/me\/player\//.test(sp) || sp === '/me/player') {
        if (P.free && !/queue/.test(sp)) return r.fulfill({ status: 403, json: { error: { status: 403, message: 'Player command failed: Premium required', reason: 'PREMIUM_REQUIRED' } }, headers: cors });
        if (!phoneUp() || !st.device) return r.fulfill({ status: 404, json: { error: { status: 404, message: 'Player command failed: No active device found', reason: 'NO_ACTIVE_DEVICE' } }, headers: cors });
      }
      const body = req.postData() || '';
      if (/\/pause/.test(sp)) { st.pos = now(); st.playing = false; }
      else if (/^\/me\/player\/play/.test(sp)) {
        let j = {}; try { j = JSON.parse(body || '{}'); } catch (e) {}
        const uri = (j.uris && j.uris[0]) || (j.offset && j.offset.uri) || '';
        const t = uri && LIB.find(x => uri.endsWith(x.id));
        if (t) { st.track = t; st.pos = 0; } else if (j.context_uri) { st.track = pick(LIB); st.pos = 0; } else st.pos = now();
        st.at = Date.now(); st.playing = true;
      }
      else if (/\/next/.test(sp)) { st.track = st.queue.shift() || pick(LIB); st.pos = 0; st.at = Date.now(); }
      else if (/\/previous/.test(sp)) { st.pos = 0; st.at = Date.now(); }
      else if (/\/seek/.test(sp)) { st.pos = +(/position_ms=(\d+)/.exec(sp) || [, 0])[1]; st.at = Date.now(); }
      else if (/\/queue/.test(sp)) { const id = (/uri=spotify:track:([^&]*)/.exec(sp) || [])[1]; const t = LIB.find(x => x.id === id) || mkTrack('New Artist', LIB.length); st.queue.push(t); }
      else if (/^\/me\/(tracks|library)/.test(sp)) { const ids = ((/(?:ids|uris)=([^&]*)/.exec(sp) || [, ''])[1]).split(',').map(i => i.replace(/^spotify:\w+:/, '')).filter(Boolean); ids.forEach(i => m === 'DELETE' ? st.liked.delete(i) : st.liked.add(i)); }
      else if (m === 'POST' && /\/(me|users\/[^/]+)\/playlists/.test(sp)) { const id = 'gm' + Object.keys(st.playlists).length; let nm = 'Mix'; try { nm = JSON.parse(body).name; } catch (e) {} st.playlists[id] = nm; return r.fulfill({ status: 201, json: { id, uri: 'spotify:playlist:' + id, name: nm }, headers: cors }); }
      return r.fulfill({ status: 204, body: '', headers: cors });
    }
    if (u.includes('lrclib.net')) {
      const t = st.track;
      if (t.lyr === 'none' || t.episode) return r.fulfill({ status: 404, json: { code: 404 }, headers: cors });
      const n = Math.floor(t.dur / 5000), lines = [];
      for (let i = 0; i < n; i++) { const s = 3 + i * 5; lines.push('[' + String(Math.floor(s / 60)).padStart(2, '0') + ':' + String(s % 60).padStart(2, '0') + '.00]' + ['Headlights on the open road', 'Singing every word I know', 'Miles of quiet, nowhere to go', 'Keep on rolling till the glow'][i % 4]); }
      const o = { id: 1, trackName: t.name, artistName: t.artist, duration: t.dur / 1000, instrumental: false, syncedLyrics: t.lyr === 'plain' ? null : lines.join('\n'), plainLyrics: lines.join('\n').replace(/\[[^\]]*\]/g, '') };
      return r.fulfill({ json: u.includes('/search') ? [o] : o, headers: cors });
    }
    if (u.includes('musicbrainz.org')) { const nm = (/artist:"([^"]+)"/.exec(u.replace(/\+/g, ' ')) || [])[1] || ''; const tags = MBTAG(nm); return r.fulfill({ json: { artists: tags.length ? [{ name: nm, score: 100, tags }] : [] }, headers: cors }); }
    if (u.includes('api.lyrics.ovh')) return r.fulfill({ status: 404, json: { error: 'No lyrics found' }, headers: cors });
    if (u.includes('api.deezer.com')) {
      const cb = (/callback=([^&]+)/.exec(u) || [])[1] || 'cb';
      const q = (/q=([^&]+)/.exec(u.replace(/\+/g, ' ')) || [])[1];
      let o; if (q) o = { data: [{ id: q.replace(/ /g, '_'), name: q }] };
      else { const nm = ((/artist\/([^/]+)\//.exec(u) || [])[1] || '').replace(/_/g, ' '); const k = Object.keys(TASTES).find(t => TASTES[t].includes(nm)); o = { data: (k ? TASTES[k] : []).filter(x => x !== nm).map(name => ({ name })) }; }
      return r.fulfill({ body: cb + '(' + JSON.stringify(o) + ')', contentType: 'application/javascript' });
    }
    if (u.includes('open-meteo.com')) {
      if (u.includes('/elevation')) return r.fulfill({ json: { elevation: [312] }, headers: cors });
      const one = () => { const t0 = Math.floor(Date.now() / 3600e3) * 3600; const time = Array.from({ length: 48 }, (_, i) => /unixtime/.test(u) ? t0 + i * 3600 : new Date((t0 + i * 3600) * 1000).toISOString().slice(0, 16)); return { current: { temperature_2m: 48, weather_code: pick([0, 2, 3, 61, 71]), is_day: 1 }, hourly: { time, temperature_2m: time.map(() => 50), weather_code: time.map((_, i) => i % 7 ? 1 : 63), precipitation_probability: time.map((_, i) => i % 5 * 20), is_day: time.map(() => 1) }, daily: { temperature_2m_max: [60], temperature_2m_min: [40], sunrise: [], sunset: [] } }; };
      const lats = ((/latitude=([^&]*)/.exec(u) || [, '0'])[1]).split(',');
      return r.fulfill({ json: lats.length > 1 ? lats.map(one) : one(), headers: cors });
    }
    if (u.includes('photon.komoot.io')) {
      if (/reverse/.test(u)) return r.fulfill({ json: { features: [{ properties: { name: 'Main Street', street: 'Main Street', city: 'Springfield', state: 'Ohio' }, geometry: { coordinates: [geo.lon, geo.lat] } }] }, headers: cors });
      const q = ((/q=([^&]*)/.exec(u.replace(/\+/g, ' ')) || [, ''])[1]).trim();
      const names = /gas|fuel/i.test(q) ? ['Shell', 'Speedway', 'BP'] : q.length < 3 ? [] : [q.replace(/\b\w/g, c => c.toUpperCase()), q.replace(/\b\w/g, c => c.toUpperCase()) + ' Supercenter', q.replace(/\b\w/g, c => c.toUpperCase()) + ' Plaza'];
      return r.fulfill({ json: { features: names.map((nm, i) => ({ properties: { name: nm, street: 'Pike Rd', housenumber: String(100 + i), city: 'Springfield', state: 'OH', osm_key: 'shop', osm_value: 'supermarket' }, geometry: { coordinates: [geo.lon + .03 * (i + 1), geo.lat + .02 * (i + 1)] } })) }, headers: cors });
    }
    if (u.includes('router.project-osrm.org')) {
      const pts = /driving\/([^?]*)/.exec(u)[1].split(';').map(s => s.split(',').map(Number));
      const coords = []; for (let k = 0; k < pts.length - 1; k++) for (let i = 0; i <= 30; i++) coords.push([pts[k][0] + (pts[k + 1][0] - pts[k][0]) * i / 30, pts[k][1] + (pts[k + 1][1] - pts[k][1]) * i / 30]);
      const legs = pts.slice(1).map((q, k) => ({ duration: 720, distance: 9000, steps: [
        { maneuver: { type: 'depart', location: pts[k], bearing_after: 45 }, name: 'Main Street', distance: 3000, duration: 240, geometry: { coordinates: [pts[k], q] } },
        { maneuver: { type: 'turn', modifier: 'left', location: coords[15 + k * 31] }, name: 'Pike Road', ref: 'OH 4', distance: 6000, duration: 480, geometry: { coordinates: [pts[k], q] } },
        { maneuver: { type: 'arrive', location: q }, name: '', distance: 0, duration: 0, geometry: { coordinates: [q] } }] }));
      return r.fulfill({ json: { code: 'Ok', routes: [{ geometry: { coordinates: coords, type: 'LineString' }, legs, duration: 720 * legs.length, distance: 9000 * legs.length, weight: 1 }] }, headers: cors });
    }
    if (/overpass/.test(u)) return r.fulfill({ json: { elements: [{ type: 'node', id: 1, lat: geo.lat + .01, lon: geo.lon + .01, tags: { amenity: 'fuel', name: 'Shell', brand: 'Shell' } }, { type: 'node', id: 2, lat: geo.lat + .02, lon: geo.lon + .005, tags: { amenity: 'fast_food', name: "Wendy's" } }] }, headers: cors });
    if (u.includes('site.api.espn.com')) return r.fulfill({ json: { events: [], team: { displayName: 'Team', record: { items: [] } }, articles: [], sports: [] }, headers: cors });
    if (u.includes('geocoding.geo.census.gov') && /callback=([\w]+)/.test(u)) { const cb = /callback=([\w]+)/.exec(u)[1]; return r.fulfill({ body: cb + '({"result":{"addressMatches":[]}})', contentType: 'application/javascript' }); }
    if (u.includes('geocoding.geo.census.gov')) return r.fulfill({ json: { result: { geographies: { Counties: [{ NAME: 'Clark County' }], States: [{ NAME: 'Ohio' }] } } }, headers: cors });
    if (u.includes('api.weather.gov')) return r.fulfill({ json: { features: [] }, headers: cors });
    if (u.includes('sstrickland93.github.io') || u.includes('github')) return r.fulfill({ status: 404, body: '' });
    return r.abort();
  });

  const geo = { lat: 39.92 + R() * .1, lon: -83.8 + R() * .1 };
  await p.addInitScript(([P, geo0]) => {
    window.__errs = []; window.__msgs = []; window.__nat = [];
    addEventListener('error', e => window.__errs.push('error: ' + e.message));
    addEventListener('unhandledrejection', e => window.__errs.push('unhandledrejection: ' + (e.reason && (e.reason.message || e.reason))));
    if (P.native) {
      const rec = n => (...a) => { window.__nat.push(n); return ''; };
      window.LyricsNative = new Proxy({ radioVolume: () => JSON.stringify({ cur: 5, max: 40 }), setRadioVolume() {}, canListen: () => P.voiceOk, listen() { window.__nat.push('listen'); },
        speak: t => window.__msgs.push(['spoken', t, Date.now()]), clipText: () => '', setKeys() {}, keyboardCheck() { if (window.__kbOpen && P.kbReports) setTimeout(() => window.lyricsKeyboard && lyricsKeyboard(P.kb, 0, P.kb), 5); } },
        { get: (t, k) => k in t ? t[k] : (typeof k === 'string' ? rec(k) : undefined), has: () => true });
    }
    const watchers = new Map(); let wid = 0, last = null;
    const mk = (lat, lon, speed, heading) => ({ coords: { latitude: lat, longitude: lon, accuracy: 8, speed, heading, altitude: null, altitudeAccuracy: null }, timestamp: Date.now() });
    window.__geo = (lat, lon, speed, heading) => { last = mk(lat, lon, speed, heading); watchers.forEach(f => { try { f(last); } catch (e) { window.__errs.push('geo: ' + e.message); } }); };
    const g = { getCurrentPosition: ok => setTimeout(() => ok(last || mk(geo0.lat, geo0.lon, 0, null)), 50), watchPosition: ok => { const id = ++wid; watchers.set(id, ok); setTimeout(() => ok(last || mk(geo0.lat, geo0.lon, 0, null)), 50); return id; }, clearWatch: id => watchers.delete(id) };
    Object.defineProperty(navigator, 'geolocation', { get: () => g });
    // everything shown to the person as a message
    document.addEventListener('DOMContentLoaded', () => {
      const watch = ['status', 'net', 'vcBar', 'mapNote', 'homeNote', 'setupError', 'edMsg', 'gmNote'];
      new MutationObserver(() => {
        for (const id of watch) { const e = document.getElementById(id); if (!e) continue; const t = (e.innerText || e.textContent || '').trim(); if (t && e.getClientRects().length && e.__last !== t) { e.__last = t; window.__msgs.push([id, t.slice(0, 160), Date.now()]); } }
      }).observe(document.body, { subtree: true, childList: true, characterData: true, attributes: true, attributeFilter: ['hidden', 'class'] });
    });
  }, [P, geo]);
  const errs = [];
  p.on('pageerror', e => errs.push((e.message || '').split('\n')[0].slice(0, 160)));
  p.on('dialog', d => { errs.push('dialog: ' + d.message().slice(0, 80)); d.dismiss().catch(() => {}); });

  // helpers
  const sleep = ms => p.waitForTimeout(ms);
  const vis = sel => p.isVisible(sel).catch(() => false);
  const until = async (fn, ms, step) => { const t0 = Date.now(); while (Date.now() - t0 < ms) { try { if (await fn()) return Date.now() - t0; } catch (e) {} await sleep(step || 150); } return -1; };
  const taps = { n: 0 };
  // tap like a finger: center of the element, if it's on screen and not covered
  const tap = async (sel, why) => {
    const r = await p.evaluate(sel => { const e = document.querySelector(sel); if (!e || !e.getClientRects().length) return { miss: 'not shown' };
      // inside a scrolling list, a person scrolls to it first
      let sc = e.parentElement; while (sc && sc !== document.body && !/(auto|scroll)/.test(getComputedStyle(sc).overflowY + getComputedStyle(sc).overflowX)) sc = sc.parentElement;
      if (sc && sc !== document.body) { const b0 = e.getBoundingClientRect(), s0 = sc.getBoundingClientRect(), dock = document.getElementById('side'); const lim = Math.min(s0.bottom, document.body.classList.contains('dock') && dock && dock.getClientRects().length ? dock.getBoundingClientRect().top : innerHeight);
        if (b0.bottom > lim || b0.top < s0.top || b0.right > s0.right || b0.left < s0.left) { e.scrollIntoView({ block: 'center', inline: 'center' }); } }
      const b = e.getBoundingClientRect(); const x = b.left + b.width / 2, y = b.top + b.height / 2;
      if (x < 0 || y < 0 || x > innerWidth || y > innerHeight) return { miss: 'off screen', b: [b.left, b.top, b.width, b.height].map(Math.round) };
      const h = document.elementFromPoint(x, y); if (h && h !== e && !e.contains(h)) return { miss: 'covered by ' + (h.id || h.className || h.tagName), b: [b.left, b.top].map(Math.round) };
      return { x, y, w: b.width, h: b.height }; }, sel);
    if (r.miss) { if (why) pain('tap', why + ': ' + sel + ' ' + r.miss); return false; }
    if (r.w < 40 || r.h < 40) res.small = (res.small || {}), res.small[sel] = Math.round(Math.min(r.w, r.h));
    taps.n++; await p.mouse.click(r.x, r.y); return true;
  };
  const typeSlow = async (sel, text) => { for (const c of text) { await p.type(sel, c); await sleep(P.slow ? 380 : 140); } };
  const kbOpen = async on => { await p.evaluate(([on, P]) => { window.__kbOpen = on; if (P.native && P.kbReports) window.lyricsKeyboard && lyricsKeyboard(on ? P.kb : 0, 0, on ? P.kb : 0); }, [on, P]); };
  // is the thing reachable with the keyboard up (the keyboard covers the bottom P.kb px whether or not the app knows)
  const aboveKb = sel => p.evaluate(([sel, kb]) => { const e = document.querySelector(sel); if (!e || !e.getClientRects().length) return false; const b = e.getBoundingClientRect(); return b.top + Math.min(b.height, 40) <= innerHeight - kb; }, [sel, P.kb]);
  const shown = () => p.evaluate(() => ({ title: (document.getElementById('title') || {}).textContent || '', lines: document.querySelectorAll('#lyrics p').length, cur: !!document.querySelector('#lyrics p.current'), map: document.body.classList.contains('mapOn') }));
  const song = () => st.track;
  const gps = async (speed, n, heading) => { for (let i = 0; i < n; i++) { geo.lat += speed * 1e-5 * Math.cos(heading); geo.lon += speed * 1e-5 * Math.sin(heading); await p.evaluate(([a, b, s, h]) => window.__geo(a, b, s, h), [geo.lat, geo.lon, speed, heading * 180 / Math.PI]); await sleep(300); } };
  const closeThings = () => p.evaluate(() => { for (const id of ['moreClose', 'queueClose', 'homeClose', 'histClose', 'likedClose', 'topClose', 'showClose', 'jamClose', 'sportsClose', 'tripsClose', 'truckClose', 'gridX', 'alertClose', 'edClose']) { const b = document.getElementById(id); if (b && b.getClientRects().length) b.click(); } if (document.body.classList.contains('mapOn')) document.getElementById('mapClose').click(); });

  /* ---------- goals ---------- */
  const G = {};
  // start the truck: page loads, phone connects, music should show (and resume)
  G.boot = async () => {
    st.bootAt = Date.now(); st.device = true; st.playing = P.autoResume; st.pos = Math.floor(R() * 60000); st.at = Date.now(); st.calls = [];
    const t0 = Date.now();
    await p.goto(PAGE, { waitUntil: 'domcontentloaded' }).catch(e => pain('boot', 'page failed to load: ' + e.message.slice(0, 60)));
    const ok = await until(async () => (await shown()).title.includes(song().name.slice(0, 12)), 20000, 250);
    if (ok < 0) { const s = await shown(); pain('boot', 'song never showed after starting (' + (P.autoResume ? 'phone resumed' : 'phone connected, nothing playing') + ')', { title: s.title, status: await p.textContent('#status').catch(() => '') });
      if (!P.autoResume) { // the person presses play
        const tp = Date.now(); await tap('#playBtn', 'press play to start music'); const ok2 = await until(async () => (await shown()).title.includes(song().name.slice(0, 12)), 8000);
        goal('start music by pressing play', ok2 >= 0, ok2 >= 0 ? Date.now() - tp : null, ok2 < 0 ? 'play did nothing visible; calls: ' + st.calls.filter(c => !c.startsWith('GET')).slice(-3).join(' | ') : '');
      }
    }
    goal('see song on start', ok >= 0, ok >= 0 ? ok : null);
    if (ok >= 0 && ok - P.phoneDelay > 6000) pain('boot', 'song showed ' + Math.round((ok - P.phoneDelay) / 1000) + ' s after the phone connected');
    if (!song().episode && song().lyr === 'synced') {
      const ly = await until(async () => (await shown()).cur, 8000);
      goal('lyrics show on start', ly >= 0, ly >= 0 ? ly : null);
    }
  };
  G.search = async () => {
    const want = pick(LIB.filter(t => !t.episode).length ? LIB.filter(t => !t.episode) : LIB);
    const q = R() < .5 ? want.name : want.artist;
    const t0 = Date.now(); taps.n = 0;
    if (!(await tap('#searchInput', 'open search'))) { goal('play a song by searching', false); return; }
    await kbOpen(true);
    await typeSlow('#searchInput', q.toLowerCase());
    const got = await until(() => p.evaluate(() => document.querySelectorAll('#results .res').length > 0), 6000);
    if (got < 0) { const msg = await p.textContent('#results').catch(() => ''); pain('search', 'no results for "' + q + '"' + (msg ? ' (shown: ' + msg.slice(0, 80) + ')' : '')); await kbOpen(false); await closeThings(); goal('play a song by searching', false); return; }
    // can they see a result above the keyboard? if not, wait (the app may close the keyboard), else press Search
    let reach = await aboveKb('#results .res');
    if (!reach) {
      const w = await until(async () => !(await p.evaluate(() => document.activeElement && document.activeElement.id === 'searchInput')), 4000);
      if (w >= 0) { await kbOpen(false); reach = true; pain('search', 'results were under the keyboard until it closed by itself (' + (w / 1000).toFixed(1) + ' s)', { minor: true }); }
      else { pain('search', 'results hidden under the keyboard; had to press Search'); await p.press('#searchInput', 'Enter'); await kbOpen(false); await sleep(300); reach = await aboveKb('#results .res'); }
    }
    await kbOpen(false);
    const rows = await p.$$eval('#results .res', els => els.map(e => e.textContent));
    const idx = rows.findIndex(t => t.includes(want.name));
    if (idx < 0) pain('search', 'wanted song not in results for "' + q + '"');
    const okTap = await tap('#results .res:nth-child(' + (Math.max(0, idx) + 1) + ')', 'tap search result');
    const played = okTap && (await until(async () => (await shown()).title.includes(st.track.name.slice(0, 12)) && st.calls.some(c => c.startsWith('PUT /me/player/play')), 6000)) >= 0;
    goal('play a song by searching', played, played ? Date.now() - t0 : null, taps.n + ' taps');
    if (played && taps.n > 3) pain('search', taps.n + ' taps to play a searched song');
    await closeThings();
  };
  G.controls = async () => {
    const before = st.track.id; st.calls = [];
    const ok = await tap(P.layout === 'dock' || await vis('#nextBtn') ? '#nextBtn' : '#mlSkip', 'skip song');
    const changed = ok && (await until(async () => st.track.id !== before && (await shown()).title.includes(st.track.name.slice(0, 12)), 5000)) >= 0;
    goal('skip a song', changed, null, changed ? '' : 'calls: ' + st.calls.filter(c => !c.startsWith('GET')).join(','));
    if (R() < .5) {
      const okL = await tap('#likeBtn', 'like song');
      const liked = okL && (await until(() => p.evaluate(() => document.getElementById('likeBtn').classList.contains('on') || document.getElementById('likeBtn').getAttribute('aria-pressed') === 'true'), 4000)) >= 0;
      goal('like a song', liked && st.liked.size > 0, null, liked ? '' : 'heart did not fill' + (st.liked.size ? '' : '; nothing saved'));
    }
    if (R() < .4) { const okP = await tap('#playBtn', 'pause'); const paused = okP && (await until(() => !st.playing, 3000)) >= 0; goal('pause', paused); if (paused) { await sleep(800); await tap('#playBtn', 'resume'); goal('resume', (await until(() => st.playing, 3000)) >= 0); } }
  };
  G.lyrics = async () => {
    // watch lyrics through a song change: current line should follow
    const s0 = await shown();
    if (song().episode) return;
    if (song().lyr !== 'synced') { if (!s0.lines) pain('lyrics', 'no lyrics and ' + (song().lyr === 'plain' ? 'plain-only lyrics not shown' : 'nothing explains why'), { minor: song().lyr === 'none' }); return; }
    const ok = await until(async () => (await shown()).cur, 6000);
    goal('follow lyrics', ok >= 0);
    if (ok >= 0) { const a = await p.evaluate(() => { const c = document.querySelector('#lyrics p.current'), l = document.getElementById('lyrics'); const r = c.getBoundingClientRect(), b = l.getBoundingClientRect(); return r.top >= b.top - 2 && r.bottom <= b.bottom + 2 && r.bottom <= innerHeight; }); if (!a) pain('lyrics', 'current line not on screen'); }
  };
  G.timeThem = async () => {
    if (song().episode || song().lyr === 'none') return;
    if (!(await tap('#edBtn', 'open lyrics editor'))) return goal('time lyrics (tap along)', false);
    await sleep(500);
    if (!(await tap('#edTime', 'start Time them'))) { await closeThings(); return goal('time lyrics (tap along)', false, null, await p.textContent('#edMsg').catch(() => '')); }
    const on = await until(() => vis('#taBar'), 3000);
    if (on < 0) { pain('lyrics', 'Time them did not start: ' + (await p.textContent('#edMsg').catch(() => ''))); await closeThings(); return goal('time lyrics (tap along)', false); }
    for (let i = 0; i < 6; i++) { await tap('#taTap', 'tap along'); await sleep(900); }
    const covered = await p.evaluate(() => { const n = document.querySelector('#lyrics p[data-next]'), bar = document.getElementById('taBar'); if (!n) return 'no next line marked'; const a = n.getBoundingClientRect(), b = bar.getBoundingClientRect(); return a.bottom > b.top && a.top < b.bottom ? 'next line under the tap bar' : ''; });
    if (covered) pain('lyrics', 'Time them: ' + covered);
    await tap('#taStop', 'stop timing');
    goal('time lyrics (tap along)', true);
    await closeThings();
  };
  G.home = async () => {
    const t0 = Date.now();
    if (!(await tap(P.layout === 'dock' ? '#dkHome' : '#homeBtn', 'open Home')) && !(await (async () => { await tap('#dkMore'); await sleep(300); return tap('#homeBtn', 'open Home from grid'); })())) return goal('play from Home', false);
    const got = await until(() => p.evaluate(() => document.querySelectorAll('#homeBody .hcard').length > 0), 12000);
    if (got < 0) { pain('home', 'Home stayed empty: ' + (await p.textContent('#homeBody').catch(() => '')).slice(0, 100)); await closeThings(); return goal('play from Home', false); }
    if (got > 5000) pain('home', 'Home took ' + (got / 1000).toFixed(1) + ' s to show anything', { minor: true });
    const mix = await p.$$eval('#homeBody .hcard', els => els.map(e => e.className + '|' + e.textContent.slice(0, 40)));
    res.mixSeen = Math.max(res.mixSeen || 0, mix.filter(x => /foryou/.test(x)).length);
    const which = mix.findIndex(x => /foryou/.test(x));
    st.calls = [];
    const okTap = await tap('#homeBody .hcard:nth-of-type(' + (which >= 0 ? which + 1 : 1) + ')', 'tap a Home card');
    // a card opens a page; find its Play button
    const pg = await until(() => p.$('#homeBody [data-act="play"]').then(Boolean), 6000);
    if (pg >= 0) await tap('#homeBody [data-act="play"]', 'press Play on the playlist page');
    else if (!st.calls.some(c => c.startsWith('PUT /me/player/play'))) pain('home', 'opened a card but found no Play button: ' + ((await p.textContent('#homeBody').catch(() => '')) || '').slice(0, 80));
    const played = okTap && (await until(() => st.calls.some(c => c.startsWith('PUT /me/player/play')), 5000)) >= 0;
    goal('play from Home', played, played ? Date.now() - t0 : null);
    await closeThings();
  };
  G.nav = async (dest) => {
    dest = dest || pick(['kroger', 'walmart', 'home depot', 'target', 'starbucks', 'lowes', 'costco']);
    const t0 = Date.now(); taps.n = 0;
    if (!(await tap(P.layout === 'dock' ? '#dkMap' : '#mapsBtn', 'open map'))) return goal('start a route', false);
    const mapUp = await until(() => vis('#destInput'), 8000);
    if (mapUp < 0) { pain('nav', 'map search box never appeared'); await closeThings(); return goal('start a route', false); }
    await tap('#destInput', 'tap destination box'); await kbOpen(true);
    await typeSlow('#destInput', dest);
    const got = await until(() => p.evaluate(() => document.querySelectorAll('#destResults [data-i]').length > 0), 7000);
    if (got < 0) { pain('nav', 'no places found for "' + dest + '": ' + (await p.textContent('#destResults').catch(() => '')).slice(0, 80)); await kbOpen(false); await closeThings(); return goal('start a route', false); }
    let reach = await aboveKb('#destResults [data-i]');
    if (!reach) { pain('nav', 'place results under the keyboard; had to press Enter/close keyboard'); await p.press('#destInput', 'Enter'); await sleep(200); await p.evaluate(() => document.activeElement && document.activeElement.blur()); }
    await kbOpen(false);
    await tap('#destResults [data-i="0"]', 'pick a place');
    const routed = await until(async () => ((await p.textContent('#etaTime').catch(() => '')) || '').trim().length > 0 && await vis('#tripCard'), 8000);
    goal('start a route', routed >= 0, routed >= 0 ? Date.now() - t0 : null, taps.n + ' taps');
    if (routed < 0) { pain('nav', 'route never showed for "' + dest + '": ' + ((await p.textContent('#mapNote').catch(() => '')) || '')); await closeThings(); return; }
    // drive it: the turn card and lyric strip must stay on screen and readable
    await gps(25, 8, Math.PI / 4);
    const look = await p.evaluate(() => { const o = []; const chk = id => { const e = document.getElementById(id); if (!e || !e.getClientRects().length) return; const r = e.getBoundingClientRect(); if (r.bottom > innerHeight + 1 || r.right > innerWidth + 1 || r.top < -1) o.push(id + ' off screen'); };
      ['tripCard', 'mapLyric', 'mlPlay', 'mlSkip', 'mapClose', 'etaTurn'].forEach(chk);
      const tc = document.getElementById('tripCard'), ml = document.getElementById('mapLyric');
      if (tc && ml && tc.getClientRects().length && ml.getClientRects().length) { const a = tc.getBoundingClientRect(), b = ml.getBoundingClientRect(); if (a.bottom > b.top + 2 && a.top < b.bottom && a.right > b.left && a.left < b.right) o.push('trip card overlaps lyric strip'); }
      const turn = (document.getElementById('etaTurn') || {}).textContent || ''; if (!turn.trim()) o.push('no next-turn text while driving');
      return o; });
    look.forEach(x => pain('nav', x));
    // song controls while navigating
    const before = st.track.id; await tap('#mlSkip', 'skip on map'); goal('skip a song on the map', (await until(() => st.track.id !== before, 4000)) >= 0);
    if (R() < .5) { await tap('#endBtn', 'end route') || await p.evaluate(() => { MAP.stops = []; tripChanged(); }); }
    await tap('#mapClose', 'close map');
  };
  G.stops = async () => { await G.nav('kroger'); };
  G.gas = async () => {
    await tap(P.layout === 'dock' ? '#dkMap' : '#mapsBtn', 'open map'); await until(() => vis('#destInput'), 6000);
    await tap('#destInput', 'tap destination box'); await sleep(400);
    if (!(await tap('#destResults [data-ahead="gas"]', 'Gas button'))) { await closeThings(); return goal('find gas', false); }
    const ok = await until(() => p.evaluate(() => /Shell/.test((document.getElementById('destResults') || {}).innerText || '') || /Shell/.test((document.getElementById('tripCard') || {}).innerText || '')), 8000);
    if (ok < 0) pain('nav', 'Gas showed no stations: ' + ((await p.textContent('#destResults').catch(() => '')) || '').slice(0, 80));
    goal('find gas', ok >= 0);
    await closeThings();
  };
  G.voice = async () => {
    if (!(await vis('#micBtn'))) { if (P.native && P.voiceOk) pain('voice', 'mic button missing'); return; }
    const intents = Object.keys(PHRASES).filter(k => k !== 'speed' || R() < .3);
    for (let k = 0; k < 3; k++) {
      const intent = pick(intents); const want = pick(LIB.filter(t => !t.episode).length ? LIB.filter(t => !t.episode) : LIB);
      const phrase = pick(PHRASES[intent]).replace('{song}', want.name.toLowerCase()).replace('{artist}', want.artist.toLowerCase()).replace('{genre}', TAGS[P.taste[0]] || 'rock');
      st.calls = []; const before = st.track.id;
      await tap('#micBtn', 'tap mic');
      await sleep(400);
      const t0 = Date.now();
      await p.evaluate(ph => window.lyricsVoice('result', JSON.stringify([ph])), phrase);
      await sleep(1800);
      const bar = (await p.textContent('#vcBar').catch(() => '')) || '';
      const spoken = (await p.evaluate(() => window.__msgs.filter(m => m[0] === 'spoken').slice(-1).map(m => m[1]))).join('');
      const said = spoken || bar;
      const notUnderstood = /can't do that yet|didn't catch/i.test(said);
      let ok = !notUnderstood;
      if (intent === 'next' && ok) ok = st.track.id !== before;
      if (intent === 'playSong' && ok) ok = /play/.test(st.calls.join(' ')) && !/couldn't find/i.test(said);
      if (intent === 'nav' && ok) ok = !/couldn't|isn't set|need your location/i.test(said);
      goal('voice: ' + intent, ok, ok ? Date.now() - t0 : null);
      if (!ok) pain('voice', '"' + phrase + '" → ' + (said || '(nothing)').replace(/\s+/g, ' ').slice(0, 90), { intent });
      await closeThings();
      await sleep(400);
    }
  };
  G.settings = async () => {
    await tap('#moreBtn', 'open Settings'); await sleep(500);
    const t = pick([['#kgBtn', 'kgOn'], ['#dayNightBtn', 'dayNight'], ['#tempBtn', 'tempUnit'], ['#mapStyleBtn', 'mapStyle'], ['#layoutBtn', 'layout']]);
    const before = await p.textContent(t[0]).catch(() => null);
    const okT = await p.evaluate(sel => { const e = document.querySelector(sel); if (!e) return false; e.scrollIntoView({ block: 'center' }); return true; }, t[0]) && await tap(t[0], 'change setting ' + t[0]);
    await sleep(300);
    const after = await p.textContent(t[0]).catch(() => null);
    await tap('#moreClose', '');
    res.reloadCheck = res.reloadCheck || []; res.reloadCheck.push([t[0], after]);
    goal('change a setting', okT && before !== after);
    if (t[0] === '#layoutBtn') { const lay = await p.evaluate(() => [...document.body.classList].filter(c => /dock|split|centered/.test(c)).join(' ')); P.layout = /dock/.test(lay) ? 'dock' : 'split'; }
  };
  G.explore = async () => {
    // poke around the app grid like a curious new owner
    if (!(await tap('#dkMore', '')) && !(await tap('#moreBtn', ''))) return;
    await sleep(500);
    const ids = await p.evaluate(() => [...document.querySelectorAll('#sideBtns > button')].filter(b => b.getClientRects().length && !/ytBtn|gBtn/.test(b.id)).map(b => b.id));
    const id = pick(ids.length ? ids : ['homeBtn']);
    const ok = await tap('#' + id, 'open ' + id);
    await sleep(1500);
    const txt = await p.evaluate(() => { const o = [...document.querySelectorAll('.show, [id$=Panel]:not([hidden])')].filter(e => e.getClientRects().length).map(e => e.innerText).join(' '); return o.slice(0, 2000); });
    const bad = (txt.match(/undefined|NaN|\[object|null(?! island)|error \d{3}|HTTP \d{3}/gi) || []);
    if (bad.length) pain('explore', id + ' shows "' + bad.slice(0, 3).join('", "') + '"');
    goal('open ' + id, ok);
    await closeThings();
  };
  G.truck = async () => {
    const ok = await tap(P.layout === 'dock' ? '#dkTruck' : '#truckBtn', 'open Truck');
    await sleep(1200);
    const txt = (await p.evaluate(() => { const e = document.getElementById('truckPanel'); return e && e.getClientRects().length ? e.innerText : ''; })) || '';
    if (ok && !txt) pain('truck', 'Truck tab opened nothing visible');
    if (/undefined|NaN/.test(txt)) pain('truck', 'Truck tab shows undefined/NaN');
    goal('open Truck', ok && !!txt);
    await closeThings();
  };
  G.sports = async () => { const ok = await tap('#dkMore', '') && await (async () => { await sleep(300); return tap('#sportsBtn', 'open Sports'); })(); await sleep(1500); const t = await p.evaluate(() => (document.getElementById('sportsBody') || {}).innerText || ''); if (/undefined|NaN/.test(t)) pain('sports', 'Sports shows undefined/NaN'); goal('open Sports', ok); await closeThings(); };
  G.weather = async () => { await G.nav('cincinnati'); };
  G.offline = async () => {
    // a dead zone mid-drive: lyrics for the next songs should already be there, and the app should say it's offline
    st.net = false; await ctx.setOffline(true);
    await sleep(1500);
    const before = st.track.id; st.track = st.queue.shift() || pick(LIB.filter(t => t.lyr === 'synced')); st.pos = 0; st.at = Date.now();
    await sleep(4000);
    const s = await shown();
    const msg = await p.evaluate(() => (document.getElementById('net').textContent + ' ' + document.getElementById('status').textContent).trim());
    if (!/offline|no connection|signal|internet/i.test(msg)) pain('offline', 'no sign of being offline (shown: "' + msg.slice(0, 80) + '")', { minor: true });
    st.net = true; await ctx.setOffline(false);
    const back = await until(async () => (await shown()).title.includes(st.track.name.slice(0, 12)), 12000);
    goal('recover after a dead zone', back >= 0, back >= 0 ? back : null);
    if (back > 8000) pain('offline', 'took ' + (back / 1000).toFixed(0) + ' s to catch up after signal came back');
  };
  G.parked = async () => {
    // parked at night with music paused: clock screen should come on, then go away on touch
    await gps(0, 3, 0);
    st.playing = false; st.pos = now(); st.at = Date.now();
    const on = await until(() => p.evaluate(() => { const c = document.getElementById('clockScr'); return c && c.getClientRects().length && !c.hidden; }), 15000, 500);
    goal('parked clock appears', on >= 0, null, on < 0 ? 'not within 15 s' : '');
    if (on >= 0) { await p.mouse.click(P.W / 2, P.H / 2); const off = await until(() => p.evaluate(() => { const c = document.getElementById('clockScr'); return !c || c.hidden || !c.getClientRects().length; }), 3000); goal('tap closes parked clock', off >= 0); }
    st.playing = true; st.at = Date.now();
  };
  G.wheel = async () => {
    if (!P.native) return;
    await tap('#moreBtn', 'open Settings'); await sleep(400);
    await p.evaluate(() => { const e = document.getElementById('keyAdd'); e && e.scrollIntoView({ block: 'center' }); });
    const ok = await tap('#keyAdd', 'Add a steering-wheel button');
    await sleep(500);
    const code = pick([87, 88, 231, 5, 0]); // 0 = the radio keeps that button for itself
    if (code) await p.evaluate(c => window.lyricsKey && lyricsKey(c, c === 87 ? 'KEYCODE_MEDIA_NEXT' : c === 88 ? 'KEYCODE_MEDIA_PREVIOUS' : c === 231 ? 'KEYCODE_VOICE_ASSIST' : 'KEYCODE_CALL', false), code);
    else { await sleep(15500); const m = await p.evaluate(() => window.__msgs.slice(-3).map(x => x[1]).join(' | ')); if (!/handles that one itself|No button/i.test(m)) pain('wheel', 'no explanation when the button never reached the app'); }
    const listed = await p.evaluate(() => document.querySelectorAll('#keyList .keyRow').length);
    goal('set up a wheel button', ok && (code ? listed > 0 : true));
    await tap('#moreClose', 'close Settings');
    if (code) { const before = st.track.id; await p.evaluate(c => lyricsKey(c, 'x', false), code); await sleep(1500); if (code === 87) goal('wheel button skips', st.track.id !== before); }
  };

  /* ---------- the month ---------- */
  const startDay = new Date('2027-01-04T00:00:00Z');   // a Monday
  await p.clock.install({ time: startDay });
  await p.clock.resume();
  st.token = Date.now();
  for (let d = 0; d < DAYS; d++) {
    const date = new Date(startDay.getTime() + d * 864e5), wk = (date.getUTCDay() + 6) % 7, weekend = wk >= 5;
    if (weekend && R() > P.arch.wkend) continue;
    let n = P.arch.drives[weekend ? 1 : 0] || (weekend ? 1 : 0);
    // to keep the run short: at most 2 sampled drives a day, and only some days for busy drivers
    n = Math.min(n, 2); if (P.arch.drives[0] >= 4 && d % 2) n = 1;
    for (let k = 0; k < n; k++) {
      const hour = P.night ? pick([22, 23, 5, 6]) : k === 0 ? 7 + Math.floor(R() * 2) : 16 + Math.floor(R() * 4);
      const when = new Date(date.getTime() + (hour + 5) * 3600e3 + Math.floor(R() * 50) * 60e3);   // roughly local time
      day.n = d + 1; day.when = when.toISOString().slice(0, 16);
      await p.clock.setSystemTime(when);
      if (d === 0 && k === 0) await p.evaluate(() => 0).catch(() => {});
      // first drive ever: logged in already (set up at home), with the chosen layout
      if (d === 0 && k === 0) {
        await p.goto(PAGE, { waitUntil: 'domcontentloaded' });
        await p.evaluate(([lay, exp]) => { localStorage.setItem('refresh', 'x'); localStorage.setItem('access', 'x'); localStorage.setItem('expires', String(exp)); localStorage.setItem('layout', lay); localStorage.setItem('layoutDock', '1'); }, [P.layout, Date.now() + 3600e3]);
      }
      // Spotify misbehaving now and then
      st.mode = R() < .04 ? '429' : R() < .03 ? '500' : 'ok'; if (process.env.OKONLY) st.mode = 'ok';   // OKONLY=1: Spotify always healthy
      res.drives++;
      if (DBG) console.log('  persona', P.n, P.kind, 'day', d + 1, day.when, 'mode', st.mode);
      try {
        await G.boot();
        if (st.mode !== 'ok') { await sleep(4000); const m = await p.evaluate(() => (document.getElementById('net').textContent + ' ' + document.getElementById('status').textContent).trim()); if (!m) pain('spotify', 'Spotify ' + st.mode + ' and nothing on screen says so'); st.mode = 'ok'; }
        const w = process.env.GOALS ? Object.fromEntries(process.env.GOALS.split(',').map(x => x.split(':')).map(([g, n]) => [g, +n])) : P.arch.goals, names = Object.keys(w), tot = names.reduce((a, x) => a + w[x], 0);
        const count = 2 + Math.floor(R() * 3);
        for (let i = 0; i < count; i++) {
          let r = R() * tot, g = names[0]; for (const x of names) { if ((r -= w[x]) < 0) { g = x; break; } }
          if (DBG) console.log('    goal', g);
          await G[g]().catch(e => res.errors.push('harness ' + g + ': ' + e.message.split('\n')[0].slice(0, 120)));
          await sleep(300);
        }
      } catch (e) { res.errors.push('harness drive: ' + e.message.split('\n')[0].slice(0, 120)); }
      // messages and errors from this drive
      const pg = await p.evaluate(() => ({ e: window.__errs.splice(0), m: window.__msgs.splice(0), ls: (() => { let n = 0; for (let i = 0; i < localStorage.length; i++) { const k = localStorage.key(i); n += k.length + (localStorage.getItem(k) || '').length; } return n; })(), nodes: document.getElementsByTagName('*').length })).catch(() => ({ e: [], m: [], ls: 0, nodes: 0 }));
      pg.e.concat(errs.splice(0)).forEach(e => res.errors.push(e));
      pg.m.forEach(([where, text]) => { const k = where + ': ' + text.replace(/\d+/g, '#'); res.messages[k] = (res.messages[k] || 0) + 1; });
      res.storage.push([d + 1, Math.round(pg.ls / 1024), pg.nodes]);
      // the drive ends: the radio turns off (page hidden)
      await p.evaluate(() => { try { Object.defineProperty(document, 'visibilityState', { value: 'hidden', configurable: true }); document.dispatchEvent(new Event('visibilitychange')); } catch (e) {} }).catch(() => {});
    }
  }
  // end of month: daily mixes should exist by now
  res.playlistsMade = Object.values(st.playlists);
  await ctx.close();
  out.push(res);
}

(async () => {
  const browser = await chromium.launch(process.env.CHROMIUM ? { executablePath: process.env.CHROMIUM } : {});
  const out = [];
  for (let n = FIRST; n < FIRST + COUNT; n++) {
    const P = makePersona(n), t = Date.now();
    try { await runPersona(P, browser, out); } catch (e) { out.push({ persona: n, kind: P.kind, crashed: e.message.slice(0, 300) }); }
    const r = out[out.length - 1];
    console.log('persona', n, P.kind, P.W + 'x' + P.H, P.layout, 'drives', r.drives, 'pain', (r.pain || []).length, 'errors', (r.errors || []).length, ((Date.now() - t) / 1000).toFixed(0) + 's');
    fs.writeFileSync(OUT, JSON.stringify(out, null, 1));
  }
  await browser.close();
})();
