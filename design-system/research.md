# Design research — XGIMI launcher

Status: **research only.** No tokens, components or UI kits exist yet. The repo has no UI code, Figma file or brand assets (`core/` and `tools/` are JVM only), so there is nothing to extract. This file is the input for the direction decision at the end.

Read 2026-12-19. Sources are listed with what was actually read.

## 1. What was and was not reachable

| Source | Result |
|---|---|
| Behance (opened in Chrome, round 2) | Opened `Android TV Launcher`, `Android tv launcher design`, `Android TV App & Launcher UI` and the TV search results. Plain fetch returns HTTP 400; the browser works. Screenshots seen (1 frame each, not full galleries). |
| Dribbble `TV App UI Design` (Fardeen Mirza) | Text and colour palette read. **Images not seen.** |
| Dribbble `Nuvio` (MultiQoS) | Text and palette read. Mobile remote companion, not a TV screen. Images not seen. |
| Dribbble `smart-tv-interface` search | Titles and counts only. Images not seen. |
| Sony LifeSpace 4K UX PDF (projector) | Text extraction failed on all 14 pages. **Not used.** |
| Lounge `DESIGN.md` (open-source Android TV launcher, MIT) | Read lines 1-214 of 572. Real shipped design system. Strongest source. |
| Lounge README | Read lines 1-300 of 738. |
| Homebar README (LG webOS overlay launcher) | Read lines 1-300 of 355. |
| Projector Home README (Android projectors) | Read in full. |
| Google Android TV design guides: design-for-tv, layouts, typography, colour | Read in full. |
| Projector contrast articles | Search snippets only. |

Dribbble and Behance shots are mostly marketing concepts. The shipped launchers (Lounge, Homebar, Projector Home) and Google's guidance carry the weight of what follows.

## 2. What we already commit to (from the specs)

Surfaces the design system has to cover. Each is an acceptance criterion today, so none is optional.

| Feature | UI surface it needs | Hard constraint from the spec |
|---|---|---|
| Launcher core | Dock of at most 6; rows; hidden and renamed apps; Recent row; input tiles (HDMI1, HDMI2, AV); settings entry; quick actions only if the probe finds them (battery, keystone, focus) | Home reads a cached snapshot. 1.7 GB RAM, 32-bit ARM. Nothing may stall the first frame. |
| Media shelf | Poster rows (trending, popular); watchlist; continue list (last 10); trailer action; where-to-watch with launchable and non-launchable providers; live-TV channel list grouped by group title; "no player" message; About data (TMDB notice) | AC-1: no network on the Home path. AC-3: no key means one setup card. AC-10: about +25 MB resident. |
| Home Assistant | Up to 8 tiles with live state; stale marker; second-OK confirm; re-link banner (410); `show_message` from HA | AC-2: HA down must not change Home. AC-8: no secret ever shown on screen. |

New states nobody has drawn yet: setup card, stale, confirm-armed, re-link banner, remote message, empty row, offline cache, provider launchable vs shown-only.

## 3. What the references teach

### Lounge (shipped, open source) — closest match to our feature set

- Idea: "the room is dark, the content is the light." Focus is a brighter tile that casts a tint, not a border.
- It already solves several of our states, so use it as a checklist:
  - **Two-press confirm** for risky actions: the row becomes "Yes, ..." in the error colour, a second OK acts, Back or 8 seconds cancels. This is our HA `confirm` tile (AC-6).
  - **Stale state:** a row note "Offline, showing what we have". This is our HA stale tile and the shelf offline cache.
  - **Hold-OK menu** beside the tile, with a caption under items whose effect isn't obvious.
  - **HA tiles show the live state** and take the device's own colour when on.
  - **Right sheet** 640 wide for details, centre card for code and confirm, bottom overlay for guides.
  - **Empty rows are not rendered.** No placeholders.
  - HDMI inputs show whether anything is plugged in.
- Type floor: 22 px at 1080p, no thin weights. Contrast at or above 4.5:1 for text.
- Costs we cannot pay: shader wallpaper, radial spill under each focus, 14 themes, per-artwork palette at index time. Its own "Lite" mode drops the shader, which says what it costs.

### Homebar (LG webOS) — closest match to a projector's use

- Home is a **bar over the picture**, not a full-screen menu. HOME brings it up, HOME or BACK removes it, the picture keeps playing.
- Inputs sit on the home row with the device name from CEC, custom icons, and a hold-OK edit mode.
- Three tile sizes, three text sizes, 24 or 12 hour clock, a layout that works at HD, FHD and UHD.
- Relevance: a projector is mostly used as a source switcher. Inputs first, then apps, is the right order.

### Projector Home (Android projectors)

- Tiles: apps, an **HDMI Input** tile, a **Keystone / Focus** tile, **Settings** (long-press for setup). Matches our probe-gated quick actions exactly. It shows keystone and focus belong on Home for a projector.

### Google Android TV guidance

- Design at 960x540 dp. Safe margin about 5% (48 dp sides, 27 dp top and bottom). 12 columns of 52 dp with 20 dp gutters. Assets target 1080p.
- Build dark. Roboto is the default; a distinct font only where it reads at a glance. No decorative fonts, no thin strokes.
- Layout templates we can reuse by name: Browse (rows), Right overlay, Centre overlay (decisions and urgent info), Bottom overlay, Alert, Content Details, Grid.
- Do not add many panels. Keep focus paths aligned with reading order.
- Content-based colour from artwork is the sanctioned way to get dynamic colour on TV (no wallpaper-based theming).

### Dribbble shots

- `TV App UI Design`: warm dark palette `#110B05 #453719 #6C6151 #638769 #916144 #B9BEB3 #9C9A57`; content first; quick access to apps, screen share, games. Shows a warm, low-saturation alternative to blue-black.
- `Nuvio`: indigo-black `#050407 #2B2155 #3E2BC3`; mobile remote with QR pairing. Not a TV UI. Useful only as a pattern for the pairing and provisioning step of HA setup (see section 5).
- Most Smart TV shots in the search are streaming-app screens, not launchers. Little to extract for inputs, HA or device status.

## 4. The projector problem the references do not address

[INFERENCE from the projector-contrast sources, not measured on the XK03H.] A projector cannot draw black. Ambient light and bounce light raise the floor, so near-black surface steps (for example `#120E27` against `#211A3E`) can merge into one grey wall. Lounge's palette depends on exactly those steps.

Consequences to decide on:
- Separation by **luminance gap or outline**, not by faint tint.
- Focus must survive a washed image: scale plus a high-contrast ring or fill, not glow alone.
- Text at the larger end: Lounge's 22 px floor is a minimum, not a target. No light weights.
- Overscan and keystone: keep the 5% safe margin, because a keystone-corrected image crops edges.
- Size and memory on the XK03H (1.7 GB, 32-bit): static gradients only, no blur, no video backgrounds, no per-focus shader.

## 5. Gaps no reference covers (we design these, from the spec)

- HA provisioning feedback. The launcher has no phone UI; provisioning is a host CLI over ADB. Home only needs a status chip and the re-link banner.
- "Shown but cannot launch" provider state in where-to-watch.
- A secrets-safe status screen: say "linked" and "last seen", never show a token or webhook id.
- A no-key setup card that explains how to add the TMDB token in `config.json`, without a text field on the TV.

## 6. Decisions needed before tokens are written

1. Visual direction (see form).
2. Default surface: tinted dark, true-black OLED style, or a high-contrast projector theme.
3. Brand: name and logo. None supplied. Per the skill, the name is set in plain type until a logo exists.
4. Font: Roboto (platform default, no extra weight in the APK) or a distinct pair.
5. Focus style: ring plus scale (robust on projector) or Lounge-style light-follows-focus (costly).
6. Home form: full-screen rows, or a bar over the picture (Homebar).

## 7. Round 2 — Behance in Chrome, alternatives, AI-era sources

Read 2026-12-19, after the first direction form.

### Behance and the AlternativeTo list

- AlternativeTo lists 12 Behance alternatives: DeviantArt, pixiv, ArtStation, 500px, UI.live, Dribbble, about.me, Layers, Cargo, Artgram, Artfol, foriio. Only Dribbble, UI.live and Layers are UI-design communities; the rest are art, photo or portfolio sites with no TV or launcher content. Dribbble is the only one used.
- Behance TV launcher work is **2017-2021 era and skeuomorphic**: a Fo-Fi concept (black starfield, rounded category tiles with photo fills), a red IPTV launcher (heavy brand logos, glass-outline tiles, red gradient wash), an IPTV channel strip (white logo cards on a grey photo). None addresses inputs, device state, smart-home tiles or AI.
- Behance searches for "smart tv ui" return streaming-app case studies (NWatch, STRICHKA, KS Stream, Kartina TV, tabii, Beryl). My first searches for projector, AI interface and spatial UI lost the query (Behance showed its default feed), and the retried queries were not read in full. **Not checked: Behance for projector or AI UI.** For this product Behance is weak on what was read.
- Dribbble `ambient interface` gave smart-home dashboards (a teal glass 'Synk Home' scene board, lighting and lamp control cards) and no TV launchers.

### AI-era interface sources (what actually informs the direction)

| Source | What it says | Use here |
|---|---|---|
| Kuznetsov, *Generative UI and the end of the interface as a place* (Nov 2026) | The interface becomes a result, not a place. "Generate the sentence, keep the grammar still." The screen turns into the receipt. Judgement and refusal are the scarce things. | Fixed grammar, a receipt line, few parts |
| Google design, *The Next Interface* (Gemini team) | Living layouts, ambient communication, motion that shows reasoning, restore human agency. | Calm motion, no spinner, no chat window |
| The Verge, *TV makers are taking AI too far* (Jan 2026) | AI on TVs is often obtrusive. | AI must be unobtrusive and optional |
| Smakosh, *Two days and $174 to give my Samsung TV a new home screen* (Oct 2026) | The easy part was six tiles. The hard part was returning to the launcher from an app. Background takes the colour of the focused tile. | Return-to-Home is a first-class state, not an afterthought |
| Sharma, *Foyer* offline assistant launcher (Nov 2026) | Router first, model second; the model returns a structured action; limits that ask, not forbid. | Where intelligence runs |

Prior art that exists, so "never done before" cannot be claimed for these: Lounge (Stage, focus light, Home Assistant rows, why-this line), Halo TV launcher (voice assistant), Foyer launcher (offline AI, TV and phone variants), Natural OS (generative phone launcher), Homebar (bar over the picture), Projector Home (HDMI, keystone, focus tiles).

### Contradictions found and resolved

`.tlk/features/2026-12-19-triz-ai-era-home/triz-ai-era-home.md`. Three physical contradictions: tile position must change and not change; intelligence must be present and absent from the device; surface contrast must be low and high. Recommended concepts: **Spine and Tip** (fixed positions plus one adaptive slot where focus lands), **Compass** (four directions with permanent meaning), **Settle at wake** (re-rank only at wake or return), **Compiled intelligence** (model off-device, plain JSON cards on it), **Receipt line** (every adaptive element says why), **Wall calibration** (one measured number drives the tokens).

### Fonts (checked against Google Fonts metadata, 2026-12-19)

The shelf defaults to `ru-RU`, so **Cyrillic is a hard requirement.** Two fonts the references use fail it.

| Family | Cyrillic | Axes | Note |
|---|---|---|---|
| Bricolage Grotesque, Figtree (Lounge's pair) | **no** | opsz,wdth,wght / wght | Rejected for this product |
| Atkinson Hyperlegible Next | **no** | wght | Rejected despite its legibility aim |
| Roboto Flex | yes | wght, wdth, opsz, **GRAD**, slnt and more | `GRAD` thickens strokes with no layout shift: the type half of wall calibration |
| Inter | yes | opsz, wght | Neutral, strong on screens |
| Golos Text | yes | wght | Designed for Russian first |
| Onest | yes | wght | Friendly, geometric |
| Unbounded | yes | wght | Wide display face, for numerals and titles only |
| Roboto (platform) | yes | wdth, wght | Zero APK weight |

### Names

Taken in the same space: **Foyer** (three launchers incl. one for TV), **Vesper** (two TV launchers), **Oriel** (oriel.tv, oriel.show), **Aureole** (Android app). Top-6 search results showed no launcher called **Halation**, **Throwlight** or **Alcove**; that is not a trademark or store check.

## 8. Voice, reopened (2026-12-19)

User decision: reopen Assist-on-voice-key as its own feature, `.tlk/features/2026-12-19-voice-assist/`. The home-assistant spec stays as approved. Design-system scope: the dissolving message card (C7) and its receipt, designed for both pushed messages and spoken replies.

Device facts from an ADB probe are in `docs/devices/xgimi-xk03h-aiolia.md` (Voice key probe). Short version: the key arrives as `KEYCODE_SEARCH`, nobody handles it today, and the remote carries no audio. Any microphone would be the projector's built-in one, which is unverified.

Design consequence: the voice surface cannot assume push-to-talk on the remote. It needs a "listening" state tied to a key tap, an explicit mic indicator, a timeout, and a "no microphone heard you" failure state.
