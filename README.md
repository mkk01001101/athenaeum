# Athenaeum

A focus timer for Android that grows a plant while you work. Stay in the app and it grows through six stages,
from sprout to ancient; leave it and the plant withers. Every session you finish adds plants to your forest and
coins to spend on new species.

## Features
- **Timer or stopwatch.** Pick a length, or count up for as long as you like. Long stopwatch runs grow an ancient
  plant for every 3 hours, with a bonus of +10, +20, +30… coins at each 3-hour mark.
- **Over 100 plants** in themed groups: real plants, orchard, alpine, desert, rainforest, prehistoric, carnivorous,
  alchemy, dream, shadow, music, time, candy, digital, textile, prism, cosmic, scholar, cat plants and more, plus
  legendary prizes for total focus hours.
- **Forest** of everything you've grown, filterable by tag and period, with optional live weather.
- **Stats** by day, week, month or year, per tag; tap a bar to see that day's sessions.
- **Sleep tab.** Sessions tagged "Sleep" get their own forest and stats and don't count toward focus totals,
  coins, prizes or achievements.
- **Tags** you can reorder by holding and dragging.
- **Achievements** that pay coins, from a first sprout up to 10,000 hours of focus.
- **Device sync** between your phone and tablet over your own Wi-Fi: pair once with a 6-digit code, then they sync
  whenever both are open. No account and no server; everything sent is encrypted. A session started on one shows
  live on the other, and tags (including their order) stay the same on both.
- **Per-device leave rule:** on a phone, leaving the app withers your plant; on a tablet it doesn't (both can be
  changed in Focus rules).
- **Tablet layouts** in portrait and landscape.
- **Time Guard** to block distracting apps on a schedule, a mindful-break space and ambient soundscapes.
- A live ongoing notification with the timer and your plant, and the focus screen shows over the lock screen.

## Install
Download the `.apk` file from the [latest release](https://github.com/mkk01001101/athenaeum/releases/latest)
and open it on your phone (Android 8 or newer). Android will ask you to allow installing apps from your browser or
file manager the first time.

From version 1.3 the app checks GitHub for new releases when you open it and offers to update (you can turn this off
in Settings). The first update asks you to allow Athenaeum to install apps; your forest, coins and settings are kept.

## Build it yourself
Needs Android Studio (or the Android SDK). Release builds are signed with a key in `signing/` that isn't in the
repo; without it, they fall back to the debug key.

    ./gradlew assembleDebug
    adb install -r app/build/outputs/apk/debug/app-debug.apk

## Map of the code
- `data/Species.kt`: the plant catalogue, prices and growth stages
- `data/Store.kt`: sessions, coins, settings and the running session (SharedPreferences + JSON)
- `data/Achievements.kt`: achievements and their rewards
- `focus/FocusEngine.kt`: planting, completing and withering, pause/resume, coins and bonuses
- `focus/FocusService.kt`: the foreground service and its ongoing notification
- `guard/`: Time Guard scheduled blocking and the block screen
- `sound/Ambient.kt`: synthesised soundscapes
- `sync/`: pairing, encrypted device-to-device sync and merging (`SyncProtocol.kt`, `SyncState.kt`, `Sync.kt`)
- `weather/Weather.kt`: current weather from Open-Meteo (no API key needed)
- `update/Updater.kt`: checks GitHub releases for a newer version, downloads it and hands it to Android's installer
- `ui/`: Compose screens; plant sprites live in `res/drawable-nodpi/sp_<plant>_<stage>.webp`

## Credits
- Inspired by [Forest](https://www.forestapp.cc/). Athenaeum is an independent hobby project and isn't affiliated
  with or endorsed by Forest or its makers.
- Made with the help of [Claude](https://claude.ai) by Anthropic.
- Plant artwork was generated with Google Gemini.

Code is under the MIT licence (see `LICENSE`).
