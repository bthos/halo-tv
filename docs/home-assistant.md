# Home Assistant

Halo TV links to your Home Assistant as a device named «Halo TV», through HA's own `mobile_app` integration. In this version it links, reports sensors and events, checks the link and unlinks. It does not yet take commands, show messages or show tiles.

## Before linking

- Home Assistant 2026.12 or newer is recommended. On older releases, linking again drops the device's entities and gives it a new device id.
- Create a separate user without administrator rights (Настройки → Люди). To link through your `https://` domain, turn «только локальная сеть» off for that user.
- A phone on the same Wi‑Fi as the projector.

## Link

1. On the TV: **Настройки → Home Assistant → Привязать с телефона**.
2. Scan the code with the phone.
3. Type the address of Home Assistant, preferably your `https://` domain. A server found on the network is offered below the field.
4. Sign in on Home Assistant's own page. The password never reaches Halo TV.

An `http://` address works only inside the home network. With it the link's key travels unencrypted, and both the phone and the TV say so. Use it only when the domain does not open from home.

After a factory reset of the projector, delete the old «Halo TV» device in Home Assistant before linking again.

## Check

Halo TV checks the link when the screen turns on and when the network returns; **Проверить сейчас** does it at once. The screen shows the last successful send, the last error and the route. «Нужна повторная привязка» means the token was revoked or the device was deleted in Home Assistant: press **Привязать заново**. After a deletion this can take over a minute to appear. A chip on the main screen reports a lost link or the need to link again.

## Sensors

With the default names the entities are:

| Entity | Value |
|---|---|
| `sensor.halo_tv_screen` | `on`, `screensaver` (Halo TV's or the system one; «Показать сейчас» does not count) or `off` |
| `sensor.halo_tv_foreground_app` | package name, `hdmi1`…`hdmi3` or `av`, `Halo TV`, or `unknown` |
| `sensor.halo_tv_free_ram` | free memory, MB |
| `sensor.halo_tv_launcher_version` | Halo TV's version |

The foreground sensor knows only what was opened from Halo TV. It reads `unknown` when something else covers Home, and keeps the last value if you move from an opened app to another one past Home.

Changes are sent at least 5 seconds apart, and all four values once a minute while the screen is on. A change in free memory alone does not trigger a send.

## Events

| Event | `event_data` |
|---|---|
| `xgimi_screen` | `state`: `on`, `screensaver`, `off` |
| `xgimi_app_opened` | `package` |
| `xgimi_app_closed` | `package`: an app opened from Halo TV, when you come back |
| `xgimi_input_selected` | `input`: `hdmi1`…`hdmi3`, `av` |

Apps and inputs opened past Halo TV are not reported. An event that cannot be delivered within a minute is dropped, and `off` often does not arrive (see below).

## Is the projector awake?

The projector usually loses the network before it can say it is going to sleep, so `sensor.halo_tv_screen` may stay `on` through standby. Automations should use a helper instead. An administrator creates it once: **Настройки → Устройства и службы → Вспомогательные → Создать → Шаблон → Бинарный сенсор**, name «Halo TV не спит», state:

```
{{ states('sensor.halo_tv_screen') in ['on', 'screensaver']
   and now() - states.sensor.halo_tv_screen.last_reported < timedelta(minutes=3) }}
```

The formula uses the default entity id; change both places if you renamed the sensor. Automations then use the helper's state, `on` for awake.

It turns off within about 4 minutes of sleep, a power cut or a lost network. After a restart of Home Assistant it may read «on» for up to 3 minutes.

## Unlink

**Отвязать**, then OK once more.

- If the device was already deleted in Home Assistant and Halo TV says «нужна привязка», unlinking does not register it again.
- «Ключ связи больше не действует»: done. You may delete the device in Home Assistant. If the user's profile still lists a Halo TV token, delete it there.
- «Ключ связи ещё действует»: the projector forgot the link, but Home Assistant still accepts its key. Delete the «Halo TV» device in Home Assistant (needs an administrator).

## Security

The link gives the same control as the Home Assistant user it was made with. It is stored on the projector, encrypted with a key that stays in Android's Keystore. If the projector is lost: delete the «Halo TV» device in Home Assistant, then revoke the token in that user's profile. Revoking the token alone does not stop the device's key.
