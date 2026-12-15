package rhizoma.frontpage;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import rhizoma.posts.Posts;

@Controller
class FrontPageController {

	private final Posts posts;

	FrontPageController(Posts posts) {
		this.posts = posts;
	}

	@GetMapping("/")
	String frontPage(Model model) {
		model.addAttribute("posts", posts.published());
		return "frontpage";
	}

}
