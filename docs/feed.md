# Google feed (Discover)

Read this before changing anything under
`lawnchair/src/com/google/android/libraries/launcherclient/`,
`lawnchair/src/app/lawnchair/FeedBridge.kt` or `lawnchair/src/app/lawnchair/nexuslauncher/`.
The feed has broken three times (16.0.3, 16.0.5, 16.0.7). Each fix below guards against one of
those failures, so do not remove any of them without a replacement.

## How the connection works

- The Google app only hands its feed overlay to debuggable or system launchers, so release
  builds bind **Fugueti Feed** (`app.fugueti.feed`, repo `fugueti/feed`). Fugueti Feed binds the
  Google app as itself and gives Fugueti a binder that forwards every call
  (`FeedBridgeService`, `ForwardingBinder`).
- `LauncherClientService` is one app-wide connection (`BIND_WAIVE_PRIORITY`). It carries the
  `ILauncherOverlay` that `LauncherClient` uses (`mOverlay`).
- `LauncherClient.mBaseService` is a second connection per launcher activity
  (`BIND_IMPORTANT`). Its only job is to keep the Google app important while the home screen is
  started: it is bound in `onStart()` and unbound in `onStop()`.
- The Google app keeps **one feed window per client app**. Through the bridge every Fugueti
  build (release, Play, nightly) is the same client, `app.fugueti.feed`, so the last build that
  attached its window owns the feed.

## Fixes that must stay

| Version | Failure | Guard |
|---|---|---|
| 16.0.3 | After another Fugueti build was used, the feed opened in that build's hidden window and swipes did nothing | `onStart()` attaches the window again (`exchangeConfig()`) |
| 16.0.3 | A detached window dropped `mOverlay` while the service stayed connected, so the feed stayed dead | `restoreOverlayIfLost()` in `onStart()` and `onAttachedToWindow()` |
| 16.0.5 | Bridge callbacks arrived on a binder thread and cleared `mOverlay` in the middle of `exchangeConfig()` (crash) | `LauncherClientBridge` posts its callbacks to the main thread; `exchangeConfig()` reads `mOverlay` once |
| 16.0.7 | The Google app dropped our window after a launcher it does not accept bound it, without telling us | the attach in `onStart()` waits for `overlayStatusChanged()`; after 2 s without one, `reconnect()` |
| Unreleased | Binding and unbinding the feed on every `onStart()`/`onStop()` ran binder calls on the main thread during the return-home transition (up to ~45 ms) | `BaseClientService` binds and unbinds on its own thread, in order |

## Rules

- Do no binder work on the main thread in `onStart()`, `onResume()` or `onStop()`, except
  oneway `ILauncherOverlay` calls. The return-home transition runs at the same time. To check,
  look at `Launcher.onStart` in a Perfetto trace: it should have no `binder transaction` children
  except oneway ones.
- Connection state (`BaseClientService.mConnected`) is only changed on the connection thread,
  and overlay state (`mOverlay`, `mServiceState`) only on the main thread.
- Log feed connection changes under the `FuguetiFeed` tag.

## Test matrix (on the device, with the feed on and Fugueti Feed installed)

1. Swipe right on the home screen: the feed opens. Go to an app and come back 10 times, then
   swipe again.
2. Open another Fugueti build (for example the GitHub build) as home, open its feed, switch back
   to this build: the feed opens here (16.0.3).
3. Open Lawnchair from Google Play (or another launcher the Google app does not accept), come
   back: within about 2 s `FuguetiFeed` logs "did not answer the window attach: reconnecting" or
   the feed just works (16.0.7).
4. Force-stop the Google app, come back home: the feed reconnects.
5. Turn the feed off and on in the settings; uninstall and reinstall Fugueti Feed.
6. `adb logcat -b crash` stays empty throughout.

On the emulator, open the feed with step-by-step touch events, not `adb shell input swipe`: the
injected swipe opens the feed only about one time in four even on an idle home screen, which looks
like a regression. This works every time:

```sh
adb shell input motionevent DOWN 300 1200
for x in 400 500 600 700 800 900 1000 1100 1200; do adb shell input motionevent MOVE $x 1210; done
adb shell input motionevent UP 1200 1210
```

Check that it opened with `uiautomator dump` (nodes from `com.google.android.googlequicksearchbox`);
the feed window does not take the focus. Right after a back gesture home the feed needs about
1 s to reconnect (the same with and without the off-main-thread binding); swipes during that second can miss. Keep
only one Fugueti build running while testing: two launchers bound to Fugueti Feed at once skew
the results.

## Google app 17.84 and later: the feed is refused

Since Google app 17.84 (December 2026) the Google app only serves its feed to system apps, and to
debuggable apps only on userdebug/eng builds of Android. On regular phones it answers Fugueti
Feed's bind with a null binding and logs `Only system apps (or debuggable apps on userdebug/eng
builds) are allowed`. Fugueti Feed 0.0.3+ records this (`onNullBinding`) and exposes it at
`content://app.fugueti.feed.status`; `FuguetiFeedStatus` reads it and the settings show "Feed
blocked by Google", which opens https://fugueti.app/feed/#google-blocked.

To test it on an emulator, use a `google_apis_playstore` image (a *user* build). The `google_apis`
images are userdebug, so the Google app still serves Fugueti Feed there and never refuses. Install
Google app 17.84+ over the preinstalled one (for example the APKs pulled from a phone with
`adb pull`; on the playstore image they install as an update).
