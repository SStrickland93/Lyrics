# Lyrics

A car head-unit app that shows the words to whatever is playing on Spotify, along with navigation, live weather, your music library and your teams' scores. It is built for a GT6-NA-QCOM Android head unit (Snapdragon 665), with large tap targets and light enough to run while driving.

- **Web app:** https://sstrickland93.github.io/Lyrics/ (served by GitHub Pages from `main`)
- **Android app:** a thin wrapper that opens the web app full screen and adds features a web page can't (spoken directions, lyrics over Google Maps, sharing lyrics to LRCLIB, self-updating). The latest build is published as the [`apk-latest` release](https://github.com/SStrickland93/Lyrics/releases/tag/apk-latest).

Settings → **Save data** (Auto / On / Off) is for a phone hotspot or a small plan. It checks Spotify every 10 s instead of 5 (and right when the song should end, so lyrics aren't late), traffic every 10 minutes, the route every 5, rain radar every 10 and scores every 2, and looks for page updates hourly. **Auto**, the default, turns it on whenever Android reports the connection as metered, as a phone hotspot usually is.

Settings → **Problem log** keeps the last 60 things that went wrong on the device: script errors, requests that failed, timed out or were refused (429/5xx), and warnings the app showed. Repeats within an hour count up instead of adding lines. Keys, tokens and long IDs are blanked out. **View** lists them. **Photo** shows the newest ones in large plain text on the whole screen (tap to close), so a phone photo of it can be sent to Claude. **Show QR** puts them in a QR code: scan it with the phone camera and paste the text. **Copy** and **Clear** do what they say.

Settings → **Backup**: **Save** writes your settings, TomTom / Ticketmaster keys, places, teams, history, lyrics you typed in and song timings to one `lyrics-backup-<date>.json` file. Your Spotify login and caches are left out. On the radio, Android's file picker asks where to save it; a USB stick survives a factory reset. In a browser the file downloads. **Restore** reads a backup back in, keeps your current Spotify login, and reloads.

**Automatic backup** (Android app): tap **Choose folder** once and pick a folder in Android's folder picker. A USB stick left in the radio is best, because it survives a factory reset or a new radio. The same backup is then written there on its own, as `lyrics-auto-<date>-<time>.json`:
- within the hour after something important changes (service log, fill-ups, odometer, trouble codes, trails, places, keys, your own lyrics);
- daily if anything else changed, and at least weekly;
- only while parked, unless the last one is over a week old.

The newest 4 are kept in the folder, and the newest is also kept inside the app (**Restore the app's copy**, tap twice). Settings shows when the last backup was saved. If the folder can't be reached (stick unplugged) or nothing has saved for 2 weeks, it says so there and gives a short notice once a day. To restore after a reset, use **Restore** and pick the newest file on the stick.

Settings → **Saved data** shows how much of the browser's ~5 MB storage the app is using, with a **Clear caches** button. Storage looks after itself: a tidy-up shortly after start-up drops Spotify caches older than 2 days and artist bios older than 7 days, and keeps the timings of the 1,500 most recently used songs. If a save ever finds storage full, it frees space (caches first, then the oldest song timings) and tries again instead of failing. Lyrics you typed in yourself are never removed.

Settings → **App version** shows which page version the radio is running (`PAGE_BUILD` in `index.html`) and which app build is installed.

## Features

### Lyrics
- **Synced lyrics** from [LRCLIB](https://lrclib.net). Lyrics from a different-length version of the song are stretched to fit, and broken timed lyrics (every line squeezed into a few seconds) fall back to pacing.
- **Lyrics for dead zones:** when a song starts, the lyrics for the next 3 songs in the queue are fetched too and kept (the last 40 songs' lyrics are cached), so they still show if the signal drops. It uses the queue the app already gets from Spotify, so it costs no extra Spotify requests while Keep the music going is on.
- **Lyrics for the whole playlist:** when a playlist or album starts, the lyrics for up to 80 of its songs are saved on the device in the background (one every 2 seconds, 5 on Save data; up to 150 songs kept), so they still show in dead zones. Map tiles aren't downloaded ahead of time because the free map servers don't allow bulk downloading; tiles you've already seen are kept (see Tile cache).
- **Tap a line** to jump the song to that line. Holding or scrolling never jumps, and the lyrics glide back to the current line a few seconds after you let go.
- **Sync:** refresh the position, then tap the line being sung to line the lyrics up. Use Earlier or Later in Settings to fine-tune.
- **Untimed lyrics are paced to the song.** Tap the line being sung to lock it; the lines around it follow your pace, and the locks are remembered per song.
- **Add your own lyrics** with the **Lyrics** button, or **Add lyrics** when a song has none:
  - Paste or type the words. They're saved on the device for that song and used instead of LRCLIB. Pasted `[mm:ss]` lyrics keep their timing.
  - **Time them (tap along):** the song restarts and you tap as each outlined line starts, with Undo and Stop.
  - **Share to LRCLIB** (Android app only): publishes them so they work everywhere. The app solves LRCLIB's proof-of-work anti-spam puzzle natively (`LrclibPublisher.java`).
- **Karaoke lights:** a neon glow coloured by the song's energy, with the sung part sweeping across the current line.
- **Lyrics over Google Maps:** a floating strip with the current line, shown over other apps (Android app only).
- **Truck gauges** (Android app; **Truck** button): with a Bluetooth OBD-II adapter (ELM327, classic Bluetooth; BLE-only adapters aren't supported) paired in Android's Bluetooth settings, tap Connect and pick it. It shows engine speed, road speed, coolant, fuel level, battery voltage, engine load and intake air, updated every second, plus the check-engine light and any trouble codes with plain-English meanings (common generic codes built in; others by system/area, and maker-specific codes say to look them up). Each code gets an **urgency** (Stop soon / Get it checked soon / When convenient) and what to do, which is also spoken with a new code. **Pending codes** (faults seen once that haven't turned the light on yet), the miles driven with the light on and the miles since the codes were last cleared are shown too. **Clear codes** (only while parked, tap twice) turns the light off after a fix; it warns that this also resets the emissions readiness checks. Past codes are kept, and a code that returns after clearing is marked. **Tire pressure (TPMS) codes** are explained too (Toyota's C2121–C2124 no-signal and C2177 not-registered codes, GM's per-wheel sensor and not-learned codes, Ford's rear-sensor codes, Chrysler/Jeep's sensor 1), but most trucks keep those in the body computer, which a basic OBD adapter doesn't read, so they appear only if the truck passes them on.
- **Tire pressures (Toyota):** on a Toyota such as the Tacoma, the app also asks the tire pressure computer directly (every 30 s; temperatures every minute) and shows each tire's pressure and temperature, plus the spare if it has a sensor. A sensor that doesn't answer shows "No signal" (usually a dead sensor battery); before the sensors have reported at all (often until you've driven a few minutes) it says it's waiting for them. The answer decoding is checked against all 255 recorded 2019 and 2023 Tacoma answers in OBDb's tests, including repeated and leftover frames. It speaks up when a tire is under 24 psi or 5+ psi under the other side of the same axle, or loses 3+ psi within about 10 minutes. It tries both of Toyota's request styles (Tacoma 2016–2023, and 2005–2015 / 2024+) and stops asking for the session if the truck answers neither. Needs an adapter that supports CAN extended addressing (ELM327 v1.4 or later; some cheap clones don't). Request details come from the [OBDb Toyota-Tacoma signal set](https://github.com/OBDb/Toyota-Tacoma) (CC BY-SA 4.0). It also shows **fuel economy**: live mpg (gal/h at idle) and the average for this drive, which resets after 30 minutes parked. That comes from the truck's fuel-rate reading or, on petrol engines, from the air flow; diesels without a fuel-rate reading show no mpg. It gives **warm-up / cool-down hints** once per drive: "the engine's warmed up" (after a cold start, at 160 °F), "easy on it, the engine is still cold" (over 3,500 rpm below 140 °F), and after about 3 minutes of hard pulling, "let it idle a minute before you shut it off" when you stop. Anywhere in the app it speaks up for a new trouble code, coolant at 230 °F or more, or the battery under 12.8 V for 30 s with the engine running. The adapter is remembered and reconnected at start-up, retrying every 15 s while the truck is off. Charging over 15.2 V for 30 s is flagged too.
- **Transmission and traction (Toyota):** on a Toyota such as the Tacoma, the Truck tab also shows the **transmission fluid temperature** (pan and after the torque converter, every 5 s) and speaks up at 240 °F (pan) or 250 °F (converter), when it suggests easing off or idling in park to cool; normal is roughly 150–200 °F. While moving it shows the **four wheel speeds** (every 2 s), marks a wheel that's spinning (25% and 4+ km/h faster than the slowest) and when **traction control** is braking a wheel or cutting power, and counts the slips per drive (shown, not spoken). Requests and scaling are from the same OBDb signal set, checked against its 124 recorded 2019/2023 Tacoma answers; requests the truck never answers are dropped after 3 tries.
  - **Range (miles to empty):** set your tank size once in the Truck tab. Range is fuel level × tank × your average mpg (built from your connected drives, roughly the last 600 miles). It shows as a gauge, in the low-fuel warning, and by voice ("how far can I go").
  - **Fill-up log:** a jump of 15 points or more in the (smoothed) fuel level is logged as a fill-up, with gallons from the tank size and the miles tracked. Add the price per gallon in the Truck tab for this month's spending, and the real mpg between the last two fill-ups.
  - **Battery health:** while the key is on and the engine isn't running, the adapter's voltage is read several times a second to catch the dip while the starter cranks. The Truck tab shows the last start (Good at 10 V or more, Fair, Weak under 9.6 V) and the last 12 starts. It warns when two of the last three starts dipped under 9.6 V, or when the battery was under 12.2 V before starting.
  It only reads: it never clears codes. Android code: `ObdLink.java`.
- **Home and Work** (map, top of the "Where to?" list): tap to start a route there, replacing the current trip. The first time, it asks you to search for the address and pick it; **Change** sets it again. Voice: "navigate home", "take me to work", "add a stop at home". Saved on the device and included in backups.
- **Voice commands:** tap the mic at the end of the search bar, or press the steering-wheel voice button if the radio passes it to the app. Then say "play <song>" (or "<song> by <artist>"), "next", "previous", "pause", "play", "like this song", "what's playing", "volume up/down", "navigate to <place>", "navigate home" / "to work", "add a stop at <place>", "cancel the route", "how long until I get there", "what's the speed limit" or "open/close the map". Answers are shown at the top and spoken. The radio uses Android's speech recognizer, so it needs Google speech services and asks for the microphone the first time; music pauses while it listens. In desktop Chrome, Chrome's own recognizer is used. The mic is hidden where no recognizer exists.
- **Open when the truck starts** (Android app only, Settings, on by default): the app opens itself when the radio finishes starting up (`BootReceiver`, on `BOOT_COMPLETED` / `QUICKBOOT_POWERON`). Android 10 and later only allow this once "Display over other apps" is allowed for the app, so the button shows **Allow…** until then. Radios that sleep rather than shut down don't send a start-up signal; there the app is simply still open when you come back. With **Resume Spotify on start** on, if nothing is playing 12 seconds after the app opened itself, it presses **Start Spotify** (resumes on your phone or the last device used).
### Playback
- Play/pause, next, restart, **replay the last song**, like/unlike, volume, and seeking on the progress bar. The upright volume slider runs exactly the album art's height (top to bottom), with the speaker and level just under it, and the song bar lines up under the artwork and volume slider (same width); both scale with the screen and look alike: the same thin track, filled up to the current level, and the same knob.
- **Sleep timer:** the moon button after Next steps through 15, 30, 45, 60 and 90 minutes, then "end of this song" (♪), then off; a badge shows the minutes left. Where Spotify lets the app set the volume it fades out over the last 30 seconds, pauses, then restores the volume. By voice: "sleep timer 30 minutes", "stop the music in an hour", "stop after this song", "cancel sleep timer".
- **Tune (bass and treble):** the sliders button after the moon opens Bass, Mid and Treble (±12 dB, or the radio's own limit), Bass boost, an On/Off switch and presets (Flat, Bass, Road, Rock, Vocals, Treble, Night). In the Android app it uses Android's built-in equalizer: it's put on the radio's whole sound output, and on any player that announces itself to equalizer apps (Spotify does), so where the radio allows it shapes Bluetooth and Spotify alike. The panel says which one it reached; if the radio refuses both, **Radio's own equalizer** opens the radio's equalizer screen if it has one. Settings are kept and put back each time the app starts. Needs app update (the `MODIFY_AUDIO_SETTINGS` permission, which Android grants without asking).
- **Search** Spotify and tap a result to play it.
- **Queue:** see what's up next and tap a song to play it now, with one request to Spotify, never a skip per song. Inside a playlist or album it jumps straight there and the rest follows. Otherwise it plays that song directly with the rest of Next up lined up after it.
- **Home:** recent listening, your playlists, saved albums and artists. Albums, artists and **playlists** open a page listing their songs; tap one to play from there. The rest of the album or playlist follows in order (shuffle is turned off), so Next up shows what comes after it. If Spotify can't send part of Home, the last copy of that part stays on screen instead of going blank.
- **For You · Daily Mix:** a private playlist in your Spotify account, rebuilt once a day from your listening. Spotify no longer gives new apps its recommendations, so the app builds the mix itself:
  - about 60% songs from other artists in your top genres;
  - the rest songs by your favourite artists that you haven't played lately;
  - it leaves out recent plays, your current top songs and the last two days' picks.
  - **New picks now** rebuilds it on demand.
  - Spotify stopped giving new apps artists' genres in 2026. Without them, the discovery songs come from searching your favourite artists' names, which brings up artists they work with or who sound like them. If Spotify returns too little, the mix is topped up with liked songs and long-term favourites you haven't played lately.
  - The mix is made as soon as you open Home if there isn't one yet. If it can't be made, the Made for you shelf says why and has a **Try again** button.
- **Genre mixes:** up to five more daily playlists next to For You, one for each kind of music you play most (for example Country Mix, Hip-Hop Mix, Rock Mix):
  - Your artists are sorted into styles using their genres from Spotify or, since Spotify no longer gives new apps genres, their community tags from [MusicBrainz](https://musicbrainz.org) (one lookup a second, saved on the device for 30 days).
  - A style needs at least two of your artists to get a mix. Each mix is about half songs by your artists in that style and half by others in it, rebuilt daily (called "Genre Mix · …" in Spotify). Searches are sent the same plain way as the Search button. When they come back thin, the mix is filled from your liked songs and long-term favourites by that style's artists, allowing more songs per artist for a style with only a few.
  - **New picks now** on a genre mix's page rebuilds all of them.
  - While they're being made, the Made for you shelf shows progress ("Finding your genres… 12 of 40 artists", then each mix). If they can't be made it says why, with a **Try again** button. The first run takes about a second per artist; after that the genres are saved.
- **Keep the music going** (Settings, on by default): when a playlist or album ends, Spotify's autoplay can get stuck repeating the same few songs. Each time the song changes, the app checks what's next. If the upcoming list repeats itself (the sign of a stuck autoplay loop; a playlist never lists a song twice) or is empty, it queues a new song you haven't heard lately, picked from artists like the one playing, so the music keeps changing for as long as you drive. Replaying a playlist you just heard is left alone. If a loop starts anyway (two repeats in a row with Spotify's repeat off), it queues a new song and skips to it. Songs you start yourself in the app are never skipped.
- **YouTube** (button under the player): in the Android app, YouTube opens in a window on the player, in place of the album art and song title, with your playback controls still below it. A bar above it has Back, Home, **My YouTube** and ×; the radio's Back button also steps back inside it, and videos can go full screen. The window is signed out: YouTube's general Home, search and videos. Google doesn't allow signing in to an account inside an app's own web view, so **My YouTube** (or YouTube's own Sign in) opens your signed-in YouTube in Chrome's side panel instead (sign in to YouTube in Chrome once). It opens only while parked (GPS or the truck's speed), then stays open until you close it. It steps out of sight under dialogs, pausing any video. An older app version opens the Chrome panel directly. On a phone or computer the button opens YouTube in a new tab.
- **History:** Spotify's own list (only songs played at least 30 seconds, last 50) merged with every song the app saw playing, newest first, up to 300.
- **Tabs on the right** (Home, Queue, Liked, History, Top 10, Shows, Jam, Sports, and Settings) sit beside the lyrics instead of over them: the lyrics move to the space between the song and the tab, in a slightly smaller size. On smaller screens the tab narrows (to no less than 360 px) so the lyrics keep about 300 px.
- **My Liked** (with a filter), **History**, **Top 10** (tap a song to play it, or an artist to open their page with their albums, singles, Play and Shuffle; Back returns to the Top 10), **Shows** (podcasts), and **Jam QR**, a QR code for your Spotify Jam link.

### Sports
- The **Sports** button opens **Your teams**, with data from ESPN's public site feed (`site.api.espn.com`, no key needed):
  - Texas Longhorns football and basketball
  - Georgia Southern Eagles football and basketball
  - Atlanta Braves
  - Atlanta Falcons
- Each card shows:
  - the record and standing;
  - the next game, with local time and TV channel;
  - the last result;
  - three headlines about the team.
- **Live games:**
  - the score as it happens and the clock;
  - down and distance with possession (football), or count, outs and runners (baseball);
  - the last play;
  - the score by quarter or inning;
  - the game's top players.
- **During a game:** a score ticker shows in the left column under the buttons, clear of the lyrics and the map (tap it for the full card). On a narrow screen without the two-column layout it shows at the top. Optionally, each score is read out, like "Touchdown, Falcons! Falcons 14, Lions 10."
- **Your teams can be changed** at the bottom of the panel: remove any, or **Add a team**. Pick a league (NFL, MLB, NBA, WNBA, NHL, MLS, college football, men's or women's college basketball), type a few letters and tap Add. The team list comes from each league's standings. The list is kept on the device.
- The live updates setting (Ticker, Ticker + voice, Off) is there too.
- Cards appear one by one as they load (three teams at a time, retrying once). A team that still can't load says why.
- **Works in any browser:** the app only reads ESPN feeds that allow web pages to read them (team schedules, standings, scoreboards, game summaries and news). ESPN's team-info pages block browsers, so the record, standing and games come from the team's schedule, including the postseason.
- **If the radio's browser can't reach ESPN** ("Failed to fetch"), the Android app fetches the data instead (`WebFetch.java`, allowed for `site.api.espn.com` only) for the rest of the session.
- **How often it checks:** each team every 30 minutes, every 2 minutes when a game is about to start, and every 30 seconds while it's on.
- **Logos** come from ESPN's image server at radio size (about 5 KB each). They're saved on the device, so they show instantly and still appear in dead zones.

### Trips (Android app)
- **Drive detection:** a drive starts once you're moving over about 9 mph, and ends after 5 minutes stopped with the engine off (or when the app reopens long after the last fix). Drives under 0.3 mi or 2 minutes are dropped.
- **Drive recap:** when a drive ends a card shows where you went (place names from Photon), miles, time, average and top mph, mpg (with the truck connected) and the song you played most.
- **Trip log:** the Trips button opens the last 100 drives, newest first.
- **Drive soundtrack:** drives of 10+ minutes with 4+ songs are saved as a private Spotify playlist "Drive · date · from → to". Only the newest 10 are kept (older ones are unfollowed). Turn it off in the Trips panel.
- **Where you parked:** the spot is saved when you stop and synced through the private "Lyrics App Settings" playlist. Open the page on your phone and the map shows a P marker and a "Parked … ago" chip with walking Directions (hidden after 7 days, when you're within 100 m, or with ×).
- **Maintenance reminders:** oil change, tire rotation, engine and cabin air filters, brake check, transmission fluid, coolant, spark plugs, wiper blades and a battery test, each by miles and/or months (whichever comes first; tap either to change it or switch it off). Miles come from the truck's own odometer when the OBD adapter can read it (newer trucks), otherwise from the odometer you enter once with **Set odometer** plus the miles the app tracks. **Done** resets an item and adds the date and mileage to the **service log**. Set your **registration renewal** date for a reminder. **Schedule** loads Toyota's intervals for a 2016–2023 Tacoma (normal driving: oil 10,000 mi / 12 months, tire rotation and brake check 5,000 mi / 6 months, engine air filter 30,000 mi / 36 months, cabin filter 15,000 mi / 12 months, coolant 100,000 mi / 10 years, spark plugs 120,000 mi; **Towing / off-road** halves oil and air filter), from Toyota's maintenance guide as summarised by service sites, so check the owner's guide too. **Add a past service** puts an earlier service (copied from the Toyota app, a receipt or the dealer) in the log with its date and odometer reading; the newest one for each item resets its countdown. It needs the odometer set first.
- **Cost per drive:** each drive in Trips shows what its fuel cost: the adapter's gallons for that drive (or miles ÷ your average mpg) times the newest price you entered on a fill-up. The top of Trips shows this month's drives, miles and fuel cost.
- **Trail back:** every drive records its path (a point every 30 m). **Trail back** (in the map's Where to? list, next to Where am I?) draws the current drive's path, or the last one's, and guides you back to where it started without internet: how far back along the trail, which way the trail and the start are, and a spoken heads-up if you go more than about 150 m off it, when you're back on it, and when you reach the start. The map tiles need a connection (or the cache), but the trail and your position show either way.
- **Warning row:** small chips under the player show what needs attention right now: trouble codes, a low tire, a hot transmission or engine, a battery that isn't charging, low fuel, maintenance due or overdue, the registration, a "don't drive" recall, and backups that stopped saving. Red is urgent, yellow soon, green when convenient. Tap one to open its details (Truck, Trips or Settings). It's checked every 10 s and redrawn only when something changes.
- **Start-of-drive briefing:** about 20 seconds after you start out (engine running, or moving if the adapter isn't connected) after being off or parked for 30+ minutes, one spoken summary: the weather where you are and any rain or snow in the next few hours (Open-Meteo), fuel and range, and up to 4 things from the warning row. Warnings already spoken in the last 10 minutes aren't repeated, and it replaces the separate once-a-day maintenance reminder. Settings → **Start-of-drive briefing** turns it off. It talks in the voice chosen for spoken directions: with **Viking** or **Anime** it greets you, reads the weather and fuel, and signs off in that character's own words (the warnings themselves stay word-for-word); **Normal** or **Off** keeps it plain.
- **Recalls:** type the year, make and model once and the app checks the US government's public recall list (NHTSA, no key or account) once a week, lists each recall with what it is, the risk and the fix (flagging "don't drive" / "park outside" ones), and speaks up when a new one appears. It's per model, not per truck: your VIN at nhtsa.gov/recalls or the dealer says which apply to yours. If the radio's browser can't reach NHTSA, the Android app fetches it instead. A spoken reminder plays once a day at the start of a drive when something is within 300 mi or 2 weeks.

### Map and navigation
- **Map:** a Leaflet map with Standard, **Satellite**, Medieval and Dark styles (Medieval and Dark are drawn with SVG filters). Satellite is Esri's World Imagery photos with Esri's road and place-name layers on top, no key needed, dimmed at dusk and night; the photos are cached for dead zones like other tiles, but each is bigger (about 20–40 KB), so it uses more data. The style button sits next to Re-center. **+ and −** buttons just above the layers button zoom in and out (pinching still works too).
- **Day/night:** automatic from the sun's position (or always day or always night). At night the Medieval style shows a traveller's torch glow.
- **Screen at night** (Android app): the screen dims from dusk and further at night, using the same sunset timing (Settings → Screen at night turns it on or off, and Night brightness sets how dark it gets, previewing as you drag; dusk is halfway between that and full). It only changes this app's brightness; some head units ignore an app's brightness and keep their own.
- **Parked clock screen:** after 3 minutes without a touch while parked (not while navigating or with the YouTube window open), a large clock with the date, the weather where you are (Open-Meteo, checked every 15 minutes), what's playing and the fuel range. It updates once a minute, drifts slightly each minute so nothing burns in, and is darker at night. Tap anywhere to come back. Can be turned off in Settings.
- **Place search ("Where to?" and voice):** OpenStreetMap places through Photon, plus the US Census address search for exact house numbers. With your TomTom key, TomTom's search is asked too and its exact addresses and businesses come first (it shares the key's free daily allowance with routing; one search costs a few requests while you type). Voice "navigate to…" uses TomTom first when there's a key.
- **Routing:** TomTom with live traffic when you add your free TomTom key in Settings; otherwise OSRM.
- **Speed limit and your speed:** bottom-left of the map, above the traffic key. Your speed comes from the GPS; it turns red when you're 5 mph or more over the limit. The limit is TomTom's map data for the road you're on (with your TomTom key), checked after about 150 m or 20 s of driving and never while parked, so a couple of hundred lookups an hour at most. When TomTom has no limit for the road (or there's no TomTom key), the app asks OpenStreetMap instead, through the free Overpass service, at most every 30 s or 200 m; those limits carry a small "OSM" tag on the sign. It uses only the road you're on (the nearest one running your way), never a neighbouring road's limit. With no limit from either, just your speed shows.
- **Weather on the way:** on every route the trip card shows a strip with the weather where you are now, points about every 30 minutes along the route on longer drives, and the destination, each with the forecast for the hour you'll get there (Open-Meteo, one request for all points, re-checked every 30 minutes). Rain, snow, storms or fog on the way are spoken once per route ("Rain likely on the way, from about mile 104 to 138, starting around 11:07 PM").
- **Incidents ahead** (with your TomTom key): every 3 minutes while driving a route, TomTom's live incidents around the next ~25 miles. Crashes, closures, lane closures, broken-down vehicles, road work and hazards within 150 m of the road ahead are spoken once each ("Crash reported 5 miles ahead on I-35: right lane blocked"). Plain slow traffic isn't spoken; the map's colours show it.
- **Where am I?** (button under "Where to?", or say "where am I"): the road you're on and the direction, a nearby mile marker if OpenStreetMap has one, the nearest address and your coordinates, spoken and shown for 25 seconds; what a 911 dispatcher asks first.
- **Compass and elevation:** next to your speed, the direction you're driving (N, NE, …, with an arrow; grey when stopped) and your elevation in feet. Elevation comes from Open-Meteo's terrain data (the GPS height isn't measured from sea level), looked up every 300 m or 2 minutes while the map is open (every 1 km on Save data).
- **Traffic key:** with live traffic on, a slim strip above the lyrics strip shows the road colours (green clear → yellow slow → red heavy → dark red standstill). Tap it for the full key; it matches the map style.
  - Routes start in the direction you're facing.
  - Reroutes after two off-route GPS fixes.
  - Offers a faster route when one saves enough time, with a 15-second Undo.
- **Voice directions:** spoken turns in several voices (Android app only).
- **Avoid highways / tolls:** the Avoid button on the trip card cycles None → Highways → Tolls → Both (or say "avoid tolls" / "allow highways"). TomTom routes honour it fully; the free OSRM server may not avoid everything, and the trip card says so when it can't. The choice is passed on to Google Maps too.
- **Gas, food, coffee and rest areas ahead:** the Gas / Food / Rest buttons on the trip card (or Gas, Food, Coffee, Rest area under "Where to?", or say "find gas") list places near the road still ahead, nearest along the route first; without a route, nearby ones in front of you. With your TomTom key they come from TomTom's search (along the route within about a 10-minute detour, or around you). Without a key, or if TomTom fails, they come from OpenStreetMap (Overpass): a light query within about half a mile of the route, or 5 km around you for food and coffee, 10 km for gas and 25 km for rest areas. When Overpass's main free server is busy or slow, the app switches to a second public Overpass server straight away and stays on it for 10 minutes. Tap one, or say "add it", to make it a stop.
- **Break reminder (Android app):** after 2 hours of driving without a 15-minute stop, a spoken reminder with the next rest area on your way, then every hour. Turn it off in the Trips panel.
- **Low fuel (with the truck connected):** when the fuel level reads under 15 % it says so and finds the nearest gas ahead.
- **Performance mode:** lighter map effects at highway speed (Auto, Always or Off).
- **Weather:**
  - Open-Meteo forecast for where you'll arrive;
  - RainViewer radar loop, refreshed every 2 minutes;
  - NWS alerts;
  - on-map rain, snow, fog and lightning effects.
- **Tile cache** (`sw.js`): map tiles you've already seen are kept on the device (up to 4,000) for dead zones and less data. Sports team logos are kept the same way, in their own small cache (up to 300, re-checked monthly).

## How it's built

| Piece | What it is |
|---|---|
| `index.html` | The whole web app: HTML, CSS and JavaScript in one file, no build step. |
| `sw.js` | Service worker that caches OpenStreetMap and Esri map tiles and ESPN team logos only; everything else goes straight to the network. |
| `android/` | The Android wrapper (Java, minSdk 21). `MainActivity` hosts the WebView and the `LyricsNative` JavaScript bridge. `LyricsOverlay` is the strip over other apps, `Voice` is text-to-speech, `Updater` installs new builds, `LrclibPublisher` shares lyrics, `WebFetch` fetches ESPN data when the browser can't, `YouTubeWindow` is the signed-out YouTube window laid over the player, and `YouTubeLauncher` opens signed-in YouTube in a Chrome Custom Tab (side panel) through `androidx.browser`, the app's one library. |
| `.github/workflows/build-apk.yml` | Builds the APK on every push that changes `android/**`. The version code is the run number + 100, and the build is published to the `apk-latest` release. |
| `Lyrics-Android-Build/` | The original upload kit (an early copy of the page and the Android project with setup steps), kept for reference. The live files are the ones above. |

**Data sources:**
- Spotify Web API (login uses Authorization Code with PKCE; the client ID is entered once on the device)
- LRCLIB (lyrics)
- ESPN site API (sports)
- OpenStreetMap and Esri (map tiles)
- TomTom and OSRM (routing)
- TomTom and OpenStreetMap / Overpass (speed limits)
- Open-Meteo (weather)
- RainViewer (radar)
- NWS (weather alerts)
- Wikipedia (artist bios)
- MusicBrainz (artist styles for the genre mixes)

**Spotify's rate limit:** apps in Spotify's Development Mode get a small request allowance. When Spotify answers "slow down" (429), the app pauses every background request until the wait is over (30 seconds when Spotify doesn't say, doubling each time it still refuses, up to an hour), and says so in Home, History and the mixes; your own button presses still go through, and the lyrics keep running. To stay under the limit:
- the mixes make one or two requests at a time, spaced out;
- your top artists, follows and searches are reused for hours;
- Spotify's blocked recommendations are asked for only once;
- the second page of playlists is only read when there is one.

**Settings sync:** your TomTom key is shared between devices through a private "Lyrics App Settings" playlist in your Spotify account. The Jam link uses "Lyrics Jam Link" the same way. These helper playlists are hidden in Home.

## Updating

- **Page changes** (`index.html`, `sw.js`) go live on GitHub Pages a minute or two after merging to `main`. The radio picks them up on its next check, or when the app is reopened.
- **Android changes** build a new APK automatically. The app installs it itself, or right away with Settings → **Update now**.
- Bump `PAGE_BUILD` in `index.html` with every page change, so the version shown in Settings tells you what the radio is running.

If the layout ever gets stuck, open the page with `?reset` on the end of the address to clear the layout and margin settings.
