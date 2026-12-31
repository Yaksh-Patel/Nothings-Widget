# Design notes

[Back to the README](../README.md)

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

**Fonts.** They're subset to the glyphs a clock draws: **68 KB for all seven**, against
more than 900 KB for the full families. They're also stored uncompressed (`noCompress += "ttf"`),
because `Typeface` memory-maps a font out of the APK and silently falls back to the system
face when it can't.
