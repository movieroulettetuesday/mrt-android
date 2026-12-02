# Changelog

All notable changes to Movie Roulette Tuesday for Android.

## 1.1.1 (versionCode 4)

Released Nov 29, 2026 as a signed APK on [GitHub Releases](https://github.com/movieroulettetuesday/mrt-android/releases/tag/v1.1.1-android) ([install guide](https://movieroulettetuesday.github.io/movie-roulette-tuesday/android.html)).

- Holiday theme from Dec 1 through Jan 1: lights around the wheel and snow on the Roulette tab, still when animations are off or Battery Saver is on. Settings > Holidays turns it off. The Spin of the Day widget shows a row of lights during the season.
- Optional holiday app icon, offered once in December, with a one-time question after Jan 1 about switching back. Switch either way in Settings > Holidays.
- New holiday icon art, shared with iOS.
- Under the hood: the launcher icon now comes from two activity-aliases, and the app's activity is `MrtActivity`. The classic icon keeps its old component name, so home-screen icons survive this update.

## 1.1 (versionCode 3)

Released Nov 19, 2026 as a signed APK on [GitHub Releases](https://github.com/movieroulettetuesday/mrt-android/releases/tag/v1.1-android) ([install guide](https://movieroulettetuesday.github.io/movie-roulette-tuesday/android.html)).


- Search Movies and Episodes by title, year, episode number (like S4E39, 4x39 or "season 4 episode 39"), genre, or streaming service.
- On supported devices with Gemini Nano, type a question such as "free 80s horror I haven't watched" and it becomes filters you can remove. A question about the other list takes you there. Regular search still works when Gemini Nano isn't available.
- On supported devices with Gemini Nano, Pick for Me on the Roulette tab chooses an unwatched movie, favoring your watchlist and your services, and gives a short reason from fixed lines plus facts the app already knows. The button is hidden when Gemini Nano isn't available and says it isn't ready yet while the model downloads.
- Home screen shortcuts for Spin, the latest episode, your watchlist, and Pick for Me.
- House Rules now explains the wheel, Pick for Me, search, your lists, shortcuts, and the home screen widget.
- Spin and Stop are easier to tap on a smaller wheel, and the result sheet scrolls only when the content doesn't fit.
- The built-in movie list is up to date (184 movies).
