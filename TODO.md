# Task list

A running list of work for this app. Add new tasks under **Open**, and move them to **Done** (with the PR) when they're finished. Ideas for later go under **Backlog**.

## Open

- [ ] On the truck radio (after the app update): tap the mic, say a command, then skip and restart a song with the steering wheel. If it still doesn't hear you, send a report so the Problem log shows what the microphone did. *Needs Stephen.*
- [ ] On the truck radio (after the page update): open Shows, tap a game and a concert, and check the map routes to the right venue. *Needs Stephen.*
- [ ] On the truck radio (after the page and app update): have the news read aloud while navigating, and say whether a turn goes first and the headline is read again after. *Needs Stephen.*
- [ ] On the truck radio (after the page update): drive with the adapter connected, then look at Trips for the idling on the drive and this month, and at the oil change row (Idle + towing). *Needs Stephen.*
- [ ] On the truck radio (after the page update): Cards → Collection, check your cards are all under Me, have a passenger open a pack under their name, and try a trade of spares. *Needs Stephen.*
- [ ] On the truck radio (after the page update): on a game or show day, open Shows and check the Leave by time looks right for the drive (#229). *Needs Stephen.*
- [ ] On the truck radio (after the page and app update): leave Settings → Speak severe weather warnings On and say whether a warning is read out on a stormy drive. *Needs Stephen.*
- [ ] On the truck radio (after the page update): open Queue and say whether the No lyrics marks are on the right songs. *Needs Stephen.*
- [ ] On the truck radio: set Sports → Live score updates to Ticker + big moments for a game, and after a game played with the app off, check the catch-up card on the next start. *Needs Stephen.*
- [ ] Next time the radio says "Log in to Spotify again", scan its QR code with the phone and check the radio logs itself in. *Needs Stephen.*
- [ ] On the truck radio (after the page update): drive to a place in town and check the parking list that shows on the trip card about 5 minutes out (#215). *Needs Stephen.*
- [ ] On the truck radio: open Requests, have a passenger scan the code and tap **Lyrics**, and say whether the lines keep up with the song (and follow a Sync tap). Needs the page update. *Needs Stephen.*
- [ ] On the truck radio: before a game, tap Play on the game-day card (or say "play the game day mix") and check the fight song is the right one for each team. *Needs Stephen.*
- [ ] On the truck radio (after the page update): open Home, look at New from your artists, and try Make a weekly playlist. *Needs Stephen.*
- [ ] On the truck radio (after the page update): More → Pokémon, open a few packs with a passenger, swipe through the cards, and say whether it runs smoothly. *Needs Stephen.*
- [ ] Get a free SeatGeek Client ID (README → Shows near you) and paste it in Shows → Settings. *Needs Stephen.*
- [ ] On the truck radio (after the app update): Settings → Show song changes instantly → Allow…, turn on Lyrics, then skip with the steering wheel and in Spotify and say whether the new song shows right away. *Needs Stephen.*
- [ ] Log in to Spotify again (Trips panel → Log in again, or Settings) so the app can turn the drive playlists that are already public private. *Needs Stephen.*
- [ ] On the truck radio: open More → Requests, tap Turn on song requests once, then have a passenger scan the code, search and add a song (needs the page update; the app update just removes the old "Send Jam to car" share option). *Needs Stephen.*
- [ ] Make the problem reports key (README → Report a problem) and paste it in Settings → Problem reports key, then send a test report from the radio. *Needs Stephen.*
- [ ] On the truck radio: open More → News, try World and Local. The fallback for radios whose browser can't reach rss2json needs the app update. *Needs Stephen.*
- [ ] On the truck radio: watch a last-play cartoon during a live game (Sports panel open) and say whether it runs smoothly. *Needs Stephen.*

- [ ] Test the Spotify search fix (#141), the other keyboard fixes (#142) and the lyric timing fix (#144) on the truck radio. *Needs Stephen.*
- [ ] Refine the lyric speed: lyrics run early. *In progress:* timing now learns from Sync taps (#207); Stephen syncs a few songs on the radio and says whether they still run early.
- [ ] On the truck radio: open the app with no signal, and send a photo of the speed line at the top of Settings → Problem log after a drive. *Needs Stephen.*
- [ ] Check on the radio whether songs still pause for a second after the app update with #146. *Needs Stephen.*
- [ ] On the truck radio: try a Spanish or Japanese song for lyrics translation (#150). Needs the page update; the fallback for radios whose browser can't reach MyMemory needs the app update. *Needs Stephen.*
- [ ] On the truck radio: try the steering-wheel buttons (#140): Settings → Steering-wheel buttons → Add a button. *Needs Stephen.*
- [ ] On the truck radio: try the month-test fixes (#157–#164): Like during a Spotify slow-down, everyday voice phrasings, a podcast, search with the keyboard up, voice "take me to…" right after starting. *Needs Stephen.*
- [ ] On the truck radio: open History → Month recap after a few drives and say whether the counts look right. *Needs Stephen.*
- [ ] Re-run the month test on the fixed app to confirm the 8 issues are gone (and make the test's own fixes listed in tools/sim/month-results.md).

- [ ] On the truck radio: try Settings → Radio media buttons (Auto, then This app) with the steering wheel and the radio's own buttons, the song on the lock screen / media card, Start Spotify when the app opens, and Open lyrics when Spotify starts. *Needs Stephen.*

## Backlog

Ideas from Stephen's brainstorms (Dec 22, 2026), kept for later. Nothing here is being worked on: move one up to **Open** when Stephen picks it. The numbers are the ones from the brainstorm.

Already picked from these lists and done: #1 timing that fixes itself (#207), #4 lyrics on passengers' phones (#211), #11 new from your artists (#210), #14 game-day pump-up (#208), #20 monthly music recap (#209), #21 Spotify sign-in by phone (#221), #22 Settings sections and search (#214), #25 faster start-up (#224), #26 reports that file themselves (#213), #28 parking near the destination (#215), #31 spoken weather warnings (#219), #32 engine snapshot with trouble codes (#217), #35 big moments and #36 catch-up card (#218), #37 news read aloud (#216), #38 packs for miles (#220, #223), #39 no-lyrics marks in Queue and #40 weekly re-check of missing lyrics (#222), #54 smooth driving score (#227), #60 a card collection for each passenger, with trading (#232), #55 idle time and #56 oil changes by engine hours (#231), #48 saved places (#228).

**Music and lyrics**
- [ ] 2. Glance mode at speed: over about 45 mph show only the current and next line, much bigger; full lyrics when parked.
- [ ] 3. Romanized lyrics: Japanese, Korean and Russian songs in English letters to sing along, alongside the translation.
- [ ] 5. "Requested by" on screen: a passenger's name shows for a few seconds when their requested song comes on.
- [ ] 6. Offline lyrics for all Liked songs: while parked on Wi-Fi, save lyrics for the whole Liked list.
- [ ] 7. Lyric text options: a size slider and how many lines show above and below the current one.
- [ ] 8. Songs you always skip: Liked songs skipped almost every time are listed, with a one-tap unlike.
- [ ] 9. Kid mode: skip explicit songs (Spotify marks them) and blank swear words in the lyrics; a button turns it on.
- [ ] 10. Save a favourite line: hold a lyric line to star it; saved lines form a collection, and one shows on the parked clock screen.
- [ ] 12. Concert prep: when one of your artists plays near you in the next two weeks, a playlist from their recent setlists.
- [ ] 13. Destination soundtrack: a route to a city offers songs about it or by artists from there.
- [ ] 15. Time-of-day mixes: "Morning drive" or "Friday night" mixes from what you actually play at those times.
- [ ] 16. Weather mixes: when rain or snow starts on the map, offer a matching mix (offered, never forced).
- [ ] 17. Name that tune: a passenger game; title and lyrics hidden for 20 seconds while everyone guesses on their phones.
- [ ] 18. Finish the lyric: the next line is blanked and passengers type their guess on their phones.
- [ ] 19. Finish the song when you park: on arrival the music pauses at the end of the song, not mid-line.
- [ ] 41. Pick another lyrics version: when the lyrics are wrong, list LRCLIB's other versions to choose from, remembered for that song.
- [ ] 42. Hand off to your phone: when you park and shut off, the song carries on in Spotify on your phone at the same spot.
- [ ] 43. Podcast buttons: 15 s back and 30 s forward in place of previous / next while an episode plays.
- [ ] 44. Skip votes: passengers on the Requests page vote to skip the current song; two votes skip it.

**Everyday use**
- [ ] 23. Passenger unlock: a "Passenger is using it" button that allows typing and browsing while moving, a few minutes at a time.
- [ ] 24. "What can I say?": by voice or a double tap on the mic, a card of voice commands grouped by topic.
- [ ] 45. Quiet mode: one button mutes spoken alerts, except safety ones, for an hour (a phone call, sleeping passengers).
- [ ] 46. Data used this month: a meter in Settings of the mobile data the app used, for the hotspot plan.
- [ ] 47. Remind me when I get there: voice "remind me to … when I get home" (or to work), spoken on arrival.

**Map and driving**
- [ ] 27. Speed limit drop warning: a quiet chime and a note when the limit is about to drop ahead.
- [ ] 29. Share my ETA: a QR code on the trip card opens a live page on someone's phone with where you are and when you'll arrive.
- [ ] 30. Commute heads-up: on weekday mornings the start-of-drive briefing adds the time to Work and whether traffic is worse than usual.
- [ ] 49. Then-turn preview: when two turns come close together, show and say "then left" with the next turn.
- [ ] 50. Where you usually go: at the usual time (a weekday morning), offer the place you usually drive to as a one-tap route.
- [ ] 52. Black ice heads-up: near freezing and wet, one spoken warning to watch for ice on bridges.

**Truck**
- [ ] 33. Mileage log for taxes: tag drives business or personal in Trips and export a monthly mileage sheet.
- [ ] 34. Towing mode: lower transmission and coolant warning limits and spaced-out break reminders while pulling a trailer.
- [ ] 54. Smooth driving score: hard braking and fast starts counted per drive, shown in Trips.
- [ ] 55. Idle time: minutes idling and fuel burned idling, per drive and per month.
- [ ] 56. Maintenance by engine hours: oil change reminders count idling and towing hours, not just miles.

**Sports, News and Cards**
- [ ] 58. Save a story for later: star a headline while driving, and read the Saved list when parked.
- [ ] 59. Pick your News: hide sources or topics you don't want in each tab.

## Done

- [x] Card packs (Yu-Gi-Oh! most of all) open faster: the next pack and its pictures are ready before you press Open, and the pack no longer waits for every big picture (#PR).

- [x] Fewer Spotify requests: the song check slows down when paused, idle or in the background; New releases picks up where it stopped after a reload; Spotify's quota refusals are waited out; one queue read per song (#243).
- [x] New releases fill in on the shelf as each artist is checked; the saved list isn't dropped when storage is low (#242).
- [x] New releases: Try again is paced too, and the shelf counts the artists while it checks (#241).
- [x] Passenger lyrics tab on phones turned off, to cut Spotify requests (#240).
- [x] Yesterday's mixes and New releases stay on Home until today's are ready, without error boxes; New releases checks one artist every 12 s (#239).
- [x] Playlist pages no longer say "Spotify doesn't let apps list this" when the app is only waiting out a Spotify slow-down or offline: they say why, list the app's own mixes from the device, and reload when the wait ends; background Spotify requests paced at 1.5 s (#238).
- [x] Shows: tapping a game or concert plots directions to its venue on the map (a stop when a trip is running); Tickets and Scores buttons keep the old taps (#237).
- [x] Spotify search: songs whose title is what you typed show before podcasts and albums with the same name (#236).
- [x] Drop a pin on the map (hold a finger on it) to save that spot as a saved place or go there; saved places show as ★ marks on the map (#235).
- [x] Shows → Your teams: each game's small tile shows your team's logo vs the opponent's (#234)
- [x] 53. Route comes back by itself when the app restarts mid-trip (map reopens, "Picking the route back up"; Settings → Map to turn off) (#226)
- [x] 48. Saved places: ☆ any place in Where to? or on the trip card, give it a name (Grandma's, the gym), one-tap ★ chips under Home and Work, voice "navigate to Grandma's", "add a stop at the gym" and "save this place as …" (#228).
- [x] Whole-app code review, and fixes for everything it found: Spotify login renewed one at a time, outside links no longer take over the app (and only the app's page reaches the radio), news reading and other speech take turns, background Spotify lists paced and the song check kept going during a slow-down, weather warnings not lost on an update, full storage frees caches before song timings, settings playlist sealed; simulator no longer flags the line during Time them (#233).

- [x] 55 + 56. Idle time and fuel burned idling per drive and per month (Trips), engine hours, and the oil change counting idle hours (33 mi each) and heavy-load miles (towing, by engine load; adapter only) (#231).
- [x] 57. Standings table: tap a team's name in Sports to see its whole division or conference, with a switch between the two where a team has both (#230).
- [x] 51. Leave-by times: games and shows in the next 30 hours on the Shows tab say "Leave by 6:10 PM for kickoff · 42 min drive", from the drive from where the truck is plus a cushion for parking; tap it to route there (#229).
- [x] 54. Smooth driving score: hard brakes and fast starts counted for each drive, with a score out of 100 in the drive recap and Trips (#227).
- [x] 25. Faster start-up: the app opens its saved copy at once and updates in the background, the player stops re-measuring the screen every second, Leaflet is kept on the device, Sports headlines load only when the panel is open. (Lazy-loading the Cards/Sports/News code was measured and saved almost nothing, so it wasn't done.) (#224)
- [x] 31. Severe weather warnings spoken once (tornado, flood, ice and other NWS warnings where you are or on the route ahead), waiting for other speech instead of cutting in (#219).
- [x] Free card packs at the start of each new drive (1–4, one per rider, or off), given once the truck is moving after the app starts (#223).
- [x] 37. News read aloud: **Read top 5** in News (or "read the news") reads the top 5 headlines in a calm voice (#216).
- [x] 38. Free card pack for every 25 miles driven, always with a rare hit; counted in the background, with an "Only free packs" switch in Cards (#220).
- [x] 39 and 40. No lyrics mark on songs in Queue, and songs with no lyrics checked again once a week (#222).
- [x] 35 and 36: Sports live updates have a **Ticker + big moments** choice (your team's scores, lead changes and the final, not every play), and a **catch-up card** shows the final and top players of a game your team played while the app was off (#218).
- [x] 21. Log in to Spotify with your phone: when the radio's login runs out, the Connect screen shows a QR code; log in on the phone and the radio logs itself in (#221).
- [x] 22. Settings grouped into sections (Lyrics, Music, Map, Truck, Sports, App) with jump buttons and a search box (#214).
- [x] Parking near the destination: about 5 minutes out, the trip card lists the closest lots and garages; tap one to drive there (#215).
- [x] 32. What the engine was doing when a trouble code set: the OBD freeze frame (speed, rpm, coolant, load, fuel trims and more) under the code on the Truck tab, kept with past codes (#217).
- [x] 26. Report repeated errors: the same error 5 times in one drive files a problem report with the error log by itself (Settings, off unless turned on) (#213).
- [x] Passengers can follow the synced lyrics on their phone: Lyrics tab on the Requests page, using the radio's own lines and timing (#211).
- [x] Month recap in History: the month's top songs, top artists and new finds from your listening, with Play top songs / Play new finds and earlier months (#209).
- [x] Game-day fight song and hype mix offered with the 15-minute game heads-up, plus "play the game day mix" by voice (#208).
- [x] New from your artists on Home: the last four weeks' releases from your top and followed artists, with an optional private "New This Week · Your Artists" playlist (#210).
- [x] Lyric timing learns from Sync taps: each synced song starts where you tapped it, and the overall timing moves when songs keep running early or late (#207).
- [x] Home's Liked Songs tile opens the My Liked list (filter, Play all, Shuffle) instead of starting the songs straight away (#206).
- [x] Pokémon gallery and vault mini-sets (Trainer Gallery, Galarian Gallery, Shiny Vault, Classic Collection) folded into their main sets (#205).
- [x] More → Pokémon is now **Cards**, with Yu-Gi-Oh! booster packs (YGOPRODeck) beside the Pokémon ones, card text in a panel beside each card, all in the same collection (#204).
- [x] Japanese set tiles and packs show card artwork (TCGdex has no Japanese logos) and built-in English set names (#203).
- [x] Japanese Pokémon packs (29 sets TCGdex has pictures for, 2022–2025) with an English panel beside each card: official English text when the card was printed in English, otherwise a machine translation (#202).
- [x] Pokémon pack opening shows one big card at a time: swipe left (or tap) for the next, right to look back; the rare slot still glows and shakes before it turns (#201).
- [x] Pokémon cards in More: open virtual booster packs of any English set (1999 to today) with the era's real rarity mix and a reveal for the rare slot, cards saved by trip and in an all-time collection with doubles, set progress and a big view of each card (#200).
- [x] Shows tab also lists your Sports teams' next games: opponent, date, time, city, TV (#199).
- [x] Shows search near where you are on the map instead of a typed ZIP code (ZIP only as a fallback) (#198).
- [x] Shows card uses SeatGeek (free Client ID) while the Ticketmaster key is pending; Ticketmaster stays as a choice under Where to look (#197).
- [x] Show song changes instantly: with Notification access the app hears Spotify / Bluetooth music change song and shows it at once (#196).
- [x] Skipping shows the next song at once (from the queue, then confirmed with Spotify every half second); the app also checks Spotify right when a song ends (#195).
- [x] Museums list leaves out art shops and galleries; National parks come from a built-in list so they always load (#194).
- [x] National parks and Museums buttons under "Where to?" on the map (#193).
- [x] Drive playlists private: set private again right after making them, and a daily sweep turns any public drive (and helper) playlists private (#192).

- [x] Passenger song requests by QR (More → Requests): passengers scan, search Spotify on their phone and add songs to the car's queue; replaces the Jam QR (#190). Passengers can only add songs: search-only pass, the radio queues through an ntfy.sh relay (#191).
- [x] Cartoons tested on Boise State at Texas (live): every play read at the right spot; a fumble the offense recovered is now labelled "FUMBLE, RECOVERED" instead of a turnover (#189).
- [x] News: a US tab (NPR, ABC, CBS, NBC, PBS NewsHour, WSJ, New York Post, Fox News, Washington Examiner) beside World and Local (#188).
- [x] Cartoons tested on the live Iowa at Tennessee game: the play spot now comes from ESPN's yard line (it was defaulting to the 35), college play wording for field goals, kickoffs and returns is read, fumbles and blocked kicks are labelled, and ESPN's weather words are found when it swaps its fields (#187).
- [x] The problem reports key saved on the phone fills itself in on the radio sooner: checked when a report is sent without a key; tested phone → radio with a faked Spotify (#186).
- [x] Report a problem: a note and the problem log go to the private `lyrics-reports` repo as an issue; Claude sessions list open reports at start-up (#185).
- [x] News: a note explaining the Bias and Reliability % (open the first time, then one line; tap a score to open it) (#184).
- [x] News: Read article button on each story (web window on the player in the app, parked only; new tab in a browser) (#183).
- [x] News: each source's Ad Fontes reliability score as a % next to the bias, and longer summaries (#182).
- [x] News in the More grid: World and Local headlines with a short summary and each source's Ad Fontes Media bias as a % (#181).
- [x] Cartoon football: long runs, catches and returns weave with cuts, sometimes bounce outside, and defenders dive and miss, different on every play (#180).
- [x] Cartoon scoreboard starts with the score before the play and ticks up when the points go on (#179).
- [x] Cartoon touchdowns: defenders chasing the scorer pull up short instead of ending on top of him in the end zone (#178).
- [x] Cartoon fixes: the end zones (a clip near your own goal line failed to draw; the end-zone word now runs sideline to sideline inside the end zone), baseball players face the right way (fielders toward the batter, catcher and umpire away), team logos at midfield and centre court, a scoreboard with logos, score and clock, and the sky shows the live weather at the stadium (#177).
- [x] Last-play cartoon in Sports: a short drawn clip of the latest play in a live game (football, basketball, baseball) in your team's own stadium with its fans; tap for full screen; nothing saved on the device (#176). The top-bar score ticker no longer pushes the buttons off the screen with several live games.

- [x] Spotify search in the Dock layout: the player bar hides while you type or the results are open, so the results show above the keyboard right away (no more waiting for it to close); tapping a song closes the keyboard and brings the bar back. Home and Map swapped on the bar so Home is first (#175).
- [x] The More grid no longer squeezes over the player bar with the keyboard up: tapping search closes it, and it hides while the keyboard is open (#174).
- [x] Live sports score moved into the top bar beside the clock (Dock and Centered), off the lyrics and tabs; Home fills the whole screen above the bar in the Dock layout (#173).
- [x] The app as an Android media player for the radio's buttons, steering wheel and lock screen (Settings → Radio media buttons), Start Spotify when the app opens (wakes Spotify on the radio), and Open lyrics when Spotify starts (#172).
- [x] Took Sentry crash reports back out (Stephen didn't want another key or a subscription); errors go only to the Problem log again. The rain forecast line stays (#171).

- [x] Crash reports to Sentry (page errors and Android app crashes; off until a DSN is set) and "Rain in about 30 min / Stopping in …" on the weather chip from Open-Meteo's 15-minute forecast (#170). LRCLIB stays the lyrics source (Musixmatch's free API has no timed lyrics); RainViewer stays the radar (Tomorrow.io would need a key for little more).

- [x] Snow on the map follows how hard it snows, and parts of the map look snow-covered while it snows (thicker in heavier snow) (#169).
- [x] Settings → Preview weather on the map, to see each rain level and the other effects without waiting for the weather (#168).
- [x] Rain on the map follows how hard it is raining: more drops and faster falls in heavier rain (#167).
- [x] Month test #8: "Connection lost" shows as soon as a request fails or the radio goes offline (#164).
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
