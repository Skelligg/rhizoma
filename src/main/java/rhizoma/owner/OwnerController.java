package rhizoma.owner;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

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

	/**
	 * Switches between the owner's view and seeing the site as a reader does, then returns to
	 * the page the switch was pressed on.
	 */
	@PostMapping("/write/view")
	String switchView(@RequestParam String as, @RequestParam(defaultValue = "/") String back,
			HttpServletRequest request) {
		request.getSession().setAttribute(OwnerView.READER_VIEW, "reader".equals(as));
		// Only a path on this site: never "//other.site", which browsers read as another site.
		boolean local = back.startsWith("/") && !back.startsWith("//") && !back.startsWith("/\\");
		return "redirect:" + (local ? back : "/");
	}

}
