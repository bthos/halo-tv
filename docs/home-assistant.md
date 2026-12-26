# Home Assistant

Halo TV links to your Home Assistant as a device named «Halo TV», through HA's own `mobile_app` integration. In this version it links, reports sensors and events, shows messages sent from Home Assistant, carries out its commands, checks the link, unlinks and puts tiles on the home screen: sensors to read, lights, sockets and scenes to press, and covers and locks to open and close.

## Before linking

- Home Assistant 2026.12 or newer is recommended. On older releases, linking again drops the device's entities and gives it a new device id.
- Create a separate user without administrator rights (Настройки → Люди). To link through your `https://` domain, turn «только локальная сеть» off for that user.
- A phone on the same Wi‑Fi as the projector.

## Link

Linking takes three steps, all on the phone; the TV shows which one you are on (**Камера**, **Адрес**, **Вход**).

1. On the TV: **Настройки → Home Assistant → Начать**.
2. **Камера:** scan the code with the phone. If the page does not open, type the address shown under the code into the phone's browser, and check that the phone is on the same Wi‑Fi (not a guest network) with VPN off.
3. **Адрес:** type the address of Home Assistant, preferably your `https://` domain. If you do not know it, open **Не знаете адрес?**: a server found on the network is offered there.
4. **Вход:** sign in on Home Assistant's own page. The password never reaches Halo TV.
5. When the TV says «Готово: проектор подключён», pick tiles on the phone first (see [Tiles](#tiles)) or press OK to finish.

An `http://` address works only inside the home network. With it the link's key can be read on your Wi‑Fi: the phone says so before the sign-in (**Вписать другой адрес** goes back), and the TV keeps the warning while the link uses it. Use it only when the domain does not open from home.

If something fails, the phone says what happened and what to do. **Попробовать снова** starts over with the new code now on the TV.

After a factory reset of the projector, delete the old «Halo TV» device in Home Assistant before linking again.

## The Home Assistant screen

**Настройки → Home Assistant** gives one verdict: «Всё работает», or what is wrong and what to do. «Всё работает» means that data has reached Home Assistant and the command channel, over which it sends messages, is open.

- **Проверить сейчас** (under **Подробности** when everything works) checks both at once. Halo TV also checks when the screen turns on and when the network returns.
- **Нужно привязать заново** (the settings row says «нужна привязка»): the token was revoked or the device was deleted in Home Assistant. Press **Привязать заново**. After a deletion this can take over a minute to appear.
- **Команды не доходят**: Home Assistant gets the sensors but cannot send anything to the projector. Press **Проверить сейчас**; if that does not help, restart Home Assistant.
- A warning appears if the link was made with an administrator.

**Подробности** is for whoever looks after Home Assistant: the address, the user the link signs in as, the last send and its route, the command channel, the last message or command, the last error. **Отвязать** is there too.

A chip on the main screen reports a lost link or the need to link again. It does not report a closed command channel.

## Messages from Home Assistant

Send one with the device's `notify` action (with the default name):

```yaml
action: notify.mobile_app_halo_tv
data:
  title: "Дверь"   # optional
  message: "Кто-то у входа"
```

| What the projector shows | What happens to the message |
|---|---|
| A Halo TV screen | a card, and an entry in Журнал |
| Halo TV's screensaver | on the wall, if **Сообщения в заставке** is on (it is by default), and in Журнал |
| Another app, an input or the system screensaver | Журнал only |
| Screen off | not delivered |

The title and the text are shown as «title · message». The command channel is open only while the screen is on and Halo TV is linked. After a network drop Halo TV reconnects by itself.

## Commands

The same `notify` action with a command name as the message:

```yaml
action: notify.mobile_app_halo_tv
data:
  message: command_launch_app
  data:
    package_name: com.example.player
```

| `message` | `data` | Does |
|---|---|---|
| `command_launch_app` | `package_name`: an installed app | opens the app |
| `command_open_input` | `input`: `hdmi1`, `hdmi2`, `hdmi3` or `av` | switches to the input |
| `command_go_home` | none | the same as the HOME key |

To open something while another app or an input is on the screen, Halo TV needs the access **Открывать по кнопке HOME** (**Настройки → Доступы**), unless it is the projector's default home screen. Without it commands work only while a Halo TV screen, or a screensaver started from Halo TV itself, is showing; the screensaver started by the system counts as another app. A command that is carried out ends a running Halo TV screensaver first. A refused one leaves a line in Журнал and nothing else. An app that is not installed gives a card «приложение не установлено».

The time and name of the last command appear under **Подробности**. A command with missing or bad data, and any other message that starts with `command_`, is ignored.

### Suggestion cards

`command_suggest` puts one suggestion on the home screen. `data` holds:

| Field | Value |
|---|---|
| `id` | the card's name; sending it again replaces the card |
| `title`, `reason` | the headline, and why it is shown; both are required |
| `action` | `ha:<entity id>` of a tile on the home screen (not a sensor), `app:<package>` or `input:hdmi2` (or `hdmi1`, `hdmi3`, `av`) |
| `valid_until` | required, epoch milliseconds: when the card ends |
| `valid_from` | optional, epoch milliseconds |
| `now` | optional: `true` also announces a new card as a message: on the screen only while Home is in view, else in Журнал; sending the id again announces it again |
| `priority` | optional: the higher number is offered first |

```yaml
action: notify.mobile_app_halo_tv
data:
  message: command_suggest
  data:
    id: movie
    title: "Свет для кино"
    reason: "Стемнело, проектор включён"
    action: "ha:scene.kino"
    valid_until: "{{ ((now().timestamp() + 3600) * 1000) | int }}"
```

Use the name Home Assistant gave the notify action of this device. The card never opens a link, and an `ha:` card is offered only while its tile is chosen; it always takes two presses of OK, and shows the tile's own name. Up to 20 cards are kept. An id that `cards.json` also uses belongs to the file. Unlinking erases the cards. A card that breaks these rules is ignored.

## Tiles

Up to eight tiles can be put on the home screen, under the HDMI inputs:

| Kind | OK on the tile |
|---|---|
| light | switches on or off |
| switch, input boolean, fan | switches on or off |
| scene, script, button | runs it |
| cover | opens a closed one, closes an open one |
| lock | unlocks a locked one, locks an unlocked one |
| sensor, binary sensor | nothing: the tile only shows the value |

Alarms and every other kind are not offered.

**Locks and covers** take two presses (an OK less than 0.4 s after the first does not count); the tile says which way it will go: «открыть? OK ещё раз» or «закрыть? OK ещё раз». The second press cannot be turned off for locks, or for any cover that is not a curtain, blind, shade, shutter, awning or damper in Home Assistant (garage doors, gates, doors, windows and covers with no type included). For those six it is on by default and you may untick it. While a lock or cover is moving, jammed or unavailable, or the tile says «нет связи» or shows how old its state is, OK does nothing. A tile of another kind can still be pressed while it says «нет связи» or shows how old its state is.

**A scene, script, button or switch can itself open a lock, a garage or a gate**: Home Assistant does not tell what is behind it, so Halo TV cannot keep it out. Do not put such a thing on a tile, or mark it **Нажимать OK дважды**. Anyone with the remote can press a tile.

On the projector open **Настройки → Home Assistant → Выбрать плитки** (later **Изменить плитки**) and scan the code; right after linking, the same phone page offers **Выбрать плитки**. On the phone tick what you want, give names (40 characters at most), put the tiles in order, mark **Нажимать OK дважды (от случайности)** where a stray press would matter (off unless you tick it; see above for locks and covers) and press **Сохранить на проектор**. The page is served by the projector over your Wi‑Fi without encryption and shows the names and rooms of what your Home Assistant user can see (of the kinds above) to whoever has the code. It closes when you leave the screen on the projector, when the screensaver starts or when the screen turns off; unsaved picks are then lost. While the code is on the screen the projector does not start a screensaver for 15 minutes, so take your time on the phone.

A tile marked for two presses asks «Нажмите OK ещё раз». After OK a tile says «отправляю…» and changes only when Home Assistant reports the new state; a scene, script or button says «отправлено». When Home Assistant does not answer within 3 seconds, a card says «Home Assistant не отвечает»; when Home Assistant answers but does not take the action (a lock that needs a code), it says «Home Assistant отклонил запрос». Halo TV does not send it again. A long scene or script may still have run, so look before pressing again. An unavailable or missing entity cannot be pressed. A suggestion card that names a chosen tile (`ha:light.floor_lamp`) presses it after two OK.

A tile changes as its entity does. Without a connection it says «нет связи» and how long ago it was lost, «недоступно» when the device is off the network, «не найдено» when the entity is gone from Home Assistant. New or removed tiles appear the next time the home screen opens. Unlinking removes them; linking again keeps them.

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

**Настройки → Home Assistant → Подробности → Отвязать**, then OK once more.

- If the device was already deleted in Home Assistant and Halo TV says «нужна привязка», unlinking does not register it again.
- «Ключ связи больше не действует»: done. You may delete the device in Home Assistant. If the user's profile still lists a Halo TV token, delete it there.
- «Ключ связи ещё действует»: the projector forgot the link, but Home Assistant still accepts its key. Delete the «Halo TV» device in Home Assistant (needs an administrator).

## Security

The link gives the same control as the Home Assistant user it was made with. It is stored on the projector, encrypted with a key that stays in Android's Keystore. If the projector is lost: delete the «Halo TV» device in Home Assistant, then revoke the token in that user's profile. Revoking the token alone does not stop the device's key.
