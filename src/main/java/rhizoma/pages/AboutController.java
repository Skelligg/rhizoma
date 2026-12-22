package rhizoma.pages;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
class AboutController {

	private final PrivacyProperties properties;

	AboutController(PrivacyProperties properties) {
		this.properties = properties;
	}

	@GetMapping("/about")
	String about(Model model) {
		model.addAttribute("email", properties.email());
		return "pages/about";
	}

}
