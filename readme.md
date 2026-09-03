# Spring Boot + browser-side hono/html HDA Demo

Hypermedia-Driven Application. This is the **browser-rendering** variant of the
Spring Boot / hono demo:

- **Spring Boot 4** (plain JDK 21) — `/uiroute/*` is a plain JSON API. Each endpoint
  returns the `{ "route": "...", "vm": { ... } }` envelope, not HTML.
- **hono/html templates run in the browser.** A small **htmx 4 extension** (`hono`,
  bundled to `static/js/hono/hx-hono.js`) intercepts every `/uiroute/*` response,
  runs the matching hono `html` template on the `vm`, and hands the fragment to htmx
  for the normal swap.
- **No GraalVM.** No Polyglot, no `Engine`/`Context` pool, no GraalVM JDK.

First paint is a hand-written static shell (`src/main/resources/static/index.html`)
served at `/`; its `#app` div does `hx-get="/uiroute/Page" hx-trigger="load"`.

Java stays the source of truth for VM shapes and the route/event-name enums —
`typescript-generator` and a gmavenplus Groovy script regenerate the `.ts` side on
every `mvn package` (`process-classes`).

## Development

- run `npm install` (only once)
- run `npm run watch` — rebuilds `static/js/hono/hx-hono.js` on any `.ts` change
- start the Spring Boot app with the `dev` profile
- point the browser to http://localhost:8080

`.ts` changes are picked up by `JsBundleWatcher` (dev profile), which pushes a
browser reload over SSE (`/dev-reload`). After a manual `npm run build`, hard-reload
(Ctrl+Shift+R) — browsers cache `hx-hono.js` aggressively.

## Build / release

`mvn package` only *copies* the current `hx-hono.js` into the jar — nothing in the
Maven build regenerates it. Release flow:

```sh
npm run build:prod && mvn package -DskipTests
```

`npm run build` is the readable build used by `watch` and the Playwright `webServer`;
`npm run build:prod` adds `--minify` (~12 KB → ~7.5 KB).
