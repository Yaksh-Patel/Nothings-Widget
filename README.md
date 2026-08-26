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
| **Ringer** | One-tap cycle through ring / vibrate / silent, with the current mode drawn as a live orb. Turns red on silent. |
| **Steps** | Daily step count against a goal you set in-app, rendered as a dot-matrix progress ring. |
| **Compass** | Live heading with a drawn dial and needle. |

Each widget ships **compact and expanded layouts** and picks between them based on the
size of the slot it lands in — not a fixed 2×2 assumption.

## How it's built

Deliberately plain Android. No Compose, no Glance, no DI framework — the only dependency
is `androidx.appcompat`. Classic `RemoteViews` widgets with the visuals drawn onto bitmaps
at render time.

```
widget/
├── BaseNothingWidgetProvider     shared AppWidgetProvider behaviour
├── CompassWidgetProvider         ┐
├── StepsWidgetProvider           ├─ one provider per widget type
├── RingerToggleWidgetProvider    ┘
├── WidgetRenderCoordinator       decides what needs redrawing, and when
├── WidgetSizeResolver            slot dimensions → compact vs expanded layout
├── WidgetPresence                tracks which widgets are actually pinned
├── SensorServiceController       starts/stops the sensor stream on demand
└── renderers/
    ├── WidgetRenderer            renderer interface
    ├── CompassWidgetRenderer     ┐
    ├── StepsWidgetRenderer       ├─ one renderer per widget type
    ├── RingerWidgetRenderer      ┘
    └── WidgetArtFactory          canvas drawing (dot rings, dials, needles)

service/WidgetSensorService       foreground service for live sensor data
data/WidgetPrefs                  SharedPreferences-backed settings
util/                             CompassMath, AudioController, Haptics
```

Two things worth calling out, because they're where the naive version falls over:

- **The foreground service only runs when it has to.** `WidgetPresence` tracks whether a
  steps or compass widget is actually pinned; if neither is, the sensor service stops.
  No permanent battery tax for a widget nobody added.
- **`WidgetArtFactory` caches its bitmaps.** Sensor ticks arrive far faster than the
  display meaningfully changes, so redraws are gated on the progress moving by at least
  one dot (~1.6%). Without this, every tick allocated a fresh bitmap.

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

## Status

Working and in daily use. The renderer layer is split per widget specifically so adding
another surface is a small, contained change rather than a refactor.

## License

Personal project, no license granted. Read it, learn from it, ask before reusing.
