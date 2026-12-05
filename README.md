# GPS Form

A small installable web app (PWA) for field staff. It reads the phone's GPS location and opens a Google Form with the location question **already filled in**. Nobody has to type or paste coordinates, and nothing needs to be built on Google's side.

**Open it:** https://cijos.github.io/gps-form/ (source in `docs/`). On Android, Chrome ⋮ → *Add to Home screen* installs it like an app.

## Tech stack

| Layer | Choice |
|---|---|
| App | Plain HTML, CSS and vanilla JavaScript (about 220 lines), no framework, no build step |
| Location | Browser Geolocation API (`watchPosition`, high accuracy) + Permissions API |
| Form | Google Forms **pre-filled links** (`viewform?usp=pp_url&entry.<id>=<value>`), shown in an iframe (`embedded=true`) or as the full page |
| Offline / install | Service worker (caches the app shell only) + web app manifest |
| Settings | `localStorage` |
| Hosting | GitHub Pages from the `docs/` folder |

## Architecture

```mermaid
sequenceDiagram
  participant U as Field worker
  participant A as GPS Form (PWA)
  participant G as Phone GPS
  participant F as Google Form
  U->>A: Open app
  A->>G: watchPosition(high accuracy)
  loop until accuracy ≤ target (default ±50 m)
    G-->>A: position + accuracy
    A-->>U: "Improving accuracy… ±N m"
  end
  A->>F: viewform?usp=pp_url&entry.ID=lat,lng
  F-->>U: Form with location filled in
  U->>F: Fill the rest, Submit
```

### How it works
- **Waiting for a good fix:** the app keeps the best position it has seen and uses it as soon as it is accurate enough (the target is adjustable, 5–1000 m). Meanwhile it shows progress, and the user can choose to use a weaker fix.
- **Location format:**
  - `lat,lng`
  - `lat, lng`
  - a Google Maps link
  - coordinates with the accuracy (`±12 m`)
- **Setting up any form without code:** the owner makes a Google Forms *pre-filled link* with `X` typed in the location question.
  - The app parses that link, finds the form ID and the `entry.<id>` whose value is `X`, and saves them.
  - **Copy setup link** produces a URL (`?form=…&fmt=…&acc=…&view=…`) that sets up any other phone in one tap.
- **Offline:** the service worker caches only the app's own files. The Google Form always loads live, so responses are never stale.
- **Fallback:** if the form requires sign-in (e.g. "limit to one response"), it can't load inside the iframe, so the app offers **Open full page**.

## Files

| Path | What |
|---|---|
| `docs/index.html` | App screen and settings |
| `docs/app.js` | GPS handling, pre-filled link parsing, setup links |
| `docs/sw.js` | Service worker (app shell cache) |
| `docs/manifest.webmanifest`, `docs/icons/` | Install metadata and icons |
