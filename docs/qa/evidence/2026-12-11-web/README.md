# Built web image visual evidence

Captured from the locally built `netsentinel-web` Nginx image with Microsoft Edge through Playwright on 2026-12-11. The review container was bound to loopback at `127.0.0.1:25180`; it served the production build behind Nginx, not the Vite development server.

| File | Route / viewport | What the screenshot proves |
|---|---|---|
| `screenshots/nginx-final-home-1440x1000.png` | `/`, 1440 x 1000 | Built public landing page loaded; declared topology illustration explicitly says it is not a live status view. |
| `screenshots/nginx-final-home-320x844.png` | `/`, 320 x 844 | Built public landing page reflowed at a narrow mobile viewport. |
| `screenshots/nginx-final-home-360x844.png` | `/`, 360 x 844 | Built public landing page reflowed at a common mobile viewport. |
| `screenshots/nginx-final-home-390x844.png` | `/`, 390 x 844 | Built public landing page reflowed to a mobile viewport. |
| `screenshots/nginx-final-login-1440x1000.png` | `/login`, 1440 x 1000 | Built login form loaded with no prefilled identity. The screenshot was captured before the asynchronous offline notice appeared; it does not prove successful authentication. |
| `screenshots/nginx-final-login-unavailable-1440x1000.png` | `/login`, 1440 x 1000 | Built login page displayed the authentication-service-unavailable notice because this static-route review container had no reachable backend. It does not prove successful authentication. |

All six images were visually inspected after capture. They do not prove authenticated console behavior, complete responsive coverage, accessibility conformance, route completeness, or browser compatibility beyond this Edge run.

## Updated source capture — 2026-12-11

After the session/mode/error-state copy corrections, the web image was rebuilt with the correct `apps/web` build context and served through Nginx at `127.0.0.1:25181`. The image manifest digest was `sha256:eafeb4d6147e2a41c83bfc6b119375f2f520b401c97bb25df63c781cc633acdf`. Nginx syntax and the `/`, `/login`, `/healthz` (200) and `/ml/api/v1/ready` (404) routes were checked. The review container had a loopback-only placeholder `backend` host entry so Nginx could start; no API backend was connected, therefore this did not test proxied requests or authentication.

Current-source captures were made with Microsoft Edge via Playwright and visually inspected:

| File | Route / viewport | Evidence |
|---|---|---|
| `screenshots/nginx-current-home-1440x1000.png` | `/`, 1440 x 1000 | Current Nginx build; the topology art is explicitly labeled illustrative and not live. |
| `screenshots/nginx-current-home-320x844.png` | `/`, 320 x 844 | Current Nginx build at narrow mobile width; no visible horizontal overflow in the captured viewport. |
| `screenshots/nginx-current-home-390x844.png` | `/`, 390 x 844 | Current Nginx build at common mobile width. |
| `screenshots/nginx-current-login-1440x1000.png` | `/login`, 1440 x 1000 | Current Nginx build; empty credentials and no default admin identity. Successful login is not tested. |

The existing 360px landing and login-unavailable views are from the prior Nginx build. This remains static public-page evidence only, not authenticated-console or full browser acceptance evidence.

## Current local preview

The earlier capture used `http://127.0.0.1:25181`, image digest `sha256:f5295f68ebcc1bffc62b7f995fe9cbbd60e465c42189e06187d315a0190465c4`.

## Latest exact-source capture â€” 2026-12-11

The current web source was rebuilt into Nginx image `sha256:af168c52252e372e9c9e32f14d4a435b6ace3a96f5fb30c94188c6b8ccaad8d2` and served by `netsentinel-preview-web-final` at `http://127.0.0.1:25183`, loopback-bound with a 128 MiB cap and no volumes. Nginx syntax and static route codes are recorded in `docs/qa/evidence/2026-12-11-runtime/current-source-nginx-routes-2026-12-11.txt`. The backend is not connected, so login authentication and console data are unavailable.

| File | Route / viewport | Evidence |
|---|---|---|
| `screenshots/landing-1440-current.png` | `/`, 1440 x 1000 | Full public landing page on the current image; inspected visually. |
| `screenshots/landing-390-current.png` | `/`, 390 x 844 | Full responsive public page at mobile width; inspected visually. |
| `screenshots/landing-320-current.png` | `/`, 320 x 844 | Narrow mobile page; visible content reflows without horizontal clipping in the capture. |
| `screenshots/login-1440-current.png` | `/login`, 1440 x 1000 | Empty sign-in form on current image; no successful authentication is implied. |

Screenshots were taken with Microsoft Edge through the Playwright CLI and inspected. They do not cover authenticated pages, other browsers or full accessibility acceptance.

Image byte counts and SHA-256 checksums are listed in [`current-screenshots.json`](current-screenshots.json).
