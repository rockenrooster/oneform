# R5: AppWidget host details

Date: 2026-12-11. Depth: standard (platform API reference as implemented, checked on the API 35 emulator with the
image's Clock provider and the debug providers). Launcher3 sources were not reachable through gitiles this session;
the decisions below follow the platform documentation and the observed behaviour.

| Question | Answer used in OneForm |
|---|---|
| Binding | `bindAppWidgetIdIfAllowed(id, profile, provider, options)` returns true only after the user ticked "Always allow" in the system dialog; otherwise `ACTION_APPWIDGET_BIND` (extras: id, provider, provider profile) for a result. Observed: the dialog once, then silent binds. |
| Configure | `AppWidgetHost.startAppWidgetConfigureActivityForResult(activity, id, 0, requestCode, options)`. Skipped when `WIDGET_FEATURE_CONFIGURATION_OPTIONAL` (API 31+). On API 34+ the options carry `setPendingIntentBackgroundActivityStartMode(MODE_BACKGROUND_ACTIVITY_START_ALLOWED)` because the activity is started through a PendingIntent we send. Clock's "Choose clock style" configure ran and completed. |
| Reconfigure | Offered when `configure != null` and `WIDGET_FEATURE_RECONFIGURABLE` is set. |
| Cancel | Any cancel or failure deletes the allocated id at once (`dumpsys appwidget` showed no leaked id after a cancelled configure). Ids no item references are also freed once per load. |
| Sizes | Default span: `targetCellWidth/Height` (31+), else `ceil((min + 2 x 8 dp padding) / cell)`; resize limits from `minResize*`/`maxResize*` (31+) in half cells. `updateAppWidgetSize(Bundle, List<SizeF>)` (31+) or the four-int form: **pass the whole area**: the platform subtracts the host view's padding itself (passing the padded size gave providers 16 dp too little; found in phase 05). |
| Locked user | The widget service has nothing before the unlock (R3): the host is created after `UnlockGate` opens. |
| Listening | `startListening` delivers every pending update over IPC; started after the first frame on a cold start, at `onStart` otherwise, stopped at `onStop`. |
| Inflation | `AppWidgetHostView.setExecutor` (API 29) inflates RemoteViews on a background thread. |
| Pin requests | `PinItemRequest.getAppWidgetProviderInfo`, allocate + `bindAppWidgetIdIfAllowed`, `accept(Bundle{EXTRA_APPWIDGET_ID})`. Observed: placed on the page after the home page, callback delivered. |
| Generated previews (API 35) | Not used yet: previews are `loadPreviewImage`, else the provider icon; `previewLayout` inflation is left for the polish phase. |
