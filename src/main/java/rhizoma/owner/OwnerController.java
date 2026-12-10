package rhizoma.owner;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
class OwnerController {

	@GetMapping("/login")
	String login() {
		return "owner/login";
	}

	/** The owner's desk: where writing and looking after the site start. */
	@GetMapping("/write")
	String desk() {
		return "owner/desk";
	}

}
