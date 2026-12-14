# Task list

A running list of work for this app. Add new tasks under **Open**, and move them to **Done** (with the PR) when they're finished.

## Open

- [ ] Test the Spotify search fix (#141), the other keyboard fixes (#142) and the lyric timing fix (#144) on the truck radio. *Needs Stephen.*
- [ ] Refine the lyric speed: lyrics run early. *In progress.*
- [ ] On the truck radio: open the app with no signal, and send a photo of the speed line at the top of Settings → Problem log after a drive. *Needs Stephen.*
- [ ] Month-long test with 30 people: finish the run, report the issues, fix the real ones. *In progress (see HANDOFF.md).*
- [ ] Check on the radio whether songs still pause for a second after the app update with #146. *Needs Stephen.*

## Done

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
