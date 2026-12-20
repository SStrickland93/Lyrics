# Handoff notes

Shared notes between Claude sessions working on this repo. Several sessions run at the same time; each one reads this file when it starts (the start-up hook in `.claude/hooks/session-start.sh` prints the **Pick up here** section), and updates it before it finishes a task. `TODO.md` is still the task list; this file is the state of play and the background.

## Pick up here
<!-- Keep this section short (the hook prints it at every session start). Newest first. Format: date · who · state · next step. -->
- **Dec 20 · song-requests session · (#190):** Jam QR replaced by passenger song requests. Page: `jamPanel`/`jamBtn`/`setJam` ids kept (label "Requests"), `reqToken()` refreshes early so the token has ≥40 min, `reqLink()` → `request.html#t=…&x=expiresMs`, redrawn on a 60 s timer while open. New standalone `request.html` (search, POST /me/player/queue, now playing + up next every 30 s). Removed: Jam link paste/sync/clipboard/debug dump, Android share target + `clipText` bridge. `jamErr` and `JAM_BOX_NAME` stay (settings sync, Home filter). Next: Stephen tries it with a passenger.
- **Dec 19 · gamecast session · (#189):** live test on Boise State at Texas (event 401874297) clean except the fumble label: "Fumble Recovery (Own)" → FUMBLE, RECOVERED. Previews /mnt/project-files/gamecast-mockup/texas-*. Next: Stephen watches one live on the radio.
- **Dec 19 · news session · (#188):** News US tab: `NEWS_US` feeds, `NEWS_FEEDS = {world, us}`, `NEWS.src` is now per tab (`newsSrc` / `newsSrcUs`), `newsWorld(feeds)`; `NEWS.us` state and LS `news_us` cache.
- **Dec 19 · gamecast session · (#187):** live test on Iowa at Tennessee (ESPN event 401874296). Scoreboard `lastPlay.start` has `yardLine` (from the home goal) but no `yardsToEndzone`: `spPlay` passes `yl`, `parse` turns it into `los`. "to the IOWA34" regex, FG "attempt from N yards", "kickoff N yards", "return N yards", fair-catch kickoffs, FUMBLE / BLOCKED labels; `wxText` takes whichever of displayValue/conditionId has words. Previews in /mnt/project-files/gamecast-mockup/tennessee-*.
- **Dec 19 · rating session · done (#186):** the reports key syncs phone → radio (tested with a faked Spotify); `rpMake` asks `settingsSync(true)` first when there is no key; `rpFlush` shares one send.
- **Dec 19 · rating session · done (#185):** Report a problem. Reports are issues in the private repo `SStrickland93/lyrics-reports` (label `radio-report`); the start-up hook lists open ones. Page: module `RP` after the Problem log handlers (`rpMake`, `rpFlush`, queue `LS.rpQ`, key `LS.rpTok` synced as `gh=` in the settings playlist). **When you fix a report, comment with the PR and close the issue.** Next: Stephen makes the key and sends a test.
- **Dec 19 · news session · (#184):** News explainer `#nwHelp` (`newsHelpHtml()`, first in `newsBody`; LS `newsHelpSeen`); taps on `.nwBias`/`.nwRel` in a story open it. Formulas: bias |score|/42, reliability score/64, green ≥36 (56%), yellow 24–36, red <24 (38%).
- **Dec 19 · news session · (#183):** News "Read article ›" (`.nwRead`, items carry `u`; `newsOpen(url)`: closes News, `ywOpen("web")`, then `NATIVE.webNav(url)` once shown). Java `YouTubeWindow.nav()` now loads an http(s) URL it isn't blocking; older apps just show Google.
- **Dec 19 · news session · (#182):** News reliability pill: `NEWS_REL` (Ad Fontes reliability 0–64 by outlet name, lower case), `newsRel(name)` → % of 64, `.nwRel.ok/.mid/.bad` at 36/24. Looked up by name at render, so cached headlines get it too. Longer summaries: `newsSum(it)` takes the longer of description/content, ≤ ~600 chars at a sentence end; card clamps 5 lines.
- **Dec 19 · news session · (#181):** More → News (`newsBtn`, `#newsPanel`, module after Trips: `NEWS_SRC` world feeds with Ad Fontes bias, `NEWS_BIAS` for outlets in local results, `newsFeed()` via rss2json with `espnViaApp` fallback, `newsLocal()` Bing (summaries) + Google (outlet names) for the Photon town, LS `news_world`/`news_local`/`newsTown`/`newsTab`/`newsSrc`). `WebFetch` allows rss2json. sim.js fakes rss2json. Next: Stephen tries it on the radio.
- **Dec 19 · gamecast session · (#180):** `fbSim`: `weave(a, b, bounce)` turns open-field legs (run after the hole, YAC, INT and kick returns) into seeded cuts; `planMisses()` gives back-seven defenders `p.miss = {at, t}`: they dive where the carrier was heading at a cut and stay down (defence loop, before pursuit).
- **Dec 19 · gamecast session · (#179):** scoreboard is now its own per-scene layer pair (`boards()`/`drawBoard()`): `S.boardPre` from `preScore()` (play `scoreValue` off the scoring team, stored as `d.hl.ev.pts`/`ptsTeam` in `note`), swapped at tdT / FG catch / bb land / HR land / runs near the end.
- **Dec 19 · gamecast session · (#178):** `fbSim` scored branch: defenders within 2.6 yd of the scorer are eased out to 2.6 yd. Preview GIF of a 50-yd TD run in /mnt/project-files/gamecast-mockup/td-run-50.gif.
- **Dec 19 · gamecast session · (#177):** HL additions: `drawFB()` front/back baseball sprite (used by `viewOf()` in `mlbScene`), `ezText()` end-zone word per letter on the ground (also fixed a negative index in the ad wall that threw near X<0), `scoreboard()` (S.board from `build`), `img()`/`bigLogo()` logo cache with `imgHook` → `scene.reset()` + redraw, `wxKind()`/`precipLayer()`/`drawWx()` sky and rain/snow/fog/lightning. Page: `spEvent` adds `venue`, `wxText`; new `spWx(ev)` (Photon town → LS `spGeo`, Open-Meteo current, 15 min cache, 5 min back-off) awaited before `HL.note`. Next: Stephen watches one live.
- **Dec 19 · gamecast session · #176:** Last-play cartoons: module `HL` (before `setSports`): `HL.parse(sport, ev)` reads `ev.play` (new `spPlay(sit)`: text, type, team, statYardage, yardsToEndzone, jerseys) into clip settings; `fbScene`/`bbScene`/`mlbScene` simulate and draw (640×360 space, 24 fps, backgrounds pre-drawn once per size); team themes in `THEMES` (league:id). `spLoad` calls `HL.note()` after the scoreboard; `spCard` adds `.spHL`, `spRenderCards` → `HL.mount()`; LS `spHL` = off turns it off. sim.js now fakes ESPN (live games with random last plays). Also `#controls #sportsTicker` shrinks/clips. Next: Stephen watches one live on the radio (smoothness on the SD665).
- **Dec 17 · search-above-keyboard session · #175:** Dock: `body.srchOn` (set by `srchState()` on `searchInput` focus/blur and a MutationObserver on `#results[hidden]`) hides `#side` and `#sideBtns`; `#results` max-height runs to the screen foot. `kbIdleHide()` skips Spotify search in Dock. `#dkHome` now before `#dkMap`. sim:quick clean. Next: Stephen checks on the radio.
- **Dec 17 · sports-overlap session · #174:** More grid vs keyboard: `searchInput` focus → `gridOpen(false)`; CSS `body.dock.gridOn.kbOn #sideBtns { display: none }`. sim:quick clean. Next: Stephen checks on the radio.
- **Dec 17 · sports-overlap session · #173:** `tkPlace()` (before `applyLayout`) moves `#sportsTicker` into `#controls` before `#topClock` except in Split (stays in `#side`); CSS `#controls #sportsTicker`. Dock Home: `body.dock #homePanel` full width, opaque; `body.homeOn` (set in `setHome`) hides `#lyrics`. sim:quick clean (needs `CHROMIUM=/opt/pw-browsers/chromium-1243/chrome-linux64/chrome` here). Next: Stephen checks on the radio.
- **Dec 16 · media-buttons session · PR #172:** `MediaLink.java`: framework MediaSession (no androidx) fed from `Bridge.state` (page `pushNative` now also sends `liked`, `album`, `art`); MediaStyle notification (POST_NOTIFICATIONS, asked once); modes `mediaMode` pref auto/app/off, "app" plays 0.2 s silent AudioTrack to win the media-button session; page `lyricsControl` takes play/pause/next/prev/like/seek:ms. `AudioPlaybackCallback` → page `lyricsMusicStarted(quietMs)` → `toFront()` if Spotify plays ("Open lyrics when Spotify starts", LS `spOpen`). `startSpotify` with no devices → `wakeRadioMusic()` (bridge `pressPlay`, then `openSpotify`). Resume row renamed "Start Spotify when the app opens", now also on app open / back after 10 min. Java compiled against android-all 14 locally; sim:quick clean. Next: Stephen tries it on the radio.
- **Dec 16 · integrations session · (#171):** removed the Sentry crash reports from #170 at Stephen's ask (no extra keys or subscriptions): `SENTRY_DSN`/`cr*`, the Settings row and `CrashCatcher.java` are gone; errors only go to the Problem log. The weather chip's rain line (`wxSoon`) stays. Don't add services that need a key or a paid plan without asking.
- **Dec 16 · integrations session · PR open (#170):** Sentry crash reports without the SDK (`SENTRY_DSN`, `crReport()`/`crSend()`/`crFlush()` after `plog()`; queue `LS.crQ`; switch `LS.crOn`, Settings row `#crBtn`). Android: `CrashCatcher.java` saves an uncaught crash, bridge `lastCrash()` hands it to the page once. Weather chip `.wxS` line from `wxSoon()` (Open-Meteo `minutely_15`). sim:quick clean. Next: put Stephen's DSN in `SENTRY_DSN`; LRCLIB and RainViewer kept on purpose (see TODO Done).
- **Dec 15 · map-rain session · done (#169):** snow levels (`wxSnowLvl`, Open-Meteo `current.snowfall`) and snow on the ground: `snowCover()` adds a Leaflet GridLayer in pane "snow" (z 250) with CSS-only tiles `.snowT0-3`, only while it snows. Next: Stephen tries Settings → Preview weather on the map.
- **Dec 15 · map-rain session · done (#168):** Settings → Preview weather on the map (`WX_PREVIEW`, `wxFxShow()`; `WX.live` holds the real weather). Stephen saw no rain on the web app because the effect only shows while it is raining where he is.
- **Dec 15 · map-rain session · done (#167):** rain on the map now follows how hard it rains. `wxRainLvl(code, mm)` (next to `wxRender`) gives 1–4 from the weather code and Open-Meteo's `current.precipitation`, set as `body[data-wxi]`; CSS speeds the two drop sheets and adds a third (`#wxFx u`, reusing the back sheet via `--wxR`) at 3–4. Transform-only animation, no JS per frame. sim:quick clean. Next: Stephen checks it on the radio in rain.
- **Dec 15 · fix-month-issues session · done (#157–#163, #164):** all 8 issues in `tools/sim/month-results.md` fixed, one PR each: #157 Like/skip during a 429 hold, #158 voice phrasings, #159 podcasts (episodes shown, shows/episodes searchable), #160 search clear of the keyboard sooner, #161 status note fades/hides, #162 voice routes wait for GPS, #163 invisible 48 px tap strips in the top bar, #164 "Connection lost" at once. Not done: Split's tab icons are still 34 px wide (no room without a layout change); the month test's own fixes listed at the end of month-results.md. Next: Stephen tries them on the radio; re-run the month test to confirm.
- **Dec 15 · month-test session · done (#155):** the 30-person month test finished (1,108 drives, no script errors). Verified results are in `tools/sim/month-results.md`: 8 real issues, ranked, each with the code involved and a suggested fix, plus what was the test's own fault. All 8 issues were then fixed by the fix-month-issues session (#157–#164, see above).
- **Dec 14 · verify-after-translation session · done (#154):** full simulator clean (50 runs) before and after. The simulator now has a Spanish song and Japanese lyrics with MyMemory faked, and flags a foreign song with no English under it. Also fixed a simulator bug: its fake LRCLIB answered every request with the playing song's lyrics, so lyrics the page fetches ahead for queued songs were wrong. Found and fixed in the app: a translation that failed on a dropped connection never came back for that song; it now retries when the connection returns and up to 3 times. Checked translation in karaoke mode, Japanese plain lyrics, and search results above the keyboard. Next: the month-test fixes once its report lands.
- **Dec 14 · month-test session · done:** #137, #139, #140, #141, #146, #150, #151 (details below). #150 was merged with conflict markers in `index.html`; #151 fixed them. Before merging, check for leftover markers: `git grep -n '^<<<<<<<'`.
- **Waiting on Stephen:** see the last section.

## What was built (all merged to main)

| PR | What | Where in the code |
|---|---|---|
| #137 | Lyrics stay clear of the Time-them tap bar; the next line stays centred while timing | `taRoom()`; CSS `#lyrics.tapalong p[data-next]` |
| #139 | Similar artists for **Keep the music going** and genre mixes (Deezer related-artists over JSONP, no key) | `jsonp()`, `similarArtists()`, `kgPick()`, `gmMake()`; cache `LS.simA` (14 days) |
| #140 | Steering-wheel buttons (learn a key, pick an action for press and hold) and more voice commands ("more like this", "never play this again", "play my daily mix / a country mix") | Java: `MainActivity.dispatchKeyEvent`, `setKeys` bridge → page `lyricsKey()`; page: `#keyRow`, `KEY_ACTS`, `keyDo()`, `LS.wheelKeys`; voice: `moreLikeThis()`, `neverAgain()`, `vcMix()` |
| #141 | Spotify search results above the on-screen keyboard | Java: `kbCheck()` (visible frame + API 30 IME insets), `keyboardCheck` bridge → page `lyricsKeyboard(css, visH, imeH)`; page: Enter closes the keyboard, `kbIdleHide()` closes it 2.5 s after results arrive |
| #146 | Gentler truck adapter (OBD) reconnects, a likely cause of songs pausing for a second | `ObdLink.java`: back-off 15 s → 30 s → 1/2/4/5 min when the adapter can't be reached; keeps the socket when the ECU is off and re-probes every 20 s; slows battery sampling after 3 min with the engine off |
| #150 | Lyrics translation: English under each line for songs in another language, with **Settings → Translate lyrics** (on by default) | Module `XL` after `renderLines()`: `trLang()`, `trFetch()` (MyMemory, falls back to the native `fetchText`), `trLines()`, `trApply()`; caches `LS.trCache` (60 songs) and `LS.trUsed` (daily character count, cap 4800); `WebFetch.java` allows `api.mymemory.translated.net/get?` |
| #151 | Fixed git conflict markers that #150 left in `index.html` (PAGE_BUILD) and `TODO.md` | — |

Notes:
- The name `TRL` is already used by the trail feature; the translation module is `XL`.
- The page has no audio of its own. Spoken prompts use transient "may duck" audio focus, so they lower music rather than pause it. That's why the OBD loop was the suspect for the pauses.

## Tools

### Simulator (`tools/sim`)
See `tools/sim/README.md`. `npm run sim:quick` before merging small page changes and `npm run sim` for bigger ones (CLAUDE.md).

### Month test (`tools/sim/month.js`, `tools/sim/month-report.js`)
30 people (10 kinds: commuter, karaoke singer, sports fan, truck owner, …) each use the app for a month on a fake clock. Each one runs in its own browser with its own storage, screen size and layout. Each simulated drive pursues goals such as boot, search, lyrics, Time them, home, nav, stops, gas, voice, settings, sports, weather, offline, parked and wheel. The test records the pain points it hits.

```bash
cd tools/sim
node month.js 1 8 out/month/w1.json      # people 1–8 (start, count, output); SHOT=1 saves a screenshot per new pain
node month-report.js                     # merges out/month/w*.json into out/month/report.md
OKONLY=1 GOALS=controls:3 DAYS=6 node month.js 4 1 /tmp/p.json   # Spotify always healthy, only the goals named
```
A full 30-person month takes about 2 hours on 4 workers.

Things the test counts that are **not** app bugs (ignore them, or fix the harness):
- "boot: song never showed" on drives where the test made Spotify return 429/500 on purpose. The page says "Spotify isn't answering right now. Retrying…", which is correct.
- "wanted song not in results": the fake library has the same titles across artists, and results are capped at 10.
- Sports "0/61" in the split layout: the test used the dock's More button, which isn't there in that layout.
- "heart didn't fill" when the song was already liked.

### Ship script used by this session
Not in the repo. It commits, pushes, opens the PR with `gh api` and squash-merges it. **Lesson from #150:** check for conflict markers (`git grep -n '^<<<<<<<'`) and unmerged files before committing; merging `origin/main` into a branch can leave them in silently.

## Findings from the month test

See [tools/sim/month-results.md](tools/sim/month-results.md) for the ranked list, the evidence, and which results were the test's own fault. Re-check a finding with Spotify always healthy and only some goals: `OKONLY=1 GOALS=controls:3,parked:1 DAYS=6 node month.js 4 1 /tmp/p4.json`.

## Waiting on Stephen (on the truck radio)
- Spotify search above the keyboard (#141), now together with #142.
- Do songs still pause for a second after the app update with #146? If they do: unplug the OBD adapter for a drive. If the pauses stop, it's the adapter; if not, look at the phone's Bluetooth.
- Translation (#150): try a Spanish or Japanese song. It needs the page update; the native fallback needs the app update.
- Steering-wheel buttons (#140): Settings → Steering-wheel buttons → Add a button, then press it (the row only shows in the app, not in a browser). Some head units don't pass the wheel keys to apps at all.
