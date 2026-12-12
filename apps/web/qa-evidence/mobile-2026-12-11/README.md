# Public-route mobile QA

Run date: 2026-12-11. This evidence covers the production Vite build served by `vite preview`, not the Nginx/Compose path.

## Results

- `npm run test -- --run`: **10 files, 25 tests passed**, exit 0 (run sequentially after the build).
- `npm run build`: exit 0.
- `node qa-evidence/mobile-2026-12-11/capture.mjs`: exit 0. Microsoft Edge file version `158.0.4370.61` (user-agent token: `Edg/158.0.0.0`).
- `/` and `/login` were checked at 320×844, 360×844, and 390×844. On all six route/viewport combinations, document and body `scrollWidth` equalled viewport width.
- Public menu button and links measured 44 CSS pixels high. Browser Tab input moved focus from the toggle to the first nav link; Escape closed the menu and returned focus to the toggle at all three widths.
- With `prefers-reduced-motion: reduce` emulated, computed transition/animation durations were `1e-05s` and root `scroll-behavior` was `auto`.
- `results.json` contains the raw browser measurements. `home-*.png` and `login-*.png` are real full-page PNG captures from that browser run.

## Reproduction

From `apps/web`:

```powershell
npm run build
npm run test -- --run
npm run preview -- --host 127.0.0.1 --port 15181 --strictPort
```

In a separate PowerShell session, start the installed Edge headless browser with a local DevTools endpoint, then run the capture script from `apps/web`:

```powershell
$edgeArgs = @('--headless=new','--disable-gpu','--no-first-run','--no-default-browser-check','--remote-debugging-port=9223','--user-data-dir=C:\Users\karka\AppData\Local\Temp\netsentinel-edge-qa','about:blank')
Start-Process -FilePath 'C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe' -ArgumentList $edgeArgs -WindowStyle Hidden
node qa-evidence/mobile-2026-12-11/capture.mjs
```

## Limits

The preview server serves the built frontend and does not connect to the backend or Nginx. This run therefore verifies public route rendering, viewport overflow, public-menu keyboard behavior, and reduced-motion CSS. It does not verify authentication, authenticated console routes, API availability, screen-reader behavior, Firefox/WebKit, 200% zoom, or Nginx/Compose behavior. `@oai/sky` could not enumerate apps because its native pipe was unavailable; the browser check used Edge’s local DevTools Protocol instead.

An earlier test invocation ran concurrently with the build and failed to start 10 Vitest workers before executing tests. The recorded passing suite is the subsequent standalone run; the initial failure remains reported here.
