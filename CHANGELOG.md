# Changelog

All notable changes to Movie Roulette Tuesday for Android.

## 1.3 (versionCode 9)

Released December 31, 2026 as a signed APK on [GitHub Releases](https://github.com/movieroulettetuesday/mrt-android/releases/tag/v1.3-android) ([install guide](https://movieroulettetuesday.github.io/movie-roulette-tuesday/android.html)). APK SHA-256: `cc4a6b8b57b28edd37d278ae7ed6d82fcb431db8fd946800b2ddcc7b7095f623` (built from `c40cde49`).

- New walnut-and-brass roulette wheel with a ball that drops and hops into place, a ball-drop sound, and hop-tap haptics. It switches on by itself on January 2, 2027; until then the classic wheel (and the December holiday skin) stays.
- The Spin of the Day home-screen widget uses the new wheel art in every size, and a Quick Settings "Spin" tile starts a spin.
- Spin for me picks a movie that leans toward your taste. The gear on the Roulette tab opens Spin options: turn Spin for me on, include rewatches, or stay on your services.
- Where to Watch alerts (off by default): get a notification when a movie on your watchlist starts streaming on one of your services, at most once a week.
- Share on the Roulette result sends a picture card of your spin, in light or dark to match your theme.
- Movie pages show a Synopsis with tappable tag chips. Tap a chip to filter the Movies list by that tag.
- If You Like This on Movie and Episode pages can include films the hosts haven't covered yet (450 of them), marked "Not on the show yet", each with a Suggest it button.
- Episode pages show "What We Had for Dinner" between About and Movie Discussed when we know what the hosts ate. Episodes without dinner details show nothing extra.
- The bundled catalog has 188 movies, adding The Gate and Home Alone.
- Fixed: after you dismiss a For You poster with Not for Me, the row no longer leaves a thin sliver of the previous poster at the left edge.
- Dinner details, movie info and the movie list now load the latest version from the web when you are online. The copy bundled in the app is only used as a fallback.
- Fixed: the Spin of the Day widget could show nothing or out-of-date info.
- New roulette ball-drop sound: a real casino recording, “Ruletti / Roulette, a few rolls, close sound” by YleArkisto / Yle, used under CC BY 4.0. The credit is in Settings › Credits & About.

## 1.2 (versionCode 7)

Released December 5, 2026 as a signed APK on [GitHub Releases](https://github.com/movieroulettetuesday/mrt-android/releases/tag/v1.2-android) ([install guide](https://movieroulettetuesday.github.io/movie-roulette-tuesday/android.html)). APK SHA-256: `175c4610263d65dffdba4e583a5ab18f0b96dc99d7072f845c12141ae3daebc2` (built from `f7c96284`).

- For You on the Movies tab: posters picked from your ratings, watchlist and spins, plus a Because you liked X row. Long-press for Watchlist, Mark Watched, Why This?, or Not for Me (with Undo). A See All page has New to Me and Rewatch Favorites (movies you've watched and rated 4 stars or more).
- Movies you pick during onboarding show in Rewatch Favorites once you rate them 4 stars or more.
- New users get a short welcome (pick 3 movies you love and your services). Existing users see a dismissible Personalize for me card instead.
- Settings › Personalization: turn Personalize off, review Not for me with Show Again, Reset My Taste (ratings stay), and import a Letterboxd export (ZIP or CSV). Only movies on the show are added, and nothing you already set is changed. Worked out on your phone; nothing is sent.
- Where to Watch follows the shared offers rules: your services first, then free, stream, and rent or buy, with no prices. Stream rows open the provider's official page when we have it.
- Movie and Episode pages get an If you like this row, with the subtitle "Similar genre, era and themes". The row still shows when there are only one or two matches. Posters use the catalog image when there is one, or the designed fallback tile.
- The bundled catalog is the final 1.2 file from iOS (186 movies, 185 posters, 58 films with related lists, official watch links).
- Holiday snow and wheel lights start again after returning to the app, including when Battery Saver or Remove animations turned off while it was in the background. The theme and the holiday icon offer or switch-back prompt also update if the season started or ended while the app was away.
- The holiday icon offer and the after-season switch-back prompt wait until first-launch onboarding is finished or skipped.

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
