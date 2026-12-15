# Task list

A running list of work for this app. Add new tasks under **Open**, and move them to **Done** (with the PR) when they're finished.

## Open

- [ ] Test the Spotify search fix (#141), the other keyboard fixes (#142) and the lyric timing fix (#144) on the truck radio. *Needs Stephen.*
- [ ] Refine the lyric speed: lyrics run early. *In progress.*
- [ ] On the truck radio: open the app with no signal, and send a photo of the speed line at the top of Settings → Problem log after a drive. *Needs Stephen.*
- [ ] Fix the month test's real issues (tools/sim/month-results.md): Like and the song display during a Spotify slow-down, voice phrasings, podcasts, search under the keyboard, messages covering buttons, voice navigation before GPS, small buttons.
- [ ] Check on the radio whether songs still pause for a second after the app update with #146. *Needs Stephen.*
- [ ] On the truck radio: try a Spanish or Japanese song for lyrics translation (#150). Needs the page update; the fallback for radios whose browser can't reach MyMemory needs the app update. *Needs Stephen.*
- [ ] On the truck radio: try the steering-wheel buttons (#140): Settings → Steering-wheel buttons → Add a button. *Needs Stephen.*
- [ ] Month-test fixes waiting on that run (don't start these until its report lands): Spotify search when the radio doesn't report the keyboard (Enter with results already shown just closes it; close it sooner), voice phrasings it misses ("add this to my liked songs", "hold on, pause it", "back one song", "change the song"), and the status toast overlapping Home.

## Done

- [x] Month test #7: bigger tap targets for the top bar's buttons, the mic and the search box on small screens (invisible 48 px strips) (#163).
- [x] Month test #6: voice navigation right after start-up waits for the GPS fix instead of giving up (#162).
- [x] Month test #5: the status note fades after 6 s, hides while a tab is open, and no longer covers Add lyrics (#161).
- [x] Month test #4: search results reachable sooner when the radio doesn't report the keyboard (Enter just closes it when results are shown; closes by itself after 1.2 s; place search too) (#160).
- [x] Month test #3: podcasts show the episode and show with progress (not "Not a song"), and search finds podcasts and episodes (#159).
- [x] Month test #2: voice understands everyday phrasings (next song please, back one song, hold on pause it, add this to my liked songs, put on…, where's the closest…) (#158).
- [x] Month test #1: Like works while Spotify has asked the app to slow down, and a skip shows the new song straight away (#157).
- [x] Month-long test with 30 people: results and ranked issues in tools/sim/month-results.md (#155).
- [x] Check everything still works after translation: full simulator with Spanish and Japanese songs added; translation now retries after a dropped connection (#154).
- [x] Handoff notes between sessions (HANDOFF.md) and a start-up hook that shows them to every new session (#152).
- [x] Lyrics translation: English under each line for songs in another language, with a Settings switch (#150, #151).
- [x] Find lyrics for more songs: lyrics.ovh when LRCLIB has none, paced to the song (#149).
- [x] Show the next song in the bottom bar for the last 20 seconds of a track (#149).
- [x] Let the app start with no signal: the page itself is saved on the radio (service worker) (#148).
- [x] Stop redrawing 60 times a second when nothing moves, and slide the song bar instead of resizing it (#148).
- [x] Lighten the karaoke glow: the sweep updates about 15 times a second (#148).
- [x] Measure speed on the radio: start-up times and slow frames at the top of the Problem log (#148).
- [x] Warn when the fuel range is shorter than the route left, and suggest a gas stop on the way (#147).
- [x] Heads-up about 15 minutes before your teams play: matchup and TV channel, shown and spoken (#147).
- [x] "Sunset in X minutes" on the trip card on long drives (#147).
- [x] Keep the other typing screens clear of the on-screen keyboard (#142).
