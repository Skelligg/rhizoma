package rhizoma.pagecache;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.core.Ordered;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

/**
 * Keeps the front page, the posts and the feed in memory for readers without cookies.
 *
 * <ul>
 * <li>Only readers who send no cookie at all get a kept page. The owner (signed in) and
 * commenters (who see their own name) always get a fresh one.</li>
 * <li>Only complete pages are kept: no address with a query, nothing but a 200 answer, and
 * nothing that sets a cookie.</li>
 * <li>Any form sent to the site (a comment, a sign-up, anything the owner does) clears every kept
 * page, so changes show straight away. Pages also expire, so a post set to appear later does.</li>
 * </ul>
 *
 * It runs before the security filters, which is safe because it only ever answers with a page
 * that any reader without cookies would get anyway.
 */
class PageCache extends OncePerRequestFilter implements Ordered {

	/** A ceiling on what is kept, far above the number of posts. Reaching it clears everything. */
	static final int MOST_PAGES = 1000;

	private static final Pattern KEPT = Pattern.compile("/|/feed\\.xml|/posts/[a-z0-9-]+");

	private static final Set<String> READING = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

	private final Duration keepFor;

	private final Clock clock;

	private final Map<String, Page> pages = new ConcurrentHashMap<>();

	private record Page(String contentType, Map<String, List<String>> headers, byte[] body, Instant expires) {
	}

	PageCache(Duration keepFor, Clock clock) {
		this.keepFor = keepFor;
		this.clock = clock;
	}

	/** Right after the filter that sets the character encoding, and before security. */
	@Override
	public int getOrder() {
		return Ordered.HIGHEST_PRECEDENCE + 1;
	}

	void clear() {
		pages.clear();
	}

	int size() {
		return pages.size();
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		if (!READING.contains(request.getMethod())) {
			// Cleared before and after, so a page built while the change was being saved is not kept.
			clear();
			try {
				chain.doFilter(request, response);
			}
			finally {
				clear();
			}
			return;
		}
		if (keepFor.isZero() || !"GET".equals(request.getMethod()) || !keepable(request)) {
			chain.doFilter(request, response);
			return;
		}
		String key = request.getRequestURI();
		Instant now = clock.instant();
		Page kept = pages.get(key);
		if (kept != null && now.isBefore(kept.expires())) {
			write(kept, response);
			return;
		}
		var built = new ContentCachingResponseWrapper(response);
		chain.doFilter(request, built);
		if (built.getStatus() == HttpServletResponse.SC_OK && !built.containsHeader("Set-Cookie")
				&& built.getContentType() != null) {
			if (pages.size() >= MOST_PAGES) {
				clear();
			}
			pages.put(key, new Page(built.getContentType(), headers(built), built.getContentAsByteArray(),
					now.plus(keepFor)));
		}
		built.copyBodyToResponse();
	}

	private static boolean keepable(HttpServletRequest request) {
		return request.getQueryString() == null
				&& (request.getCookies() == null || request.getCookies().length == 0)
				&& KEPT.matcher(request.getRequestURI()).matches();
	}

	private static Map<String, List<String>> headers(HttpServletResponse response) {
		Map<String, List<String>> headers = new LinkedHashMap<>();
		for (String name : response.getHeaderNames()) {
			if (!name.equalsIgnoreCase("Set-Cookie") && !name.equalsIgnoreCase("Content-Length")
					&& !name.equalsIgnoreCase("Content-Type")) {
				headers.put(name, new ArrayList<>(response.getHeaders(name)));
			}
		}
		return headers;
	}

	private static void write(Page page, HttpServletResponse response) throws IOException {
		response.setStatus(HttpServletResponse.SC_OK);
		page.headers().forEach((name, values) -> values.forEach(value -> response.addHeader(name, value)));
		response.setContentType(page.contentType());
		response.setContentLength(page.body().length);
		response.getOutputStream().write(page.body());
	}

}
