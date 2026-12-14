# App simulator

A randomized test that drives the real page (`../../index.html`) in a headless browser.

Each run picks a screen size (800×480, 960×540, 1024×600 or 1280×720), a layout and some settings. It then does 40 random things a person might do:
- taps any button a finger could reach and uses the dock
- closes panels
- drives with fake GPS and searches for destinations
- changes songs: long titles, Japanese, no artwork, no lyrics, plain lyrics, a podcast
- makes Spotify fail (expired login, rate limit, server error, nothing playing, slow replies)
- drops the internet, resizes the screen, sends the app to the background, reloads

Every outside service is faked: Spotify, LRCLIB, the map, weather, place search, routing and the Android bridge. Nothing real is called, and no keys or logins are needed.

After every action it checks for:
- JavaScript errors
- the page scrolling as a whole
- the dock overflowing or running off screen
- main controls off screen or covered
- panels off screen or under the dock
- the current lyric line off screen
- the map not filling the screen

It re-checks moving things after a moment, so a glide in progress isn't counted.

## Running it

```bash
cd tools/sim
npm install
npx playwright install chromium
```

```bash
npm run sim            # 50 runs on 4 browsers in parallel (about 6 minutes)
npm run sim:quick      # 8 runs, for a quick check after a change
node run.js 100 8 51   # 100 runs, 8 browsers, starting at seed 51
```

- The issue list is written to `out/report.md` (and `out/issues.json`). The run exits with 1 if anything was found.
- `STEPS=60 npm run sim` makes each run longer.
- `CHROMIUM=/path/to/chrome` uses a Chrome you already have instead of Playwright's own download.

## Chasing an issue

Each issue in the report lists the seeds that hit it. The same seed replays the same choices, though the order can drift a little with timing.

```bash
DBG=1 node sim.js 35 1 out/one.json                # print each action; screenshot at the end in out/
SHOT=1 node sim.js 35 1 out/one.json               # screenshot when each issue is first seen
PROBE=12 PROBE_JS='return S.idx' node sim.js 35 1 out/one.json   # run JS on the page after step 12
TRACK=t8 POS=170000 DBG=1 node sim.js 35 1 out/one.json        # start on one song (t8: lyrics only on lyrics.ovh), at 2:50
```

## Adding to it

- **Actions** are in the `actions` list in `sim.js`, as `[weight, name, function]`.
- **Checks** are in the big `p.evaluate` after each step, with the matching `add(...)` lines under it.
- **Fake services** are in the `ctx.route` handler. Add a host there when the page starts calling a new one; unknown hosts are blocked, the same as being offline.
