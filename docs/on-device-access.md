# Halo TV: access, HOME button, removing from the dock

Everything here is done on the TV with the remote. No computer and no adb.

## Where to grant access

- First run: step 2 of 3, **Доступы**. **Позже** or BACK skips it.
- Any time later: **Настройки → Доступы** (the row shows how many are on, e.g. «включено 1 из 3»).

Each row shows **включено** or **выключено**. Press OK on a row to open the system screen that changes it, then come back: the state updates by itself. A grant made or withdrawn outside Halo TV shows too.

If the TV has no direct screen for a row, Android Settings opens and a message shows the menu path. Halo TV works without any of them.

## Открывать по кнопке HOME

HOME, and switching the projector on, open Halo TV.

What OK opens depends on the TV:

| TV | What you do |
|---|---|
| The stock home outranks other launchers (XGIMI XK03H with Google TV) | In accessibility settings, choose **Halo TV** and turn it on |
| Android offers a "default home" request | Confirm that Halo TV becomes the home screen |
| Neither of the above | Choose Halo TV in the list of home screens |

Accessibility path, if Settings opens instead:
Device Preferences (Настройки устройства) → Accessibility (Спец. возможности, near the end of the list) → Services → **Halo TV**

Default-home path:
Apps (Приложения) → Default apps (По умолчанию) → Home (Главный экран) → **Halo TV**

The accessibility service reacts only to the HOME key and to the stock home screen coming to the front. This also covers the stock home that comes up when the projector starts; an HDMI input or another app in front stays there. It does not read what is on the screen.

**Turn off:** the same screen. Switch the Halo TV service off, or choose another home screen. With the service off, the stock behaviour returns.

## Показывать, что на паузе

Home offers to continue what is paused, and the screensaver shows what is playing. Notifications are not read.

OK opens notification access; turn **Halo TV** on. Path, if Settings opens instead:
Apps (Приложения) → Special app access (Специальный доступ) → Notification access (Уведомления) → **Halo TV**

**Turn off:** the same screen, switch Halo TV off.

### Known limit: YouTube

**Продолжить** opens the app and, for up to 15 seconds, waits to press play for you. YouTube reopens the video paused and does not tell Android about it until playback starts, so **press Play in YouTube yourself**.

## Показывать заставку на простое

Makes the Halo TV screensaver appear over any app. The row is there only if the TV has a system screen for choosing a screensaver.

OK opens that screen; choose **Halo TV**. To turn it off, choose another screensaver there or switch screensavers off. Settings, scenes and the Home-only mode: [Screensaver](screensaver.md).

## Removing an app from the dock (hold OK)

This works for the dock that fills itself from what you use. A dock set in `config.json` cannot be changed this way.

1. Hold OK on a dock app. The tile starts reacting at once and fills for 1.5 seconds.
2. To back out, let go before it fills. A short press opens the app; a longer, unfinished one does nothing.
3. After a full hold Halo TV asks «Убрать … из дока?». The focus is on **Оставить**; BACK also keeps the app. Choose **Убрать** to remove it.

The apps after it move left to close the gap, and the next app you open takes the free place at the end. The same happens when a dock app is uninstalled or hidden.

The app is not uninstalled: it stays in **Приложения**.

To remove without the question, turn off **Настройки → Спрашивать перед удалением из дока** (on by default).

## Opening something when the projector starts

`"open_on_start"` in `config.json` names what Halo TV opens after the projector boots: `app:<package>`, `input:hdmi1` or `intent:<uri>`. Home is drawn first, then the target opens, once per boot. A key pressed in that second cancels it. Waking from standby is not a boot.

It works only when Halo TV itself comes up within 3 minutes of the boot: as the default home, or over the stock home through the HOME button access. If the projector starts into another app or an input, nothing is opened over it.
