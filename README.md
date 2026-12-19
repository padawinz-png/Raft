# Adrift

Adrift: a barebones Android survival raft game in the "Ink & Lantern" art style. Portrait, ink-drawn night world where colour only shows inside the lantern's light. UI follows design option 3A "App Tabs": a status card with three bars on top, five tabs at the bottom.

## Core loop

- **Walk**: tap a raft tile and the survivor walks there. At night, standing outside the lantern light makes you cold much faster.
- **Hook debris**: tap wood, scrap and fish floating past the raft. The hand button fishes (cooldown, random catch).
- **Survive**: hunger drains always, warmth drains at night. Health falls when either is empty. Game over at zero health.
- **Lantern**: the lantern button burns oil (+50) or wood (+20). Lantern fuel drains at night; an empty lantern shrinks the light and makes nights colder.
- **Craft** (tab): plank tiles (grow the raft), lanterns (more light), brazier (warmth, cooking), crop plot, hut (warmth), sail (faster drift, more debris), fish oil, cooked fish. Buildings are placed by tapping a glowing spot.
- **Spirits** (tab): a spirit drifts onto the raft each night and offers one trade. Trades raise friendship hearts. Glow seeds from Mossy grow on crop plots into glow berries.
- **Bag** (tab): eat food. **Map** (tab): raft stats.
- The game saves when the app is paused.

## Debug menu

Tap the bug button on the status card. It has quick actions (items, refill, skip to night/day, spawn spirit/debris, ripen crops, starve, kill, reset), toggles (god mode, free crafting, tile coordinates) and live tunables for every gameplay rate (time speed, day length, drains, fish chance, crop time, light radius...). Tunables live in `Tunables` in `Game.kt`.

## Build

Requires JDK 17+ and the Android SDK (platform 35).

```
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # logic tests + Robolectric screenshots in app/build/screens
```

## Code

- `Game.kt`: all state and rules (no Android UI).
- `Icons.kt`: hand-inked vector icons (no emoji).
- `GameView.kt`: one custom View that draws the isometric raft, lighting, HUD, tabs and sheets on a Canvas and handles taps.
- `MainActivity.kt`: hosts the view and saves/loads.

## In-game updates

Every push to the main development branch runs `.github/workflows/build.yml`, which builds the APK and publishes it as a GitHub release tagged `build-<versionCode>`. In the game, open Debug (bug button) and tap **Check for update**: it compares the latest release with the installed build, downloads the APK and opens Android's install prompt (the first time, Android asks you to allow installs from this app).

All builds are signed with the committed `app/debug.keystore`, so each build can install over the last. It is a debug-grade key: fine for testing, not for a Play Store release.
