# v0.10.0 utility tools specification

This specification records the clean-room Apache-2.0 design, persistence schema, safety invariants, and verification scope for Tools #31–#33 introduced in Kerf `v0.10.0`.

## Shared architectural rules

- Strictly isolated packages under `io.github.nrshafi.kerf.tools.counter`, `tools.light`, and `tools.autoclicker` with zero cross-tool imports.
- Shared primitives stay in `core/` (`ToolCategory.UTILITIES`, `VolumeKeyRegistry`, `LightPreferences` in DataStore, optional Shizuku input injection methods on `ICacheCleanerService.aidl`).
- Zero `INTERNET`, `ACCESS_NETWORK_STATE`, `CAMERA`, `WRITE_SETTINGS`, `FOREGROUND_SERVICE`, or `SYSTEM_ALERT_WINDOW` permissions.
- Zero third-party UI/widget/icon libraries; custom 24 dp vector drawables and native `AppWidgetProvider` + `RemoteViews` keep the signed R8 `arm64-v8a` `dogfood` APK lean (~3.2–3.6 MB).

## Tool #31 — Counter (`tools/counter`)

- **Persistence**: Atomic `@Serializable` JSON in `filesDir/counters_v1.json` (`CounterItem`, `CounterEvent`, session Undo/Redo stacks, reset-undo recovery).
- **Models**:
  - `CounterItem`: `id`, `name`, `value`, `defaultValue`, `step`, `quickSteps`, `minValue`, `maxValue`, `goalValue`, `milestoneEvery`, `tag`, `colorTokenIndex`, `locked`, `autoReset` (`NONE`, `DAILY`, `WEEKLY`, `MONTHLY`), `lastResetEpochMillis`, `createdEpochMillis`, `sortOrder`.
  - `CounterEvent`: `timestampMillis`, `delta`, `resultingValue`, `type` (`INCREMENT`, `DECREMENT`, `SET`, `RESET`, `AUTO_RESET`), capped at 1,000 events per counter.
- **Lazy auto-reset**: On open/load, checks local midnight / Monday / 1st-of-month boundary crossings since `lastResetEpochMillis`; archives prior value as `AUTO_RESET` and resets to `defaultValue` with zero background alarms.
- **Analytics & I/O**: Computes Today, Yesterday, Last 7 days, Last 30 days, All-time max/min, daily streak, and 7d/30d Canvas bar arrays. SAF lossless JSON backup/restore (merge or replace), standard CSV export (`name,value,step,goal,tag`), and permissive RFC 4180 / `gentlecat/counter` CSV import (`name,value`).
- **UI & Widget**: Board mode (tag filter chips, summary bar, 1-col list / 2-col grid, reorder) and Focus mode (`CircularWavyProgressIndicator`, immersive tap, swipe gestures, quick steps, lock, `FLAG_KEEP_SCREEN_ON`, haptics, lifecycle-scoped Volume Up/Down via `VolumeKeyRegistry`). Native `CounterAppWidgetProvider` + `CounterWidgetConfigActivity` with `goAsync()` off-main updates, `xml-v31` preview metadata, and day/night semantic colors.
- **Unit tests**: `CounterEngineTest`, `CounterAnalyticsAndIoTest` (step/bounds clamping, lock guard, milestone/goal detection, fixed-clock lazy resets, Undo/Redo, analytics aggregation, JSON/CSV round-trips).

## Tool #32 — Torch & Light (`tools/light`)

- **Hardware & Permissions**: Declares `<uses-feature android:name="android.hardware.camera.flash" android:required="false" />` and `VIBRATE`. Zero `CAMERA` or `WRITE_SETTINGS`.
- **Torch control**: `TorchController` finds the rear flash camera ID (`FLASH_INFO_AVAILABLE` + `LENS_FACING_BACK`), uses API 33+ `turnOnTorchWithStrengthLevel` when `maxLevel > 1` with API 29–32 / fixed-strength `setTorchMode` fallback, and syncs live state via `CameraManager.TorchCallback` (handling "Flash busy by camera" gracefully).
- **Signal & Ambient engine**:
  - Strobe: `10–600 BPM` and `0.5–20 Hz`, `10–90%` duty cycle, mandatory one-tap per-session photosensitive warning above `3 Hz`.
  - Morse & SOS: ITU timing (`dot=1u`, `dash=3u`, intra-symbol `1u`, letter `3u`, word `7u`), `5–25 WPM`, optional loop, live active-symbol timeline highlighting, routable to Back LED, Screen, and Haptics.
  - Ambient: Soft Beacon pulse and deterministic Warm Candle Flicker.
- **Safety & Defaults**: `AutoOffTimerEngine` presets (`Off`, `1/5/10/15/30 min`, custom) and `BatteryGuardPolicy` cutoff (`5%`/`10%`). Defaults persisted in DataStore (`LightPreferences`).
- **UI & Tiles**: Back LED, Screen Light (`1800K–9000K` Planckian Kelvin-to-sRGB math, presets, HSV picker, favorites, full-screen immersive overlay restoring `screenBrightness` on exit, vertical/horizontal drag, volume keys, lock, double-tap/Back exit), Signal, and Dual modes. Two QS tiles: `KerfTorchTileService` (`"Kerf Torch"`) and `KerfScreenLightTileService` (`"Screen Light"`).
- **Unit tests**: `KelvinColorMathTest`, `SignalPatternEngineTest`, `AutoOffAndBatteryGuardTest`.

## Tool #33 — Auto Clicker (`tools/autoclicker`)

- **Scoped Accessibility invariant amendment**: `KerfAutoClickerService` is the sole `BIND_ACCESSIBILITY_SERVICE` component in Kerf, configured via `res/xml/kerf_autoclicker_service.xml` with `android:canPerformGestures="true"`, `android:canRetrieveWindowContent="false"`, `android:accessibilityEventTypes=""`, `android:accessibilityFlags="flagRequestFilterKeyEvents"`, and `android:canRequestFilterKeyEvents="true"`. Zero screen reading, zero event snooping, zero `SYSTEM_ALERT_WINDOW`. Cache & leftovers still never uses Accessibility.
- **Optional Shizuku backend**: Extends `ICacheCleanerService.aidl` (`injectInputTap`, `injectInputSwipe`, `injectInputKeyEvent`) and `CacheCleanerUserService` with validated keycodes `{3, 4, 187}` and 5-second command timeout for optional shell gesture injection. Floating overlay always uses `TYPE_ACCESSIBILITY_OVERLAY`.
- **Persistence & Domain**: Atomic `@Serializable` JSON in `filesDir/autoclicker_profiles_v1.json` (SAF JSON import/export). Polymorphic `ClickAction` (`Tap`, `Hold`, `Swipe`, `MultiTap`, `GlobalAction` with `@SerialName("navAction")`, `DelayOnly`) and `StopCondition` (`Infinite`, `Cycles`, `Duration`). Normalized display coordinates (`0f..1f`) with orientation-mismatch pause guard.
- **Safety & Execution**:
  - PRNG-injectable `Humanizer` (delay jitter `0–40%`, circular scatter `0–30 px` clamped inside `[4, dim-4]`, duration variance `0–40 ms`).
  - Cooperative non-overlapping `ClickScheduler` awaiting `GestureResultCallback.onCompleted`/`onCancelled` with timeout before scheduling `delayAfterMs` (safe minimum clamp `25 ms` Accessibility / `15 ms` Shizuku).
  - Running state switches every reticle window to `FLAG_NOT_TOUCHABLE or FLAG_NOT_FOCUSABLE` with dimmed alpha so gestures pass cleanly through to the target app.
  - Runtime `ACTION_SCREEN_OFF` receiver stops clicking immediately on screen lock; `onKeyEvent` provides Volume Down emergency stop only while running.
- **UI & Entry points**: Native-View `ControlPillView` (edge-dockable, collapsible, safe inset clamping via `WindowInsets`), `TargetReticleView`, `SwipePathOverlayView`, Android 13–16 Restricted Settings onboarding card, full `ProfileEditorScreen` with `ClickMode` switcher and `EditStepDialog`, `KerfAutoClickerTileService`, and dynamic shortcut support.
- **Unit tests**: `HumanizerAndMapperTest`, `ClickSchedulerTest` (bounds clamping, jitter, cycle/duration limits, repeats, disabled-step skipping, pause/resume/cancel, portrait/landscape mapping, JSON round-trip of all action types).
