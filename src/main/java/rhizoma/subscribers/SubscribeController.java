package rhizoma.subscribers;

import java.net.URI;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * Signing up for new posts by email. Confirming and stopping both show a button first: some mail
 * programs open every link in an email to check it, and that alone must change nothing.
 */
@Controller
class SubscribeController {

	private final Subscribers subscribers;

	private final SubscribeLimits limits;

	/** Until an email service is set up, addresses are kept and their confirmation waits. */
	private final String signedUpPage;

	SubscribeController(Subscribers subscribers, SubscribeLimits limits,
			@Value("${spring.mail.host:}") String mailHost) {
		this.subscribers = subscribers;
		this.limits = limits;
		this.signedUpPage = mailHost.isBlank() ? "subscribers/saved" : "subscribers/check-inbox";
	}

	/**
	 * Signs an address up. The sign-up box sends the form with subscribe.js and the header
	 * {@code X-Requested-With}; it then gets only the message, which the script puts into the box.
	 * Without the script the reader gets the same message as a page of its own.
	 */
	@PostMapping("/subscribe")
	String subscribe(@RequestParam(defaultValue = "") String email, @RequestParam(defaultValue = "") String website,
			@RequestHeader(name = "X-Requested-With", required = false) String inBox, HttpServletRequest request,
			Model model) {
		if (!fromThisSite(request)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN);
		}
		String view = answer(email, website, request, model);
		return inBox == null ? view : view + " :: message";
	}

	private String answer(String email, String website, HttpServletRequest request, Model model) {
		if (!website.isEmpty()) {
			return signedUpPage;
		}
		var address = Subscribers.normalise(email);
		if (address.isEmpty()) {
			model.addAttribute("message", "That does not look like an email address.");
			model.addAttribute("email", email);
			return "subscribers/problem";
		}
		if (!limits.tryRecord(request.getRemoteAddr())) {
			model.addAttribute("message", "This address has signed up several times in a short time. Please try again later.");
			model.addAttribute("email", email);
			return "subscribers/problem";
		}
		subscribers.signUp(address.get());
		return signedUpPage;
	}

	@GetMapping("/subscribe/confirm")
	String confirmPage(@RequestParam String token, Model model) {
		known(token);
		model.addAttribute("token", token);
		return "subscribers/confirm";
	}

	@PostMapping("/subscribe/confirm")
	String confirm(@RequestParam String token) {
		if (!subscribers.confirm(token)) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND);
		}
		return "subscribers/confirmed";
	}

	/** An address that is already gone gets the same answer as one just deleted. */
	@GetMapping("/unsubscribe")
	String unsubscribePage(@RequestParam String token, Model model) {
		if (!subscribers.exists(token)) {
			return "subscribers/unsubscribed";
		}
		model.addAttribute("token", token);
		return "subscribers/unsubscribe";
	}

	/** Also the one-click address that mail programs post to. */
	@PostMapping("/unsubscribe")
	String unsubscribe(@RequestParam String token) {
		subscribers.unsubscribe(token);
		return "subscribers/unsubscribed";
	}

	private void known(String token) {
		if (!subscribers.exists(token)) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND);
		}
	}

	/** A sign-up sent from another site's page is refused. */
	private static boolean fromThisSite(HttpServletRequest request) {
		String origin = request.getHeader("Origin");
		if (origin == null) {
			return true;
		}
		try {
			return request.getServerName().equalsIgnoreCase(URI.create(origin).getHost());
		}
		catch (IllegalArgumentException ex) {
			return false;
		}
	}

}
