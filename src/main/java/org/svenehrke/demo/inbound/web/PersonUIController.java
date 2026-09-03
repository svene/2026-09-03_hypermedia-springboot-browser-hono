package org.svenehrke.demo.inbound.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.svenehrke.demo.core.PeopleService;

import static org.svenehrke.demo.inbound.web.JTSPersonRouteName.*;

@RestController
@RequestMapping(produces = MediaType.APPLICATION_JSON_VALUE)
public class PersonUIController {

	private final PeopleService peopleService;

	public PersonUIController(PeopleService peopleService) {
		this.peopleService = peopleService;
	}

	/**
	 * Handles every uiroute whose vm only ever depends on an (optional) {@code id}. A route needing
	 * different or additional parameters — like {@link #personTable} below — gets its own dedicated
	 * mapping instead of growing this method's signature; Spring MVC matches the literal path first,
	 * so the two coexist without ambiguity.
	 * <p>
	 * Returns the {@code {route, vm}} envelope as JSON; the browser-side {@code hono} htmx extension
	 * runs the hono template to produce the HTML fragment htmx swaps in.
	 */
	@GetMapping("/uiroute/{name}") // Java-HONO
	public UiResponse uiroute(@PathVariable String name, @RequestParam(name = "id", required = false) Integer id) {
		JTSPersonRouteName routeName;
		try {
			routeName = valueOf(name);
		} catch (IllegalArgumentException e) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown uiroute: " + name);
		}
		Object vm = switch (routeName) {
			case Page -> new PersonPageModel(peopleService.personTableModel());
			case PersonDetails, PersonDetailsCard, PersonDetailsRow
				-> peopleService.personDetailModel(id);
			case PersonRow -> peopleService.personTableRowModel(id);
			case PersonEditor -> peopleService.personEditModel(id);
			default -> throw new IllegalStateException(
				routeName + " is served by its own dedicated endpoint, not " + getClass().getSimpleName() + "#uiroute");
		};
		return new UiResponse(routeName.name(), vm);
	}

	@GetMapping("/uiroute/PersonTable") // Java-HONO
	public UiResponse personTable(@RequestParam(name = "search", required = false) String search) {
		return new UiResponse(PersonTable.name(), peopleService.peopleForSearch(search));
	}

}
