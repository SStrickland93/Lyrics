# Task list

A running list of work for this app. Add new tasks under **Open**, and move them to **Done** (with the PR) when they're finished.

## Open

- [ ] Test the Spotify search fix (#141), the other keyboard fixes (#142) and the lyric timing fix (#144) on the truck radio. *Needs Stephen.*
- [ ] Refine the lyric speed: lyrics run early. *In progress.*
- [ ] Month-long test as 30 different drivers (`tools/sim/month.js`): run it, list the issues and pain points, document the tool. *In progress.*
- [ ] Check on the radio whether songs still pause for a second after the gentler truck-adapter reconnects (#146). *Needs Stephen.*

### Speed on the radio
- [ ] Let the app start with no signal: save the page itself on the radio (service worker), so it opens in a garage or dead zone instead of the offline screen.
- [ ] Stop redrawing 60 times a second when nothing moves: slow the lyrics loop while paused or on the clock screen, and slide the song bar (transform) instead of resizing it.
- [ ] Lighten the karaoke glow: update the sweep about 15 times a second instead of every frame.
- [ ] Measure speed on the radio: add slow frames and start-up time to the Problem log.

### In-car experience
- [ ] Find lyrics for more songs: when LRCLIB has none, try lyrics.ovh and pace them to the song.
- [ ] Show the next song in the bottom bar for the last 15–20 seconds of a track.

### Useful info on screen
- [ ] Warn when the fuel range is shorter than the route left, and suggest a gas stop on the way.
- [ ] Heads-up about 15 minutes before your teams play: matchup and TV channel, shown and spoken.
- [ ] "Sunset in X minutes" on the trip card on long drives.

## Done

- [x] Gentler truck adapter reconnects, a likely cause of songs pausing for a second (#146).
- [x] Keep the other typing screens clear of the on-screen keyboard (#142).
