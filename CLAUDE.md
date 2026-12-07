# Notes for Claude

- **Keep `README.md` up to date with every change.** Any PR that adds, removes or changes a feature, a setting, a data source or how the app is built or updated must update the matching part of `README.md` in the same PR.
- Bump `PAGE_BUILD` in `index.html` on every page change; it is shown in Settings → App version.
- Changes under `android/` trigger an APK build (`.github/workflows/build-apk.yml`); keep the Java compatible with minSdk 21.
- The app runs on a slow car head unit (Snapdragon 665): avoid per-frame work, full-screen repaints and large layout changes.
- Ask the user before merging a pull request.
