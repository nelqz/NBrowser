# NBrowser

A minimal, privacy-minded Android browser built on the system WebView.
No ads, no analytics, no account — just tabs, downloads, and controls that
put you in charge of what sites can do.

## Features

- **Tabs** — up to 10 tabs, lazy restore after rotation or process death
  (only the active tab reloads immediately), renderer-crash recovery that
  recreates the tab instead of killing the app.
- **Downloads** — confirmation dialog with file name/size/type/source,
  live progress dialog and per-row progress, retry on failure, automatic
  removal of entries whose files were deleted externally.
- **Bookmarks & history** — star button to bookmark the current page, a
  library panel for bookmarks and a capped, de-duplicated history list
  (long-press an entry to remove it, or clear history in one tap).
- **Find in page** — floating find bar with match count and next/previous.
- **Share page**, **desktop-site mode per tab**.
- **Auto-hiding chrome** — pills slide away while scrolling, like other
  modern browsers.
- **File uploads and HTML5 fullscreen** video.

## Privacy

All settings are stored locally only. Highlights:

- Block third-party cookies (on by default), tracker/ad host blocking
- Strict security: mixed content and invalid certificates are refused
- Safe Browsing, optional cookie/JavaScript/image/pop-up controls
- **HTTPS-only mode** (off by default): upgrades HTTP main-frame loads to
  HTTPS; localhost and private-network addresses are exempt
- **Clear on exit**: wipes cookies, cache, storage, form data, HTTP auth,
  SSL preferences, history, and download records when you leave — and
  again on the next fresh launch, in case the process died mid-wipe
- Websites can never access location, camera, or microphone: permission
  requests are always denied
- External (`tel:`, `mailto:`, `intent://`, …) links only open other apps
  on a genuine tap, through an allowlisted scheme with a rebuilt intent

Note: cleartext HTTP is permitted at the app level so that HTTP and
localhost sites remain reachable; HTTPS-only mode (above) is the opt-in
way to refuse it.

## Known limitations

- Downloads of generated (`blob:`/`data:`) files are not supported yet.
- No password manager / autofill — use your password manager app.
- Camera/microphone/location site features are always denied by design.

## Building

Open the project in Android Studio (or AIDE+) and build the `debug`
variant. Requirements: Android SDK 36 to compile, runs on Android 5.0
(API 21) and newer, targets API 35.

- Package: `com.n.browser`
- App name: NBrowser

## License

MIT — see [LICENSE](LICENSE).
