# Home Assistant

Halo TV links to your Home Assistant as a device named «Halo TV», through HA's own `mobile_app` integration. In this version it links, checks the link and unlinks. It does not yet report sensors, take commands, show messages or show tiles.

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

## Unlink

**Отвязать**, then OK once more.

- «Ключ связи больше не действует»: done. You may delete the device in Home Assistant. If the user's profile still lists a Halo TV token, delete it there.
- «Ключ связи ещё действует»: the projector forgot the link, but Home Assistant still accepts its key. Delete the «Halo TV» device in Home Assistant (needs an administrator).

## Security

The link gives the same control as the Home Assistant user it was made with. It is stored on the projector, encrypted with a key that stays in Android's Keystore. If the projector is lost: delete the «Halo TV» device in Home Assistant, then revoke the token in that user's profile. Revoking the token alone does not stop the device's key.
