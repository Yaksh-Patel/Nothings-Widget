# Nothing Widgets

A minimal Android home-screen widget pack — live **ringer**, **steps**, and **compass**
surfaces that scale with whatever slot you drop them into. Dark, dot-matrix, deliberately
sparse. Built for Android 12+.

> ### 🤖 About this project
>
> **I did not hand-write this code — AI tools did, and I directed them.**
>
> This is a pet project I use to learn how far current AI coding tools can actually go.
> My contribution was the idea, the product decisions, the architecture calls, and the
> review loop: deciding what to build, spotting where the AI got it wrong, and pushing
> back until the result was something I'd actually keep on my home screen. The typing was
> the model's; the judgement was mine.
>
> I keep these projects public because the interesting artifact isn't the app — it's
> what the process reveals about where AI-assisted development genuinely works and
> where it still needs a human holding the wheel.

---

## Widgets

| Widget | What it does |
|---|---|
| **Clock** | Time and date across four sizes and **nine faces** — system, split-flap, 7-segment calculator, dot matrix, pixel, LED, funky, bubble and mono. Hour at full weight, minute at 60 % — hierarchy by opacity, not size. |
| **Battery** | Charge drawn as an actual battery cell — rounded body, terminal, fill that tracks the level, a bolt while charging. At 1×1 it is the cell with the percentage inside it. Three states: charging, plugged-but-idle, on battery — and red only when the level is genuinely low. |
| **Torch** | Flashlight toggle. Inverts to a filled orb when on, rather than turning red. Holds the service while lit, because Android puts the torch out when the process that lit it dies. |
| **Network speed** | Live throughput in both directions at every size, with each since-boot total under the rate it belongs to. The one widget that needs a running service — and pauses when the screen is off. |
| **Ringer** | One-tap cycle through ring / vibrate / silent, with the current mode drawn as a live orb. Turns red on silent. |
| **Steps** | Daily step count against a goal you set in-app, drawn as a dot-matrix figure standing at the point along a dotted trail that the day's steps have reached. |
| **Timer** | Countdown with presets. `Chronometer` ticks it inside the launcher, so a running timer costs nothing; only its expiry is an alarm. |

Each widget ships **several layouts** and hands the whole set to the OS as a responsive
`RemoteViews` map, so Android picks the right one per slot and re-picks on resize — no
cell arithmetic, no fixed 2×2 assumption.

### The app screen

Three tabs over one scroll view — Widgets, Look, System — and no dependency to provide them;
visibility swapping is enough for three panes.

**Widgets** is a card per catalogue entry, and each widget's own settings live inside its
card: the clock face, opacity and colour under Clock, the step goal under Steps, the
screen-time budget under Screen time, live sync under the widget it applies to. It used to
be one column of unrelated panels, so changing the step goal meant scrolling past the theme,
the permissions and the pin list. Cards are built from
[`WidgetRenderCoordinator.catalog`](app/src/main/java/com/yaksh/nothingwidgets/widget/WidgetRenderCoordinator.kt),
so a new widget still needs no change to this screen — the renderer declares its own
description and settings layout and the card appears.

The screen follows the system light/dark setting. The widget palette deliberately does not:
`values-night/` overrides only the `app_*` colours, so a widget set to Light stays light on
a phone in dark mode.

### Theming

One panel in the app repaints every widget at once: dark, light or wallpaper (Material You,
straight off the framework's `system_neutral*` / `system_accent*` resources — no library),
a card opacity slider that runs all the way to invisible so the content floats on the
wallpaper, and an accent swatch. It works through
`RemoteViews.setColorStateList(id, "setBackgroundTintList", …)`, which is why every card,
orb and dial drawable in `res/drawable` is a plain untinted shape.

Two colours, not one. **Accent** is the live colour — battery fill, ring progress, the
pedometer's trail, a lit torch, a moving byte count — and it is the swatch you pick.
**Urgent** is a fixed Nothing red for trouble only: a flat battery, a blown screen-time
budget, a silenced ringer. Keeping them separate is what stops a green accent from
rendering "your battery is nearly dead" in green. The accent defaults to mono, so the stock
set stays monochrome.

The clock keeps its own opacity slider, since it is the widget most often wanted floating
on the wallpaper while the rest stay solid cards.

### Why the clock has two kinds of face

`TextView` resolves an `android:fontFamily` that points at a font *resource* only when
`!context.isRestricted() && context.canLoadUnsafeResources()` — and the context a widget
host inflates with fails that check. The attribute is dropped without a word and Roboto
comes back, which is exactly what happened on the first attempt at this feature.

So the system and split-flap faces stay ordinary `TextClock` layouts: they re-format
themselves inside the host process and cost nothing to run. The seven faces that carry
their own typeface are drawn into a bitmap and pushed once a minute by an `RTC` (never
`RTC_WAKEUP`) alarm, which fires only while the device is already awake — the only time a
home-screen widget can be looked at. Picking one of those is an explicit, disclosed trade,
and the default is the free one.

The fonts are subset to the glyphs a clock draws: **84 KB for all seven**, against 880 KB
for the full families. They are also stored uncompressed (`noCompress += "ttf"`), because
`Typeface` memory-maps a font out of the APK and silently falls back to the system face
when it cannot. See [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md).

## How it's built

Deliberately plain Android. No Compose, no Glance, no DI framework, and **no dependencies
at all** — not even `androidx`. Classic `RemoteViews` widgets with the visuals drawn onto
bitmaps at render time.

```
widget/
├── BaseNothingWidgetProvider     shared AppWidgetProvider behaviour
├── BatteryWidgetProvider         ┐
├── ClockWidgetProvider           │
├── TorchWidgetProvider           │
├── ScreenTimeWidgetProvider      │
├── SpeedWidgetProvider           │
├── TimerWidgetProvider           ├─ one provider per widget type
├── StepsWidgetProvider           │
├── RingerToggleWidgetProvider    ┘
├── WidgetRenderCoordinator       the widget catalog; decides what needs redrawing
├── WidgetPresence                tracks which widgets are actually pinned
├── SystemStateObserver           live ringer/volume/battery/DND sync (opt-in)
├── SensorServiceController       starts/stops the sensor stream on demand
└── renderers/
    ├── WidgetRenderer            renderer interface
    ├── BatteryWidgetRenderer     ┐
    ├── ClockWidgetRenderer       │
    ├── TorchWidgetRenderer       │
            ├── ScreenTimeWidgetRenderer  │
            ├── SpeedWidgetRenderer       │
        ├── TimerWidgetRenderer       ├─ one renderer per widget type
    ├── StepsWidgetRenderer       │
    ├── RingerWidgetRenderer      ┘
    └── WidgetArtFactory          canvas drawing (dot rings, battery cell, pedometer)

service/WidgetSensorService       foreground service for live sensor data
data/WidgetPrefs                  SharedPreferences-backed settings
util/                             AudioController, BatteryReader, TorchController, TimerController,
                                  ScreenTimeReader, NetworkSpeedSampler, Haptics
```

**Adding a widget is one place.** `WidgetRenderCoordinator.catalog` is the single list of
what exists — rendering, the in-app pin list, and the pinned-widget summary are all derived
from it. Each renderer supplies its own name and whether the hardware can support it, so a
new widget needs a renderer, a manifest receiver and a name string, and no edits to the
settings screen at all.

Two things worth calling out, because they're where the naive version falls over:

- **The foreground service only runs when it has to.** `WidgetPresence` tracks whether a
  steps or compass widget is actually pinned; if neither is, the sensor service stops.
  No permanent battery tax for a widget nobody added.
- **`WidgetArtFactory` caches its bitmaps.** Sensor ticks arrive far faster than the
  display meaningfully changes, so the cache is keyed on the lit-dot count rather than the
  raw float — a tick that doesn't move a dot is free. It's a bounded LRU, so two widgets at
  different sizes coexist instead of evicting each other every frame.
- **Two widgets tick for free.** The clock is built from `TextClock`, and the calendar's
  countdown from `Chronometer` — both tick inside the *launcher's* process, so a live
  display costs no service, no alarm and no update from us.
- **The clock costs nothing.** It is built from `TextClock`, which ticks inside the host
  process and re-formats on the minute, so there is no service, no alarm, and no
  `updatePeriodMillis`. Its renderer runs once on placement to attach a click target and
  then never again.
- **Speed sampling pauses with the screen.** `TrafficStats` gives totals, not a rate, so a
  speed only exists between two samples — the one widget here that genuinely needs a
  running process. It samples once a second while the screen is on and stops dead when it
  goes off, because throughput nobody is looking at is not worth a binder call.
- **Live sync is opt-in.** `RINGER_MODE_CHANGED` is an implicit broadcast, so a
  manifest receiver never sees it on API 26+ — and neither do the power broadcasts, which
  was verified rather than assumed. Staying in sync means keeping a process alive, and
  that's the user's call to make, not a default. Off, the ringer is correct on tap and the
  battery every half hour; on, both follow the phone immediately.

## Build

```bash
git clone git@github.com:Yaksh-Patel/Nothings-Widget.git
cd Nothings-Widget
./gradlew assembleDebug
```

Or open the folder in Android Studio and run. Then long-press the home screen → Widgets →
**Nothing Widgets**, or use the in-app pin buttons.

- **minSdk** 31 (Android 12) · **targetSdk** 35 · **JDK** 17 · Kotlin

The ringer widget needs Do Not Disturb access to switch modes — Android asks the first
time you tap it.

`local.properties`, `app/build/`, and `.gradle/` are intentionally untracked; your SDK
path is your own.

## Design

Monochrome, on Nothing's tokens: `#000000` / `#111111` surfaces, neutral greys at 100 /
90 / 60 / 40 % opacity steps, and `#D71921` reserved strictly for active or urgent state.
Flat surfaces, hairline borders, radii capped at 16dp, no gradients or shadows. Hierarchy
comes from scale and spacing rather than colour. Numerals are monospace; the dot-matrix
ring is drawn, not fonted.

## Status

Working and in daily use. The renderer layer is split per widget specifically so adding
another surface is a small, contained change rather than a refactor. See
[ROADMAP.md](ROADMAP.md) for the widget backlog and the audit it came from.

## License

Personal project, no license granted. Read it, learn from it, ask before reusing.

The seven bundled clock typefaces are third-party and stay under their own SIL Open Font
License 1.1 — see [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md).
