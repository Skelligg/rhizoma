package rhizoma.posts;

import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.springframework.stereotype.Component;

/**
 * Turns Markdown into HTML that is safe to put on a page. HTML written inside the Markdown is
 * shown as text, and link or image addresses that could run code are removed.
 */
@Component
class Markdown {

	private final Parser parser = Parser.builder().build();

	private final HtmlRenderer renderer = HtmlRenderer.builder().escapeHtml(true).sanitizeUrls(true).build();

	String toHtml(String markdown) {
		return renderer.render(parser.parse(markdown));
	}

}
