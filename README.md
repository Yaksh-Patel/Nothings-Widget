<h1 align="center">Nothing Widgets</h1>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/img/wordmark-dark.svg">
    <source media="(prefers-color-scheme: light)" srcset="docs/img/wordmark-light.svg">
    <img src="docs/img/wordmark-light.svg" width="420" alt="Nothing Widgets, drawn in dots">
  </picture>
</p>

<p align="center">
  Seven minimal Android home-screen widgets in a dark, dot-matrix, deliberately sparse style.
  Each one scales to whatever slot you drop it into. Built for Android 12+.
  <br>
  An independent project, not made or endorsed by Nothing Technology.
</p>

<p align="center">
  <a href="NothingWidgets-release-2026-12-23.apk">Download</a> ·
  <a href="#widgets">The widgets</a> ·
  <a href="#clock-faces">Clock faces</a> ·
  <a href="#battery-and-update-model">Battery cost</a>
</p>

<p align="center">
  <b><a href="NothingWidgets-release-2026-12-23.apk">Download the APK</a></b> (0.3 MB). Android 12 or newer. <a href="#download-and-install">How to install</a>
</p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/img/home-dark.png">
    <source media="(prefers-color-scheme: light)" srcset="docs/img/home-light.png">
    <img src="docs/img/home-light.png" width="360" alt="An Android home screen with all seven widgets on a black background: a dot-matrix clock, network speed at 2.4 MB down and 316 KB up per second, a battery at 82%, 6,842 of 10,000 steps (a sample value), a timer at 24:58, the torch on, and the ringer set to ring.">
  </picture>
  <br><sub>Taken on an emulator. It has no step sensor, so the step count is a sample value from a debug build.</sub>
</p>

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

## Widgets

<table>
  <tr>
    <td colspan="2" align="center" valign="top">
      <img src="docs/img/widget-clock.png" width="560" alt="The clock widget in a wide slot: 4:19, Thursday 31 December."><br>
      <b>Clock.</b> Time and date in one of fourteen faces.<br>
      Tap: opens the alarms app.
    </td>
  </tr>
  <tr>
    <td align="center" valign="top" width="50%">
      <img src="docs/img/widget-battery.png" width="270" alt="The battery widget: a battery cell mostly filled, 82%, on battery."><br>
      <b>Battery.</b> Charge drawn as a battery cell. Red only when it is low.<br>
      Tap: opens battery usage.
    </td>
    <td align="center" valign="top" width="50%">
      <img src="docs/img/widget-steps.png" width="270" alt="The steps widget: 6,842 of 10,000 steps (a sample value), with a walker made of dots about two thirds of the way along a dotted trail."><br>
      <b>Steps.</b> Today's steps against your goal, as a walker on a dotted trail.<br>
      Tap: opens the app.
    </td>
  </tr>
  <tr>
    <td align="center" valign="top">
      <img src="docs/img/widget-torch.png" width="270" alt="The torch widget switched on: a filled white circle with a torch icon."><br>
      <b>Torch.</b> Flashlight state. The orb fills when it is on.<br>
      Tap: toggles the torch.
    </td>
    <td align="center" valign="top">
      <img src="docs/img/widget-ringer.png" width="270" alt="The ringer widget: a speaker icon in a grey circle, set to ring."><br>
      <b>Ringer.</b> The current mode. Red on silent.<br>
      Tap the orb: ring, vibrate, silent.
    </td>
  </tr>
  <tr>
    <td align="center" valign="top">
      <img src="docs/img/widget-speed.png" width="270" alt="The speed widget: 2.4 MB per second down and 316 KB per second up, with a total under each."><br>
      <b>Speed.</b> Live download and upload rate, with totals since boot.<br>
      Tap: opens the app.
    </td>
    <td align="center" valign="top">
      <img src="docs/img/widget-timer.png" width="270" alt="The timer widget counting down from 25 minutes, at 24:54, with buttons to add 1, 5 or 10 minutes and to stop."><br>
      <b>Timer.</b> A countdown with one-tap presets.<br>
      Tap: starts 5 minutes, or cancels.
    </td>
  </tr>
</table>

What each one costs to keep up to date is in [docs/widgets.md](docs/widgets.md).

## Clock faces

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/img/faces-dark.png">
    <source media="(prefers-color-scheme: light)" srcset="docs/img/faces-light.png">
    <img src="docs/img/faces-light.png" width="640" alt="All fourteen clock faces showing 4:19: System, Split-flap, Calculator, Dot matrix, Pixel, LED, Funky, Bubble, Mono, Orbit, Day arc, Glyph, Stack and Words.">
  </picture>
</p>

The last five are whole compositions drawn by the app:

- **Orbit.** A 12-hour dial built from dots, with dotted hands. The minute ring fills as the hour passes.
- **Day arc.** The day as a 300° arc of half-hour dots, with the time inside it. Wide slots get a dotted bar instead.
- **Glyph.** Original 5×7 dot-matrix digits on a faint, always-visible LED grid.
- **Stack.** Heavy condensed numerals, hour over minute, with a small day and date column.
- **Words.** The time in English words, such as "nine forty seven."

How each kind of face is drawn is in [docs/widgets.md](docs/widgets.md#clock-faces).

## One widget, four sizes

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/img/sizes-dark.png">
    <source media="(prefers-color-scheme: light)" srcset="docs/img/sizes-light.png">
    <img src="docs/img/sizes-light.png" width="480" alt="The battery widget at four sizes. 1 by 1 has the percentage inside the cell, 2 by 1 has a small icon and 82%, 2 by 2 has the cell above the number, and 4 by 2 adds the temperature.">
  </picture>
</p>

Resize a widget and Android picks the layout that fits the new slot.

## Download and install

**Download:** [NothingWidgets-release-2026-12-23.apk](NothingWidgets-release-2026-12-23.apk)
(1.0, 0.3 MB). It needs Android 12 or newer.

1. Open the file on your phone and allow the install.
2. Long-press the home screen → Widgets → **Nothing Widgets**, or use the pin buttons in the app.
3. Open the app to pick a clock face, a theme and a step goal.

To build it yourself, see [docs/build.md](docs/build.md).

## Battery and update model

A widget nobody added costs nothing, and the one foreground service runs only for Speed, a lit
Torch or live sync. Steps, the drawn clock faces and the timer need no service, and the minute
tick never wakes the phone. The details are in [docs/battery.md](docs/battery.md).

## Permissions

- **Physical activity:** for the step count. Asked for in the Steps card.
- **Notifications:** for the service notice and the timer's "done" message. Asked for in the app.
- **Do Not Disturb access:** only for switching to silent. Without it, the ringer cycles ring and vibrate.
- **Granted at install:** the foreground service, exact alarms, start at boot, audio settings and vibration.

Every permission and its reason is in [docs/app.md](docs/app.md#permissions).

## Read more

| Page | What is in it |
|---|---|
| [Widgets and clock faces](docs/widgets.md) | What each widget shows, what a tap does, what it costs, and how the faces are drawn |
| [App, theming and permissions](docs/app.md) | The three tabs, every setting, the two colours, and each permission |
| [Battery and update model](docs/battery.md) | When the service runs, how steps are read, and what triggers a repaint |
| [Build and project structure](docs/build.md) | Build commands, versions, the file map, and how to add a widget |
| [Design notes](docs/design-notes.md) | The visual rules, and why a widget can't simply use its own font |
| [Roadmap](ROADMAP.md) | The backlog and the audit it came from |

## Status

Working and in daily use. See [ROADMAP.md](ROADMAP.md) for the backlog and the audit it
came from.

## License

Personal project, no license granted. Read it, learn from it, ask before reusing.

The seven bundled clock typefaces are third-party and stay under their own SIL Open Font
License 1.1. See [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md).

<p align="center">
  <sub>Also by me:
  <a href="https://yaksh-patel.github.io/ml-guide/">ML Atlas</a> ·
  <a href="https://yaksh-patel.github.io/sql-atlas/">SQL Atlas</a> ·
  <a href="https://yaksh-patel.github.io/case-atlas/">Case Atlas</a> ·
  <a href="https://yaksh-patel.github.io">yaksh-patel.github.io</a></sub>
</p>
