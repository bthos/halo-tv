# XGIMI XK03H (`aiolia`) - device profile

Read-only probe over network ADB (`<tv-ip>:5555`), 2026-12-18. Nothing on the device was changed.
No Home-takeover behaviour was tested beyond reading state; cold-start time was not measured (see Gaps).

## Identity

| Property | Value |
|---|---|
| `ro.product.manufacturer` / `brand` | XGIMI |
| `ro.product.model` | XK03H |
| `ro.product.name` / `device` | `aiolia` / `xgimigalileo` |
| Android | 11 (SDK 30), security patch 2026-05-01 |
| Build | `XGIMI/aiolia/xgimigalileo:11/RT/3.24.327:user/release-keys` |
| SoC / platform | `m7632` (MediaTek) |
| ABI | `armeabi-v7a,armeabi` (32-bit only) |
| RAM | 1.74 GB total, ~0.56 GB available with the apps below installed |
| Display | 1920x1080, 320 dpi |
| Firmware flavour | International Android TV (Google `tvlauncher`), not GMUI. `persist.sys.misckey.version` is empty. |
| ADB | `ro.adb.secure=1`; port 5555 open; on-screen key approval required |

## Home resolution (current state)

`HOME` activities, by priority:

| Priority | Activity |
|---|---|
| 2 | `com.google.android.tvlauncher/.MainActivity` (stock, v7.8.9) |
| 0 | `com.spocky.projengmenu/.ui.home.MainActivity` (Projectivy 4.73, versionCode 98) |
| -1000 | `com.android.tv.settings/.system.FallbackHome` |

- The stock Google launcher wins the plain intent resolve. There is no `com.xgimi.home` on this firmware.
- Projectivy still takes the Home key. `enabled_accessibility_services` is
  `com.spocky.projengmenu/com.spocky.projengmenu.services.ProjectivyAccessibilityService`.
  It is bound, with event types `TYPE_VIEW_FOCUSED` and `TYPE_WINDOW_STATE_CHANGED`.
- After `input keyevent KEYCODE_HOME`, the resumed activity is `com.spocky.projengmenu/.ui.home.MainActivity`.
- So on this unit, Home takeover = accessibility service redirect. It is not the default-Home role, and nothing is disabled.
- `cmd role get-role-holders` does not exist on this build (`Unknown command`).

## XGIMI services present

`com.xgimi.xrmservice` (v11), `com.xgimi.upgrade`, `com.xgimi.xhplayer`, `com.xgimi.tvinput`, `com.xgimi.misckey`,
`com.xgimi.windowsystem`, `com.xgimi.xgimiservice`, `com.xgimi.simpservice`, `com.xgimi.autokst`, `com.xgimi.tof`,
`com.xgimi.filemanager`, `com.xgimi.atmosphere`.

## Launcher-relevant intents

| Need | Finding |
|---|---|
| HDMI/source player | `com.xgimi.action.hdmiPlayer` resolves to `com.xgimi.xhplayer/.InputActivity` (exactly 1 handler) |
| TV inputs | `com.xgimi.tvinput` is a `TvInputService` only; no Activity |
| Settings | `com.android.tv.settings/.MainSettings` is a normal LEANBACK Activity (priority 3). It is not a service window like on the Z9X notes. |
| File manager | `com.xgimi.filemanager/.NewFileManagerActivity` (LEANBACK) |
| Cast | `com.nbcast.wirelessscreen/.MainActivity` (third party, LEANBACK) |
| Projector atmosphere | `com.xgimi.atmosphere/.view.SplashActivity` (LEANBACK) |

LEANBACK_LAUNCHER entries: 33, and 33 LAUNCHER entries.
Projectivy's own `SourceHDMI1Activity` and `SourcePopupActivity` are LEANBACK entries.
It uses the same HDMI route that `xhplayer` offers, so that route needs checking against the device.

## Installed state worth knowing

- Disabled: `com.android.camera2`, `com.google.android.videos`, `com.google.android.play.games`.
- Third-party count: 22, including Plex, Kodi, MX Player, Spotify, Steam Link, LocalSend, Lampa, TorrServe.
- Projectivy plugins: `cinemaglow` and `overflight` wallpaper provider.
- Projectivy data lives under `/data/user/0/com.spocky.projengmenu`; not readable without root.

## Gaps (not measured or not verified)

- **Cold-start time.** `am start -W` against Projectivy returned `UNKNOWN`/`HOT` with `TotalTime: 0`,
  because the Home key had already brought it forward. The stock `tvlauncher` hot start measured
  `TotalTime` 1535 ms on run 1; run 2 gave only `WaitTime` 284 ms. A force-stop of Projectivy was avoided on purpose: it can
  drop the accessibility service until re-toggled. The 2026-12-19 spike (`docs/benchmarks/2026-12-19-xk03h.md`) repeated it
  20 times per launcher: stock `tvlauncher` always returns `UNKNOWN (0)` with `TotalTime: 0` and `WaitTime` 1200 to 1308 ms
  (Projectivy takes the task back), Projectivy always `HOT` with `TotalTime: 0`. **No cold number exists for either launcher**;
  `am start -W` cannot produce one on this unit.
- **Boot persistence.** Not tested whether the accessibility service survives a reboot on this firmware.
- **Whether `xrmservice` re-asserts the stock home.** Not observed; Projectivy has held Home since install on 2026-11-08.
- **Whether the HDMI route is the right one.** `xhplayer/.InputActivity` was resolved, not launched.

## Cleanup audit (read-only, 2026-12-19)

Nothing was disabled or removed. Sources: `pm list packages`, `dumpsys meminfo`, `dumpsys package`, LEANBACK query.
Memory at audit time: 1.74 GB total, 252 MB free (incl. cached), 300 MB in zram swap. The unit is under real memory pressure.

### Biggest resident processes (PSS)

| Process | PSS | Note |
|---|---|---|
| `ru.twicker.lampa` | 257 MB | third-party WebView app; its WebView sandbox adds ~121 MB |
| `com.spotify.tv.android` | 106 MB | kept alive in the background |
| `com.spocky.projengmenu` | 87 MB | Projectivy |
| `com.google.android.tts` | 74 MB | Google text-to-speech |
| `com.android.vending` | 73 MB | Play Store |
| `com.google.android.katniss:interactor` | 36 MB | Google voice assistant |
| `com.google.android.tvrecommendations` | 26 MB | Google TV recommendations / Watch Next; unused while Projectivy is Home |
| `com.google.android.apps.mediashell` | 16 MB | Chromecast built-in |

### Candidates (none applied)

| Package | What it is | Evidence | Risk if disabled for user 0 |
|---|---|---|---|
| `fusion.android.tv.demo` | demo app, not launchable | system app, no launcher entry | low |
| `com.xgimi.doubanfm` | Douban FM (Chinese music), shows in the app list | LEANBACK entry | low |
| `com.xgimi.bugreportsender` | bug-report sender | no launcher entry, no boot receiver | low |
| `com.google.android.tvrecommendations` | Google TV home recommendations | 26 MB, 3 boot receivers, running | medium: the stock `tvlauncher` fallback depends on it |
| `com.google.android.katniss` | Google Assistant / voice button | 13 boot receivers, 36 MB running | medium: breaks the voice key |
| `com.google.android.backdrop` | Google ambient-mode screensaver | 2 boot receivers | low if `com.xgimi.atmosphere` or Projectivy screensaver is used |
| `com.google.android.feedback`, `partnersetup`, `onetimeinitializer` | Google feedback / partner provisioning | boot receivers, not running | low |
| `com.google.android.youtube.tvmusic` | YouTube Music | LEANBACK entry | low (unused clutter) |
| `com.google.android.tts` | text-to-speech | 74 MB running | medium: needed by TalkBack and Assistant |

Leave alone: `com.xgimi.minitvfactory` and `com.xgimi.burnin` (factory/aging tests), `com.xgimi.xrmservice`, `com.xgimi.upgrade` (OTA), `com.xgimi.tvinput`, `com.xgimi.xhplayer`, `com.xgimi.autokst`, `com.xgimi.misckey`, `com.xgimi.windowsystem`, `com.google.android.tvlauncher` (stock Home fallback), setup wizard `com.google.android.tungsten.setupwraith`.

### Third-party apps worth a look (the user's call)

| Package | Why |
|---|---|
| `tv.pluto.android` | Pluto TV, ad-funded free TV [INFERENCE from the product] |
| `com.mxtech.videoplayer.ad` | the ad-supported build of MX Player [INFERENCE from the `.ad` suffix] |
| `mobi.zona` | free streaming app, typically ad-heavy [INFERENCE] |
| `com.hyperkani.bomberfriends` | game with no installer recorded (sideloaded), unknown origin |
| `ru.twicker.lampa` | 257 MB resident, the single biggest memory user |
| `com.spotify.tv.android` | 106 MB resident while idle |
| `com.amazon.amazonvideo.livingroom` | Prime Video, preinstalled system app |
| `com.ted.android.tv`, `com.rtve.androidtv`, `com.fiton.android`, `ru.kinopoisk.tv` | single-service apps in the list |

Each package appears in the LEANBACK list unless noted. Apps are installed from Play except `org.acestream.media.atv`, `ru.yourok.torrserve`, `mobi.zona`, `ru.twicker.lampa`, `ru.vokino.web` (package installer) and `bomberfriends` (unknown).

### Not observed

- Real advertising traffic. No network capture was done; "ad" labels above come from package names and product type only.
- Which apps the user actually uses. Usage stats were not read.

## Cleanup applied (2026-12-19, user-approved)

Method: `pm disable-user --user 0 <pkg>` (reversible) with a before-snapshot of `pm list packages -d/-e/-3`. No reboot was done.

| Disabled | Tier |
|---|---|
| `fusion.android.tv.demo`, `com.xgimi.doubanfm`, `com.xgimi.bugreportsender`, `com.google.android.youtube.tvmusic`, `com.google.android.feedback`, `com.google.android.partnersetup`, `com.google.android.onetimeinitializer`, `com.google.android.backdrop` | low |
| `com.google.android.tvrecommendations`, `com.google.android.katniss`, `com.google.android.tts` | medium |

Uninstalled: `com.spotify.tv.android` 9.2.4.2658 (reinstall from Google Play).
Uninstalled 2026-12-20 on the user's request: `ru.twicker.lampa` (257 MB resident; ideas come from its GitHub source instead).
Spotify TV `com.spotify.tv.android` was reinstalled from Play Store on 2026-12-20 for a memory measurement, see below.

### Spotify for Android TV, measured 2026-12-20 (PSS of the single process)

| State | PSS |
|---|---|
| Playing, in front | 184-196 MB |
| Playing, Home pressed (foreground media service) | 158 MB, falls to 138-145 MB |
| Paused, 60 s later | 137 MB, still a foreground service, never freed by the system |
| `RUNNING_CRITICAL` trim while playing | no effect (138 -> 140 MB) |
| Playing with Zona in front (123 MB) | music continues, Spotify 142 MB |

The Cast receiver measured 263 MB across four processes (same day). Bluetooth speaker mode adds about 19 MB. Installing Spotify stopped Projectivy (`installPackageLI`) and its Home redirect stayed dead until `am start -n com.spocky.projengmenu/.ui.home.MainActivity`.

Checks right after: Projectivy's accessibility service still enabled and bound, Lampa still in front, free RAM 278 MB -> 337 MB, zram in use 300 MB -> 260 MB.
Not checked: behaviour after a reboot (Projectivy must come up on its own; the stock `tvlauncher` fallback now has no `tvrecommendations`), the voice key (expected dead), TalkBack (expected dead).

Undo any item: `adb -s <ip>:5555 shell pm enable <package>`. The full list is in `.tlk/scratch/xk03h-audit/restore-2026-12-19.sh`.

## Voice key probe (2026-12-19, read-only over ADB)

| Question | Result |
|---|---|
| What does the voice button send? | HID Consumer Control usage `0x221` (AC Search), Linux `KEY_SEARCH`, Android `KEYCODE_SEARCH`. A single DOWN/UP pair under 1 ms apart, from `XGIMI RC Consumer Control` (`/dev/input/event6`). Pressing and holding for ~2 s still gave one tap. Seen twice in 25 s. |
| Who handles it now? | Nobody. `com.google.android.katniss` and `com.google.android.tts` are disabled. `query-activities` finds no handler for `ASSIST`, `VOICE_COMMAND`, `SEARCH_LONG_PRESS` or `RECOGNIZE_SPEECH`, no `VoiceInteractionService`, no `RecognitionService`. `secure assistant` and `voice_interaction_service` are empty. |
| System reaction | logcat shows `ACTION_CLOSE_SYSTEM_DIALOGS reason:assist` heard by `com.xgimi.misckey` when the key is pressed: the framework tries to launch the assist action. |
| Remote link | `XGIMI RC` `<remote-mac>` is BLE with profile `HID_HOST` only. No A2DP or SCO; no sign of an audio-over-GATT service in the Bluetooth dump. The remote very likely carries no audio. |
| Microphone | Audio policy lists a `Built-In Mic` (`AUDIO_DEVICE_IN_BUILTIN_MIC`) on the projector. Not recorded from; whether it is a real, usable microphone is unverified. |
| Not checked | Whether a foreground app receives `KEYCODE_SEARCH` in `onKeyDown`/`onKeyUp` before the framework consumes it; mic recording quality and distance; `key layout` file (`Vendor_000d_Product_3838.kl` is not readable over ADB). |

Consequence for voice: the key can be a trigger, the sound would have to come from the projector's own mic. Both are unproven until a test app records and receives the key.
