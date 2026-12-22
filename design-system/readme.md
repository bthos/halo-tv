# Halo TV Design System

Design system for a home screen on an XGIMI projector (XK03H, Android TV 11, 1920 x 1080, seen from about 3 m). "Halo TV" is the product name the user picked on 2026-12-20; it is not a trademark check.

**Status: authored, not extracted.** No UI code, Figma file or brand assets exist in this repo (`core/` and `tools/` are JVM only). Every value here comes from the direction research and the concept worksheet below, so treat the numbers as proposals to validate on the real projector. See *Intentional additions*.

## Context and sources

- Product: a launcher (Home) that adapts to the evening, reads Home Assistant, and shows the shelf. Specs: `.tlk/features/2026-12-19-home-assistant/spec.md`, `.tlk/features/2026-12-19-media-shelf/`.
- Direction research: `design-system/research.md` (what Behance, Dribbble, Google TV guidelines and shipped launchers showed).
- Concepts: `.tlk/features/2026-12-19-triz-ai-era-home/triz-ai-era-home.md` (C1 Spine and Tip, C2 Compass, C3 Settle at wake, C4 Compiled intelligence, C5 Receipt line, C6 Wall calibration, C7 Dissolving voice).
- Device facts: `docs/devices/xgimi-xk03h-aiolia.md` (including the voice-key probe).
- Voice feature: `.tlk/features/2026-12-19-voice-assist/` (no spec yet).
- Fonts: Inter and Unbounded from github.com/google/fonts (OFL), copied to `fonts/`.
- Icons: Lucide 0.469.0 from jsDelivr.

## CONTENT FUNDAMENTALS

- Language: Russian first (the shelf defaults to ru-RU); English is allowed for proper names (Plex, Home Assistant).
- Sentence case. No title case, no all-caps, no exclamation marks, no emoji.
- Facts and numbers, never adjectives: "3 лампы · включено", "6 из последних 7 вечеров в это время", "нет связи · 3 ч назад".
- No "you" addressed in status lines. Imperatives only for the one action: "OK, открыть", "нажмите OK ещё раз".
- The system never says "recommended for you". It states the evidence (the receipt line) or says nothing.
- Failure copy says what happened and what was not done: "Запрос не отправлен", "Ничего не слышно".
- Voice replies are one sentence, past or present tense: "Свет в гостиной выключен."

## VISUAL FOUNDATIONS

- **Theme = f(hue, floor).** Two inputs produce every colour: `--hue` (Ember, Moon, Graphite, Moss, Daylight) and `--floor` (1-5, from the wall calibration). `--floor` widens surface steps, thickens the focus ring and adds weight to type. Nothing writes a colour literal.
- **Colour:** dark themes sit on a near-black tinted wall (L 0.16); Daylight inverts for a lit room (L 0.95, ink L 0.22). Accent is one hue at high lightness. ok / warn / danger have fixed hues so meaning never moves.
- **Type:** Unbounded for display, numerals and the wordmark; Inter for everything else. Sizes 24 / 28 / 32 / 40 / 52 / 80 / 96 px; nothing under 24. Weight is `base + grade`, so the wall number thins or thickens strokes without a grade axis (Inter has none).
- **Spacing:** 8 px base, 7 steps. 5 % overscan-safe area (96 x 54 px). Tiles 128 px high, 16 px gaps.
- **Backgrounds:** flat tinted wall. No photos, gradients, patterns, grain or illustration behind the UI. Content imagery (posters) is a future shelf concern and is not defined here.
- **Depth:** three flat luminance steps (`--surface-1..3`). No drop shadows, no blur, no transparency except one scrim token and the focus halo: a projector cannot paint darker than its black level, so a shadow disappears. Tiles stay opaque: no glass, no animated background.
- **Borders:** none. A surface is a luminance step, not an outline. The only stroke is the focus ring.
- **Focus:** a ring (4-8 px by floor, a pale tint of the hue) offset 4 px, plus a 1.04 scale, 120 ms. The ring carries focus; around it a soft static halo in the same tint (`--focus-glow`, 12 px, flat layers, no blur) takes no space and has no animation of its own. Dark rings and no halo on Daylight.
- **Hover / press:** there is no pointer. States are default, focused, on, stale, armed, disabled.
- **Corner radii:** button 16, tile 20, card 28, pill for chips and the mic.
- **Cards:** a flat surface, 28 px radius, 32 px padding, no stroke. The dissolving card adds a 6 px accent bar that drains over 7 s.
- **Animation:** short and functional. Focus 120 ms ease-out; a card enters in 240 ms and leaves in 400 ms. Listening bars pulse. Nothing moves under the focus, and the layout is frozen while Home is visible.
- **Layout rules:** the four directions have fixed meaning (C2). UP status and ask, LEFT the room, RIGHT content, DOWN library. One Tip per Home, where focus lands.
- **Imagery vibe:** none yet. When added: matched to the hue, no pure black.

## ICONOGRAPHY

Lucide (stroke, 2 px, rounded), linked from `https://cdn.jsdelivr.net/npm/lucide-static@0.469.0/icons/<name>.svg` and painted with `currentColor` by the `Icon` component. No emoji, no unicode glyphs as icons (the compass uses ← ↑ → ↓ as text arrows only). Lucide is a CDN match chosen because the product has no icon set; swap it when the product gets one. Nothing is hand-drawn.

## Index

| Path | What |
|---|---|
| `styles.css` | `@import` entry point |
| `fonts/` | Inter, Unbounded (variable TTF) and `fonts.css` |
| `tokens/` | `colors.css` (engine + five themes), `typography.css`, `spacing.css`, `shape.css`, `motion.css` |
| `base.css` | type roles `.t-*`, `.frame`, `.safe` |
| `components/core/` | Button, Icon |
| `components/home/` | Tip, Tile, ReceiptLine, StatusStrip, Row, Compass |
| `components/voice/` | DissolveCard, VoiceCard |
| `components/setup/` | StepWedge |
| `guidelines/` | 15 specimen cards (Colors, Type, Spacing, Shape, Motion, Brand) |
| `ui_kits/halo-tv-home/` | Click-through Home, voice flow and calibration |
| `_ds_preview.js` | loader for cards and kits (serve over http) |
| `SKILL.md` | makes this folder an Agent Skill |

Each component has `.jsx`, `.d.ts` and `.prompt.md`. Cards sit next to each component group (`*.card.html`).

## Intentional additions

Everything. There is no source system, so every component and value is authored from the concepts:

- `Tip`, `ReceiptLine`, `Compass`, `StatusStrip`: C1, C5, C2.
- `StepWedge` and the `--floor` engine: C6. The square-to-floor mapping (`ceil(k/2)`) is a placeholder that has not been measured on a projector.
- `DissolveCard`: C7 for pushes. `VoiceCard` (five states): C7 plus the voice-reopen decision. **No spec exists for voice**, and the XK03H voice key arrives as `KEYCODE_SEARCH` with no handler, the remote carries no audio, and the projector's built-in mic is unverified. `VoiceCard` is a design surface, not a promise.
- Stale and armed Tile states: from the home-assistant spec's stale-state and confirm rules.

## Caveats

- Fonts are real files, not substitutions. Inter has no grade axis, so wall grade uses weight.
- Lucide is a CDN stand-in; no product icon set was provided.
- The wordmark is a small ring with the focus halo followed by "Halo TV" in Unbounded (`.ds-wordmark`). No other logo exists.
- Poster/app-icon tiles, the Library, and Settings screens are not designed.
- Verified in Chrome only (cards, kit, keyboard flow). Not seen on the projector: dark-theme contrast on a washed wall remains the key risk.
