# VENOM — 3D Serpent Arena (Web & PWA Edition)

A complete, responsive, zero-dependency 3D WebGL & Web Audio browser version of **VENOM — 3D Serpent Arena**, ready to host online for free and share via a single public link on WhatsApp, Facebook, Instagram, or anywhere.

## Included Files
- `index.html` — Responsive web app entry point, loading screen, HUD, modals, and PWA tags
- `css/style.css` — Dark emerald/cyan/gold Venom theme, responsive phone/tablet/desktop layout, safe-area support, local fonts
- `js/models.js` — Game modes, 5 3D arena themes, AI difficulty tiers, full cosmetic catalog, and `localStorage` persistence
- `js/physics.js` — Smooth spine physics, organic slither, food magnet pickup, smart AI opponents, fair collisions
- `js/renderer3d.js` — WebGL 3D renderer (scaled/pulse/molten shaders, fruits, coins, crowns/horns/halos, interactive 3D shop preview) + automatic 2D Canvas fallback
- `js/audio.js` — Web Audio API chill-arcade synth soundtrack + polyphonic SFX
- `js/app.js` — Game loop, multi-touch virtual joystick, swipe/mouse/WASD/arrow controls, pause/match-over modals, PWA install & link sharing
- `manifest.json` & `service-worker.js` — Installable Progressive Web App (PWA) with offline support
- `assets/` — Venom logo, app icons, and bundled typography

---

## 1. Fastest Way to Get a Shareable Public Link (Netlify Drop — 30 Seconds)
1. Go to [https://app.netlify.com/drop](https://app.netlify.com/drop) in your browser.
2. Drag and drop the **`web/`** folder (or extract `venom-web.zip` and drop the folder).
3. Netlify instantly gives you a live HTTPS link (e.g. `https://venom-arena-xyz.netlify.app`).
4. Share that link on WhatsApp, Facebook, Instagram, or Discord — anyone who taps it plays immediately in their phone or desktop browser with **no APK required**.

---

## 2. Publish on itch.io (Using `venom-web.zip`)
1. Log in to [https://itch.io](https://itch.io) and open **Dashboard -> Create new project**.
2. Set **Kind of project** to **HTML**.
3. Click **Upload files** and select **`venom-web.zip`** (from the project root).
4. Check **"This file will be played in the browser"**.
5. Under **Viewport dimensions**, set `960 x 540` (or enable **Mobile friendly** + **Fullscreen button** + **Automatically start on page load**).
6. Save and set visibility to **Public** — your `https://yourname.itch.io/venom` link is live!

---

## 3. Publish on GitHub Pages (Free Permanent HTTPS Link)
1. Create a GitHub repository (e.g. `venom-3d-arena`).
2. Upload the contents of the **`web/`** folder (`index.html`, `manifest.json`, `service-worker.js`, `css/`, `js/`, `assets/`) to the root of the `main` branch.
3. Open **Settings -> Pages** in the repository.
4. Under **Build and deployment**, choose **Deploy from a branch -> `main` -> `/ (root)`** and click **Save**.
5. After ~1 minute, GitHub gives you `https://<your-username>.github.io/venom-3d-arena/` — ready to share and install as a PWA!
