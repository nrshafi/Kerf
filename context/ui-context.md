# UI and interface context

Status: Active

## Visual direction and theme

Kerf uses Material 3 Expressive (`androidx.compose.material3` `1.5.0` via Compose BOM `2026.12.00`) paired with a crisp, utilitarian aesthetic suited to a precision file and media toolkit.

- Supported modes. System follow (default), Light, Dark, and an optional OLED pure-black toggle that overrides dark background/surface containers to true `#000000` with subtle high-contrast tonal card borders (`#1A1A1E` / `#26262B`).
- Dynamic Color. Enabled by default on Android 12+ (`dynamicDarkColorScheme` / `dynamicLightColorScheme`), with a clean geometric slate-and-teal fallback seed palette for Android 10 to 11 or when Dynamic Color is toggled off.
- Visual guardrails. No purple/neon gradients, no glassmorphism blur, no decorative emojis in headings or labels, and no cluttered multi-layer dashboards.

## Design tokens

All screens consume `MaterialTheme.colorScheme`, `MaterialTheme.typography`, `MaterialTheme.shapes`, and `MaterialTheme.motionScheme` (wrapped in `MaterialExpressiveTheme`). Custom semantic extensions live in `KerfColors` (`CompositionLocalProvider`) for storage treemap categories and byte-delta badges.

| Role | Token name | Light value (fallback) | Dark value (fallback) | OLED dark override |
| --- | --- | --- | --- | --- |
| Background | `colorScheme.background` | `#F7F8FA` | `#101316` | `#000000` |
| Surface | `colorScheme.surface` | `#F7F8FA` | `#101316` | `#000000` |
| Surface container | `colorScheme.surfaceContainer` | `#ECEFF3` | `#1A1F24` | `#0A0C0E` |
| Surface container high | `colorScheme.surfaceContainerHigh` | `#E3E7ED` | `#232930` | `#121519` |
| Primary accent | `colorScheme.primary` | `#006874` | `#4FD8EB` | `#4FD8EB` |
| Primary container | `colorScheme.primaryContainer` | `#97F0FF` | `#004F58` | `#003B42` |
| Secondary accent | `colorScheme.secondary` | `#4A6267` | `#B1CBD0` | `#B1CBD0` |
| Tertiary accent | `colorScheme.tertiary` | `#525E7D` | `#BAC6EA` | `#BAC6EA` |
| Primary text | `colorScheme.onSurface` | `#171C1F` | `#E1E6EA` | `#F2F5F8` |
| Muted text | `colorScheme.onSurfaceVariant` | `#40484C` | `#BFC8CC` | `#9DA7AC` |
| Border / outline | `colorScheme.outlineVariant` | `#C0C8CC` | `#40484C` | `#242A2F` |
| Error | `colorScheme.error` | `#BA1A1A` | `#FFB4AB` | `#FFB4AB` |
| Savings / success | `KerfColors.savings` | `#146C2E` | `#7DDA8B` | `#7DDA8B` |

Treemap category palette (harmonized tonal swatches in `KerfColors`, distinct in both light and dark modes):
- Directories: `primaryContainer` / `primary`
- Video: `tertiaryContainer` / `tertiary`
- Images: `secondaryContainer` / `secondary`
- Audio: muted amber (`#D9822B` dark / `#8A4F08` light)
- Archives and APKs: muted coral (`#D65D5D` dark / `#9B2C2C` light)
- Documents and Other: `surfaceContainerHighest` / `outline`

## Typography and scale

| Role | Font or system family | Token or style |
| --- | --- | --- |
| Primary UI text | Android system sans-serif (`FontFamily.Default`) with M3 Expressive emphasized weights for display/headline | `MaterialTheme.typography` (`headlineMedium`, `titleMedium`, `bodyMedium`, `labelLarge`) |
| Numeric metrics, paths, sizes | `FontFamily.Monospace` + `fontFeatureSettings = "tnum"` (tabular numerals) | `KerfTypography.monoMetric`, `KerfTypography.monoPath` |

Use sentence case on all top app bars, card titles, buttons, tabs, and dialog headers.

## Spacing, radius, and motion

- Spacing scale. Strict 4 dp base grid (`4.dp`, `8.dp`, `12.dp`, `16.dp`, `24.dp`). Screen horizontal padding is `16.dp`; card internal padding is `16.dp`; vertical section gap is `12.dp` to `16.dp`.
- Corner radius. Follow Material 3 Expressive shape scale: `12.dp` for chips and small action buttons, `20.dp` for tool hub cards and metric containers, `28.dp` for modal bottom sheets and dialogs, `6.dp` with `2.dp` gap for dense treemap tiles.
- Motion. Use `MotionScheme.expressive()` inside `MaterialExpressiveTheme` for spring-based Hub card press/reorder transitions, modal sheets, and Navigation 3 screen transitions. Keep progress bars and treemap redraws crisp without distracting bounce. Respect system animator duration scale automatically via Compose animation specs.

## Component system and icons

- Component primitives. Official Compose Material 3 `1.5.0` (`Scaffold`, `LargeTopAppBar`, `TopAppBar`, `ElevatedCard` / `OutlinedCard`, `ModalBottomSheet`, `ButtonGroup` / `SegmentedButton`, `LinearWavyProgressIndicator` or `LinearProgressIndicator`, `LoadingIndicator`, `FloatingToolbar` where appropriate). Wrap experimental M3 Expressive APIs cleanly with `@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)`.
- Icons. Do NOT import `androidx.compose.material:material-icons-extended` (bloats APK by 10+ MB). Add only the 25 needed Material Symbols rounded/outlined vector drawables as XML files in `app/src/main/res/drawable/ic_*.xml` (24 dp viewport, `tint = LocalContentColor.current`).

## Layout patterns

- Edge-to-edge everywhere. Call `enableEdgeToEdge()` in `MainActivity` and respect `WindowInsets` (`Scaffold` `contentPadding`, `navigationBarsPadding()`, `imePadding()`).
- Hub screen. `LargeTopAppBar` ("Kerf") with two trailing actions: Edit Hub toggle (reorder/hide/pin-start mode) and Settings icon. Below the bar sits a compact storage summary pill (free/used GB from `StatFs`) and a 2-column adaptive grid (or 1-column list in Edit mode for up/down reordering, hide switch, and start-tool star pin) of expressive `KerfTool` cards.
- Tool screens. Standard `TopAppBar` with back arrow, tool title, and at most 1 to 2 contextual actions (such as Rescan, Undo History, Info). Primary action sits at a thumb-friendly bottom bar or floating action button.
- Permission and Shizuku banners. Inline tonal card at the top of the tool screen explaining why the permission is needed and providing a single CTA button ("Grant access" / "Authorize Shizuku").
- Empty, loading, and error states. Every async screen has explicit states: expressive loading indicator with live scanned item/file count, clean empty state explaining why nothing matched, and actionable error card with Retry.

## Accessibility and interaction

- Touch targets. Minimum `48.dp x 48.dp` for all interactive controls, icon buttons, reorder arrows, and list rows.
- Contrast. Maintain WCAG AA (>= 4.5:1 for normal text, >= 3:1 for large text and treemap labels) across Light, Dark, and OLED modes. Hide text inside treemap rectangles smaller than `64.dp x 34.dp` so labels never clip or overlap.
- Content descriptions. Provide clear `contentDescription` strings on all icon buttons and treemap breadcrumb controls.
- Responsive bounds. Support portrait phones (`360 dp+` width) cleanly with zero horizontal overflow; support landscape and foldable widths via `LazyVerticalGrid(columns = GridCells.Adaptive(minSize = 160.dp))`.

## CLI or TUI output conventions (optional)

Status: N/A (Android GUI application only).
