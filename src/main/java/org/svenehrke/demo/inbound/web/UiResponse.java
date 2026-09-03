package org.svenehrke.demo.inbound.web;

/**
 * The `/uiroute/*` JSON envelope: `{"route":"PersonDetails","vm":{…}}`.
 * <p>
 * The route name travels with the data so the browser-side `hono` htmx extension
 * needs no extra header and no per-element attribute — the URL stays the only
 * place routes are named. Jackson serializes the runtime type of {@code vm} fine.
 */
public record UiResponse(String route, Object vm) {}
