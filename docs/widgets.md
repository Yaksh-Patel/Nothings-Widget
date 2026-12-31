# Widgets and clock faces

[Back to the README](../README.md)

## Widgets

### Clock

- **What it shows:** Time and date in one of fourteen faces (see [Clock faces](#clock-faces)). Hour at full weight, minute at 60 %.
- **Tap:** Opens the alarms app.
- **Update cost:** System and split-flap: none. Drawn faces: one bitmap push a minute while the screen is on.

### Battery

- **What it shows:** Charge drawn as a battery cell, with a bolt while charging. At 1×1 the percentage sits inside the cell. Turns red only when the level is genuinely low.
- **Tap:** Opens battery usage.
- **Update cost:** Inexact 30-minute refresh, or immediate with live sync.

### Torch

- **What it shows:** Flashlight state. Inverts to a filled orb when on instead of turning red.
- **Tap:** Toggles the torch.
- **Update cost:** Holds the service while lit, because Android turns the torch off when the process that lit it dies.

### Steps

- **What it shows:** Today's steps against your goal: a dot-matrix walker standing at the point the day's steps have reached along a dotted trail.
- **Tap:** Opens the app.
- **Update cost:** No service. The counter is read on demand: once a minute while the screen is on, on app open and at boot. Repaints only when the count moved.

### Ringer

- **What it shows:** Current mode as a live orb. Red on silent.
- **Tap:** Orb cycles ring → vibrate → silent. The rest of the card opens sound settings.
- **Update cost:** On tap, or immediate with live sync.

### Speed

- **What it shows:** Live download and upload rate, each with its since-boot total underneath.
- **Tap:** Opens the app.
- **Update cost:** Service samples once a second, paused while the screen is off.

### Timer

- **What it shows:** A countdown. Idle: presets for 1, 5, 10 and 25 min. Running: +1, +5, +10 and cancel.
- **Tap:** Face starts 5 min, or cancels a running timer. Chips appear at 2×2 and up.
- **Update cost:** None while running (`Chronometer` ticks in the launcher). One exact alarm at expiry.

### Sizes

Each widget hands Android a responsive `RemoteViews` map of layouts (1×1 up to 4×2), so
the launcher picks the right one per slot and re-picks on resize. The clock sends only the
breakpoints the launcher reports it can show, usually two (portrait and landscape).

## Clock faces

- **Free**
  - Faces: System, Split-flap.
  - How: `TextClock` layouts the launcher re-formats itself.
- **Typeface**
  - Faces: Calculator, Dot matrix, Pixel, LED, Funky, Bubble, Mono.
  - How: A bundled font drawn by `ClockArtFactory`, with the date set in a matching face. Calculator shows its unlit segments and Dot matrix its unlit grid, both faintly.
- **Canvas**
  - Faces: Orbit, Day arc, Glyph, Stack, Words.
  - How: Whole compositions drawn by a `ClockFace` in `renderers/faces/`.

The canvas faces:

- **Orbit.** A 12-hour dial built from dots, with dotted hands. The minute ring fills as the hour passes.
- **Day arc.** The day as a 300° arc of half-hour dots, with the time inside it. Wide slots get a dotted bar instead.
- **Glyph.** Original 5×7 dot-matrix digits on a faint, always-visible LED grid.
- **Stack.** Heavy condensed numerals, hour over minute, with a small day and date column.
- **Words.** The time in English words, such as "nine forty seven."

Every drawn face changes its composition with the slot: stacked when square, one line when
wide, and no date when tiny. The accent marks one detail at most. The face picker draws each
canvas face live with the same code.
