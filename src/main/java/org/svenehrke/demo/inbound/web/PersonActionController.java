package org.svenehrke.demo.inbound.web;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.*;
import org.svenehrke.demo.core.PeopleService;

import java.util.List;

import static org.svenehrke.demo.inbound.web.HTMXConsts.HX_REDIRECT;

@RestController
public class PersonActionController {

	private final PeopleService peopleService;

	public PersonActionController(PeopleService peopleService) {
		this.peopleService = peopleService;
	}

	@PutMapping(HonoWebApiSharedConsts.HonoWebApiConsts.PERSON) // Java-HONO
	public void updatePerson(@PathVariable int id, PersonEditModel personEditModel, HttpServletResponse response) {
		peopleService.updatePerson(id, personEditModel);
		response.setHeader(HTMXConsts.HX_TRIGGER, """
			{"%s": {"id": %d}}\
			""".formatted(JTSPersonEventName.PERSON_UPDATED.name(), id));
	}
	@DeleteMapping(HonoWebApiSharedConsts.HonoWebApiConsts.DELETE) // Java-HONO
	public void deleteRows(@RequestParam List<Integer> selection, HttpServletResponse response) {
		peopleService.deleteByIds(selection);
		// redirect to the static shell, not the JSON endpoint (which would dump JSON in the address bar)
		response.setHeader(HX_REDIRECT, "/");
	}

}
