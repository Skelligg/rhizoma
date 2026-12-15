package rhizoma.frontpage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import rhizoma.posts.Posts;

@Controller
class FrontPageController {

	private final Posts posts;

	/** Emails go out only once an email service is set up. Until then the sign-up box says so. */
	private final boolean emailsStarted;

	FrontPageController(Posts posts, @Value("${spring.mail.host:}") String mailHost) {
		this.posts = posts;
		this.emailsStarted = !mailHost.isBlank();
	}

	@GetMapping("/")
	String frontPage(Model model) {
		model.addAttribute("posts", posts.published());
		model.addAttribute("emailsStarted", emailsStarted);
		return "frontpage";
	}

}
