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
- **Achievements** that pay coins.
- **Time Guard** to block distracting apps on a schedule, a mindful-break space and ambient soundscapes.
- A live ongoing notification with the timer and your plant, and the focus screen shows over the lock screen.

## Build and install
Needs Android Studio (or the Android SDK) and a phone running Android 8 or newer.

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
- `weather/Weather.kt`: current weather from Open-Meteo (no API key needed)
- `ui/`: Compose screens; plant sprites live in `res/drawable-nodpi/sp_<plant>_<stage>.webp`

## Credits
Plant artwork was generated with Google Gemini. Code is under the MIT licence (see `LICENSE`).
