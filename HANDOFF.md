# Handoff notes

Shared notes between Claude sessions working on this repo. Several sessions run at the same time; each one reads this file when it starts (the start-up hook in `.claude/hooks/session-start.sh` prints the **Pick up here** section), and updates it before it finishes a task. `TODO.md` is still the task list; this file is the state of play and the background.

## Pick up here
<!-- Keep this section short (the hook prints it at every session start). Newest first. Format: date · who · state · next step. -->
- **Dec 14 · verify-after-translation session · done (#154):** full simulator clean (50 runs) before and after. The simulator now has a Spanish song and Japanese lyrics with MyMemory faked, and flags a foreign song with no English under it. Also fixed a simulator bug: its fake LRCLIB answered every request with the playing song's lyrics, so lyrics the page fetches ahead for queued songs were wrong. Found and fixed in the app: a translation that failed on a dropped connection never came back for that song; it now retries when the connection returns and up to 3 times. Checked translation in karaoke mode, Japanese plain lyrics, and search results above the keyboard. Next: the month-test fixes once its report lands.
- **Dec 14 · month-test session · in progress:** 30-person month test (`tools/sim/month.js`) is running in that session's container. Live progress is pushed every 5 minutes to branch `claude/month-progress`: `git fetch origin claude/month-progress && git show FETCH_HEAD:PROGRESS.md` (raw results in its `raw/`). The verified results, ranked issues and fixes will land on main and update this section and the *Findings* below. Until then, don't start fixes for the issues listed in *Findings*, so the two sessions don't make the same change twice.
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

Run still in progress. Verified so far (real app issues):
- **Spotify search, when the radio doesn't report the keyboard:** results only become reachable once the keyboard closes by itself 2.5 s after they arrive (4–5 s after typing, on a hotspot). Pressing Search again re-runs the same search and blanks the list for a moment. Planned fix: Enter with results for the same query already shown just closes the keyboard; close it sooner (~1.2 s).
- **Voice phrasings not understood:** "add this to my liked songs", "hold on, pause it", "back one song", "change the song".
- **Status toast** overlaps the Home panel.

Not yet checked: songs not showing after the phone resumes (59 hits, partly the test's deliberate Spotify failures), no sign of being offline, Time-them buttons missing, current lyric off screen, no lyrics with no reason given, place search under the keyboard in Navigate.

## Waiting on Stephen (on the truck radio)
- Spotify search above the keyboard (#141), now together with #142.
- Do songs still pause for a second after the app update with #146? If they do: unplug the OBD adapter for a drive. If the pauses stop, it's the adapter; if not, look at the phone's Bluetooth.
- Translation (#150): try a Spanish or Japanese song. It needs the page update; the native fallback needs the app update.
- Steering-wheel buttons (#140): Settings → Steering-wheel buttons → Add a button, then press it (the row only shows in the app, not in a browser). Some head units don't pass the wheel keys to apps at all.
