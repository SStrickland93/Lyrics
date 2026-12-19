# Notes for Claude

- **Keep `TODO.md` current.** Read it at the start of a task; add new asks under Open and move finished ones to Done with the PR number, in the same PR as the work.
- **Keep `HANDOFF.md` current.** Several sessions work on this repo at once. Before you finish a task, update its **Pick up here** section (newest first, short): what you did, what's still running or half done, and the next step. The start-up hook prints it to every new session.
- **Keep `README.md` up to date with every change.** Any PR that adds, removes or changes a feature, a setting, a data source or how the app is built or updated must update the matching part of `README.md` in the same PR.
- Bump `PAGE_BUILD` in `index.html` on every page change; it is shown in Settings → App version.
- Changes under `android/` trigger an APK build (`.github/workflows/build-apk.yml`); keep the Java compatible with minSdk 21.
- The app runs on a slow car head unit (Snapdragon 665): avoid per-frame work, full-screen repaints and large layout changes.
- **Merge every pull request as soon as the request it answers is done and tested** (squash merge), without asking first. This is the user's standing instruction. Still say in the reply what was merged.
- Before merging a page change, run the simulator (`tools/sim`, see its README): `npm run sim:quick` for small changes, `npm run sim` for bigger ones. Fix what it finds, or say why it's not a bug.
- **Problem reports from the radio** arrive as issues in the private repo `SStrickland93/lyrics-reports` (the start-up hook lists the open ones). Read them at the start of a task; when one is fixed, comment on it with the PR and close it.
