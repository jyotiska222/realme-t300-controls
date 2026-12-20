# Responsiveness / widget / UI pass

## Widgets (Glance)
- `SizeMode.Exact` + `WidgetMetrics`: every size derives from the real launcher size (`LocalSize`); nothing is tied to one phone's grid.
- Per-widget layout tiers (4x2 dashboard: full vs compact by height; 4x1 bar adds parts by priority as width allows; 2x2 collapses battery cards; 2x1 drops icon/text when narrow).
- Text picks the longest variant that fits (long label -> short label -> icon only). No more clipped "Noise cancellation" etc.
- System font scale growth capped at 1.15x inside widgets.
- Widgets observe a de-duplicated `WidgetUiState` (not the whole app state); updater skips widget types with no placed instance and skips identical states.
- Instant optimistic feedback + "busy" tint on the sync button while a command runs.
- New: charging bolt, softer active-toggle colours, scaled corner radii, `appWidgetBackground()`.
- 200px widget icon instead of the 572x600 bitmap; themed loading placeholder.

## App
- `LayoutSpec` (from BoxWithConstraints): max content width, two-pane layout on tablets/landscape/unfolded foldables, hero + noise buttons scale with space.
- Safe-drawing insets (notches, landscape), scrollable dialogs/sheets, wrapping connection banner.
- New fallback palette, shapes, typography; battery pill cards with progress; selected-ring noise buttons; bordered cards.
- Hero WebP decoded off the main thread; refresh spinner only exists while refreshing; EQ labels align with curve points.
- Activity no longer recreated on rotate/fold/font change.

## Data
- SharedPreferences writes debounced (250 ms) + `flushPersist()`; refresh taps no longer queue.

NOTE: not compiled in the authoring environment (no Android SDK) - please run a Gradle build first.
