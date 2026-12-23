# Nothing Widgets

Seven minimal Android home-screen widgets in a dark, dot-matrix, deliberately sparse style.
Each one scales to whatever slot you drop it into. Built for Android 12+.

> **About this project: I did not hand-write this code. AI tools did, and I directed them.**
>
> This is a pet project I use to learn how far current AI coding tools can actually go.
> My contribution was the idea, the product decisions, the architecture calls, and the
> review loop: deciding what to build, spotting where the AI got it wrong, and pushing
> back until the result was something I'd actually keep on my home screen. The typing was
> the model's; the judgement was mine.
>
> I keep these projects public because the interesting artifact isn't the app. It's
> what the process reveals about where AI-assisted development genuinely works and
> where it still needs a human holding the wheel.

---

## Widgets

| Widget | What it shows | Tap | Update cost |
|---|---|---|---|
| **Clock** | Time and date in one of fourteen faces (see [Clock faces](#clock-faces)). Hour at full weight, minute at 60 %. | Opens the alarms app | System and split-flap: none. Drawn faces: one bitmap push a minute while the screen is on |
| **Battery** | Charge drawn as a battery cell, with a bolt while charging. At 1×1 the percentage sits inside the cell. Turns red only when the level is genuinely low. | Opens battery usage | Inexact 30-minute refresh, or immediate with live sync |
| **Torch** | Flashlight state. Inverts to a filled orb when on instead of turning red. | Toggles the torch | Holds the service while lit, because Android turns the torch off when the process that lit it dies |
| **Steps** | Today's steps against your goal: a dot-matrix walker standing at the point the day's steps have reached along a dotted trail. | Opens the app | No service. The counter is read on demand: once a minute while the screen is on, on app open and at boot. Repaints only when the count moved |
| **Ringer** | Current mode as a live orb. Red on silent. | Orb cycles ring → vibrate → silent. The rest of the card opens sound settings | On tap, or immediate with live sync |
| **Speed** | Live download and upload rate, each with its since-boot total underneath. | Opens the app | Service samples once a second, paused while the screen is off |
| **Timer** | A countdown. Idle: presets for 1, 5, 10 and 25 min. Running: +1, +5, +10 and cancel. | Face starts 5 min, or cancels a running timer. Chips appear at 2×2 and up | None while running (`Chronometer` ticks in the launcher). One exact alarm at expiry |

Each widget hands Android a responsive `RemoteViews` map of layouts (1×1 up to 4×2), so
the launcher picks the right one per slot and re-picks on resize. The clock sends only the
breakpoints the launcher reports it can show, usually two (portrait and landscape).

## Clock faces

| Kind | Faces | How |
|---|---|---|
| **Free** | System, Split-flap | `TextClock` layouts the launcher re-formats itself |
| **Typeface** | Calculator, Dot matrix, Pixel, LED, Funky, Bubble, Mono | A bundled font drawn by `ClockArtFactory`, with the date set in a matching face. Calculator shows its unlit segments and Dot matrix its unlit grid, both faintly |
| **Canvas** | Orbit, Day arc, Glyph, Stack, Words | Whole compositions drawn by a `ClockFace` in `renderers/faces/` |

The canvas faces:

- **Orbit.** A 12-hour dial built from dots, with dotted hands. The minute ring fills as the hour passes.
- **Day arc.** The day as a 300° arc of half-hour dots, with the time inside it. Wide slots get a dotted bar instead.
- **Glyph.** Original 5×7 dot-matrix digits on a faint, always-visible LED grid.
- **Stack.** Heavy condensed numerals, hour over minute, with a small day and date column.
- **Words.** The time in English words, such as "nine forty seven."

Every drawn face changes its composition with the slot: stacked when square, one line when
wide, and no date when tiny. The accent marks one detail at most. The face picker draws each
canvas face live with the same code.

## App and theming

Three tabs, switched by swapping visibility. That's enough for three panes, so there's no
library behind them.

- **Widgets.** A card per widget, built from
  [`WidgetRenderCoordinator.catalog`](app/src/main/java/com/yaksh/nothingwidgets/widget/WidgetRenderCoordinator.kt),
  with that widget's settings inside its card:

  | Card | Settings |
  |---|---|
  | Clock | Face, card opacity, colour (follow the theme or pick a swatch) |
  | Steps | Daily goal, activity-recognition grant |
  | Ringer | Live sync, Do Not Disturb access |
  | Battery, Torch | Live sync |
  | Speed | A note on why it needs a service |

- **Look.** One theme repaints every widget at once:
  - Style: dark, light or wallpaper. Wallpaper is Material You, read straight from the
    framework's `system_neutral*` / `system_accent*` colours, with no library.
  - Card opacity, all the way down to invisible so the content floats on the wallpaper.
    The clock has its own opacity slider, since it's the widget most often wanted floating
    while the rest stay solid.
  - Accent: six swatches, mono by default so the stock set stays monochrome. The wallpaper
    style derives its own accent.
- **System.** Permission status, notification permission, and a refresh.

There are two colours, not one. **Accent** is the live colour: battery fill, the pedometer
trail, a lit torch, the timer digits. **Urgent** is a fixed Nothing red (`#D71921`) for
trouble only: a low battery or a silenced ringer. It's never user-selectable, so a green
accent can't paint "your battery is nearly dead" in green.

Theming works through `RemoteViews.setColorStateList(id, "setBackgroundTintList", …)`,
which is why every drawable in `res/drawable` is a plain untinted shape. The app screen
follows the system light/dark setting, but the widgets don't: `values-night/` overrides
only the `app_*` colours, so a widget set to Light stays light on a phone in dark mode.

## Permissions

| Permission | Why | Granted |
|---|---|---|
| `ACTIVITY_RECOGNITION` | Step counter | Runtime, via a button in the Steps card |
| `POST_NOTIFICATIONS` | Keeps the foreground-service notification visible on Android 13+, and lets the timer post its "done" notification | Runtime, from the System tab |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE` | The one sensor service (see below) | Install |
| `USE_EXACT_ALARM` (API 33+), `SCHEDULE_EXACT_ALARM` (API 31–32) | Timer expiry on time, and the minute tick that flips a drawn clock face and reads steps. Both fall back to an inexact alarm if the grant is revoked | Install |
| `RECEIVE_BOOT_COMPLETED` | Re-arms a running timer and the minute tick, rolls the step baseline and takes a fresh reading, restarts the service if something needs it | Install |
| `MODIFY_AUDIO_SETTINGS` | Changing the ringer mode and volume | Install |
| `VIBRATE` | Haptic feedback on taps and timer expiry | Install |
| Do Not Disturb access | Switching to silent | Special access, via a button in the Ringer card. Without it, the ringer cycles ring ↔ vibrate only |

The manifest also declares `<queries>` entries for `SHOW_ALARMS`, `POWER_USAGE_SUMMARY` and
`BATTERY_SAVER_SETTINGS`, so the clock and battery taps can check their target exists
before pointing there.

## Battery and update model

- **One foreground service, only when needed.** `WidgetSensorService` runs only while a
  pinned widget needs it: Speed, a lit Torch, or live sync. With none of those, it stops,
  and so does its notification. A widget nobody added costs nothing.
- **Steps are counted always, read only when seen.** The step counter is a hardware total
  since boot, so nothing has to stay alive for a step to count. `StepReader` registers,
  takes one event and unregisters, on the minute tick, on app open (which a tap on the
  widget is), at boot and on a clock change. The widget repaints only if the count moved.
  Steps read after midnight are split across it by the event's last-step time; see
  `StepMath.todayShare`.
- **A sync that changes nothing does nothing.** Widget updates, toggles and app resumes all
  call `SensorServiceController.sync`. If the running service has already applied the same
  set of inputs, it isn't restarted, and no listener is re-registered or widget repainted.
- **Speed sampling pauses with the screen.** `TrafficStats` gives totals, not a rate, so a
  speed exists only between two samples. Throughput nobody is looking at isn't worth a
  binder call. The latest rate is served from memory; prefs are written at most every 30 s.
- **Live sync is opt-in.** `RINGER_MODE_CHANGED` and the power broadcasts never reach a
  manifest receiver on API 26+. That was verified, not assumed. Following them means
  keeping a process alive, and that's the user's call. With live sync off, the ringer is
  correct on tap and the battery refreshes every 30 minutes.
- **The minute tick never wakes the phone.** `MinuteTicker` is a single `RTC` alarm, never
  `RTC_WAKEUP`. It's exact when the grant allows, because a small `setWindow` gets stretched
  and the face flipped up to 25 s late; without the grant it falls back to the window. It
  runs only while a drawn clock face or a Steps widget is pinned, and fires only while the
  device is already awake; a tick that came due in sleep lands on wake, which is the
  screen-on step reading. With Steps pinned it's allow-while-idle, because Android 9+ sends
  no sensor events to an idle background app and that alarm briefly allowlists it.
- **The wallpaper theme follows dark mode and wallpaper changes.** Colours are baked into
  bitmaps, so a launcher can't re-resolve them. `ThemeWatch` stores a fingerprint of the
  resolved palette and repaints everything only when it differs: instantly from the running
  service's configuration and wallpaper-colour callbacks, otherwise at the next minute tick
  or widget update. The fixed dark and light styles never repaint on a dark-mode toggle.
- **Bitmaps are cached.** `WidgetArtFactory` keeps a bounded LRU keyed on what actually
  changes a pixel (a whole percent or step level, not the raw float). A tick that moves
  nothing is free, and widgets at different sizes don't evict each other.

## Build and install

**Download:** [NothingWidgets-release-2026-12-23.apk](NothingWidgets-release-2026-12-23.apk)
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
        ├── faces/                  ClockFace contract + the five canvas faces
        └── WidgetArtFactory        dot rings, battery cell, pedometer
```

**Adding a widget is one place.** `WidgetRenderCoordinator.catalog` is the single list of
what exists. Rendering, the app's cards and the pin list all derive from it. Each renderer
declares its own name, description and settings layout, so a new widget needs a renderer, a
manifest receiver and its strings, and no edits to the settings screen.

## Design notes

**Nothing's tokens.** `#000000` / `#111111` surfaces, neutral greys at 100 / 90 / 60 / 40 %
opacity, and `#D71921` reserved for urgent state. Flat surfaces, hairline borders, radii
capped at 16dp, no gradients or shadows. Hierarchy comes from scale, spacing and opacity
rather than colour. Numerals are monospace; the dot-matrix motif is drawn, not fonted.

**Why the clock has more than one kind of face.** `TextView` resolves an `android:fontFamily` that
points at a font *resource* only when `!context.isRestricted() && context.canLoadUnsafeResources()`.
The context a widget host inflates with fails that check, so the attribute is silently
dropped and Roboto comes back. That's what happened on the first attempt. So the system
and split-flap faces stay plain `TextClock` layouts that re-format inside the launcher for
free. Every other face is drawn into one bitmap per breakpoint, sized to the slot the
launcher reports, and pushed by `MinuteTicker`. Picking one is an explicit, disclosed
trade, and the default is the free one.

**Fonts.** They're subset to the glyphs a clock draws: **84 KB for all seven**, against
880 KB for the full families. They're also stored uncompressed (`noCompress += "ttf"`),
because `Typeface` memory-maps a font out of the APK and silently falls back to the system
face when it can't.

## Status

Working and in daily use. See [ROADMAP.md](ROADMAP.md) for the backlog and the audit it
came from.

## License

Personal project, no license granted. Read it, learn from it, ask before reusing.

The seven bundled clock typefaces are third-party and stay under their own SIL Open Font
License 1.1. See [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md).
