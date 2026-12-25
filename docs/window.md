# Halo TV: «Окно»

A window on the wall: a short list of live views (a ski resort, a volcano, cities, a harbour, beaches, wildlife, aquariums, the Earth from the ISS).

## Open a view

1. On the main screen press RIGHT, then DOWN to the last tile, **Окно**. The column scrolls to show it.
2. Pick a view. Each card shows the place, the local time there, what is in view and the YouTube channel.
3. Press OK. The YouTube app opens on that live stream; start playback there if it does not start by itself.
4. Press HOME to come back to the same view. BACK in the list returns to the main screen.

## Add your own view

1. In the list, go down to **Добавить свой вид**, the card after the last view, and press OK.
2. Point your phone's camera at the code (phone and projector on the same Wi‑Fi). Paste the link of a YouTube video, type a name (up to 40 characters) and send. You can also type both into the fields on the TV.
3. The screen closes and the new view is under focus.

A link to one video works: `youtube.com/watch?v=…`, `youtube.com/live/…` or `youtu.be/…`. Your views come after all the others, in the order you added them, with no local time. You can have up to 24. The link is not checked: if the video is gone, YouTube says so, and you can remove the view.

## Hide, remove, bring back

Hold OK on a view until the bar is full. Letting go earlier does nothing; a short press opens the view.

- A view that came with the app or from the published list is hidden at once. **Вернуть все виды**, the last row of the list, brings all hidden views back to their places.
- Your own view is removed after a question. To get it back, add the link again.

## Search on YouTube

**Найти на YouTube**, under the views, opens YouTube's results for the words shown on it (at first `4K window view`). **Изменить запрос**, next to it, changes them from your phone or with the TV keyboard. «4K» is only a word in the search; the projector's picture is 1920×1080.

Your views, the hidden ones and the search words are kept on the projector only. Uninstalling Halo TV deletes them.

## Order and updates

- Views are ordered by the clock at each place, going forward round the 24 hours. The list starts with the place whose clock is closest to the projector's own time zone; if one place is as far behind as another is ahead, the one behind comes first. A view with no place on the ground (the Space Station) is last. The order is set when you open the list from the main screen and stays until you leave it.
- The list scrolls: keep pressing DOWN.
- The list updates by itself, with no new APK. A published change shows the second time you open the list after it: the first open fetches it (at most once an hour), the next one shows it.
- Without a network you see the list last fetched, or the one that came with the app.

## While YouTube plays

- Halo TV adds nothing over the video: no clock or cards, no night brightness limit, no time limit.
- Sound, ads and picture quality are YouTube's.
- The projector stays lit as long as YouTube plays.

## If something is wrong

| You see | Why |
|---|---|
| A dark picture | It is night there; check the time on the card |
| The video does not play | The stream ended or moved, or is blocked in your region. YouTube says which |
| «Не удалось открыть YouTube» | The YouTube app is missing or disabled |
| An empty box instead of a picture | No network yet, or the picture could not be loaded |

The pictures are illustrations kept on the TV, not what is on air now.

## Privacy

While the list is open, and only then, Halo TV makes two kinds of anonymous request: the pictures from YouTube's image server (`i.ytimg.com`) when a picture is not yet stored on the TV, and the list itself from the project's repository on GitHub (`raw.githubusercontent.com`), at most once an hour. Your own views add only the picture requests for their videos. Google and GitHub see the TV's IP address, the platform's usual `User-Agent` and which file was asked for. No key, cookie or identifier is added, and the **Предложения** switch does not affect it. What the YouTube app collects is governed by YouTube.

## Publishing a changed list (maintainer)

The list on every installed unit is `presets/window/views.json` on the `main` branch. No APK or release is needed.

1. Edit the file. Give a new view a new `key`; never reuse the key of a removed one.
2. Run `./gradlew :core:test`: it checks the file against the rules below. Check that each new video id is a running live stream.
3. Push to `main`. Every push publishes the file as it then is, so before any push read `git diff origin/main -- presets/window/views.json`.
4. Check on one TV: the second open of the list, at least an hour after its last request. A TV that refuses a file says nothing.

To undo, push the previous file.

Rules: at most 64 KiB; an array of 1 to 48 objects with the strings `key` (`a-z`, `0-9`, `-`, up to 40, unique), `place` (up to 40 characters), `what` (up to 80), `source` (up to 60), `zone` (an IANA time zone, or `UTC` for no place) and `videoId` (11 characters, unique). A file that breaks a rule is refused whole.

Released apps keep reading this file at this address. Optional fields may be added. A change an older app could not read goes into a new file name, and `views.json` stays valid. Do not rename, transfer or delete the account or repository.
