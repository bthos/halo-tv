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
