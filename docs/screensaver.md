# Halo TV: screensaver

Halo TV has its own screensaver, set up entirely with the remote on the TV.

> **While it runs, the projector does not go to sleep.** By default it stays lit until you press a button, using lamp life. To limit it, see [Duration](#duration-длительность). The Power button works as usual.

## Turn it on

There are two modes.

| Mode | Where it appears | Starts after |
|---|---|---|
| **Everywhere** (system screensaver) | Over Home and other apps | The system's idle timeout |
| **Home only** | Only while the Home screen is in front | The system's screen-off timeout minus 30 seconds (at least 30 seconds) |

### Everywhere

1. Open **Настройки → Заставка → Включить везде**.
2. In the system screen that opens, choose **Halo TV**.
3. Press BACK to return. The state updates by itself.

The same screen opens from **Настройки → Доступы → Показывать заставку на простое** (also on step 2 of the first run).

To turn it off, open **Настройки → Заставка → Заставка**, then choose another screensaver or switch screensavers off in the system screen.

If the TV has no such system screen, neither **Включить везде** nor the **Доступы** row is shown. Use Home only.

### Home only

Open **Настройки → Заставка** and switch **Заставка** to **Вкл** (off by default). It does not appear over other apps.

### State shown in Настройки

| **Заставка** row | Meaning |
|---|---|
| **Выключена** | Neither mode is on |
| **Только на Home · scene** | Home only |
| **Включена · scene** | Everywhere |
| **Выбрана другая заставка** | Halo TV was the system screensaver and no longer is |

## Try it and leave it

**Настройки → Заставка → Показать сейчас** starts it at once, even when the screensaver is off.

Any button ends the screensaver. That press does nothing else: to act on a card, wake first, then press OK on Home. Home, Power, Input, Settings, Volume and the voice button keep their usual system behaviour. While the «Выключить экран?» question is up, OK and BACK answer it (see [Music](#music-музыка)).

## Scenes (Сцена)

**Авто** (default) picks, in this order:

1. **Музыка**, while music plays.
2. **Звёзды** with a clock, at night.
3. **Что смотрели**, if you watched something in the last 6 hours and its picture is saved.
4. The scene for the time of day: **Мягкий свет** in the morning and day, **Камин** in the evening.

A short line at the top left says why **Авто** chose the scene.

| Time of day | Default hours |
|---|---|
| Morning | 06:00–11:00 |
| Day | 11:00–18:00 |
| Evening | 18:00–23:00 |
| Night | 23:00–06:00 (adjustable) |

You can instead pin **Мягкий свет**, **Звёзды**, **Камин**, **Что смотрели** or **Дождь**. Music still takes over a pinned scene. **Показать** beside a row previews that scene.

### Video for «Камин» and «Мягкий свет»

**Камин** and **Мягкий свет** are videos of about 6 MB and 3 MB. The TV downloads each once, while a screensaver is on the screen; after that it plays without a network. This needs **Разрешить интернет заставке** and **Видео сцен** on, and 200 MB of free space to stay after the download. Until a video has arrived, the settings say **ждёт загрузки** beside its scene.

**Мягкий свет** shows the shadows of leaves on a sunlit wall. The video is ["Afternoon Shadows"](https://www.flickr.com/photos/14913305@N00/55036903230/) by Chris Hunkeler, [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/), changed: steadied, cropped, turned, recoloured, slowed, looped. The changed video is offered under the same licence. The same credit is on the TV: **Заставка → Сцена**, with **Мягкий свет** focused.

A scene without its video shows a **slowly moving colour gradient** in the colours of the time of day: no flames and no leaves. The clock, cards and brightness limits work as usual. No error appears.

**Звёзды** uses a photograph built into the app and works without a network.

### «Что смотрели»

A slow pan over the picture of a title from **Продолжить**. It needs **Предложения** on and something opened in the last 6 hours. Without a saved picture, the time-of-day scene plays instead; a title saved by an earlier version gets its picture once you open it again. The picture is downloaded by Home's shelf, not by the screensaver, so the screensaver's internet switches do not affect it.

### «Дождь»

Rain on a window pane: drops sit, run and wipe the fogged glass, which then fogs again. Behind the glass, out of focus, is the picture of what you watched (as in **Что смотрели**); without one, one of two night photographs built into the app, taken in turn. **Авто** never picks this scene: pin it in **Заставка → Сцена**. It works without a network, and the brightness limits apply.

## Settings

All under **Настройки → Заставка**. Changes apply at once.

### Brightness and night (Яркость и ночь)

| Setting | Values | Default |
|---|---|---|
| **Ночь начинается** | 20:00–02:00, 30-minute steps | 23:00 |
| **Ночь заканчивается** | 04:00–10:00, 30-minute steps | 06:00 |
| **Макс. яркость днём** | 40, 60, 80, 100% | 100% |
| **Макс. яркость ночью** | 10, 25, 40, 60% | 25% |

The evening uses 60% of the daytime value. **Посмотреть днём** and **Посмотреть ночью** preview the result.

### Duration (Длительность)

| Setting | Values | Default |
|---|---|---|
| **Длительность днём** | 15, 30, 60, 120 min, **Без ограничения** | **Без ограничения** |
| **Длительность ночью** | the same | **Без ограничения** |

With a limit, the screensaver ends when the time is up and the system's sleep settings apply again. In Home-only mode it does not restart until you use the remote. There is no limit while music plays; the count starts again 2 minutes after a pause.

### Music (Музыка)

To show what is playing, Halo TV needs the access **Доступ к музыке** (the same as [Показывать, что на паузе](on-device-access.md#показывать-что-на-паузе)). Notifications are not read. The screensaver shows the cover, title and artist.

| Setting | Values | Default |
|---|---|---|
| **Экран при музыке** | **Спросить**, **Не предлагать** | **Спросить** |
| **Спросить через** | 30, 60, 120, 300 s | 60 s |
| **Обложки по ссылке** | **Вкл**, **Выкл** | **Вкл** |

With **Спросить**, the screensaver asks «Выключить экран?» once per run; the question stays for 15 seconds. **OK** opens the XGIMI power menu, where you choose **Display Off**; the music keeps playing and Power turns the picture back on. **BACK** keeps the picture. The question appears only on a TV that has this power menu.

### On screen (На экране)

| Setting | Values | Default |
|---|---|---|
| **Часы** | **часы ночью**, **часы всегда**, **без часов** | **часы ночью** |
| **Основание Авто** | 4, 8, 15, 30 s | 8 s |
| **Карточки ночью** | **Вкл**, **Выкл** | **Выкл** |
| **Карточки при музыке** | **Вкл**, **Выкл** | **Выкл** |
| **Сообщения в заставке** | **Вкл**, **Выкл** | **Вкл** (Home Assistant is not connected yet) |

A card suggests what to continue and says why. The clock uses the system's 12 or 24 hour format.

## Weather (Погода)

The screensaver shows the temperature and the sky at the top right, for example «+3° облачно». It shows nothing until you set a place.

### Set the place

1. Open **Настройки → Заставка → Интернет → Место для погоды** and press OK.
2. Scan the QR code with a phone on the same Wi‑Fi, or open the address shown on the TV.
3. Paste the coordinates (latitude, then longitude), for example `55.75, 37.62`, and send. To get them, hold your finger on your home or district in a maps app and copy the two numbers.

You can also type the coordinates on the TV, in the field on the same screen. Halo TV rounds them to about 1 km and shows the saved place in the **Место для погоды** row. To change it, enter new coordinates. The place cannot be cleared; to stop the weather, switch **Погода** off.

### What you see

- The forecast is renewed every 30 minutes, only while the screensaver is on the screen.
- If an answer is older than 35 minutes, its time replaces the words: «+3° · от 14:05».
- After 3 hours without a new answer the weather is hidden.
- With the **Погода** row focused, the settings say when it was last updated, or **Нет связи**.

Weather data: [Open-Meteo.com](https://open-meteo.com/), CC BY 4.0.

## Lyrics (Тексты песен)

While the **Музыка** scene is up, the words of the song appear under the title and artist. This needs **Доступ к музыке** (see [Music](#music-музыка)) and a player that reports the artist and title.

- **Timed lyrics:** the current line and the next one follow the song. This needs the player to report the song's length and position.
- **Otherwise:** plain text, six lines at a time, changing every 20 seconds.

The lyrics are hidden while the music is paused, and while a card or a question is on the screen. If there is no text for the song, or no network, the area stays empty without a message. The text is not saved on the TV.

Lyrics come from [LRCLIB](https://lrclib.net/). They are **on by default**; to stop them, switch **Тексты песен** off.

## Internet (Интернет)

Under **Настройки → Заставка → Интернет**:

| Row | What it does | What leaves the TV | Default |
|---|---|---|---|
| **Разрешить интернет заставке** | Master switch. Off: the screensaver makes no network requests | Nothing when off | **Вкл** |
| **Видео сцен** | Downloads each scene video once | A request for the video file | **Вкл** |
| **Погода** | Asks Open-Meteo for the weather | The coordinates of your place, rounded to about 1 km | **Вкл** (nothing is sent until a place is set) |
| **Тексты песен** | Asks LRCLIB for the words of the song on screen | Artist, title and song length (if the player reports it), plus the app's name and version | **Вкл** |
| **Обложки по ссылке** | Fetches a cover from the address the music player supplies | A request to that address | **Вкл** |
| **Место для погоды** | Sets the place | — | not set |

A feature uses the network only when the master switch and its own switch are both on. As with any internet request, the server that answers also sees your home's public IP address.
