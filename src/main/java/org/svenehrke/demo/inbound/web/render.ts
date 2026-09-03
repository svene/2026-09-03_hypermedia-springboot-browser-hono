import {html} from 'hono/html';
import {personRoutes} from "./routes";
import {RouteDefinition} from "./route-types";

/**
 * Dispatches a `{ route, vm }` envelope (already `JSON.parse`d by the `hono`
 * extension) to the matching `personRoutes` entry and returns an HTML string.
 *
 * Keep the `String(...)`: the route `render` functions return an `HtmlResult`
 * (`HtmlEscapedString | Promise<HtmlEscapedString>`), i.e. a boxed `new String`.
 * `String(...)` collapses that union to a primitive and runs hono's stringify
 * phase (which resolves deferred escaping callbacks). So: `HtmlResult` everywhere
 * inside the .ts components, stringify exactly once here at the boundary — the
 * extension hands htmx a plain `string`.
 */
export function render(route: string, vm: unknown): string {
	const defs = personRoutes as Record<string, RouteDefinition>;
	const def = defs[route];
	return String(def ? def.render(vm) : html`<div>ROUTE '${route}' NOT FOUND</div>`);
}
