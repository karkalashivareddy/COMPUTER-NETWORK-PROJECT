import fs from "node:fs";
import { fileURLToPath } from "node:url";

const evidenceDir = fileURLToPath(new URL(".", import.meta.url));
const cdpUrl = "http://127.0.0.1:9223/json/list";
const appUrl = "http://127.0.0.1:15181";
const pages = await fetch(cdpUrl).then((response) => response.json());
const page = pages.find((candidate) => candidate.type === "page");
if (!page?.webSocketDebuggerUrl) throw new Error("No inspectable Edge page target on port 9223.");

const socket = new WebSocket(page.webSocketDebuggerUrl);
await new Promise((resolve, reject) => {
  socket.addEventListener("open", resolve, { once: true });
  socket.addEventListener("error", reject, { once: true });
});

let nextId = 0;
const pending = new Map();
socket.addEventListener("message", (event) => {
  const message = JSON.parse(String(event.data));
  if (!message.id) return;
  const request = pending.get(message.id);
  if (!request) return;
  pending.delete(message.id);
  if (message.error) request.reject(new Error(JSON.stringify(message.error)));
  else request.resolve(message.result);
});

function cdp(method, params = {}) {
  const id = ++nextId;
  return new Promise((resolve, reject) => {
    pending.set(id, { resolve, reject });
    socket.send(JSON.stringify({ id, method, params }));
  });
}

async function evaluate(expression) {
  const response = await cdp("Runtime.evaluate", {
    expression,
    returnByValue: true,
    awaitPromise: true,
  });
  if (response.exceptionDetails) throw new Error(response.exceptionDetails.text);
  return response.result?.value;
}

const delay = (milliseconds) => new Promise((resolve) => setTimeout(resolve, milliseconds));
await cdp("Page.enable");
await cdp("Runtime.enable");
await cdp("Emulation.setEmulatedMedia", {
  media: "screen",
  features: [{ name: "prefers-reduced-motion", value: "reduce" }],
});

const report = {
  runId: "mobile-2026-12-11",
  browser: await evaluate("navigator.userAgent"),
  viewportHeight: 844,
  emulatedReducedMotion: true,
  routes: [],
};

for (const width of [320, 360, 390]) {
  await cdp("Emulation.setDeviceMetricsOverride", {
    width,
    height: 844,
    deviceScaleFactor: 1,
    mobile: true,
    screenWidth: width,
    screenHeight: 844,
  });

  for (const route of ["/", "/login"]) {
    await cdp("Page.navigate", { url: `${appUrl}${route}` });
    await delay(1500);

    const pageState = await evaluate(`(() => {
      const root = document.documentElement;
      const body = document.body;
      const menu = document.querySelector('.site-menu-toggle');
      const motionNode = menu || document.querySelector('.auth-card') || body;
      const motion = getComputedStyle(motionNode);
      return {
        title: document.title,
        width: innerWidth,
        rootClientWidth: root.clientWidth,
        rootScrollWidth: root.scrollWidth,
        bodyScrollWidth: body.scrollWidth,
        horizontalOverflow: root.scrollWidth > innerWidth || body.scrollWidth > innerWidth,
        mainLandmark: Boolean(document.querySelector('main')),
        menuButton: menu ? { width: menu.getBoundingClientRect().width, height: menu.getBoundingClientRect().height } : null,
        reducedMotionMatches: matchMedia('(prefers-reduced-motion: reduce)').matches,
        computedTransitionDuration: motion.transitionDuration,
        computedAnimationDuration: motion.animationDuration,
        scrollBehavior: getComputedStyle(root).scrollBehavior,
        authForm: Boolean(document.querySelector('.auth-card')),
      };
    })()`);

    const screenshotHeight = await evaluate("Math.min(12000, Math.max(844, document.documentElement.scrollHeight))");
    const screenshot = await cdp("Page.captureScreenshot", {
      format: "png",
      fromSurface: true,
      captureBeyondViewport: true,
      clip: { x: 0, y: 0, width, height: screenshotHeight, scale: 1 },
    });
    const screenshotName = `${route === "/" ? "home" : "login"}-${width}.png`;
    fs.writeFileSync(`${evidenceDir}/${screenshotName}`, Buffer.from(screenshot.data, "base64"));

    let keyboard = null;
    if (route === "/") {
      await evaluate(`(() => {
        const toggle = document.querySelector('.site-menu-toggle');
        toggle.focus();
        toggle.click();
      })()`);
      const opened = await evaluate(`({
        expanded: document.querySelector('.site-menu-toggle').getAttribute('aria-expanded'),
        focusIsToggle: document.activeElement === document.querySelector('.site-menu-toggle'),
        linkHeights: [...document.querySelectorAll('.site-nav a')].map((link) => Math.round(link.getBoundingClientRect().height)),
      })`);
      await cdp("Input.dispatchKeyEvent", {
        type: "rawKeyDown",
        key: "Tab",
        code: "Tab",
        windowsVirtualKeyCode: 9,
      });
      await cdp("Input.dispatchKeyEvent", {
        type: "keyUp",
        key: "Tab",
        code: "Tab",
        windowsVirtualKeyCode: 9,
      });
      const tabFocus = await evaluate(`({
        label: document.activeElement.innerText.trim(),
        href: document.activeElement.getAttribute('href'),
      })`);
      await cdp("Input.dispatchKeyEvent", {
        type: "rawKeyDown",
        key: "Escape",
        code: "Escape",
        windowsVirtualKeyCode: 27,
      });
      await cdp("Input.dispatchKeyEvent", {
        type: "keyUp",
        key: "Escape",
        code: "Escape",
        windowsVirtualKeyCode: 27,
      });
      const closed = await evaluate(`({
        expanded: document.querySelector('.site-menu-toggle').getAttribute('aria-expanded'),
        focusReturned: document.activeElement === document.querySelector('.site-menu-toggle'),
      })`);
      keyboard = { opened, tabFocus, closed };
    }

    report.routes.push({
      route,
      viewport: `${width}x844`,
      ...pageState,
      keyboard,
      screenshot: screenshotName,
    });
  }
}

fs.writeFileSync(`${evidenceDir}/results.json`, JSON.stringify(report, null, 2));
console.log(JSON.stringify(report, null, 2));
socket.close();
