# Liquid Glass Launcher — FrickAn

An iOS-style **Liquid Glass** home screen replacement for Android, rebuilt into a
GitHub-Actions-driven, GPU-heavy version with **real-time blur**, a **real rigid-body
physics engine**, and **AGSL glass refraction**.

**Built with Pickle AI** 🥒 — designed, coded and built through GitHub Actions with Pickle AI.

## What is inside

| Layer | Library / API | What it actually does |
| --- | --- | --- |
| Live frosted glass | [`dev.chrisbanes.haze:haze`](https://github.com/chrisbanes/haze) `0.7.3` | Every pane (`hazeSource` on the wallpaper → `hazeChild` on each surface) blurs the **live** backdrop on the GPU through `RenderEffect`; no pre-baked blur bitmap is used on Android 12+. Pre-blurred bitmap remains the fallback for API 26–30. |
| Icon physics | [`org.jbox2d:jbox2d-library`](https://github.com/jbox2d/jbox2d) `2.2.1.1` | A real JBox2D `World`: circle bodies with density, friction, restitution, gravity and pairwise collisions. Shake the phone (or press **物理** in Control Centre) and the app icons fall, bounce, collide, spin, and can be dragged/flung; tap to launch. Gravity presets: 月面 / 地球 / 木星. |
| Spring physics | [`androidx.dynamicanimation`](https://developer.android.com/jetpack/androidx/releases/dynamicanimation) `1.1.0` | `SpringAnimation` + `SpringForce` drive icon taps, dock presses, control-centre tiles and the brightness/volume slider knob: press velocity is carried into the rebound, so overshoot is solved, not keyframed. |
| Glass refraction | Android 13+ **AGSL** `RuntimeShader` | A `RuntimeShader` binds the wallpaper as `uniform shader uSrc` and refracts it with **chromatic dispersion** (R/G/B sampled at different offsets), a rainbow caustic along the rounded rim, and a specular glint that follows the finger. Applied to the clock widget, dock, search pill, sliders and Control Centre. Compiled with a hard fallback: on API < 33, or if a driver refuses the program, the normal frosted path takes over. |

AGSL needs API 33+ (Galaxy / Android 13+). Haze needs API 31+ for GPU blur. Everything else works from API 26.

## Features kept from the original launcher

- Real `CATEGORY_HOME` replacement — pick it in Settings → Home app.
- Launches real installed apps (icons rendered from `PackageManager`).
- Home pages with drag & drop reordering, iOS-style folder creation.
- Spotlight search, App Library page, Control Centre (Wi-Fi, Bluetooth, torch, rotation, airplane, wallpaper, home settings, settings, brightness, volume).
- Six generated wallpapers plus the device wallpaper.
- Everything is wrapped in `try/catch` and degrades gracefully — the launcher never crashes on start.

## Build

```bash
./gradlew assembleDebug          # locally, needs JDK 17 + Android SDK 34
```

CI: `.github/workflows/build.yml` runs on `ubuntu-latest` with JDK 17, the preinstalled
Android SDK, Gradle 8.9 (`gradle/actions/setup-gradle`), then uploads
`app-debug.apk` as the `LiquidGlassLauncher-debug` artifact.

```
GitHub → Actions → Build Liquid Glass Launcher → Artifacts
```

---

**Built with Pickle AI.**
