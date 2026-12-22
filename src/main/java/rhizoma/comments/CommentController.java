package rhizoma.comments;

import java.net.URI;
import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import rhizoma.comments.CommentService.Outcome;
import rhizoma.owner.OwnerView;
import rhizoma.posts.Posts;
import rhizoma.posts.PublishedPost;

@Controller
class CommentController {

	private final CommentService comments;

	private final CommentForms forms;

	private final CommentLimits limits;

	private final Posts posts;

	CommentController(CommentService comments, CommentForms forms, CommentLimits limits, Posts posts) {
		this.comments = comments;
		this.forms = forms;
		this.limits = limits;
		this.posts = posts;
	}

	/**
	 * A comment sent from the form under a post. Bots that fill in the hidden field or send the
	 * form too quickly are sent back to the post as if it had worked, so they learn nothing.
	 */
	@PostMapping("/posts/{slug}/comments")
	String comment(@PathVariable String slug, @RequestParam(defaultValue = "") String body,
			@RequestParam(required = false) String started, @RequestParam(defaultValue = "") String website,
			@RequestHeader(name = "X-Requested-With", required = false) String inPlace, HttpServletRequest request,
			HttpServletResponse response, Model model) {
		PublishedPost post = posts.publishedBySlug(slug)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
		if (!fromThisSite(request)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN);
		}
		boolean owner = OwnerView.isOwner();
		if (!owner) {
			if (!website.isEmpty()) {
				return "redirect:/posts/" + slug;
			}
			switch (forms.check(started)) {
				case TOO_FAST -> {
					return "redirect:/posts/" + slug;
				}
				case INVALID -> {
					return problem(post, body, "Something went wrong with the form. Please send it again.", inPlace,
							response, model);
				}
				case FINE -> {
				}
			}
			if (!limits.tryRecord(request.getRemoteAddr())) {
				return problem(post, body,
						"This address has sent several comments in a short time. Please try again later.", inPlace,
						response, model);
			}
		}
		Optional<String> token = owner ? Optional.empty() : CommenterCookie.token(request);
		boolean saved = false;
		Outcome outcome;
		try {
			outcome = comments.comment(post.id(), token, body, owner);
			saved = outcome instanceof Outcome.Saved;
		}
		finally {
			// Only comments that were saved count against the limit.
			if (!owner && !saved) {
				limits.giveBack(request.getRemoteAddr());
			}
		}
		return switch (outcome) {
			case Outcome.Refused refused -> problem(post, body, refused.message(), inPlace, response, model);
			case Outcome.Saved comment -> {
				if (comment.newToken() != null) {
					CommenterCookie.set(comment.newToken(), request, response);
				}
				yield comment.held() ? "redirect:/posts/" + slug + "?held=1#comments"
						: "redirect:/posts/" + slug + "#comment-" + comment.id();
			}
		};
	}

	@GetMapping("/write/comments")
	String desk(Model model) {
		model.addAttribute("held", comments.held());
		model.addAttribute("recent", comments.recent(50));
		return "comments/desk";
	}

	@PostMapping("/write/comments/{id}/approve")
	String approve(@PathVariable long id, @RequestParam(name = "back", defaultValue = "") String back) {
		comments.approve(id);
		return back(back);
	}

	@PostMapping("/write/comments/{id}/delete")
	String delete(@PathVariable long id, @RequestParam(name = "back", defaultValue = "") String back) {
		comments.delete(id);
		return back(back);
	}

	/**
	 * A refused comment. Without JavaScript the reader gets a page with the message and their text
	 * in the form again. comments.js sends the form with the header {@code X-Requested-With}; it
	 * then gets only the message, which it shows above the form, and a new form start in the
	 * header {@code X-Comment-Started}, because a start that was refused once stays refused. The
	 * new start may be sent at once: correcting a word can take less time than the bot check asks.
	 */
	private String problem(PublishedPost post, String body, String message, String inPlace,
			HttpServletResponse response, Model model) {
		String started = forms.startedLongEnoughAgo();
		model.addAttribute("post", post);
		model.addAttribute("body", body);
		model.addAttribute("message", message);
		model.addAttribute("commentStarted", started);
		if (inPlace != null) {
			response.setHeader("X-Comment-Started", started);
			return "comments/problem :: message";
		}
		return "comments/problem";
	}

	/** Back to the post the owner came from, or to the comments desk. */
	private static String back(String slug) {
		return slug.matches("[a-z0-9-]{1,120}") ? "redirect:/posts/" + slug + "#comments" : "redirect:/write/comments";
	}

	/**
	 * Browsers say which site a form was sent from. A comment sent from another site's page is
	 * refused, so no other site can make a visitor's browser comment here.
	 */
	private static boolean fromThisSite(HttpServletRequest request) {
		String origin = request.getHeader("Origin");
		if (origin == null || origin.equals("null")) {
			return origin == null;
		}
		try {
			return request.getServerName().equalsIgnoreCase(URI.create(origin).getHost());
		}
		catch (IllegalArgumentException ex) {
			return false;
		}
	}

}
