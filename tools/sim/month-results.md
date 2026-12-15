# Month test results (Dec 14–15)

30 simulated people used the app for a month each: 1,108 drives on screens from 960×540 to 1280×720, in all three layouts, mostly in the Android app. The page under test was main from #141 to #145. Every finding below was re-checked against current main (#151) in the code, with a healthy-Spotify re-run (`OKONLY=1 GOALS=controls:3,parked:1 DAYS=6`) or from screenshots. The raw results are on branch `claude/month-progress` (`raw/`); rebuild the full tables with `node month-report.js` after copying them to `out/month/`.

**No script errors in any of the 1,108 drives.** Storage stayed under 300 KB per person after a month.

## Real issues, most painful first

1. **After Spotify says "slow down" (429), the screen stops keeping up and Like stops working.** The hold in `spHold()` blocks every background request for at least 30 s, doubling on repeats (up to an hour). During the hold:
   - A skip goes through on the phone, but the title and lyrics keep showing the old song until the hold ends.
   - Like fails outright. `api()` lets the person's own presses through only for `/^\/me\/(player|tracks)/`, but `toggleLike()` now uses `/me/library`, so it gets the synthetic 429 and the heart springs back.
   - Effect: skip worked in 73% of month drives, against 97% (64/66) with Spotify healthy.
   - Fix: add `library` to that regex. When a press succeeds, end the hold (Spotify is clearly answering) and poll right away.
2. **Voice misses everyday phrasings.** Success per intent was 43–65% for next, previous, pause, play, like and play-a-song.
   - Not understood: "replay that song", "back one song", "hold on pause it", "i love this song", "add this to my liked songs", "keep playing", "next song please", "change the song", "turn it down a little", "put on {song}", "i want to hear {song}", "where is the closest walmart".
   - "play the next song" falls to `^play (.+)$` and searches for a song called "the next song".
   - Fix: ignore filler ("please", "hold on", "can you", "a little") in `vcClean`, widen the next/previous/pause/play/like/volume patterns, and add "put on" and "i want to hear" as aliases of "play".
3. **Podcasts.**
   - (a) While an episode plays, the app shows only "Not a song". `poll()` asks `/me/player/currently-playing` without `additional_types=episode`, then sends anything that isn't a track to `idle("Not a song")`. You get no show, no episode name and no progress.
   - (b) Search and voice "play …" look for `type: "track"` only, so shows and episodes can't be found ("No songs found"): 100 failed searches for the three podcast listeners.
   - Fix: request episodes; show the episode and show name with progress and controls (no lyrics); search `track,episode,show`.
4. **Search results under the keyboard, when the radio doesn't report the keyboard.** This happened 55 times across 13 people (Spotify search) and 7 times in Navigate's place search.
   - Results only become reachable when `kbIdleHide()` closes the keyboard 2.5 s after they arrive (4–5 s after typing on a hotspot).
   - Pressing Search re-runs the same search and blanks the list ("Searching…") for a moment.
   - Fix: Enter with results for the same query already shown just closes the keyboard. Close it sooner (~1.2 s). Do the same for place search.
5. **Messages cover things at 960×540.**
   - The "No lyrics found for this song" toast sits on top of the green **Add them** button.
   - The "Synced lyrics from LRCLIB, pace: …" note covers the lyric line under the current one.
   - The status toast overlaps the Home panel.
   - Fix: place toasts above the dock and clear of `#lyrics` buttons, or skip a toast that repeats what's already on screen.
6. **Voice navigation before the first GPS fix.** "take me to walmart" and "navigate to kroger" just after starting answer "I need your location first. Try again in a moment." Better: hold the request and run it when the location arrives (with a time-out).
7. **Small tap targets for a moving truck:** mic 31 px, search box 35 px, More 35 px, Lyrics editor 35 px, Maps 36 px. About 48 px is the usual minimum.
8. **Minor, not confirmed:** in the first 4 s of a dead zone nothing on screen says the connection is gone (41 times). The music display keeps running, and recovery after the signal returns was 88% within 12 s, with a median of 0.2 s.

## Not app problems (the test was wrong, or it's by design)

- **"Song never showed on start"** (222 drives): these were drives where the test made Spotify fail on purpose (429/503), and the page correctly says "Spotify isn't answering right now. Retrying…". With Spotify healthy, start-up showed the song 30/30. Persona 8's 46 were a podcast episode on a Free account (see issue 3).
- **"Start music by pressing play" 0%**: the same error drives, plus Spotify Free accounts. Spotify only lets apps control playback with Premium, and the page says "Spotify Premium is required for this button."
- **Parked clock 0/95**: by design it comes on after 3 minutes without a touch; the test only waited 15 s.
- **Open Sports 33%**: the test used the dock's More button, which the split layout doesn't have.
- **Wanted song not in results**: the fake library repeats titles across artists, and results are capped at 10.
- **Heart didn't fill** (the part not explained by issue 1): the song was already liked, so the tap un-liked it.
- **Time-them buttons missing**: the test tried Time them on songs with no lyrics.
- **Single-word voice commands** ("pause", "next", "skip") marked as failed: the test read the reply bar while the previous reply was still showing. They work (checked on main).
- **Current lyric line off screen** (10): not reproduced; the screenshots show the line in place.

## Fixes to the test still worth making

- Wait 3+ minutes (`p.clock.runFor`) before expecting the parked clock.
- Leave out error and Free-account drives from start-up and control success.
- Open Sports from the split layout's own button.
- Read the voice reply only after the bar changes.
