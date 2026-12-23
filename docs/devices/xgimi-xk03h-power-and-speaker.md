# XGIMI XK03H - power menu, shortcut menu, speaker mode

Probed over network ADB on 2026-12-20. Method: package manifests, dex strings and bytecode of `com.xgimi.*` system apps, and a throwaway non-system test APK (`probe-src/Probe.java.txt`, uninstalled afterwards). Nothing was changed on the device except that the menus below were opened and closed with BACK.

## Verified on the unit, from a normal (non-system) app

| What | How | Result |
|---|---|---|
| Power menu | `startService` with action `com.xgimi.action.POWER_WINDOW`, component `com.xgimi.misckey/.component.MiscKeyService` | Opens a 4-item dialog: Hibernate, Power Off, Restart, Display Off. The user picks with the remote. |
| Shortcut Settings (side panel) | same service, action `com.xgimi.fast.menu` | Clear Apps, Keystone Correction, Image Mode, Sound Settings, 3D Video Setup, Sleep Timer, All Settings. |
| Read speaker mode | bind `xgimi.service.SOUNDERMODESERVICE` in `com.xgimi.soundermodeservice`, interface `com.xgimi.aidl.IGimiSound`, transaction 1 | Returned `0` (normal). Transaction 3 (lens cover) returned `open`. |

`MiscKeyService` is exported with no permission. The sound service binder checks no caller permission. Both need `<queries>` entries for package visibility (target SDK 30+).

## Known from code, not run

`IGimiSound` transactions: 1 `getCurrentSoundMode()`, 2 `setCurrentSoundMode(int)`, 3 `getCurrenLenStatus()`, 4 `setCommonCmd(String)`, 5 `strResum()`, 6 `goToSleep()` (a no-op in this service).
Mode values: 0 normal, 1 Wi-Fi music, 2 Bluetooth music, 3 both. `setCurrentSoundMode(0)` exits the mode; any other value enters it (OR-ed with `persist.vendor.xgimi.system.sms.enterflag`, now 16) if boot is complete, setup is done and the unit is not powered off; otherwise it brings the music player to front.
Entering the mode binds the XGIMI music player `com.xgimi.doubanfm` (`LunchMusicPlayer`).

## Findings

- **`com.xgimi.doubanfm` is disabled** (`pm disable-user`, the 2026-12-19 cleanup, rated "low risk"). It is the player behind speaker mode. Speaker mode probably does not work from the remote or the unit's own Music key while it is disabled. Not yet verified.
- The power menu has no Speaker item on this model. The H2 manual puts it there; here it is a hardware Music key plus the sound service.
- Bonded Bluetooth devices: XGIMI RC (HID), XGIMI GAMEPAD, JBL Flip 5, JBL TUNE760NC. Which Bluetooth role speaker mode uses (projector as speaker for a phone) is not verified.
- Which remote key opens the power menu was not captured. XGIMI's other manuals say a Power press; the user reports the remote can restart and sleep the unit.

## Remote keys (probed 2026-12-20, XGIMI RC over BLE)

Raw Linux codes from `getevent -l`, and what apps receive (KeyProbe, `probe-src/KeyProbe.java.txt`, foreground activity, `dispatchKeyEvent`).

| Button | Linux code | What happens |
|---|---|---|
| Power | `KEY_POWER` (HID 0x70066) | System: `com.xgimi.misckey` opens the power menu. Apps do not see it. |
| Menu | `KEY_UNKNOWN` (0xC0050) | Apps get `KEYCODE_MENU` (82), scan 240, device `Virtual`. |
| Input | `KEY_F7` or `KEY_F8` (0x70040/41) | System: `XgimiWindowManager: do action keycode 2102` goes to `misckey` (SHOW type 2102). Not delivered to apps. |
| Settings | `KEY_F8` or `KEY_F7` | System: `do action keycode 2101` shows the misckey main menu (sound, 3D, sleep timer, system settings). Not delivered to apps. |
| Voice | `KEY_SEARCH` (0xC0221) | System starts `android.speech.action.WEB_SEARCH` from uid 1000; nobody handles it. Apps do not see the key. |
| Home | `KEY_HOMEPAGE` (0xC0223) | System starts the HOME activity (Projectivy). |
| Volume +/- | `KEY_VOLUMEUP/DOWN` | Handled by the system; not seen by a foreground app. |
| Back, arrows, OK | `KEY_BACK`, `KEY_UP..`, `KEY_SELECT` | Normal key events. |
| Colour buttons | none | Nothing arrived; the remote probably has none. |

Which of F7/F8 is Input and which is Settings is inferred from the order pressed (F7 then F8 gave 2102 then 2101; 2101 opens the settings menu). Not confirmed.

## Display off while music plays (measured 2026-12-20, on the unit)

- "Экран выкл" from the XGIMI power menu is **not an Android display-off**. After it, `dumpsys power` still reports `mWakefulness=Awake`, `Display Power: state=ON`, `mScreenOnFully=true`. The vendor HAL (`GM_DISP_CTRL SetScreenOnOff`) turns the DLP light engine off (`m_curLedOn=0`, `Flag=0x4`). Android never sleeps.
- Audio keeps playing with the light engine off (user observed; Cast session stayed `state=3`).
- **Only the Power key wakes it.** Log: `keycode=2100` (`kPPowerPress`) -> `checkSceenOnOff` -> `powerPress turn on LED` -> `SetScreenOnOff OnOff=0->1`. With the light on, the same key opens the power menu instead. User confirmed no other key wakes it (Volume+ did nothing).
- Android-side signals do not reveal the state: no changed system property (`vendor.xgimi.screenmute`, `ledOn` stayed the same), `Display Power` stays ON. A launcher cannot read it; assume it only if it caused the off itself.
- `IGimiProjector.setLedOn(boolean)` / `isLedOn()` exist in `com.xgimi.api.jar` (binder `com.xgimi.aidl`), permission and reachability from a normal app **not tested**.
- Via the power-menu `POWER_WINDOW` action the menu items are reachable only by key navigation; the window exposed no accessibility nodes in one uiautomator dump (the menu did not appear in that run, so inconclusive).
- `persist.vendor.xgimi.burnin.time=7200` exists (2 h, purpose unverified).
- Not tested: third-party `DreamService` launch; album art/artist in the Cast MediaSession (dumpsys prints only the title; needs a notification listener).

## Launcher feasibility tests (2026-12-20, probe2; sources in `probe-src/probe2/`)

| Question | Result |
|---|---|
| `IGimiProjector.setLedOn` from a normal app | Reachable: bind `com.xgimi.xgimiservice` action `com.xgimi.xgimiservice.services.XgimiServices`, `IXgimiService` transaction 4 returns the projector binder, `IGimiProjector` tx 1 `isLedOn`, tx 2 `setLedOn`. No permission needed. **No visible effect**: `isLedOn` stays false, picture unchanged (user watched). Not the projection control. Do not use. |
| Third-party `DreamService` | **Works.** With `screensaver_components=<our service>` and `screensaver_enabled=1` it starts and renders (user saw it), by `service call dreams 1` and by idle timeout (`screen_off_timeout`, 300 s default; tested with 20 s). `mWakefulness=Dreaming`. Setting needs `WRITE_SECURE_SETTINGS`, grant once with `pm grant <pkg> android.permission.WRITE_SECURE_SETTINGS`. |
| Wake of a dream | Any remote key ends it. The dream receives the key (`dispatchKeyEvent` saw DPAD DOWN and UP) and the system then stops it, so the key is not forwarded to Home. |
| Dream while Cast/Spotify plays | **Does not start.** The Cast activity (`CastWebContentsActivity`) is foreground and keeps the screen on; with a 20 s timeout and 50 s idle, no dream. So the music-mode screen has to be our own activity or an explicit action, not the idle timeout. |
| Cast MediaSession metadata | Readable by a normal app that holds a notification-listener grant (`cmd notification allow_listener <pkg>/<listener>` works from adb; the user can also grant it in settings). Gives `TITLE`, `ARTIST`, `ALBUM`, `DURATION`, `ALBUM_ART` bitmap 640x640, `ART_URI` (i.scdn.co), `CAST_APP_NAME=Spotify`, playback state. Cover art, artist and album are available. |
| Reading the session must not use an Activity | Starting any activity takes focus from the Cast screen and closes it, which stopped the music. Use a service/receiver. |
| Power menu controls | `startService` with action `com.xgimi.action.POWER_WINDOW` on `com.xgimi.misckey/.component.MiscKeyService` works from a normal app. The window exposes accessibility nodes: ids `item_power_sleep_id` (Hibernate), `item_power_off_id` (Power Off), `item_power_restart_id` (Restart), `item_power_shut_screen_id` (Display Off), all clickable. |
| Display Off from outside | `input tap` on the Display Off item: first tap only focuses it, second tap fires `SetScreenOnOff OnOff=0`; projection goes off, **Cast music kept playing**; menu closed and focus returned to the Cast screen. An accessibility `ACTION_CLICK` should do it in one step (not tested: no accessibility service was enabled). Wake: Power key only. |

Settings restored after the tests: `screensaver_components=com.google.android.backdrop/.Backdrop`, `screensaver_enabled=0`, `screen_off_timeout=300000`; both probe apps uninstalled.

## Spotify receiver options (2026-12-20)

- **Spotlet failed because of Spotify, not authorisation.** Our log: zeroconf login accepted, metadata and volume sync arrived, then `audio_key: error audio key 0 1`, and the decoder got junk. The same failure is reported for librespot and go-librespot on every version and on OAuth and zeroconf alike: Spotify stopped issuing legacy AES audio keys to accounts that are not already on an eSDK v1 device (librespot #1649, go-librespot #279; Spotify's reply, 2026-11-19: "only accounts that have played on an eSDK v1 device within the last year can continue; new accounts can no longer be enabled"). Any librespot-based receiver (Spotlet, Rusty, spotifyd) will fail for this account. Not verified which of the user's account properties triggers it; the log signature matches exactly.
- **Cast discovery** needs the phone on the same network, like any zeroconf. Cast music is a web page in `CastWebContentsActivity`: launching any other activity (our launcher, a probe) closes it and stops the music. Confirmed on 2026-12-20. A Cast-based "now playing" mode cannot coexist with our own screens.
- **Spotify Soloist** (official headless client, Spotify for Developers) works for accounts librespot cannot serve. It has an **ARMv7/ARM32 Linux** build (`soloist_release_arm32.tar.gz`, the unit is `armv7l`), but it is a glibc Linux daemon; Android (bionic) needs a bundled glibc loader and a PulseAudio sink bridged to an `AudioTrack`; it needs a personal Soloist API key (Premium); builds expire after 90 days; Spotify forbids redistributing it. Heavy and untested here.
- **Official Spotify app for Android TV** (`com.spotify.tv.android`) is a Connect device and plays from a background media service, so app changes do not stop it, and its `MediaSession` can be read like Cast's. `com.android.vending` and `com.google.android.gms` are present on the unit; Spotify is not installed. Whether the Play Store offers it for this unit, and its memory footprint (~600 MB available now), is untested.
