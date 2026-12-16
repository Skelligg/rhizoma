package rhizoma.posts;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.commonmark.node.Image;
import org.commonmark.node.Link;
import org.commonmark.node.Node;
import org.commonmark.node.Text;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.NodeRenderer;
import org.commonmark.renderer.html.HtmlNodeRendererContext;
import org.commonmark.renderer.html.HtmlRenderer;
import org.commonmark.renderer.html.HtmlWriter;
import org.springframework.stereotype.Component;

/**
 * Turns Markdown into HTML that is safe to put on a page. HTML written inside the Markdown is
 * shown as text, and link or image addresses that could run code are removed.
 * <p>
 * A link to another site shows that site's address in brackets after it, so readers know
 * where it leads. An image from another site becomes such a link, because embedding it would
 * make every reader's browser contact that site.
 */
@Component
class Markdown {

	private static final Set<String> OWN_HOSTS = Set.of("rhizoma.eu", "www.rhizoma.eu");

	private final Parser parser = Parser.builder().postProcessor(new Video.Finder()).build();

	private final HtmlRenderer renderer = HtmlRenderer.builder()
		.escapeHtml(true)
		.sanitizeUrls(true)
		.nodeRendererFactory(LinkRenderer::new)
		.build();

	String toHtml(String markdown) {
		return renderer.render(parser.parse(markdown));
	}

	/** The host of an address on another site, or empty for this site and for relative addresses. */
	static Optional<String> outsideHost(String address) {
		try {
			URI uri = new URI(address);
			String scheme = uri.getScheme();
			String host = uri.getHost();
			if (scheme == null || host == null || !Set.of("http", "https").contains(scheme.toLowerCase(Locale.ROOT))) {
				return Optional.empty();
			}
			host = host.toLowerCase(Locale.ROOT);
			return OWN_HOSTS.contains(host) ? Optional.empty() : Optional.of(host);
		}
		catch (URISyntaxException ex) {
			return Optional.empty();
		}
	}

	private static final class LinkRenderer implements NodeRenderer {

		private final HtmlNodeRendererContext context;

		private final HtmlWriter html;

		LinkRenderer(HtmlNodeRendererContext context) {
			this.context = context;
			this.html = context.getWriter();
		}

		@Override
		public Set<Class<? extends Node>> getNodeTypes() {
			return Set.of(Link.class, Image.class, Video.class);
		}

		@Override
		public void render(Node node) {
			if (node instanceof Link link) {
				renderLink(link);
			}
			else if (node instanceof Image image) {
				renderImage(image);
			}
			else if (node instanceof Video video) {
				renderVideo(video);
			}
		}

		private void renderLink(Link link) {
			String href = context.urlSanitizer().sanitizeLinkUrl(link.getDestination());
			Optional<String> outside = outsideHost(href);
			openLink(link, href, link.getTitle(), outside.isPresent());
			renderChildren(link);
			closeLink(outside);
		}

		private void renderImage(Image image) {
			String src = context.urlSanitizer().sanitizeImageUrl(image.getDestination());
			Optional<String> outside = outsideHost(src);
			String alt = altText(image);
			if (outside.isPresent()) {
				openLink(image, src, image.getTitle(), true);
				html.text(alt.isEmpty() ? src : alt);
				closeLink(outside);
				return;
			}
			Map<String, String> attributes = new LinkedHashMap<>();
			attributes.put("src", context.encodeUrl(src));
			attributes.put("alt", alt);
			if (image.getTitle() != null) {
				attributes.put("title", image.getTitle());
			}
			html.tag("img", context.extendAttributes(image, "img", attributes), true);
		}

		/**
		 * A link to the video on YouTube. A small script turns it into the player when clicked;
		 * until then nothing from YouTube loads.
		 */
		private void renderVideo(Video video) {
			html.line();
			html.tag("figure", Map.of("class", "video"));
			Map<String, String> attributes = new LinkedHashMap<>();
			attributes.put("href", "https://www.youtube.com/watch?v=" + video.id);
			attributes.put("rel", "nofollow noopener");
			attributes.put("class", "video-link");
			attributes.put("data-video", video.id);
			html.tag("a", attributes);
			html.text("Play the video on YouTube");
			html.tag("/a");
			html.raw(" ");
			html.tag("span", Map.of("class", "domain"));
			html.text("(youtube.com)");
			html.tag("/span");
			html.tag("/figure");
			html.line();
		}

		private void openLink(Node node, String href, String title, boolean outside) {
			Map<String, String> attributes = new LinkedHashMap<>();
			attributes.put("href", context.encodeUrl(href));
			if (outside) {
				attributes.put("rel", "nofollow noopener");
			}
			if (title != null) {
				attributes.put("title", title);
			}
			html.tag("a", context.extendAttributes(node, "a", attributes));
		}

		private void closeLink(Optional<String> outside) {
			html.tag("/a");
			outside.ifPresent(host -> {
				html.raw(" ");
				html.tag("span", Map.of("class", "domain"));
				html.text("(" + (host.startsWith("www.") ? host.substring(4) : host) + ")");
				html.tag("/span");
			});
		}

		private void renderChildren(Node parent) {
			Node child = parent.getFirstChild();
			while (child != null) {
				Node next = child.getNext();
				context.render(child);
				child = next;
			}
		}

		private static String altText(Node node) {
			StringBuilder text = new StringBuilder();
			collectText(node, text);
			return text.toString();
		}

		private static void collectText(Node node, StringBuilder text) {
			for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
				if (child instanceof Text t) {
					text.append(t.getLiteral());
				}
				collectText(child, text);
			}
		}

	}

}
