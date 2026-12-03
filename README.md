# GPS Form

Web app (PWA) that gets the phone's GPS location and opens a Google Form with the location question already filled in, using Google Forms' pre-filled links.

**Open it:** https://cijos.github.io/gps-form/ (source in `docs/`). On Android, Chrome ⋮ → *Add to Home screen* installs it like an app.

## Use a different form
1. In Google Forms: ⋮ → **Get pre-filled link** → type `X` in the location question → **Get link** → **Copy link**.
2. In the app: **Settings** → paste the link → Save. The app finds the field marked `X` itself.
3. **Copy setup link** makes a link that sets up any other phone with the same form in one tap.

If the form requires sign-in (e.g. *Limit to 1 response*), the form may not load inside the app. Use **Open full page** or Settings → Show form → Full page.
