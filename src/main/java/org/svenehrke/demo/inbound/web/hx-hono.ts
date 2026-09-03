import { render } from "./render";

declare const htmx: any;

/**
 * The `hono` htmx 4 extension — the whole browser-side rendering layer.
 *
 * `/uiroute/*` now returns the JSON envelope `{ route, vm }` instead of an HTML
 * fragment. This extension runs the hono `html` templates in the browser to turn
 * that envelope back into the fragment htmx expects, so every swap downstream is
 * unchanged.
 *
 * htmx 4 extension facts (not htmx 2):
 *  - `htmx.registerExtension(name, obj)` — no `defineExtension` / `onEvent` /
 *    `transformResponse`.
 *  - hook key = event name with every `:` replaced by `_`
 *    (`htmx:config:request` → `htmx_config_request`).
 *  - extensions are global — every hook runs for every request regardless of
 *    `hx-ext`; `hx-ext="hono"` on <body> is documentation only.
 *  - hooks are dispatched synchronously — `htmx_after_request` cannot be async.
 *    Fine here: every component is synchronous, so `render()` returns a string.
 *  - `detail.ctx.text` = response body string; `detail.ctx.request.headers` is a
 *    plain object; `detail.ctx.response.headers` is a `Headers` object.
 */
htmx.registerExtension("hono", {
	// ⚠ htmx 4 hard-codes `Accept: text/html`. Spring MVC does content negotiation
	// against the controller's `produces` *before the handler runs*, so a
	// `text/html` Accept against the JSON-only `/uiroute/*` endpoint yields a bare
	// 406 and the page renders nothing. Ask for JSON; keep `text/html` as a q=0.9
	// fallback so error pages and the `HX-Redirect` target still negotiate normally.
	htmx_config_request: (_elt: Element, detail: any) => {
		detail.ctx.request.headers["Accept"] = "application/json, text/html;q=0.9";
	},

	// htmx 4's sanctioned place to rewrite the response body before the swap
	// (this is htmx 2's `transformResponse`).
	htmx_after_request: (_elt: Element, detail: any) => {
		const ctx = detail.ctx;
		const ct = ctx.response?.headers?.get?.("content-type") ?? "";
		if (!ct.includes("application/json")) return; // mutations, errors → leave alone
		if (!ctx.text) return;
		const { route, vm } = JSON.parse(ctx.text);
		ctx.text = render(route, vm); // hono html`…` runs here
	},
});
