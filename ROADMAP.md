# Nothing Widgets — Audit & Roadmap

Written 2026-09-02. Baseline commit `2a77cff` + uncommitted working tree.

> **Slice 1 is done** — sections 1-4 and 6, across the three original widgets. See
> [§8](#8-slice-1-what-shipped).
>
> **Tier 1 #2 (Clock)** — [§9](#9-tier-1-2-clock). **Tier 1 #3 (Battery)** — [§10](#10-tier-1-3-battery).
> **Tier 1 #4 (Torch)** — [§11](#11-tier-1-4-torch). **Tier 1 #5 (Storage)** — [§12](#12-tier-1-5-storage).
> **Tier 1 is complete**, and the toolchain is current — [§13](#13-toolchain-and-edge-to-edge).
> **Tier 2 #7 (Weather)** — [§14](#14-tier-2-7-weather). **Tier 2 #8 (Screen Time)** —
> [§15](#15-tier-2-8-screen-time). **Tier 2 #9 (Calendar)** — [§16](#16-tier-2-9-calendar).
> **Tier 2 (Data usage + Network speed)** — [§17](#17-tier-2-data-usage-and-network-speed).
> **Tier 2 (DND)** — [§18](#18-tier-2-do-not-disturb). Media Player dropped at your request.
> **Tier 2 is complete**, and the settings screen is now catalog-driven —
> [§19](#19-making-the-catalog-the-single-declaration). Ready for Tier 3.

---

## 0. State of the repo when this audit started

**The app did not compile.** Three separate blockers in the uncommitted working tree:

| # | File | Problem |
|---|---|---|
| 1 | `widget/SensorServiceController.kt` + `DefaultSensorServiceController.kt` | `object SensorServiceController : SensorServiceController by instance` — an object delegating to its own member property, sharing a name with the interface it implements. Crashed the Kotlin compiler outright: `AssertionError: Recursion detected on input: sync`. |
| 2 | `renderers/RingerWidgetRenderer.kt` | References `R.drawable.ic_ringer_silent`, which was deleted from `res/drawable/`. |
| 3 | `renderers/WidgetArtFactory.kt` | `private val progressGranularity = 1f / DOT_COUNT` initialised before `private const val DOT_COUNT = 64` was declared. Forward reference — `Variable 'DOT_COUNT' must be initialized`. |

All three are fixed. `assembleDebug` and `assembleRelease` are green.

The interface/impl split for `SensorServiceController` existed purely as a "test seam", but
`app/src/` contains no `test/` or `androidTest/` directory — there are no tests to seam for. It
was collapsed back to a single `object`.

---

## 1. Size — what was found and what was banked

### Banked: dropping AppCompat

`androidx.appcompat` was the app's **only** dependency, and `MainActivity` used exactly one thing
from it: the name `AppCompatActivity`. No `AppCompatDelegate`, no `Toolbar`, no
`ActionBarDrawerToggle`, no backported theming, no `ViewCompat` — verified by grepping every
`androidx.` reference in the source tree (3 hits, all in `MainActivity.kt`, two of them comments).

Swapped to `android.app.Activity` + `@android:style/Theme.Material.NoActionBar`. minSdk is 31, so
vector drawables, runtime permissions, and Material theming are all native.

| | Before | After | Change |
|---|---|---|---|
| Release APK | 1,038,194 B (1.01 MB) | **71,576 B (70 KB)** | **−93.1%** |
| Files in APK | 450 | 42 | −91% |
| `classes.dex` | 559,720 B | ~30 KB | −95% |
| `resources.arsc` | 279,132 B | 10,704 B | −96% |

AppCompat's `resources.arsc` bloat is its theme/style tables replicated per API level, plus ~40
nine-patch PNGs — none of which this app renders.

### Remaining size work (not yet done)

- `resConfigs("en")` + `androidResources { generateLocaleConfig = false }`.
- Unused drawables: `bg_compass_dial`, `bg_widget_circle`, `bg_widget_circle_alert` — defined,
  referenced nowhere.
- `WidgetArtFactory.clearCache()` — defined, called nowhere. Dead.
- `RingerSnapshot.hasPolicyAccess` and `.toggleFailed` — both written, never read. `toggle()`'s
  return value is discarded at its only call site (`WidgetActionReceiver`).
- `WidgetSizeResolver` can be deleted entirely — see §4.

---

## 2. Correctness bugs found (beyond the compile blockers)

**a. `WidgetArtFactory`'s bitmap cache is a single global slot.**
Cache key is `(widthDp, heightDp, progress, enabled)`. Pin two Steps widgets at different sizes and
every render misses — each one evicts the other, so the cache allocates on *every* tick instead of
never. Exactly the case it was written to prevent. Worse, eviction calls `.recycle()` on a bitmap
that a previously-built `RemoteViews` may still hold a local reference to. Needs to be keyed per
`appWidgetId`, and the `recycle()` dropped.

**b. `WidgetSizeResolver` combines mismatched dimensions.**
It reads `OPTION_APPWIDGET_MAX_WIDTH` × `OPTION_APPWIDGET_MAX_HEIGHT`. But `MAX_WIDTH` is the
*landscape* width and `MAX_HEIGHT` is the *portrait* height — the widget is never that big in
either orientation. The correct pairs are portrait `MIN_WIDTH × MAX_HEIGHT` and landscape
`MAX_WIDTH × MIN_HEIGHT`. Result: a 1×1 slot reports enough room for the expanded layout, which
then clips. This is a direct cause of the "weird design" on small slots.

**c. `cellsFor()` uses the pre-Android-12 `(dp + 30) / 70` cell formula.**
Modern launchers — Pixel 9's included — do not use 70dp cells. Cell counts are wrong on most
current devices.

**d. `RingerSnapshot.isVibrate` is `ringerMode != RINGER_MODE_NORMAL || volume == 0`.**
That is `true` when the phone is *silent*, and `true` when the phone is in normal mode with the
ring volume merely at zero. Every current call site happens to test `isSilent` first so nothing
misrenders today, but it is a landmine for every widget added next.

**e. The ringer widget only updates when you tap it.**
Nothing listens for `AudioManager.RINGER_MODE_CHANGED_ACTION` or
`VOLUME_CHANGED_ACTION`. Change the volume with the hardware keys, or let DND flip the mode, and
the widget shows a stale icon until tapped. This is the single biggest reason it doesn't "feel
integrated with the phone" (ask #4).

**f. `AudioController.toggle()` sets ring volume to 0 *and then* sets `RINGER_MODE_VIBRATE`.**
On Android, driving the ring stream to 0 already flips ringer mode by itself (to vibrate or silent,
device-dependent). Doing both is redundant and races the framework. The restore path then reads
`readLastRingVolume`, which may itself have been persisted as 0.

**g. No `POST_NOTIFICATIONS` permission.**
Not in the manifest, never requested. On Android 13+ the foreground-service notification is
therefore suppressed. The service still runs — but silently, with no user-visible affordance, and
no way for the user to understand why a sensor service is alive.

**h. Stale copy.** `strings.xml` still advertises "new toys like a clock or fidget spinner"; the
fidget spinner widget was deleted in the working tree.

**i. Non-bug, but misleading:** `WidgetActionReceiver` declares
`android:permission="…WIDGET_ACTION"` in the manifest, but that permission is never declared with a
`<permission>` element and the app never holds it. It works only because
`ActivityManager.checkComponentPermission` short-circuits to GRANTED for same-uid senders.
`android:exported="false"` already provides the protection. The attribute should go.

---

## 3. Design direction — actual Nothing OS tokens

Current palette is blue-tinted charcoal (`#090A0D`, `#111318`, `#272B35`) with a salmon accent
(`#FF5D5D`) and 28dp corner radii. Nothing OS is none of those things.

### Target tokens

| Token | Dark | Light |
|---|---|---|
| Background | `#000000` | `#F5F5F5` |
| Surface | `#111111` | `#FFFFFF` |
| Text display (100%) | `#FFFFFF` | `#000000` |
| Text primary (90%) | `#E8E8E8` | `#1A1A1A` |
| Text secondary (60%) | `#999999` | `#666666` |
| Accent / urgent | `#D71921` | `#D71921` |

Neutral greys, no blue tint. `#D71921` is reserved for *urgent or active state only* — not
decoration. The current `#FF5D5D` is used as ambient decoration on the compass "N" marker; that is
off-brand twice over.

### Rules

- **Radius ≤ 16dp on cards.** Current 28dp reads as Material You, not Nothing.
- **No gradients, no shadows, no blur.** Flat surfaces separated by 1px borders.
- **Hierarchy from scale, weight and spacing — never from colour or borders.**
  Max 3 font sizes and 2 weights per surface.
- **Differentiate data by opacity (100 / 60 / 30%) or pattern (solid / striped / dotted) before
  reaching for colour.**
- **Spacing on an 8px base:** 4–8 tight, 16 grouped, 32–48 section, 64–96 major.
- **Monoline icons, 1.5px stroke.** The current `ic_ringer_*` set mixes filled and stroked paths.
- **Dot-matrix motif:** 1–2px dots on a 12–16px grid. `WidgetArtFactory`'s 64-dot ring is already
  right in spirit — extend the motif to bars, meters and glyph-style progress strips.
- **Typography:** Nothing ships NDot 57 / NType 82, which are not redistributable here. Closest
  free stand-ins are **Doto** (variable dot-matrix, for hero numerals), **Space Grotesk** (UI), and
  **Space Mono** (data/labels). Bundling all three costs ~150–250 KB — a real trade against the
  70 KB APK. Recommendation: bundle **Doto subset to digits + a few glyphs only** (~15 KB) for
  hero numerals, and use the platform `sans-serif` / `monospace` elsewhere.

---

## 4. Cross-device sizing (ask #5)

The whole `WidgetSizeResolver` + manual compact/expanded branch should be deleted in favour of the
API 31 responsive-layout constructor:

```kotlin
RemoteViews(mapOf(
    SizeF(40f,  40f)  to compactViews,
    SizeF(110f, 110f) to expandedViews,
    SizeF(250f, 110f) to wideViews,
))
```

The OS picks the layout itself, per breakpoint, and re-picks on resize with **no re-render and no
binder round-trip from us**. minSdk is already 31, so there is no fallback path to maintain. This
removes the mismatched-dimension bug (§2b), the wrong cell formula (§2c), and one whole class.

Also required:

- Drop the `maxResizeWidth="110dp"` / `maxResizeHeight="110dp"` caps in `compass_widget_info.xml`
  and `ringer_toggle_widget_info.xml` — they hard-block the widget from ever growing past ~2 cells,
  which fights the expanded layouts that exist.
- `steps_widget_info.xml` is `resizeMode="horizontal"` only; should be `horizontal|vertical`.
- Set `targetCellWidth`/`targetCellHeight` (already present) *and* correct `minWidth`/`minHeight` —
  the OS uses cells on Android 12+ and dp as the fallback, and right now they disagree.
- Add `previewLayout` (API 31) so the widget picker shows the real widget instead of a flat PNG.
  Nothing's own picker previews are live layouts.
- Test matrix: Pixel 9 (current target), Pixel 9 Pro Fold (folded + unfolded — this is where a
  fixed cell assumption breaks hardest), Galaxy S24/S25 (One UI uses a 4×5 grid vs Pixel's 5×5),
  and a tablet in `sw600dp`.

---

## 5. Widget catalogue

### 5a. What Nothing actually ships

From the Nothing Widgets app (`com.nothing.hearthstone`) and Nothing OS 3.0 → 4.1:

| Widget | Notes |
|---|---|
| Clock | Multiple faces, incl. NDot digits; world clock; 2 new lock-screen clocks in OS 4.0 |
| Weather | 1×1 and 2×1 layouts added in OS 4.0 |
| Quick Look | Composite glanceable panel |
| Photos | |
| Compass | ✅ already built |
| Pedometer | ✅ already built — new 1×1 / 2×1 sizes in OS 4.0 |
| Screen Time | New 1×1 / 2×1 sizes in OS 4.0 |
| Battery | Device + Nothing X earbuds |
| Media Player | Resizable |
| Contacts | Quick-dial |
| Calendar | |
| Countdown | Added OS 3.0 |
| Breathing Break | Focus / Relax / Calm — added OS 4.1 |
| Recorder | |
| Torch | |
| Glyph Progress / Glyph Timer | Nothing hardware only — no Pixel equivalent |
| Shared Widgets | Lock-screen social, OS 3.0 |
| NowBar | Lock-screen surface, not a home-screen widget |

Glyph Progress and Glyph Timer are the two that **cannot** be ported — they drive the physical LED
array on the back of a Nothing phone. The interesting move is to build the *screen-side* analogue:
a dot-matrix progress strip that shows the same information a Glyph would.

### 5b. Build order — easiest and highest value first

**Tier 1 — no new runtime permissions, self-contained, ships fast**

| # | Widget | Mechanism | Why first |
|---|---|---|---|
| 1 | **Ringer v2** | Existing + `RINGER_MODE_CHANGED` / `VOLUME_CHANGED` receivers | Ask #4. Fixes §2d/2e/2f. Direct 3-way segmented control instead of blind cycling, dot-matrix volume meter, long-press → Sound settings, distinct haptic per mode. |
| 2 | **Clock** | `TextClock` in RemoteViews | Zero permissions, zero service, pure layout. The single most-used widget Nothing ships. Dot-matrix numerals showcase the whole design language. |
| 3 | **Battery** | `ACTION_BATTERY_CHANGED` sticky broadcast | No permission. Reuses the 64-dot ring directly. Charging state + temperature + health. |
| 4 | **Torch** | `CameraManager.setTorchMode()` | No CAMERA permission needed for torch. One tap, instant, genuinely useful. |
| 5 | **Storage** | `StatFs` | No permission. Dot-ring reuse again. |
| 6 | **Countdown / Timer** | `AlarmManager` + prefs + `Chronometer` | Ships in Nothing OS 3.0. `Chronometer` in RemoteViews self-ticks — no service needed. |

**Tier 2 — one permission or special access each**

| # | Widget | Permission | Notes |
|---|---|---|---|
| 7 | **Weather** | `ACCESS_COARSE_LOCATION` + network | Open-Meteo is free and keyless. Use raw `HttpURLConnection` — no Retrofit/OkHttp, keeps the APK at 70 KB. |
| 8 | **Screen Time** | `PACKAGE_USAGE_STATS` (Settings intent) | `UsageStatsManager`. Nothing ships this and it's popular. |
| 9 | **Calendar** | `READ_CALENDAR` | `CalendarContract` query, next-event display. |
| 10 | **Media Player** | Notification-listener access | `MediaSessionManager`. Highest effort in this tier; album art + transport controls. |
| 11 | **DND toggle** | Policy access (already requested) | Near-free given the ringer work. |
| 12 | **Data usage** | `PACKAGE_USAGE_STATS` | `NetworkStatsManager`, shares the grant with #8. |

**Tier 3 — heavier, or design-led**

| # | Widget | Notes |
|---|---|---|
| 13 | **Glyph-style progress strip** | The Pixel-side answer to Glyph Progress: dot-matrix bar bound to timer / charge / download. Pure design work, no new APIs. |
| 14 | **Level (bubble level)** | Accelerometer — the sensor service already runs. Cheap given existing infrastructure. |
| 15 | **Barometer / altitude** | Pixel 9 has a barometer. Same service. |
| 16 | **Breathing Break** | Focus / Relax / Calm, OS 4.1. RemoteViews can't animate freely; needs staged bitmaps driven by `Chronometer` or a short-lived alarm loop. |
| 17 | **World Clock** | Multi-zone extension of #2. |
| 18 | **Quick Look** | Composite panel — only worth building once several Tier 1/2 sources exist to compose. |
| 19 | **Contacts quick-dial** | `READ_CONTACTS`. |
| 20 | **Photos** | Media access; least aligned with the monochrome design language. |

### 5c. Suggested first slice

Do **§2 fixes + §3 palette + §4 responsive layouts** as one pass across the three existing widgets
first. That establishes the design tokens and the sizing pattern *once*, so widgets 2–6 are each a
renderer + a layout rather than a re-litigation of the same decisions. Then Tier 1 in order.

---

## 6. Ringer v2 spec (ask #4, expanded)

What "feels integrated with the phone" concretely means here:

1. **Live sync.** Register for `AudioManager.RINGER_MODE_CHANGED_ACTION` and
   `AudioManager.VOLUME_CHANGED_ACTION` so hardware-key and DND-driven changes are reflected
   immediately. Today the widget is only correct right after you tap it.
2. **Direct selection, not a cycle.** At 2×1 and larger, show three tap targets (Ring / Vibrate /
   Silent) and jump straight to the chosen mode. Cycling is only acceptable at 1×1.
3. **Volume, not just mode.** A dot-matrix meter of the actual ring-stream level, with tap zones to
   step it. Use `adjustStreamVolume(..., FLAG_SHOW_UI)` so the system volume panel appears exactly
   as it does for the hardware keys.
4. **Correct state model.** Fix `isVibrate` (§2d). Model DND separately from ringer mode — they are
   orthogonal and the current widget conflates them.
5. **Long-press → `Settings.ACTION_SOUND_SETTINGS`.**
6. **Per-mode haptics.** Nothing uses distinct haptic signatures per state; `VibrationEffect`
   composition can do this on Pixel 9 (`EFFECT_CLICK` / `EFFECT_DOUBLE_CLICK` / `EFFECT_TICK`).
7. **Honest failure.** `toggleFailed` already exists and is never read — surface it, so a
   permission-blocked toggle shows the real state instead of an optimistic one.

---

## 7. Open decisions

- **Fonts:** bundle a digits-only Doto subset (~15 KB) for hero numerals, or stay on platform fonts
  and carry the dot-matrix motif entirely in `WidgetArtFactory` drawing? The second keeps the APK
  at 70 KB.
- **Light mode:** Nothing applies light and dark with equal rigour. The app is currently dark-only.
  Worth doing, but it doubles the palette work.
- **Weather provider:** Open-Meteo (keyless, free) vs. requiring the user to supply a key.


---

## 8. Slice 1: what shipped

Foundation pass across ringer, steps and compass, so each new widget in §5b is a renderer
plus a layout rather than a re-litigation of the same decisions.

### Compile blockers fixed (§0)
All three. `assembleDebug`, `assembleRelease` and `lintRelease` are green, and the app
installs and runs on an Android 17 (API 37) Pixel 9 emulator without crashing.

### Size (§1)
| | Baseline | Now |
|---|---|---|
| Release APK | 1,038,194 B | **~83,500 B** |
| Files in APK | 450 | 42 |
| Dependencies | `androidx.appcompat` | none |

Also removed: three unreferenced drawables, `bg_app`, six empty `mipmap-*` scaffolding
directories, `WidgetSizeResolver` (obsoleted by §4), the `SensorServiceController`
interface/impl split (a test seam with no tests), and dead `SDK_INT` guards below minSdk.

### Bugs fixed (§2)
- **a** `WidgetArtFactory` — now a bounded 4-entry LRU keyed on `(sideDp, litDots, enabled)`
  instead of one global slot keyed on live widget size. `recycle()` on eviction is gone.
  Quantising on lit-dot count also replaces the old hand-rolled `progressGranularity`.
- **b, c** Deleted with `WidgetSizeResolver` — see §4.
- **d** `isVibrate`/`isSilent` replaced by a `RingerMode` enum. The overlapping-boolean trap
  is gone.
- **e** Live ringer sync implemented — see below.
- **f** `toggle()` no longer drives the ring stream to 0 before setting `RINGER_MODE_VIBRATE`.
- **g** `POST_NOTIFICATIONS` added to the manifest, requested in-app, and surfaced in status.
- **h** Stale fidget-spinner copy replaced.
- **i** The bogus `android:permission` on `WidgetActionReceiver` removed.
- **New, found during the pass:** the compass needle rotated by `+degrees`, mirroring it
  about the N–S axis — it pointed east when you faced west. Now `-degrees`.
- **New, found by lint:** `POST_NOTIFICATIONS` and `RECEIVER_NOT_EXPORTED` are both API 33
  fields referenced unguarded at minSdk 31 — a `NoSuchFieldError` on Android 12. Both guarded.
- **New, found on device:** the compass rendered as the launcher's "Can't load widget"
  placeholder. Cause: the new layouts used a bare `<View>` for the fixed heading index tick,
  and plain `View` is not in the set of classes `RemoteViews` is allowed to inflate — it
  fails the entire layout. Ringer and steps use no `<View>`, which is why only the compass
  broke. Now an `ImageView` with a background. **Worth remembering for every widget in
  §5b:** RemoteViews only inflates an allowlisted set of view classes, so spacers and
  dividers must be `ImageView`/`FrameLayout`/`TextView`, never `View`.

### Design (§3)
Palette moved onto Nothing tokens: `#000000`/`#111111` surfaces, neutral greys at
100/90/60/40 %, `#D71921` reserved for active state only (silent ringer, compass north,
the leading dot of the progress ring). Radii 28dp → 16dp. All icons redrawn monoline at
1.5px, no fills. Flat surfaces, hairline borders, 8px spacing scale in `dimens.xml`.

Numerals use `fontFeatureSettings="tnum"` rather than `fontFamily="monospace"`: monospace
gives the group separator a full advance, so "10,000" rendered as "10 , 000". Tabular
figures keep a ticking counter from reflowing without deforming punctuation.

**Not done, deliberately:** no bundled font. §7's Doto-subset question is still open, and
the dot-matrix motif is carried by `WidgetArtFactory`'s drawing rather than by type.
Light mode also still undone — the app remains dark-only.

### Sizing (§4)
`WidgetSizeResolver` is deleted. All three widgets now hand the OS a
`RemoteViews(Map<SizeF, RemoteViews>)`, so Android picks the layout per breakpoint and
re-picks on resize with no work from us:

| Widget | Buckets |
|---|---|
| Ringer | 1×1 orb · 2×1 orb + label · 2×2 orb + label |
| Steps | 1×1 count · 2×2 ring + count + goal · 4×2 ring beside stacked text |
| Compass | 1×1 dial + needle · 2×2 dial + heading + cardinal |

The `maxResizeWidth`/`maxResizeHeight` caps are gone, `minResize` drops to one cell so the
1×1 buckets are reachable, steps gained vertical resize, and every widget declares
`previewLayout` so the picker shows a live layout. Preview layouts carry default
`android:text` so the picker preview is populated rather than blank.

### Ringer (§6)
Done: live sync (1), correct state model (4), long-press-free tap into
`ACTION_SOUND_SETTINGS` on the card body while the orb keeps the toggle (5).

Live sync is **opt-in and off by default**. `RINGER_MODE_CHANGED_ACTION` is an implicit
broadcast and is *not* on Android's exemption list, so a manifest receiver is never
delivered on API 26+ — staying in sync genuinely requires a resident process. `RingerObserver`
is therefore registered by `WidgetSensorService`: free whenever the service is already up
for steps or compass, and the user's explicit choice when a ringer widget is the only
reason to run.

**Deferred to Ringer v2:** direct 3-way segmented selection instead of cycling (2), the
dot-matrix volume meter with step targets (3), per-mode haptics (6), and surfacing
`toggleFailed` in the UI (7).

### Verified on device
Pixel 9 emulator, **Android 17 (API 37)** — well past `targetSdk` 35, so this also exercises
forward compatibility.

- App installs, launches and renders with no crash.
- Compass 2×2 renders live: dial, red north needle, fixed index tick, `359° / NORTH`,
  updating from the sensor stream.
- Ringer 1×1 renders and toggles: `mode_ringer` 2 → 1 → 2 confirmed via
  `settings get global mode_ringer`, and the icon switches to the vibrate glyph. With DND
  access ungranted the cycle correctly collapses to NORMAL ↔ VIBRATE instead of stalling.
- Every pinned ringer widget re-renders on a single tap, not just the one tapped.
- Widget picker shows our descriptions and the correct target size ("1 × 1").
- `assembleDebug`, `assembleRelease` and `lintRelease` all green. Release APK **83,440 B**.

**Steps could not be exercised** — the emulator exposes no `TYPE_STEP_COUNTER`, so the
in-app pin button is (correctly) disabled. Its layouts and the bitmap path are unverified on
a real device; the RemoteViews it produces was accepted by `AppWidgetService`
(`views_bitmap_memory=396900`, one deduped bitmap across both ring buckets, well inside the
~15 MB budget), but that is not the same as seeing it drawn.

### Still open
- Device matrix beyond the Pixel 9 emulator: fold, One UI's 4×5 grid, `sw600dp` tablet.
- Steps widget on real hardware (see above).
- The compass pushed a widget update every ~250 ms on the emulator — that is
  `publishHeading`'s throttle working as written, driven by emulator sensor noise exceeding
  the 2° gate. On a phone at rest it should settle, but it is worth measuring on the Pixel 9
  before adding more sensor-backed widgets.


---

## 9. Tier 1 #2: Clock

The cheapest widget in the backlog and the best showcase for the design language, so it
went first.

**Zero running cost.** Every face is built from `TextClock`, which ticks inside the *host*
process and re-formats itself on the minute. There is no service, no alarm, no
`updatePeriodMillis`, and no sensor. `ClockWidgetRenderer.update()` runs once when the
widget is placed or resized — purely to attach the click target — and then never again.
This is the pattern to reach for whenever a widget's content is a pure function of the
clock.

**Faces**, following the responsive-map pattern from §4:

| Bucket | Layout |
|---|---|
| 1×1 | Hour over minute, stacked |
| 2×1 | `HH:mm` only — a one-cell-tall slot can be 40dp, and two lines only fit by going under the 11sp accessibility floor |
| 2×2 | Hour over minute at 46sp, date beneath |
| 4×2 | `HH:mm` at 52sp with weekday and date stacked alongside |

**Design notes.** Hour sits at `text_display`, minute drops to `text_secondary` — the
Nothing rule of separating data by opacity before reaching for size or colour. Numerals
use `tnum` with negative letter-spacing so the time does not jitter as digits change
width. Labels are all-caps at `0.08` tracking.

12- vs 24-hour follows the system setting for free: both `format12Hour` and `format24Hour`
are declared and `TextClock` chooses.

**Tap** opens whatever handles `ACTION_SHOW_ALARMS`, falling back to this app. The manifest
gained a `<queries>` entry for that action — without it, package-visibility filtering on
API 30+ makes `resolveActivity` return null even when a clock app is installed, so the
fallback would always win.

Also declared `widgetCategory="home_screen|keyguard"`, so it is offered on the lock screen
as well.

### Verified on device
Pixel 9 emulator, Android 17 (API 37):

- 2×2 face renders `06 / 52 / WED 2 SEP` matching system time, with the hour at display
  weight and the minute at secondary.
- **The clock ticked 52 → 53 on its own with no update pushed from the app** — the
  zero-cost claim holds.
- **Resizing 2×2 → 4×2 swapped the face** to time-left / weekday-and-date-right, with no
  re-render from us. This is the §4 responsive map doing exactly what it was adopted for.
- Picked 12-hour format from the system setting automatically.
- Tap opened `com.google.android.deskclock` — so the `<queries>` declaration works and
  `resolveActivity` finds the real handler rather than falling back.
- Release APK 89,076 B (up 5,636 B from 83,440 B for the whole widget).

### Not done
- **Analog / dot-matrix face.** Nothing ships one, and it would suit `WidgetArtFactory`,
  but a drawn face has to be re-rendered every minute — which means an alarm and a push,
  giving up the zero-cost property above. Worth doing deliberately, not by accident.
- **World clock.** A second `timeZone`-pinned face; cheap once someone wants it.
- **Seconds.** `TextClock` supports it but then ticks every second in the launcher process.
  Nothing's own home-screen clocks omit it.


---

## 10. Tier 1 #3: Battery

Reuses the dot ring from Steps, which is now generalised: `WidgetArtFactory.dotRingBitmap`
takes a `DotRingStyle` (`PROGRESS` / `SOLID` / `ALERT`) so two widgets share one drawing
path and one bounded cache.

**Faces:** 1×1 percentage · 2×1 icon + percentage · 2×2 ring + percentage + status ·
4×2 ring beside percentage, status and a detail line (plug type, or temperature on battery).

### Three states, not two

Testing turned up a real modelling gap. On the emulator, `dumpsys battery set ac 1` gives
`AC powered: true` with `status: 4` (`BATTERY_STATUS_NOT_CHARGING`) — plugged in, not
charging. That is not an emulator quirk: Pixels hold at 80 % under Adaptive Charging, and a
weak or data-only cable does the same. Calling that "charging" is a lie and "on battery"
equally so, so the widget has a third state, **Plugged in**. `isLow` is likewise gated on
being unplugged, so a phone charging from 5 % does not scream red.

### How it stays current — and the mistake made getting there

**A design built on an assumption that turned out to be false.** The first version put
`ACTION_POWER_CONNECTED` / `ACTION_POWER_DISCONNECTED` / `BATTERY_LOW` / `BATTERY_OKAY` in
the manifest, with a comment asserting they were on Android's implicit-broadcast exemption
list. They are not — the documented list has no power or battery entry at all — and an
on-device test confirmed it: with the charger plugged in, the widget never updated and the
receiver never ran. The manifest entries and the `SystemEventReceiver` branch were removed
rather than left as dead configuration.

What actually drives updates, cheapest first:

1. **Placement and resize** — free.
2. **`updatePeriodMillis` at 30 minutes**, the framework minimum. Inexact, batched with
   other alarms, never wakes the device. This is the only widget here with a non-zero
   period.
3. **Live sync, if the user opts in.** `ACTION_BATTERY_CHANGED` is registerReceiver-only by
   documentation, so this needs a resident process — the same trade the ringer already had.

Rather than add a second toggle, the existing ringer toggle became one **Live sync**
setting covering both, and `RingerObserver` became [`SystemStateObserver`], handling ringer
mode, volume and battery. It carries a change-gate: `ACTION_BATTERY_CHANGED` also fires on
voltage and temperature drift, which can be every few seconds and changes nothing on
screen, so a push only happens when a value the widget actually draws has moved.

### Verified on device
Pixel 9 emulator, Android 17 (API 37):

- 45 % unplugged: ring 45 % filled, red head dot marking the level, `45% / ON BATTERY`.
- **Live sync off, charger plugged in → widget did not change.** This is what proved the
  manifest-receiver assumption wrong.
- **Live sync on, charger plugged in → widget updated within seconds** to
  `100% / PLUGGED IN`.
- 8 % unplugged: five red dots, red numeral, `8% / LOW` — `ALERT` style.
- Release APK 100,732 B.

### Not done
- **Time-to-full / time-to-empty.** `BatteryManager.computeChargeTimeRemaining()` exists but
  returns -1 on most hardware; would need a discharge-rate estimate to be useful.
- **Battery health and cycle count.** Available on API 34+ via `BatteryManager`, worth a
  detail line on the 4×2 later.
- **Bluetooth device battery** (Nothing shows earbuds). Needs `BLUETOOTH_CONNECT` and a
  bonded-device query.


---

## 11. Tier 1 #4: Torch

`CameraManager.setTorchMode()` needs **no CAMERA permission** and never opens the camera
device, so this is the cheapest interactive widget in the set. The manifest declares
`android.hardware.camera.flash` as `required="false"` so it does not narrow Play eligibility.

**Faces:** 1×1 orb · 2×1 orb + label · 2×2 orb + label.

### On-state without red

An active toggle **inverts** — filled white orb, dark glyph — rather than turning red. Red
is reserved for urgent state, and a torch being on is active, not alarming. This is the
pattern for every toggle widget added from here.

### The state problem

There is no "is the torch on" getter. The only way to learn it is
`CameraManager.TorchCallback`, which fires `onTorchModeChanged` immediately on registration
with the current value. That is asynchronous, and RemoteViews rendering is not — so:

- **Rendering** reads a cached flag from `WidgetPrefs`, synchronously.
- **Tapping** goes through `WidgetActionReceiver` under `goAsync()` on a background thread,
  because `TorchController.toggle` blocks on that callback to read the live state before
  flipping it. So a tap is always correct even if the cache had drifted.
- **Live sync**, when on, keeps a long-lived `TorchCallback` registered in the sensor
  service, so the widget also follows the Quick Settings tile rather than only its own taps.
  Registration delivers the current value immediately, which corrects drift from while the
  process was gone.

The live-sync setting now covers ringer, battery and torch — still one toggle, still off by
default.

### Failure is a real state here

Unlike the other widgets, this one can be asked to do something and legitimately fail:
`setTorchMode` throws `CameraAccessException` when the camera is in use by another app or
disabled by device policy. `TorchController.toggle` returns a `ToggleResult` of
`Changed` / `Unavailable` / `NoFlashUnit` rather than a bare boolean, and on failure the
cached state is left alone and the widget re-rendered — so it shows what is true rather than
what was asked for. A phone with no flash unit gets no click handler at all and an
in-app pin button that is disabled, instead of a tap that silently does nothing.

### The finding that changed the design

**`setTorchMode` binds the torch to the calling process.** When that process dies the
framework clears the torch. This was found on device, not reasoned about: force-stopping
the app turned the torch off, and the next tap re-lit it under a *new* pid
(`Torch for camera id 0 turned on for client PID 4278`).

A torch lit from a short-lived `BroadcastReceiver` would therefore go dark the moment
Android reclaimed the process — which for a receiver is seconds. So `shouldRun()` now
includes `shouldRunForTorch()`: a lit torch holds the foreground service on its own,
independent of the live-sync setting. The ongoing notification is honest rather than
intrusive — something *is* running, and it gives the user a route back to switch it off.

The `TorchCallback` also calls `SensorServiceController.sync()` after correcting the cache,
because the first callback after a restart is usually "off" against a cache that still said
"on", and the service should then be allowed to stop.

### Verified on device
Pixel 9 emulator, Android 17 (API 37) — the emulator reports `Has a flash unit: true`:

- Off state renders; tap turns the torch on at the hardware level
  (`CameraService: Torch for camera id 0 turned on`), the cache persists, and the widget
  inverts to the filled orb with the dark glyph.
- **Live sync OFF + torch ON → the foreground service stays up.** This is the fix above
  working; before it the service would have stopped and taken the torch with it.
- The in-app pin button is capability-gated: enabled here (flash present), while the steps
  pin button is correctly disabled (no step counter on this emulator).
- Release APK 110,564 B.

**Not verified:** drift correction from an *external* torch change. This emulator image has
no Quick Settings flashlight tile, `adb root` is unavailable on a production build, and
SELinux blocks `run-as` writes to `shared_prefs`, so there was no way to change the torch
from outside the app. The registration path runs, but it has not been observed correcting a
real divergence — worth a quick check on the Pixel 9 with the QS tile.

### Also fixed here
`widget_battery_preview_value` was `72%%`, which rendered literally as "72%%" in the
picker preview — XML `android:text` never goes through `String.format`, so the `%%` escape
does not apply. Only the format string (`widget_battery_percent`) needs it.

### Not done
- **Brightness.** `turnOnTorchWithStrengthLevel()` (API 33+) with
  `FLASH_INFO_STRENGTH_MAXIMUM_LEVEL` would allow a dim/bright choice. Worth it once the
  widget has a settings surface.
- **Auto-off timer.** A torch left on flattens a battery; a "turn off after N minutes"
  option would need an alarm.


---

## 12. Tier 1 #5: Storage

The last of Tier 1, and the cheapest after the clock: no permission, no service, no
listener.

**Faces:** 1×1 free size · 2×1 icon + free size · 2×2 ring + free size + label ·
4×2 ring beside free size, label and total capacity.

### Which number to show

The ring shows what is **left**, not what is used, and the hero number is the free size
rather than a percentage. Both choices are deliberate:

- Modelling it on the battery widget keeps the whole set consistent — ring depletes, red
  means nearly none left. A ring that *filled* as the disk filled would visually contradict
  a "GB free" figure sitting inside it.
- "12 GB" tells you whether the update will install. "5%" does not. The ring carries the
  proportion; the number carries the decision.

`Formatter.formatShortFileSize` handles the units and localisation.

### Reading the size

Prefers `StorageStatsManager.getTotalBytes(UUID_DEFAULT)`, which reports the *advertised*
capacity — the 256 GB on the box — rather than the smaller formatted capacity of the data
partition. That is the number Settings shows, so the widget agrees with the rest of the
system instead of quietly disagreeing by ~10 %. Neither `getTotalBytes` nor `getFreeBytes`
needs a permission; only the per-package query methods do. `StatFs` on the data directory
is the fallback if that throws, and a zero-total snapshot renders as "N/A" rather than
dividing by zero.

Refresh is a 30-minute `updatePeriodMillis` plus placement and resize — storage moves
slowly and has no broadcast worth listening for.

### Verified on device
Pixel 9 emulator, Android 17 (API 37):

- Renders `4.4 GB / FREE` with the ring roughly three-quarters filled and the red head dot
  marking the level. `df /data` reports 4.1 G available of 5.8 G, so the figure is right and
  the small difference is exactly the advertised-vs-formatted capacity distinction above.
- Sits beside the battery widget reading as one system — same ring, same type, same
  "ring shows what's left" semantics.
- Tap opens `com.android.settings/.Settings$StorageDashboardActivity` directly.
- Release APK 118,948 B.

### Not done
- **Breakdown by category** (photos, apps, system). Needs `PACKAGE_USAGE_STATS`, which puts
  it in Tier 2 alongside Screen Time — and they would share the grant.
- **SD card / external volumes.** `StorageManager.getStorageVolumes()` would allow a
  per-volume face.


---

## 13. Toolchain and edge-to-edge

Done before starting Tier 2, because it changes how every screen lays out and is cheaper to
absorb now than after another six widgets.

| | Before | After |
|---|---|---|
| AGP | 8.2.0 | 8.13.2 |
| Kotlin | 1.9.20 | 2.2.21 |
| Gradle | 8.6 | 8.14.5 |
| compileSdk / targetSdk | 35 | 36 |

AGP 9.4.0 is out and stable, but it is a major version with DSL breakage. The goal here was
to stop shipping in compatibility mode, not to migrate build logic, so this stops at the top
of the 8.x line. Kotlin had to move regardless — KGP 1.9.20 does not run on the Gradle
version AGP 8.13 requires. `kotlinOptions` was migrated to the `compilerOptions` DSL, which
KGP 2.x deprecates it in favour of.

Build and lint are now warning-free apart from two long-standing benign items (a deliberate
`commit()` on a background thread, and a plural-vs-string nit on the compass degrees
format).

### The part that actually mattered

**targetSdk 36 makes edge-to-edge mandatory.** The activity draws behind the status and
navigation bars whether it opts in or not, and `android:statusBarColor` stops applying.

This app had never handled window insets — visible in every screenshot taken during Tier 1,
where the system clock overlapped the app's own text. It was a pre-existing bug that
targetSdk 36 turns from cosmetic into unavoidable. `MainActivity` now consumes
`systemBars() | displayCutout()` and applies them as padding on the scroll container, so a
dense settings screen stays readable and the black window background fills the bar areas.

The widgets themselves are unaffected — they are laid out by the launcher, not by this
activity.

### And a crash the upgrade flushed out

Installing on a clean device produced this, repeatedly, for several providers:

    ForegroundServiceStartNotAllowedException: startForegroundService() not allowed
        at SensorServiceController.sync
        at BaseNothingWidgetProvider.onUpdate

`sync()` called `startForegroundService()` unconditionally, including from a widget
provider's `onUpdate` — which the launcher fires on its own schedule, notably the
30-minute period the battery and storage widgets now declare. Android 12+ forbids starting
a foreground service from the background, so that call throws, and an uncaught throw in a
receiver kills the app.

This was **not caused by the targetSdk bump** — it has been latent since minSdk 31. It
stayed hidden because the starts happened to land inside temporary allowlist windows: the
20-second grant after `MY_PACKAGE_REPLACED`, or recent user interaction. Every test run so
far had reinstalled the app moments earlier, which is precisely the case that is exempt. A
clean install with no prior interaction is what exposed it.

The start is now allowed to fail, which is the correct behaviour rather than a
papering-over: every widget renders from cached state and none of them need the service in
order to draw. It starts for real on the next foreground or user-initiated event — opening
the app, or tapping a widget. `onAppWidgetOptionsChanged` no longer calls `sync()` at all,
since a resize can never change whether the service is needed.

Verified by uninstalling, installing clean, and broadcasting `APPWIDGET_UPDATE` to all
seven providers from the background: zero crashes.

### Still open
- Device matrix beyond the Pixel 9 emulator: fold, One UI's 4×5 grid, `sw600dp` tablet.
- Steps widget on real hardware (no step counter on the emulator).
- Torch drift correction from an external change (no QS flashlight tile on the emulator).
- The compass pushed a widget update every ~250 ms on the emulator — its throttle working
  against sensor noise. Worth measuring on a real Pixel 9.


---

## 14. Tier 2 #7: Weather

The first widget whose data lives off the device, and so the first with a runtime
permission, a network call, a cache, and failure states that persist rather than resolve
themselves.

**Faces:** 1×1 temperature · 2×1 icon + temperature · 2×2 icon + temperature + condition +
range · 4×2 the same plus how old the reading is.

### No key, no SDK

Open-Meteo needs no API key and no account, which is what makes a keyless weather widget
possible at all. The request is hand-rolled over `HttpURLConnection` and parsed with
`org.json.JSONObject` — both in the platform. Pulling in Retrofit or OkHttp for a single
GET would have cost more than the entire rest of this app; the whole widget added 24 KB.

WMO codes (0-99) collapse to eight drawable conditions. Twenty-eight distinct icons at
26dp would be illegible; what matters at a glance is coat, umbrella, or neither.
Units follow the *locale*, not the location — Open-Meteo converts server-side so nothing is
rounded twice.

### Rendering never touches the network

The renderer draws whatever the cache holds. `WeatherRefresh` is the only thing that
fetches, and it is gated on staleness, so `onUpdate` firing does not mean a request goes
out — which matters because `onUpdate` fires on the launcher's schedule and for every
widget id at once. An `AtomicBoolean` keeps concurrent ids from each starting their own
request for the same reading. `WeatherWidgetProvider` is the only provider that overrides
`onUpdate`, and it renders from cache *first* so the widget is never blank while a request
is in flight.

Four states, in priority order, because a widget that shows "--" for all of them is
unfixable by the user — it never says which thing is wrong:

1. **No permission** — tapping opens the app, which is where it can be granted.
2. **No reading yet** — granted, but nothing fetched.
3. **Stale** — shown and labelled as old, dimmed to secondary. A three-hour-old temperature
   still beats a dash.
4. **Live**.

### Foreground-only location

The app requests `ACCESS_COARSE_LOCATION` and deliberately **not**
`ACCESS_BACKGROUND_LOCATION`, which is a heavy permission for a temperature reading. The
consequence is real: the platform returns null from location APIs whenever the process is
in the background, which is exactly when a widget refresh runs.

So every successful read is cached, background refreshes fall back to that cache, and the
activity refreshes it on resume. It also never requests a *fresh* fix — only
`getLastKnownLocation` — because weather is accurate to tens of kilometres and spinning up
the radios on someone else's schedule is not this widget's business.

### Verified on device
Pixel 9 emulator, Android 17 (API 37). `adb emu geo fix` turned out not to populate
last-known location without an active client, so this used
`cmd location providers add-test-provider` after granting the shell the `MOCK_LOCATION`
app-op.

- **No permission**: dimmed icon, `--°`, "ALLOW LOCATION", tap opens the app.
- **Granted**: coordinates cached on resume, tap fetched a live reading, and the widget
  rendered `67° / CLOUDY / 76° / 66°`.
- **Parsing checked against the wire**: the same request via curl returned
  `temperature_2m: 67.1`, `weather_code: 3`, `max: 76.0`, `min: 65.9` — exactly what the
  widget displayed.
- **R8 release build** signed with the debug key and installed: all eight providers
  broadcast from the background, zero crashes. (Its rendering was not separately
  eyeballed — same RemoteViews path as debug, and R8 does not touch layouts.)
- Release APK 145,540 B.

A note on method: an intermediate "R8 broke location" reading was wrong. `run-as` cannot
read a non-debuggable package's files, so empty output meant "cannot measure", not "cache
not written". Worth remembering when comparing debug and release behaviour.

### Not done
- **Place name.** Reverse geocoding via `Geocoder` would let the 4×2 say where the reading
  is from; it costs another round trip and can block.
- **Hourly or multi-day forecast.** Open-Meteo returns it in the same call; it needs a
  layout that can carry a row of columns.
- **Manual location.** Useful when location is off entirely, and would remove the
  permission from the critical path.


---

## 15. Tier 2 #8: Screen Time

**A third kind of permission.** Everything so far has been either a manifest permission
(INTERNET) or a runtime one (ACTIVITY_RECOGNITION, ACCESS_COARSE_LOCATION, POST_NOTIFICATIONS).
`PACKAGE_USAGE_STATS` is neither: it is a *special access* appop.

- There is no dialog. `requestPermissions` does nothing.
- `checkSelfPermission` reports denied even after the user grants it.
- The only correct check is an appop query, and the only way to grant it is
  `Settings.ACTION_USAGE_ACCESS_SETTINGS` — a list the user has to find this app in.
- Declaring it in the manifest is still required, purely so the app appears in that list.
  It is signature-protected, hence the lint suppression.

Confirmed on device that the initial state is `MODE_DEFAULT` (`Default mode: default`), a
genuine third value meaning "not decided". The platform says to fall back to the manifest
permission in that case, which an ordinary app never holds, so it is treated as denied.

The appop call is `AppOpsManager.checkOpNoThrow`. These two have swapped places over time:
`checkOpNoThrow` was deprecated in API 29 in favour of `unsafeCheckOpNoThrow`, and compiling
against API 36 deprecates `unsafeCheckOpNoThrow` right back in favour of `checkOpNoThrow`.
The SDK sources settle it — the latter has been public since API 19, so it is safe at
minSdk 31 either way.

### The ring fills, it does not drain

Battery and storage draw what is *left*, because they measure a fixed store being consumed.
Screen time has no store: it accumulates, and the interesting moment is crossing a line you
drew yourself. So this ring fills like the step ring and goes red on the wrong side of the
budget rather than when it runs low.

That means it needs a denominator, and there is no natural one — hence a **screen time
budget** setting, 1–12 h in 15-minute steps, defaulting to 4 h, mirroring the existing step
goal panel.

`queryAndAggregateUsageStats` sums a range rather than returning raw daily buckets, which
can start before midnight and would inflate the total. Summing per-package foreground time
is the same approximation Digital Wellbeing makes.

### Routing the ungranted tap through the app pays off

When access is missing, tapping the widget opens **this app**, not Settings directly. That
looked like a small choice and turned out to matter: granting the appop does not itself
re-render anything, so a widget that sent the user straight to Settings would still read
"ALLOW ACCESS" when they came back — for up to 30 minutes. Going via the app means the
return trip hits `MainActivity.onResume`, which calls `updateAll`, and the widget is correct
immediately.

### Verified on device
Pixel 9 emulator, Android 17 (API 37):

- Ungranted: dim ring, `--`, "ALLOW ACCESS".
- `appops set … android:get_usage_stats allow`, then reopening the app: `2m / SCREEN TIME`
  with the ring just started — plausible for a freshly booted emulator.
- Budget panel renders at the 4h default with a working 1h–12h seekbar.
- Release APK 157,644 B.

**Not verified:** the over-budget red state. The seekbar floor is 1 h and the emulator had
2 minutes of usage, so there was no way to cross it without editing prefs, which SELinux
blocks for `run-as`. The path is `isOverBudget` → `DotRingStyle.ALERT`, structurally
identical to the battery low state that *is* verified.

### Also worth knowing
`am broadcast -a android.appwidget.action.APPWIDGET_UPDATE` started being refused
mid-session with "not allowed to send broadcast … from unknown caller", and a force-stopped
app receives no broadcasts at all until it is launched again. Opening the app is the
reliable way to force a re-render when testing.

### Not done
- **Top app.** Needs `QUERY_ALL_PACKAGES` or a broad `<queries>` to resolve a package name
  to a label — package visibility is separate from usage access, and neither option is
  proportionate for one line of text.
- **Unlock count.** `queryEvents` with `KEYGUARD_HIDDEN` would give it.
- **Per-app breakdown**, which has the same visibility problem as the top app.


---

## 16. Tier 2 #9: Calendar

`READ_CALENDAR` is an ordinary runtime permission, so after the last two widgets the
permission side was the easy part. The design was not.

### The lead line is the whole problem

"In 3 days" and "in 10 minutes" want completely different treatment, and a widget that
renders both the same way is useless for the second case. So the lead adapts:

| State | Lead |
|---|---|
| In progress | `NOW` in red; the range says when it ends |
| Starting within the hour | A live countdown, in red |
| Later today | The start time |
| Tomorrow or beyond | Day plus start time |

The countdown is a `Chronometer` in count-down mode, which ticks in the *launcher's*
process — the same property that makes the clock widget free. That is what makes relative
phrasing safe here: everything else is static text that survives the 30-minute update
period without going stale, and the one case that would go stale in seconds is the one that
ticks itself. `Chronometer` counts against `SystemClock.elapsedRealtime`, not wall time, so
the base has to be translated into that clock.

A `TextView` cannot tick and a `Chronometer` cannot render "TOMORROW 09:00", so the two
swap by visibility rather than merging. On the 1×1 there is only room for one line, so the
countdown replaces the lead entirely; larger faces show `STARTS IN` above it.

### Querying Instances, not Events

`Instances` is the difference between "the next thing on your calendar" and "the next row
in a table" — only Instances expands recurrence rules, so a weekly standup appears on the
right day rather than the day it was created. The window starts 12 hours in the past so an
event already under way is found rather than skipped in favour of the one after it, and
declined and cancelled events are filtered out: showing someone a meeting they said no to
is worse than showing nothing.

`PROVIDER_CHANGED` carries a data URI, so unlike the bare implicit broadcasts that defeated
the battery widget it *is* delivered to a manifest receiver. It is how the platform's own
calendar widgets learn that an event moved.

### Verified on device
Pixel 9 emulator, Android 17. The emulator ships with no calendars at all, so this needed a
local one created over `content insert` with `caller_is_syncadapter=true`, then events
inserted into it.

- **Counting down**: an event 25 minutes out rendered `STARTS IN / 23:59` in red, with
  title and range. Sampled again two minutes later it read `21:08` — **ticking live, with
  no update pushed from the app.**
- **In progress**: an event started 5 minutes earlier rendered `NOW` in red with
  `Until 4:16 PM`, and correctly won over the event starting in 21 minutes.
- **Empty**: with the events deleted, `CLEAR / Nothing scheduled`.
- Release APK 171,732 B.

**Not verified:** the tomorrow/later lead, and the all-day case. Both are plain
`DateFormat` output on the same code path as the verified today case.

### Not done
- **More than one event.** A list needs `RemoteViewsService`, which is a different
  mechanism from everything here.
- **Calendar colour.** Available on the cursor, but this design is monochrome and an
  arbitrary per-calendar hue would be the first decorative colour in the app.
- **Join links.** Parsing a conferencing URL out of the description is guesswork; the
  event tap already opens the calendar app, which does it properly.


---

## 17. Tier 2: Data usage and network speed

Media Player was dropped — it wanted notification-listener access, a
`NotificationListenerService`, `MediaSessionManager` and album-art handling, which is more
machinery than the rest of Tier 2 combined.

### Data usage

Shares the `PACKAGE_USAGE_STATS` grant with screen time, so granting once covers both —
the reason to build them near each other. The ring fills as the allowance is spent and goes
red past the cap, matching screen time rather than battery: this is an allowance being
consumed, not a store being drained.

Wi-Fi is reported on the widest face but **never counted toward the ring**. It is not
metered, so folding it in would make the figure meaningless for the one question the widget
answers.

The cycle is the calendar month, not a billing cycle. A real billing cycle needs the
day-of-month from the carrier, which is not readable without carrier privileges, so "since
the 1st" is honest where "since your bill date" would be a guess. The cap is a setting
(1–200 GB, default 20) because carriers do not expose one.

`ConnectivityManager.TYPE_MOBILE`/`TYPE_WIFI` are deprecated, but the SDK sources show
`querySummaryForDevice` documents its `networkType` parameter as exactly those constants,
and the `NetworkTemplate` overload is a system API. Suppressed at the two call sites with
that reason rather than app-wide.

### Network speed

**The only widget here that cannot work without something running.** `TrafficStats` exposes
cumulative byte counters, not a rate, so a speed only exists *between two samples* — one
render can never produce a number. Pinning it therefore starts the foreground service
outright, with no opt-in toggle: a speed meter that is not measuring is not a speed meter,
and hiding that behind a setting would be worse than stating it.

The cost is bounded where it actually matters: **sampling stops dead when the screen goes
off.** `ACTION_SCREEN_ON`/`OFF` cannot be declared in a manifest, so the watch lives in the
service, which already exists for the sampling. The sampler also resets its baseline on
resume — otherwise the first sample after the screen came back would report an hour of idle
traffic as one second of throughput.

`updatePeriodMillis` is 0: this widget is pushed from the sampler, never pulled on a
schedule, and a periodic `onUpdate` would only redraw a stale number.

### A bug this work exposed in the service

`onStartCommand` decides whether the service has any reason to stay alive. Two earlier edits
to that guard had **silently failed to apply** — the patterns matched a variable name that a
previous edit had renamed — leaving `syncTorchCallback()` and `syncSpeedSampling()` as dead
code that was never called.

The speed widget made it visible, because it was the first feature with *no other* reason
for the service to run. The torch had been masked: it appeared to work in §11's testing
because a ringer or battery widget happened to be pinned at the time, so the state observer
kept the service alive for its own reasons. **The §11 claim that the service holds for a lit
torch was verified by observation but attributed to the wrong cause**, and the torch's
Quick Settings drift correction was never running at all — which is the real reason it could
not be verified there, rather than the emulator limitation blamed at the time.

The guard now names every independent reason explicitly.

### Verified on device
Pixel 9 emulator, Android 17 (API 37):

- Data usage renders `0 B / MOBILE` with an empty ring — correct for an emulator with no
  mobile traffic. Cap panel renders at the 20 GB default.
- Speed widget renders its idle state, `DOWN 0 / UP 0 / IDLE`, values dimmed to secondary.
- After the guard fix, pinning the speed widget **starts and holds the foreground service**
  where before it did not.
- The sampler runs end to end: `speed_down` / `speed_up` appear in prefs, written on the
  sampling thread and read by the renderer.

**Not verified: any non-zero throughput.** This emulator's `TrafficStats` does not account
emulated `wlan0` traffic — a sustained ping flood moved `/proc/net/dev` but left the
counters flat, so the delta was genuinely zero. The whole pipeline is proven; only the
non-zero *display* path is untested, and it needs real hardware.

Release APK 191,804 B.

### Not done
- **Per-app data.** `queryDetailsForUid` would give it, with the same package-visibility
  problem as the screen time top-app.
- **Speed as a graph.** A sparkline over the last minute would suit `WidgetArtFactory`, but
  needs a ring buffer and a redraw per sample.
- **A real speed test.** Deliberately not built: measuring bandwidth means downloading on a
  timer, which spends the user's data to tell them how fast it was spent.


---

## 18. Tier 2: Do Not Disturb

The cheapest widget in the tier, because the notification-policy grant already exists for
the ringer. Anyone who set that up gets this for free.

### Read is open, write is gated

An unusual split, and the design leans on it: `getCurrentInterruptionFilter` needs no
permission at all, while `setInterruptionFilter` needs policy access. So the widget can
**always show the true state** even when it cannot change it — it dims the glyph to say so
and routes a tap to the Settings page that grants access, rather than failing silently or
showing a placeholder.

### Four states, one of them reachable

`ALL` is off; `PRIORITY`, `ALARMS_ONLY` and `TOTAL_SILENCE` are all "on" but mean very
different things. The widget recognises all four and names them, but **only ever sets
PRIORITY** — the mode Quick Settings uses, and the only one that respects the exceptions
the user has already configured. Silently escalating someone to "no alarms" from a
home-screen tap would be hostile.

Naming them in the label is also why this widget needs no colour rule: the distinction red
would have blurred is carried in words instead.

### On inverts, it does not go red

Following the torch rather than the ringer. Red is for states the user did not choose and
might not want; DND is deliberate, so "active" is the honest reading.

`ACTION_INTERRUPTION_FILTER_CHANGED` joins the ringer, volume and battery broadcasts in
`SystemStateObserver`, so with live sync on the widget follows the Quick Settings DND tile.

### Verified on device
Pixel 9 emulator, Android 17 (API 37):

- Without policy access: dimmed glyph, and a tap opens
  `Settings$ZenAccessSettingsActivity` — confirmed from the resumed activity.
- Widget pins at 1×1 and reads the live filter (`zen_mode 0` → "Off").
- With access granted, tapping drove `zen_mode` 0 → 1 → 0, the orb inverted to the filled
  state with the dark glyph, and the system's own DND indicator appeared in the status bar.

Granting policy access over adb turned out to need a reboot: `settings put secure
enabled_notification_policy_access_packages` updates what the Settings list shows
("Nothing Widgets — Allowed") but `NotificationManagerService` caches its own copy at boot,
so `isNotificationPolicyAccessGranted` kept returning false in-process until restart.

### Not done
- **Choosing the mode.** A long-press or a 2×2 segmented control could offer alarms-only
  and total silence, for people who want them deliberately.
- **Scheduled DND.** The platform already does this properly; a widget would only duplicate it.


---

## 19. Making the catalog the single declaration

Done before Tier 3, because the cost of adding a widget was growing and Tier 3 adds eight
more.

Adding a widget had come to mean touching six places: a renderer, the registry, the
manifest, `activity_main.xml`, a set of `MainActivity` fields and listeners, and strings.
The settings screen had accumulated a wall of thirteen hand-written pin buttons and a
thirteen-argument format string, and lint had been warning for three widgets running that
`activity_main.xml` was past 80 views — a number that only ever went up.

`WidgetRenderCoordinator.renderers` became `.catalog`, and `WidgetRenderer` gained two
members: a short `nameRes`, and `isAvailable(context)` for hardware the phone may not have.
From that:

- The **pin list** is built at runtime into an empty container. Rows for missing hardware
  are disabled rather than hidden — "your phone has no flash unit" is more useful than an
  entry that silently is not there.
- The **pinned summary** lists only types actually on a home screen
  ("Pinned: ringer 2, clock 1") instead of all thirteen with a zero beside most.
- The **status block** collapsed from nine TextViews to one newline-separated body. That
  list grows per widget too, and a view per line is what pushed the screen over.

**Adding a widget is now a renderer, a manifest receiver and a name string.** No edits to
the settings screen at all.

### Removed as dead
`WidgetPresence.AllIds` and all thirteen per-type id accessors — they existed only to feed
the old status line. Thirteen `action_pin_*` strings. Thirteen `Button` blocks.
`WidgetPresence` keeps only the `has*Widgets` checks that decide whether the foreground
service runs.

The 80-view lint warning is gone; two long-standing benign items remain (a deliberate
`commit()` on a background thread, and a plural-vs-string nit on the compass format).

### Verified
Pixel 9 emulator, Android 17: the pin list builds all thirteen rows, the summary reads back
`Pinned: Screen time 1, Calendar 1, Data usage 1, Network speed 1, Do Not Disturb 1`, and
the collapsed status body renders every line.

---

## 20. Theming, clock faces, and distinguishing the ring widgets

The feedback that opened this round: the widgets work well and feel smooth, but every
ring-type widget looks the same, everything shares one theme, the speed widget felt laggy,
and the clock has "a lot of scope" for faces. Plus a list of five widgets to remove.

### 20a. Removed

Weather, mobile data this month, your next event, free space and Do Not Disturb are gone —
renderers, providers, layouts, strings, manifest entries and the permissions that only they
needed (location for weather, and the DND-specific copy in the live-sync panel). The
catalogue in `WidgetRenderCoordinator` is the single declaration, so removal was mostly
deleting entries from that list and then chasing the resources each one owned.

### 20b. Theming

`WidgetTheme` / `WidgetThemes` resolve every colour a renderer draws with, so no renderer
reaches for a colour resource directly any more. Three styles — dark, light, and wallpaper
(Material You off the framework's own `system_neutral*` / `system_accent1_*` resources,
which is why this still needs no library) — plus an opacity slider from fully transparent to
opaque, and an accent swatch.

The mechanism is `RemoteViews.setColorStateList(id, "setBackgroundTintList", …)` (API 31).
For that to work the drawables have to be plain untinted shapes, so `bg_widget_card`,
`bg_widget_orb` and `bg_compass_dial_widget` were rewritten and the `_alert` / `_on` orb
variants deleted — the state is now a colour, not a different file.

**Trap hit:** the tintable shapes were first written as white, which is correct for
`SRC_IN` tinting but wrong for the widget picker, which inflates `previewLayout` with **no
RemoteViews actions applied**. Every widget previewed as a blank white card. `SRC_IN`
discards the drawable's RGB and keeps only its alpha, so the fix was to give the shapes a
sensible dark default that only the preview ever sees.

### 20c. Telling the ring widgets apart

- **Battery** is now an actual battery cell — rounded body, terminal, an inset fill that
  tracks the level, and a bolt while charging. At 1×1 it is the cell with the percentage
  inside it, as asked.
- **Steps** is a four-frame walking figure in a `ViewFlipper`, with a trail of 24 ground
  dots that doubles as the progress meter.

**Trap hit:** `ViewFlipper` is a `@RemoteView`, but of its own setters only
`setFlipInterval` is a `@RemotableViewMethod` (`setDisplayedChild` / `showNext` come from
`ViewAnimator`). The first version called `setBoolean(id, "setAutoStart", …)`, which throws
`ActionException` at apply time and fails the *whole* widget rather than just the
animation — the same class of bug as the bare `<View>` in the compass layout. Stopping the
figure now goes through the flip interval instead. A sweep of every reflective RemoteViews
call in the codebase against the SDK sources found no others.

### 20d. Clock faces

Nine faces: system, split-flap, calculator (DSEG7), dot matrix (Doto), pixel (Silkscreen),
LED (Wallpoet), funky (Bungee), bubble (Fredoka) and mono (Major Mono Display). Plus a
clock colour independent of the theme accent — an accent means "active or urgent" on every
other widget, and a clock is never urgent.

**The trap that shaped the design:** a widget cannot be given a font. `TextView` resolves an
`android:fontFamily` pointing at a font *resource* only when
`!context.isRestricted() && context.canLoadUnsafeResources()`, and a widget host's inflation
context fails that check. The attribute is dropped in silence — no log, no exception — and
Roboto comes back. The first implementation was 32 generated per-style layouts, all of which
rendered identically on device.

Two false leads on the way to that, both worth recording:
- The fonts were **deflated** in the APK. `Typeface` memory-maps a font resource and falls
  back silently when it cannot, so this looked like the same symptom. It was a real bug and
  `noCompress += "ttf"` is now set — but it was not this bug.
- The fonts themselves were fine: measuring text with each one in-process gave seven
  distinct widths, which is what ruled out a bad subset and pointed at the host.

So the design splits. System and split-flap keep `TextClock` and cost nothing. The seven
lettered faces are drawn by `ClockArtFactory` and pushed by `ClockTickScheduler`:
`AlarmManager.setWindow` on `RTC` (never `RTC_WAKEUP`), rescheduled from each tick so it
re-aligns to the wall clock instead of accumulating drift, cancelled the moment no drawn
face is selected or no clock widget is pinned. `APPWIDGET_UPDATE` could not be used as the
tick — it is a protected broadcast — so it is a custom action aimed at the provider by
component.

The honest costs, all disclosed in the app: `setWindow` avoids needing
`SCHEDULE_EXACT_ALARM`, and the system widens the window under app-standby (observed at
+33 s on a fresh install), so a minute can land late. In Doze the tick is deferred entirely,
which is only ever while the screen is off.

Split-flap is the **look** of a flip board, not the motion. Real flipping needs sub-minute
frames, and a widget only redraws when something pushes to it.

Fonts are subset to the glyphs a clock draws — 84 KB for all seven against 880 KB for the
full families — and attributed in `THIRD_PARTY_LICENSES.md` with the OFL text shipped in
assets.

### 20e. Speed widget lag

The push gate compared raw `TrafficStats` byte counters, which move on every sample from
background chatter alone — so the widget repainted roughly once a second whether or not a
digit changed. It now compares `NetworkSpeed.displayKey`, which buckets the values at the
resolution the renderer actually draws. Totals sent and received are shown alongside the
rate, straight from the since-boot counters rather than an accumulator of our own.

### 20f. Verified on device

- All nine clock faces rendered in a real 2×2 widget and compared side by side.
- The minute tick: 07:27 → 07:29 with no interaction, driven only by the alarm.
- The alarm is cancelled when a free face is selected (zero pending `CLOCK_TICK`).
- Battery cell at 100 % and 35 %, clearly distinct from a dot ring.
- Theme panel, clock-face chips and both swatch rows.
- Widget picker previews render dark, not white.

### 20g. Left open

- The steps walk cycle has not been seen animating on a device: this emulator exposes no
  step counter, so the widget is correctly unavailable there.
- Selection on the swatch rows was first shown by dimming the unselected ones, which made
  the palette unreadable — a muted red and a muted orange are the same swatch at a glance.
  Both rows now use a ring instead, and the theme accent row gained a selection indicator it
  never had.

---

## 21. Round two: what the first pass got wrong

Four things came back from real use on a Pixel, plus one this round found on the way.

### 21a. The accent did nothing

The swatch was wired to every renderer and still appeared to do nothing, because every
place it was used was an *urgency* state: a low battery, an over-budget screen time, a
silenced ringer. With a healthy phone, nothing on the home screen ever took the colour.

Split into two roles. `WidgetTheme.accent` is now the **live** colour — battery fill, ring
progress, the pedometer trail, a lit torch or ringer orb, a moving byte count — and
`WidgetTheme.urgent` is a fixed Nothing red for trouble, never user-selectable. The two had
to be separated rather than merged: with one colour, choosing green would have painted
"your battery is nearly dead" in green.

The swatch order changed too. Mono is now first and therefore the default, so the stock set
stays monochrome; the red is still offered, but as a choice. It could not stay the default
once the accent drove healthy states, or every widget would have been red out of the box.

### 21b. One opacity for everything

The clock now has its own slider. `WidgetThemes.resolve` takes an optional opacity
override, and the clock renderer is the one caller that passes it.

### 21c. Speed widget

Totals sat inside the Up column, which read as though 68 GB down / 33 GB up were properties
of the upload figure. The 4×2 layout is now a row of two columns with the totals and the
caption spanning the full width beneath.

The 1×1 and 2×1 sizes showed download only, with nothing on the card saying which direction
it was — so it read as an upload figure. Both now show `↓` and `↑` with their own values.
The `Slots` enum gained a `totals` flag, since the small layouts have both rates but no
room for a totals line.

### 21d. The walking figure never stopped

A `ViewFlipper` on a 220 ms interval walks forever, whether or not anybody is walking. A
widget that animates on a timer says "live" when all it means is "running".

Replaced with the Nothing OS pedometer idea: **the figure's position along a dotted trail
is the progress, and its pose comes from the step count.** Nothing pushes an update unless
the sensor reports movement, so the figure advances exactly when steps do and is still the
rest of the time. It is one bitmap and no flipper — which also retires the
`setAutoStart` hazard from §20c entirely.

The poses are two hand-drawn dot grids — an open stride and a passing position — cycled as
open / passing / mirrored-open / passing. The first passing pose was drawn off-centre from
the torso column and read as a totem rather than a person; both poses now hang off the same
column.

### 21e. Found on the way: the 1×1 battery percentage was invisible

The percentage is drawn on top of the cell at 1×1, in `textPrimary` — over a fill that was
also `textPrimary`. White on white. The 1×1 slot now mutes the fill to a third, which keeps
both the level and the number readable at any charge.

### 21f. Verified on device

- Blue accent visible on the battery fill; clock at 35 % opacity next to a solid speed card.
- Speed totals spanning the full width; both directions at 1×1.
- Battery percentage legible inside the cell at 1×1.
- The pedometer at 42 % of goal, travelled trail dots in the accent.

---

## 22. Round three: the app screen, the icon, and what actually stays resident

### 22a. Speed totals, again

Splitting the totals off the Up column put them full-width underneath, which then read as
belonging to Down. There is no neutral place for a shared line between two columns, so
there are now two lines: each direction's since-boot total sits directly under its own rate.

### 22b. "The app is still running in background"

Measured before changing anything. With only a ringer widget pinned and live sync off:
`dumpsys activity services` reports **no service at all**, and the process sits at
`oom_adj 700`, state `LAST` — Android's cached "previous app", which holds no wakelock, runs
no code and is reclaimed on demand. Nothing was wrong with when the service starts.

What *was* wrong is what the service does once it is up for some other reason.
`syncStateObserver()` gated only on "is a ringer widget pinned", never on the live-sync
setting, so any time the service ran — for the speed widget, for a lit torch — it also
registered `RINGER_MODE_CHANGED`, `VOLUME_CHANGED_ACTION` and `ACTION_BATTERY_CHANGED`
listeners nobody had opted into. `ACTION_BATTERY_CHANGED` in particular fires on temperature
and voltage drift, so that was a steady stream of wake-ups for a widget that was never asked
to be live.

Live sync is now **per widget** rather than one global switch, with the old boolean migrated
across once. A ringer set to follow the volume keys no longer signs up battery and torch,
the observer registers only the halves actually wanted, and each widget's card states in
plain words whether it is one of the things keeping a service alive.

### 22c. App icon

It was a flat `layer-list` — no adaptive icon, so nothing to mask or animate with, and no
themed-icon layer at all. Replaced with a proper adaptive icon: background, foreground and
`monochrome`, drawn as the dot ring the widgets are built from with the head dot in the
Nothing red. Sized by rendering it under both the circle and squircle masks and picking from
three candidates — ring radius 21, dot 4.6, which sits inside the 36 dp the mask can reach
while still reading as a ring rather than a speckle at launcher size.

### 22d. The app screen

Rebuilt. Was: one column of panels — hero, theme, clock, step goal, screen-time budget,
status, live sync, permissions, pin list, battery note — each with a paragraph, dark-only
regardless of the system setting.

Now: three tabs, a card per widget with that widget's settings folded inside it, and
day/night support. The `app_*` colour set is deliberately separate from the widget palette
so the two can disagree — the screen follows the phone while a widget set to Dark stays dark.

`WidgetRenderer` gained `descriptionRes`, `settingsLayout` and `liveSyncTarget`, which keeps
the catalogue the single declaration: the screen builds itself from it and adding a widget
still touches no Activity code.

**Trap hit:** once the app had a light theme, the mono accent swatch became a white circle
on a white card and vanished. Swatches now carry a hairline outline at rest and swap it for
the selection ring when chosen.

Dead weight removed with the old screen: 21 strings, a layout, two colours and a drawable.
Lint is down to two deliberate findings (`commit()` for the step-rollover race, and a
plurals suggestion).

---

## 23. Tier 3, first slice

Three built, from §5b's Tier 3 plus the one Tier 1 item that never shipped.

### 23a. Timer (Tier 1 #6, finally)

`Chronometer` turns out to be the best-behaved remotable view in the set: it is a
`@RemoteView` and its `setBase`, `setCountDown`, `setFormat` and `setStarted` are all
`@RemotableViewMethod`s, so the launcher counts the digits down in its own process. A
running timer costs nothing — no service, no per-second push, no `updatePeriodMillis`. The
renderer runs four times per timer: start, extend, cancel, expire.

Only the expiry has to be exact, and that is one alarm. `AlarmManager.setAlarmClock` is the
right call — exact, Doze-exempt, surfaced by the system as a real alarm.

**Trap hit:** it is *not* permission-free, contrary to what the first version's comment
claimed. `setAlarmClock` counts as an exact alarm on API 31+, and the first tap on a preset
crashed the process with a `SecurityException` out of a BroadcastReceiver. The manifest now
declares `USE_EXACT_ALARM` (install-granted, and a countdown is exactly the feature it
exists for) with `SCHEDULE_EXACT_ALARM` capped at API 32 for the rest of the minSdk range,
and `schedule()` checks `canScheduleExactAlarms()` and falls back to a ten-second window
rather than throwing. A timer a few seconds late beats a timer that cannot be set.

The deadline is stored as wall-clock, not `elapsedRealtime`: the latter resets on reboot, so
a five-minute timer would come back from a restart with five minutes still to go. The
`Chronometer` base is derived at render time, and `SystemEventReceiver` re-arms the alarm
after a reboot or package replace.

Presets are 1 / 5 / 10 / 25 minutes; while running the same four slots become +1m, +5m,
+10m and Stop, so the card does not change height when a timer starts. Request codes differ
per action *and* per minute value — PendingIntents that match on everything but their extras
are the same PendingIntent, so a shared code would make every preset start whichever one was
built last.

### 23b. World clock (Tier 3 #17)

`TextClock.setTimeZone` is remotable, so each row formats itself on the minute in the
launcher. Up to three cities from a curated list of sixteen — not the ~600 ids
`ZoneId.getAvailableZoneIds()` returns, because a widget has room for a city and a picker
of six hundred entries is not a picker.

Zones are stored comma-joined rather than as a `StringSet`, because the order is what the
widget lists them in and a Set does not keep it. Picking a fourth city drops the oldest
rather than ignoring the tap — a picker that silently does nothing reads as broken.

**Trap hit:** the picker started as a vertical list, which made the card taller than the
screen and buried every widget below it. It is a horizontal chip row now, like the clock
faces.

### 23c. Level (Tier 3 #14)

`TYPE_GRAVITY` where the device has one — it is the accelerometer with the motion already
filtered out, so it is both steadier and cheaper than doing that here — falling back to
`TYPE_ACCELEROMETER`, which the compass may already be using, so the handler feeds both.

The bubble floats to the *high* side, against the tilt, because that is what a bubble in
fluid does; moving it with the tilt would be read backwards by anyone who has used a real
level. Full deflection at 12°, clamped so a phone stood on end still shows the bubble
against the rim.

Publishing is gated on the tenth of a degree actually drawn. A gravity sensor at
`SENSOR_DELAY_UI` delivers ~60 samples a second and the last decimal never sits still, so
pushing per sample would be sixty binder calls a second to redraw an identical bubble — the
same mistake the speed widget made before it compared what it draws rather than what it
measures.

**Trap hit:** the vial rendered as nothing at first. `layout_width="0dp"` with a weight
inside a *vertical* LinearLayout is a zero-width view — the weight only applies to height.

### 23d. Not built, and why

- **#13 Glyph progress strip** — worth doing now that the timer exists to bind it to.
- **#16 Breathing Break** — a `ViewFlipper` is honest here, unlike the walking figure: the
  animation *is* the content rather than a claim about live data.
- **#15 Barometer / altitude** — cheap given the sensor service, but niche.
- **#18 Quick Look** — a composite panel; low marginal value beside the cards it composes.
- **#19 Contacts quick-dial** — needs `READ_CONTACTS` and an in-app picker.
- **#20 Photos** — §5b already called it the least aligned with a monochrome set.

---

## 24. Tier 3, second slice

### 24a. One minute alarm, not several

`ClockTickScheduler` became `MinuteTicker`. There are now two things that must redraw on
the minute — a drawn clock face, and a progress strip bound to the timer — and one alarm
each would be two wake-ups a minute to do one piece of work. Same `RTC`-not-`RTC_WAKEUP`,
same `setWindow`, same reschedule-from-the-tick; it just asks two questions instead of one,
and a third caller is now free.

The tick also moved off `ClockWidgetProvider` and onto `WidgetActionReceiver`, which is
where a broadcast serving several providers belongs. The manifest `<action>` went with it —
an explicit intent to a non-exported receiver needs no filter.

### 24b. Progress strip (Tier 3 #13)

Twenty-eight dots, filled from the left, with the dot at the boundary drawn full size while
the rest of the unfilled run is smaller — which is what makes it readable without a number.
Discrete rather than a smooth bar on purpose: a widget is redrawn on events, not on a frame
clock, so a continuous-looking fill would claim a resolution the updates behind it do not
have.

Four sources. Battery, steps and screen time are each already pushed by something watching
them, so a strip bound to one redraws on the same events its own widget does — free. The
timer is the exception and the only reason `MinuteTicker` ever wakes for this widget;
starting or stopping a timer now repaints the strip and re-evaluates the tick in one place
(`TimerController.onTimerStateChanged`).

The timer source needed a denominator, so the timer's original length is recorded alongside
its deadline — "remaining" alone cannot say how far through a countdown you are. The strip
drains rather than fills for that source, because a countdown empties.

### 24c. Breathe (Tier 3 #16)

A ring of dots that swells and settles on a six-second cycle: eight frames in a
`ViewFlipper`, advanced inside the launcher, so the renderer runs when the widget is placed
or re-themed and never again.

This is the same mechanism the step counter lost in §21d, used for the opposite reason. There
the motion was pretending to be live data; here the motion *is* the content — a pacer that
only moved when something was pushed to it would not be a pacer. It is the one widget in the
set that animates continuously, and its description says so.

The radius follows a raised cosine rather than a straight line, because a breath eases at the
top and bottom and a linear pulse reads as mechanical. Dot size grows with the radius so the
ring gains presence as it expands rather than merely moving outward. Frames are capped at
220 px because all eight are held in the RemoteViews at once — about 1 MB crossing the
binder, against ~8 MB if they had been drawn at full card resolution.

### 24d. Verified on device

- Progress strip at 35 % battery, and bound to a running timer at 4:59 with a full strip.
- Exactly two alarms with a timer running and the strip bound to it: one shared minute tick,
  one exact expiry.
- The breathing ring photographed a second apart, small dots to large — it flips.
- No bitmap-memory warnings from the launcher.

### 24e. Still not built

`#15 Barometer / altitude`, `#18 Quick Look`, `#19 Contacts quick-dial`, `#20 Photos` —
reasons unchanged from §23d.

---

## 25. Cutting back to eight

Five widgets removed on review: **Compass**, **Level**, **Progress**, **Breathe** and
**World clock**. The reasoning, widget by widget:

- **Progress** was redundancy dressed as a feature. Three of its four sources restated what
  the Battery, Steps and Screen time widgets already showed; only the timer binding was new,
  and that was also the only source costing a minute tick.
- **Breathe** was a nice object with a narrow use, and the only widget in the set that
  animated continuously. Unused, that is pure cost.
- **Compass** and **Level** both held the foreground service alive whenever they were on a
  screen, for occasional-use readings.
- **World clock** simply was not wanted.

Everything they owned went with them: 14 Kotlin files, 22 layouts, 5 provider descriptors,
2 drawables, 41 strings, the `sensor.compass` feature declaration, and 202 lines of
`WidgetArtFactory`. Also gone are the state and plumbing only they used — compass and level
snapshots, world-zone and glyph-source preferences, the timer's stored total (a denominator
only the strip needed), `CompassMath`, `LevelMath`, and the rotation-matrix and
magnetometer fields in the sensor service.

`MinuteTicker` stays generalised even though only the drawn clock faces use it now. It was
built when a second caller needed the same minute, and two alarms doing one piece of work is
a mistake worth not making twice.

Lint is down to a single finding — the deliberate `commit()` behind the step-rollover race.
The `PluralsCandidate` warning went with the compass string that caused it.

The remaining Tier 3 items — barometer, Quick Look, contacts quick-dial, photos — are
**not planned**. The backlog is closed.

### The eight that remain

Ringer, Steps, Clock, Battery, Torch, Screen time, Timer, Network speed.

---

## 26. Screen time removed — seven widgets, backlog closed

Screen time went the same way as the five before it. With it went `ScreenTimeReader`, the
`PACKAGE_USAGE_STATS` special access (the app now declares no special-access permission at
all), the budget preference, 19 strings, 5 layouts, a drawable — and the **dot ring**, which
turned out to have exactly one caller. The motif the whole design language started from is
gone, because everything that used to draw a ring is now drawn as the thing it actually
measures: a battery cell, a walking figure on a trail.

`WidgetArtFactory` is down from 551 lines to roughly 250, and the manifest's permission list
is nine entries with nothing needing a settings-screen visit to grant.

### The seven

Ringer, Steps, Clock, Battery, Torch, Timer, Network speed.

### Closed

Tiers 1 and 2 are complete or deliberately cut. Tier 3 shipped three and then removed two of
them. Barometer, Quick Look, contacts quick-dial and photos are not planned. There is no
remaining backlog.
