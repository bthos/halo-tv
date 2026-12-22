# Halo TV Home UI kit

Click-through recreation of the proposed Home, built from the design system's own components (`Tip`, `Tile`, `Row`, `StatusStrip`, `DissolveCard`, `VoiceCard`, `StepWedge`). It recreates the TRIZ concepts, not a shipped product: there is no product UI to copy yet.

Open `index.html` over http (`python -m http.server` from the design-system root). Controls above the frame are kit chrome, not product: theme, wall floor, and a "wash" slider that lifts the black level to mimic a lit wall.

| Key | Does |
|---|---|
| Arrows | move focus; UP/DOWN/LEFT/RIGHT keep their meaning |
| Enter | OK on the focused item |
| V | the remote's search key: listening, sending, then a dissolving reply |
| Esc | cancel voice or leave calibration |

Flows: OK on the Tip; toggle HDMI or lights; "Выключить всё" needs a second OK (armed, 5 s); Library -> "Калибровка стены" sets the floor with the wedge; the voice flow turns the lights off and leaves a receipt in the log chip.

Left out on purpose: poster imagery and app icons (no source), and any screen the specs do not define.
