package rhizoma.posts;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.server.ResponseStatusException;

@Controller
class PostController {

	private final Posts posts;

	private final List<PostPageSection> sections;

	PostController(Posts posts, List<PostPageSection> sections) {
		this.posts = posts;
		this.sections = sections;
	}

	@GetMapping("/posts/{slug}")
	String post(@PathVariable String slug, Model model, HttpServletRequest request) {
		PublishedPost post = posts.publishedBySlug(slug)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
		model.addAttribute("post", post);
		model.addAttribute("previous", posts.previous(post).orElse(null));
		model.addAttribute("next", posts.next(post).orElse(null));
		sections.forEach(section -> section.addTo(post, model, request));
		return "post";
	}

	/** Opens a published post chosen at random, or the front page when there is none. */
	@GetMapping("/random")
	String random() {
		return posts.randomSlug().map(slug -> "redirect:/posts/" + slug).orElse("redirect:/");
	}

}
