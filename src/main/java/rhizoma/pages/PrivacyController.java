package rhizoma.pages;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
@EnableConfigurationProperties(PrivacyProperties.class)
class PrivacyController {

	private final PrivacyProperties properties;

	PrivacyController(PrivacyProperties properties) {
		this.properties = properties;
	}

	@GetMapping("/privacy")
	String privacy(Model model) {
		model.addAttribute("privacy", properties);
		return "pages/privacy";
	}

}
