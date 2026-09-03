# Information for Developers

currently this is WIP. More notes written down than real documentation

## Internal architecture notes

### Generate TS from Java (VM types)

> History: an earlier version generated Java *from* TS (`javagen/generate-java-from-hono.ts`).
> That direction was reversed — Java is now the source of truth and the
> `cz.habarta.typescript-generator` Maven plugin generates the TS. The `javagen/` folder is gone.

- View-model types (`PersonPageModel`, `PersonTableModel`, `PersonDetailModel`, ...) are hand-written
  Java records/classes under `src/main/java/org/svenehrke/demo/inbound/web/`, and are the single
  source of truth.
  - Controllers create these Java records and return them wrapped in `UiResponse(route, vm)`;
    Spring MVC + Jackson serialize that to the `{ "route": "...", "vm": { ... } }` JSON envelope.
    The browser (`hono` htmx extension) deserializes it and runs the matching hono template.
- The `cz.habarta.typescript-generator` Maven plugin (bound to `process-classes` in `pom.xml`) scans
  `org.svenehrke.demo.inbound.**.*Model` / `*VM` and also the enums `JTSPersonRouteName` and
  `JTSPersonEventName`, and generates matching TS interfaces + union types into\
  `src/main/java/org/svenehrke/demo/inbound/web/generated/types/vm-types.d.ts`
  (gitignored — regenerated on every build that reaches `process-classes`, e.g. `mvn package`).
- `.ts` components import the generated types directly, e.g.\
  `import {PersonDetailModel} from "./generated/types/vm-types";` and, via `jtsperson.ts`'s
  `eventName()` guard, `JTSPersonEventName`.
  - TODO: rename `...Model` as `...VM`.
- typescript-generator only emits *types*. The two mutation endpoint path templates
  (`HonoWebApiSharedConsts.java`: `PERSON = "/person/{id}"`, `DELETE = "/delete"`) are needed as
  runtime string values on the TS side, so a small **inline Groovy script in `pom.xml`**
  (`gmavenplus-plugin`, also bound to `process-classes`) reflects over
  `HonoWebApiSharedConsts.HonoWebApiConsts` and writes\
  `generated/types/web-api-consts.ts` (`export const HonoWebApiConsts = { … } as const`), which
  `routes.ts` imports for `personActionUrls`. Same Java constants are used in
  `PersonActionController`'s `@PutMapping` / `@DeleteMapping` (compile-time constants), so nothing is
  hand-synced. Needs `gmavenplus` 5.1.0 + `org.apache.groovy:groovy` 5.1.1 (older Groovy can't parse
  JDK 25 class files).

### Generate the browser bundle (hono/html templates)

- The `.ts` components render HTML with hono's `html` tagged-template function
  (`import {html} from "hono/html"`), not with JSX. Each component is a plain function
  `(vm: SomeModel): HtmlResult => html`...`` where `HtmlResult = ReturnType<typeof html>`
  (see `route-types.ts`). `tsconfig.json` sets no `jsx` / `jsxImportSource`.
- started by invoking `npm run build`...
- ... which runs:\
`esbuild src/main/java/org/svenehrke/demo/inbound/web/hx-hono.ts --bundle --platform=browser --format=iife --outfile=src/main/resources/static/js/hono/hx-hono.js`
- A single browser IIFE (`static/js/hono/hx-hono.js`, git-ignored) is produced from the `.ts` files
  and served at `/js/hono/hx-hono.js`. It is **not** run in the JVM — there is no GraalVM anymore.
- **`hx-hono.ts`** is the esbuild entry: it imports the local `render` and calls
  `htmx.registerExtension("hono", …)` with two hooks —
  `htmx_config_request` (force `Accept: application/json, text/html;q=0.9` so Spring's content
  negotiation doesn't 406 the JSON-only `/uiroute/*`) and `htmx_after_request`
  (`JSON.parse(ctx.text)` → `{ route, vm }`, then `ctx.text = render(route, vm)` before the swap).
- **`render.ts`** doesn't dispatch itself — it looks `route` up in `routes.ts`'s `personRoutes` map
  and calls that entry's `render(vm)`:
````ts
import {html} from 'hono/html';
import {personRoutes} from "./routes";
import {RouteDefinition} from "./route-types";

export function render(route: string, vm: unknown): string {
  const defs = personRoutes as Record<string, RouteDefinition>;
  const def = defs[route];
  return String(def ? def.render(vm) : html`<div>ROUTE '${route}' NOT FOUND</div>`);
}
````
- **Why the `String(...)` at the boundary matters:** the per-route `render` functions return
  `HtmlResult` (a boxed `HtmlEscapedString`, possibly a `Promise`). `String(...)` collapses that
  union to a primitive and runs hono's stringify phase (resolving deferred escaping callbacks).
  Rule of thumb: `HtmlResult` everywhere inside the components, stringify exactly once in `render.ts`.
- Adding a new route means: add the `JTSPersonRouteName` value (Java enum, regenerated into
  `vm-types.d.ts`), wire it into `PersonUIController.java`, and add its entry to `personRoutes` in
  `routes.ts` (the `satisfies Record<JTSPersonRouteName, RouteDefinition>` makes a missing entry a
  type error).

#### dev vs. prod build (minification)

- `npm run build` — readable output. Used by `watch` and the Playwright `webServer`.
- `npm run build:prod` — reuses `build` and adds `--minify` (~12 KB → ~7.5 KB, ~2.5 KB gzipped).
  `esbuild --minify` is safe here: it does **not** rename object-literal keys or string literals,
  so `registerExtension("hono", …)` and the hook names `htmx_config_request` / `htmx_after_request`
  survive verbatim, and the template-literal HTML is untouched.
- `mvn package` only *copies* the current `hx-hono.js` into `target/classes/static/…` — nothing in
  the Maven build regenerates it. So the release flow is
  `npm run build:prod && mvn package -DskipTests`; the `Dockerfile`'s frontend stage runs
  `build:prod`.
- Plain **JDK 21+** is enough — no GraalVM JDK.

### Live reload for the browser
During development the browser should automatically refresh when one of the .ts files is changed.

This is achieved by using a SSE connection (see `DevReloadSSE.java`) which is
triggered by `JsBundleWatcher` whenever the `hx-hono.js` bundle changes. There is no server-side JS
engine, so the watcher only calls `devReloadSSE.broadcastReload()` — nothing to re-init.

`static/index.html` loads `dev.js`, which listens to those SSE events:
````js
new EventSource("/dev-reload")
  .addEventListener("reload", () => {
    console.log("Reload triggered");
    location.reload();
    }
  );
````

Note: `spring-boot-devtools` is still used for JVM-level restart-on-change (see
`application-dev.properties`), but its own browser livereload feature is disabled
(`spring.devtools.livereload.enabled=false`) since it is superseded by the SSE mechanism above.
`spring.devtools.restart.exclude=static/js/hono/**` keeps an IDE copying the rebuilt bundle onto
the classpath from triggering a full JVM restart.

⚠ Browsers HTTP-cache `hx-hono.js` aggressively. After a manual `npm run build`, a plain refresh may
still serve the stale script — hard-reload (Ctrl+Shift+R). Playwright is unaffected (fresh context
per run).

## 2026-07-26

generation Java -> TS (pom:xml)
- *Model.java,*VM.java -> vm-types.d.ts (interfaces)
- JTSPersonRouteName -> vm-types.d.ts (union type)
- JTSPersonEventName -> vm-types.d.ts (union type)

PersonUIController uses
- JTSPersonRouteName for dispatching to TS rendering
- *Model to create VMs for TS side

PersonActionController uses
- JTSPersonEventName to send HTTP-response events

TS-components use
- vm-types/*Model for VMs
- vm-types/JTSPersonEventName to send events inside the UI

TS-routing (routes.ts) uses
- vm-types/JTSPersonRouteName for route definitions
