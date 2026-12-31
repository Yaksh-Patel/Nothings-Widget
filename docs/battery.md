# Battery and update model

[Back to the README](../README.md)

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
