# TypeScript ↔ Java Integration: Shared Route/Event Names and View Models

## The Problem

This application has two runtime contexts that both need to agree on the same things:

- **Java (Spring)** — `PersonUIController` dispatches on a route name, builds a view model as a
  Java record, and returns it wrapped in `UiResponse(route, vm)`; Spring MVC + Jackson serialize
  that to the `{ "route": "...", "vm": { ... } }` JSON envelope.
- **TypeScript (hono/html)** — running **in the browser** via the `hono` htmx 4 extension: looks
  the route name up in `routes.ts`'s `personRoutes` map and runs the matching template function
  with `vm`.

Without coordination, route/event-name strings and view-model shapes would be duplicated across
both sides. A typo in one place, or a field added to a view model on one side but not the other,
causes bugs that are hard to trace: an unknown-route 404, or `undefined` in a template from a
missing record property.

The solution: **Java is the single source of truth**, and the TypeScript side is generated from it
by two Maven plugins bound to the `process-classes` phase.

---

## What Is Shared

### 1. Route names and event names

`PersonUIController` dispatches `/uiroute/{name}` requests by matching `name` against the
`JTSPersonRouteName` enum (`Page`, `PersonDetails`, `PersonDetailsCard`, `PersonDetailsRow`,
`PersonTable`, `PersonRow`, `PersonEditor`). The same names are used as keys in `routes.ts`'s
`personRoutes` map on the browser side.

`JTSPersonEventName` (`PERSON_UPDATED`, `PersonDetailsRow_CloseCmd`,
`PersonEditor_CloseRequested`) names the `HX-Trigger` events and custom DOM events used in the
htmx/hyperscript choreography.

### 2. View models (VMs)

Each controller action builds a view-model Java record (`PersonPageModel`, `PersonTableModel`,
`PersonTableRowModel`, `PersonDetailModel`, `PersonEditModel`) and returns it wrapped in
`UiResponse(route, vm)`. The browser deserializes the JSON envelope and the matching hono template
uses the fields directly. If the Java record has a field `firstName` but the template accesses
`vm.first_name`, the render silently produces an empty value — both sides must use exactly the
same field names and types, which is why the TS types are generated rather than hand-written.

### 3. Mutation endpoint path templates

`HonoWebApiSharedConsts.HonoWebApiConsts` holds the two path templates used by
`PersonActionController`'s `@PutMapping`/`@DeleteMapping` (`PERSON = "/person/{id}"`,
`DELETE = "/delete"`). `routes.ts` needs these as runtime string values (not just types) to build
`hx-put`/`hx-delete` URLs, so they are generated separately from the VM types (see below).

---

## The Single Source of Truth: Java

- **View-model records** — hand-written Java records under
  `src/main/java/org/svenehrke/demo/inbound/web/*Model.java`.
- **`JTSPersonRouteName.java` / `JTSPersonEventName.java`** — plain Java enums.
- **`HonoWebApiSharedConsts.java`** — a nested-interface holder for the mutation path templates:

```java
public interface HonoWebApiSharedConsts {
    interface HonoWebApiConsts {
        String PERSON = "/person/{id}";
        String DELETE = "/delete";
    }
}
```

These constants are also used directly as compile-time constants in
`PersonActionController`'s `@PutMapping(HonoWebApiSharedConsts.HonoWebApiConsts.PERSON)` /
`@DeleteMapping(HonoWebApiSharedConsts.HonoWebApiConsts.DELETE)`, so the controller mapping and the
generated TS constant can never drift apart.

---

## The Code Generators (Maven, `process-classes` phase)

Both generators run automatically on every build that reaches `process-classes` (e.g.
`mvn compile` / `mvn package`) — there is no separate manual generation step. Both outputs are
git-ignored.

### 1. `cz.habarta.typescript-generator` — view models, route names, event names

Scans `org.svenehrke.demo.inbound.**.*Model` / `*VM` classes and the enums `JTSPersonRouteName` /
`JTSPersonEventName` (`mapEnum: asUnion`), and emits TypeScript interfaces plus string-union types
into `src/main/java/org/svenehrke/demo/inbound/web/generated/types/vm-types.d.ts`
(`outputFileType: declarationFile`).

**Example** — Java input:

```java
public record PersonTableRowModel(
    int id,
    String firstName,
    String lastName,
    String streetName
) {}
```

Generated TS (`vm-types.d.ts`):

```typescript
export interface PersonTableRowModel {
    id: number;
    firstName: string;
    lastName: string;
    streetName: string;
}
```

The `JTSPersonRouteName` enum becomes a string-union type the same way:

```typescript
export type JTSPersonRouteName = "Page" | "PersonDetails" | "PersonDetailsCard"
    | "PersonDetailsRow" | "PersonTable" | "PersonRow" | "PersonEditor";
```

This plugin only emits **types** — no runtime values, so it can't produce the mutation URL
templates that `routes.ts` needs to `.replace('{id}', …)` at runtime.

### 2. `gmavenplus` inline Groovy script — mutation URL constants

An inline Groovy script in `pom.xml` (needs `gmavenplus` 5.1.0 + `org.apache.groovy:groovy`
5.1.1 — older Groovy can't parse JDK 25 class files) reflects over
`HonoWebApiSharedConsts.HonoWebApiConsts` and writes
`generated/types/web-api-consts.ts`:

```typescript
// GENERATED from HonoWebApiSharedConsts.java by the gmavenplus script in pom.xml - do not edit.
export const HonoWebApiConsts = {
    PERSON: "/person/{id}",
    DELETE: "/delete",
} as const;
```

---

## How the Generated Code Is Used

### In Java

```java
@GetMapping("/uiroute/{name}")
public UiResponse uiroute(@PathVariable String name, @RequestParam(required = false) Integer id) {
    JTSPersonRouteName routeName = valueOf(name); // 404 if unknown
    Object vm = switch (routeName) {
        case Page -> new PersonPageModel(peopleService.personTableModel());
        case PersonDetails, PersonDetailsCard, PersonDetailsRow -> peopleService.personDetailModel(id);
        case PersonRow -> peopleService.personTableRowModel(id);
        case PersonEditor -> peopleService.personEditModel(id);
        default -> throw new IllegalStateException(/* dedicated endpoint instead */);
    };
    return new UiResponse(routeName.name(), vm);
}
```

`PersonTable` needs a `search` param instead of `id`, so it gets its own dedicated
`@GetMapping("/uiroute/PersonTable")` method — Spring MVC matches the literal path before the
`{name}` template, so both coexist.

### In TypeScript

`routes.ts` is the single map from route name to `{ url, render }`, keyed by the generated
`JTSPersonRouteName` union so a missing or misspelled entry is a compile error:

```typescript
import {JTSPersonRouteName} from "./generated/types/vm-types";
import {HonoWebApiConsts} from "./generated/types/web-api-consts";
import {RouteDefinition} from "./route-types";

type PersonRoutesMap = Record<JTSPersonRouteName, RouteDefinition>;

export const personRoutes = {
    PersonDetails: {
        url: (id: number) => `/uiroute/PersonDetails?id=${id}`,
        render: (vm: any) => PersonDetails(vm),
    },
    // ...
} satisfies PersonRoutesMap;

export const personActionUrls = {
    UpdatePerson: { url: (id: number) => HonoWebApiConsts.PERSON.replace('{id}', id + '') },
    Delete: { url: () => HonoWebApiConsts.DELETE },
} satisfies Record<string, ActionUrlDefinition>;
```

Every template function takes the generated VM type directly, e.g. `persondetails.ts` renders a
`PersonDetailModel` imported from `./generated/types/vm-types`. Event names are never written as
bare strings on the TS side either — `jtsperson.ts`'s `eventName(name: JTSPersonEventName)`
identity guard typechecks every event name against the generated union.

---

## Data Flow Summary

```
*Model.java (hand-written records)          JTSPersonRouteName.java, JTSPersonEventName.java (enums)
HonoWebApiSharedConsts.java (mutation URL templates)
        │
        │  mvn compile / mvn package  (process-classes phase)
        │  ├─ typescript-generator → generated/types/vm-types.d.ts       (interfaces + string unions)
        │  └─ gmavenplus Groovy     → generated/types/web-api-consts.ts  (runtime const)
        ▼
routes.ts                                    (personRoutes: Record<JTSPersonRouteName, RouteDefinition>)
  imports vm-types.d.ts types + web-api-consts.ts values
        │
        ▼
PersonUIController.java
  @GetMapping("/uiroute/{name}")
  switch (JTSPersonRouteName) → build *Model record → new UiResponse(route, vm)
        │
        │  JSON serialization (Jackson) → { "route": "PersonDetails", "vm": {...} }
        ▼
browser — hono htmx 4 extension (htmx_after_request hook, hx-hono.ts)
  { route, vm } = JSON.parse(ctx.text)
  ctx.text = render(route, vm)          // render.ts looks route up in personRoutes
        │
        ▼
persondetails.ts
  import type {PersonDetailModel} from "./generated/types/vm-types"
  export const PersonDetails = (vm: PersonDetailModel): HtmlResult => html`...`
```

---

## Build Integration

Generated files land in `src/main/java/org/svenehrke/demo/inbound/web/generated/types/` and are
git-ignored. Both plugins are bound to the `process-classes` phase in `pom.xml`, so they run
automatically on `mvn compile` / `mvn package` — there is no separate generation command and
nothing to remember to run by hand. Editing a `*Model.java` record, `JTSPersonRouteName`, or
`HonoWebApiSharedConsts` and rebuilding regenerates the TS types immediately; the TypeScript
compiler then flags any route, event name, or VM field that the `.ts` side hasn't been updated for.
