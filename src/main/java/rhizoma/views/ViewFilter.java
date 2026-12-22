package rhizoma.views;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Counts a view when the front page or a post has been shown to someone. It runs outside the page
 * cache, so pages answered from memory count too. Bots that say they are bots, pages a browser
 * fetches before anyone asks for them, and the owner are left out. The browser's name is looked at
 * only to recognise bots, and is not kept.
 */
@Component
class ViewFilter extends OncePerRequestFilter implements Ordered {

	/** Set on a request once it is known to come from the owner. See {@link OwnerMarker}. */
	static final String BY_OWNER = ViewFilter.class.getName() + ".byOwner";

	private static final Pattern POST = Pattern.compile("/posts/([a-z0-9-]+)");

	/** Every ordinary browser calls itself Mozilla; most other programs do not. */
	private static final String BROWSER = "Mozilla/";

	private static final Pattern BOT = Pattern
		.compile("(?i)(?<!cu)bot|crawl|spider|slurp|preview|headless|lighthouse|externalhit|monitor|scanner");

	private final ViewCounts counts;

	ViewFilter(ViewCounts counts) {
		this.counts = counts;
	}

	@Override
	public int getOrder() {
		return Ordered.HIGHEST_PRECEDENCE;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		chain.doFilter(request, response);
		if (response.getStatus() != HttpServletResponse.SC_OK || !byAReader(request)) {
			return;
		}
		String path = request.getRequestURI();
		Matcher post = POST.matcher(path);
		if (path.equals("/")) {
			counts.addFrontPage();
		}
		else if (post.matches()) {
			counts.addPost(post.group(1));
		}
	}

	private static boolean byAReader(HttpServletRequest request) {
		String program = request.getHeader("User-Agent");
		return "GET".equals(request.getMethod()) && request.getAttribute(BY_OWNER) == null
				// Fetched ahead by the browser, or by comments.js, which then opens the page itself.
				&& request.getHeader("Sec-Purpose") == null && request.getHeader("X-Requested-With") == null
				&& program != null && program.startsWith(BROWSER) && !BOT.matcher(program).find();
	}

}
