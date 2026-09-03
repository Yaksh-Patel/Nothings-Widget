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
| **Clock** | Time and date across four faces. Hour at full weight, minute at 60 % — hierarchy by opacity, not size. |
| **Battery** | Charge on the shared dot ring. Three states: charging, plugged-but-idle, on battery — and red only when the level is genuinely low. |
| **Torch** | Flashlight toggle. Inverts to a filled orb when on, rather than turning red. Holds the service while lit, because Android puts the torch out when the process that lit it dies. |
| **Storage** | Free space on the shared dot ring. Red when nearly full. |
| **Weather** | Current conditions from Open-Meteo. No API key, no account, no third-party SDK. |
| **Screen time** | Foreground time today against a budget you set. Fills as you spend it; red past the line. |
| **Calendar** | Your next event. Counts down live in the last hour before it starts. |
| **Data usage** | Mobile data this month against a cap you set. Wi-Fi shown, never counted. |
| **Network speed** | Live throughput. The one widget that needs a running service — and pauses when the screen is off. |
| **Do Not Disturb** | One-tap DND. Always shows the true state; only changing it needs the grant. |
| **Ringer** | One-tap cycle through ring / vibrate / silent, with the current mode drawn as a live orb. Turns red on silent. |
| **Steps** | Daily step count against a goal you set in-app, rendered as a dot-matrix progress ring. |
| **Compass** | Live heading with a drawn dial and needle. |

Each widget ships **several layouts** and hands the whole set to the OS as a responsive
`RemoteViews` map, so Android picks the right one per slot and re-picks on resize — no
cell arithmetic, no fixed 2×2 assumption.

## How it's built

Deliberately plain Android. No Compose, no Glance, no DI framework, and **no dependencies
at all** — not even `androidx`. Classic `RemoteViews` widgets with the visuals drawn onto
bitmaps at render time. The release APK is **~100 KB**.

```
widget/
├── BaseNothingWidgetProvider     shared AppWidgetProvider behaviour
├── BatteryWidgetProvider         ┐
├── ClockWidgetProvider           │
├── TorchWidgetProvider           │
├── StorageWidgetProvider         │
├── WeatherWidgetProvider         │
├── ScreenTimeWidgetProvider      │
├── CalendarWidgetProvider        │
├── DataUsageWidgetProvider       │
├── SpeedWidgetProvider           │
├── DndWidgetProvider             │
├── CompassWidgetProvider         ├─ one provider per widget type
├── StepsWidgetProvider           │
├── RingerToggleWidgetProvider    ┘
├── WidgetRenderCoordinator       the widget catalog; decides what needs redrawing
├── WidgetPresence                tracks which widgets are actually pinned
├── SystemStateObserver           live ringer/volume/battery/DND sync (opt-in)
├── WeatherRefresh                decides when the weather is worth fetching
├── SensorServiceController       starts/stops the sensor stream on demand
└── renderers/
    ├── WidgetRenderer            renderer interface
    ├── BatteryWidgetRenderer     ┐
    ├── ClockWidgetRenderer       │
    ├── TorchWidgetRenderer       │
    ├── StorageWidgetRenderer     │
    ├── WeatherWidgetRenderer     │
    ├── ScreenTimeWidgetRenderer  │
    ├── CalendarWidgetRenderer    │
    ├── DataUsageWidgetRenderer   │
    ├── SpeedWidgetRenderer       │
    ├── DndWidgetRenderer         │
    ├── CompassWidgetRenderer     ├─ one renderer per widget type
    ├── StepsWidgetRenderer       │
    ├── RingerWidgetRenderer      ┘
    └── WidgetArtFactory          canvas drawing (dot rings, dials, needles)

service/WidgetSensorService       foreground service for live sensor data
data/WidgetPrefs                  SharedPreferences-backed settings
util/                             CompassMath, AudioController, BatteryReader, TorchController,
                                  StorageReader, WeatherFetcher, LocationReader,
                                  ScreenTimeReader, CalendarReader, DataUsageReader,
                                  NetworkSpeedSampler, DndController, Haptics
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
- **Weather never fetches from the renderer.** Rendering draws from cache and says how old
  it is; `WeatherRefresh` is the only thing that hits the network, gated on staleness. So
  `onUpdate` firing does not mean a request goes out.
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
