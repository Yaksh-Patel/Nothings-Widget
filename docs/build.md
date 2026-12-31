# Build and project structure

[Back to the README](../README.md)

## Build and install

**Download:** [NothingWidgets-release-2026-12-23.apk](../NothingWidgets-release-2026-12-23.apk)
(1.0, 0.3 MB). To build from source:

```bash
git clone git@github.com:Yaksh-Patel/Nothings-Widget.git
cd Nothings-Widget
./gradlew assembleDebug
```

Or open the folder in Android Studio and run. Then long-press the home screen → Widgets →
**Nothing Widgets**, or use the pin buttons in the app.

**minSdk** 31 (Android 12) · **targetSdk / compileSdk** 36 · **JDK** 17 · Kotlin

`local.properties`, `app/build/` and `.gradle/` are intentionally untracked; your SDK path
is your own.

## Project structure

Deliberately plain Android: no Compose, no Glance, no DI framework, and **no dependencies
at all**, not even `androidx`; JUnit is test-only. These are classic `RemoteViews` widgets,
with visuals drawn onto bitmaps at render time. `./gradlew testDebugUnitTest` covers the
step-count arithmetic, the update throttle, the theme fingerprint and the clock's breakpoint
selection.

```
app/src/main/java/com/yaksh/nothingwidgets/
├── MainActivity                    three-tab settings screen
├── data/
│   ├── ClockStyle                  the fourteen clock faces, their kind and layouts
│   ├── StepMath                    the arithmetic behind "steps today"
│   ├── ThemeFingerprint            tells when the resolved palette has changed
│   ├── UpdateThrottle              limits how often an update may fire
│   ├── WidgetPrefs                 SharedPreferences-backed settings
│   └── WidgetTheme                 dark / light / wallpaper palettes, accents, urgent red
├── service/
│   └── WidgetSensorService         the one foreground service
├── util/
│   ├── AudioController             ringer mode cycle and volume restore
│   ├── BatteryReader
│   ├── Haptics
│   ├── NetworkSpeedSampler
│   ├── StepReader                  one-shot step counter read, off the main thread
│   ├── TimerController             deadline, presets, exact expiry alarm
│   └── TorchController
└── widget/
    ├── BaseNothingWidgetProvider   shared AppWidgetProvider behaviour
    ├── *WidgetProvider             one per widget (7)
    ├── WidgetRenderCoordinator     the catalog; decides what to redraw
    ├── WidgetPresence              which widget types are actually pinned
    ├── SensorServiceController     starts and stops the service on demand
    ├── SystemStateObserver         live ringer / battery sync (opt-in)
    ├── MinuteTicker                shared RTC minute alarm: drawn clock faces, step readings
    ├── ThemeWatch                  repaints all widgets when the resolved palette changes
    ├── SystemEventReceiver         boot, date, timezone, package-replaced
    ├── WidgetActionReceiver        widget taps, timer actions, minute tick
    └── renderers/
        ├── WidgetRenderer          renderer interface
        ├── *WidgetRenderer         one per widget (7)
        ├── ThemeApplier            applies the resolved theme to RemoteViews
        ├── ClockArtFactory         draws the typeface clock faces
        ├── ClockBreakpoints        picks the clock sizes the launcher can show
        ├── faces/                  ClockFace contract + the five canvas faces
        └── WidgetArtFactory        dot rings, battery cell, pedometer
```

**Adding a widget is one place.** `WidgetRenderCoordinator.catalog` is the single list of
what exists. Rendering, the app's cards and the pin list all derive from it. Each renderer
declares its own name, description and settings layout, so a new widget needs a renderer, a
manifest receiver and its strings, and no edits to the settings screen.
