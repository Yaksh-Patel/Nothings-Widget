# App, theming and permissions

[Back to the README](../README.md)

## App and theming

Three tabs, switched by swapping visibility. That's enough for three panes, so there's no
library behind them.

- **Widgets.** A card per widget, built from
  [`WidgetRenderCoordinator.catalog`](../app/src/main/java/com/yaksh/nothingwidgets/widget/WidgetRenderCoordinator.kt),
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

- **`ACTIVITY_RECOGNITION`**
  - Why: Step counter.
  - Granted: Runtime, via a button in the Steps card.
- **`POST_NOTIFICATIONS`**
  - Why: Keeps the foreground-service notification visible on Android 13+, and lets the timer post its "done" notification.
  - Granted: Runtime, from the System tab.
- **`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`**
  - Why: The one sensor service (see [battery and update model](battery.md)).
  - Granted: Install.
- **`USE_EXACT_ALARM` (API 33+), `SCHEDULE_EXACT_ALARM` (API 31–32)**
  - Why: Timer expiry on time, and the minute tick that flips a drawn clock face and reads steps. Both fall back to an inexact alarm if the grant is revoked.
  - Granted: Install.
- **`RECEIVE_BOOT_COMPLETED`**
  - Why: Re-arms a running timer and the minute tick, rolls the step baseline and takes a fresh reading, restarts the service if something needs it.
  - Granted: Install.
- **`MODIFY_AUDIO_SETTINGS`**
  - Why: Changing the ringer mode and volume.
  - Granted: Install.
- **`VIBRATE`**
  - Why: Haptic feedback on taps and timer expiry.
  - Granted: Install.
- **Do Not Disturb access**
  - Why: Switching to silent.
  - Granted: Special access, via a button in the Ringer card. Without it, the ringer cycles ring ↔ vibrate only.

The manifest also declares `<queries>` entries for `SHOW_ALARMS`, `POWER_USAGE_SUMMARY` and
`BATTERY_SAVER_SETTINGS`, so the clock and battery taps can check their target exists
before pointing there.
