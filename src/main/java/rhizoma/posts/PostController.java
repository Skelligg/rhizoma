package rhizoma.posts;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.server.ResponseStatusException;

@Controller
class PostController {

	private final Posts posts;

	PostController(Posts posts) {
		this.posts = posts;
	}

	@GetMapping("/posts/{slug}")
	String post(@PathVariable String slug, Model model) {
		PublishedPost post = posts.publishedBySlug(slug)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
		model.addAttribute("post", post);
		return "post";
	}

}
