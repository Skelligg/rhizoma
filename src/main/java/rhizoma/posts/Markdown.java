package rhizoma.posts;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Code;
import org.commonmark.node.HardLineBreak;
import org.commonmark.node.Image;
import org.commonmark.node.Link;
import org.commonmark.node.Node;
import org.commonmark.node.Paragraph;
import org.commonmark.node.SoftLineBreak;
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

	/**
	 * An address that names a host, read as forgivingly as browsers read it: http or https may be
	 * left out, and a backslash counts as a slash. The host is group 1.
	 */
	private static final Pattern WITH_HOST = Pattern
		.compile("(?i)(?:https?:)?[/\\\\]{2,}(?:[^/\\\\?#]*@)?([^/\\\\?#:]+).*", Pattern.DOTALL);

	/** Spaces and control characters around an address, and line breaks inside it: browsers skip them. */
	private static final Pattern SKIPPED = Pattern.compile("^[\\x00-\\x20]+|[\\t\\n\\r]");

	private static final Pattern WITH_SCHEME = Pattern.compile("(?i)[a-z][a-z0-9+.-]*:.*", Pattern.DOTALL);

	private final Parser parser = Parser.builder().postProcessor(new Video.Finder()).build();

	private final HtmlRenderer renderer = HtmlRenderer.builder()
		.escapeHtml(true)
		.sanitizeUrls(true)
		.nodeRendererFactory(LinkRenderer::new)
		.build();

	/** The longest summary, in characters, before it is cut at a word. */
	private static final int SUMMARY_LENGTH = 200;

	String toHtml(String markdown) {
		return renderer.render(parser.parse(markdown));
	}

	/**
	 * The opening words of the post as plain text, for link previews: the text of its paragraphs,
	 * leaving out headings, pictures and videos, cut at a word after about 200 characters.
	 */
	String summary(String markdown) {
		StringBuilder text = new StringBuilder();
		parser.parse(markdown).accept(new AbstractVisitor() {
			@Override
			public void visit(Paragraph paragraph) {
				if (text.length() <= SUMMARY_LENGTH) {
					text.append(' ');
					plainText(paragraph, text);
				}
			}
		});
		String summary = text.toString().replaceAll("\\s+", " ").strip();
		if (summary.length() <= SUMMARY_LENGTH) {
			return summary;
		}
		int cut = summary.lastIndexOf(' ', SUMMARY_LENGTH);
		return summary.substring(0, cut > 0 ? cut : SUMMARY_LENGTH).strip() + "…";
	}

	/** The address of the post's first picture that is on this site, for link previews. */
	Optional<String> firstImage(String markdown) {
		String[] found = { null };
		parser.parse(markdown).accept(new AbstractVisitor() {
			@Override
			public void visit(Image image) {
				String src = image.getDestination();
				if (found[0] == null && onThisSite(src) && (src.startsWith("/") || src.startsWith("http"))) {
					found[0] = src;
				}
			}
		});
		return Optional.ofNullable(found[0]);
	}

	private static void plainText(Node node, StringBuilder text) {
		for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
			if (child instanceof Text t) {
				text.append(t.getLiteral());
			}
			else if (child instanceof Code code) {
				text.append(code.getLiteral());
			}
			else if (child instanceof SoftLineBreak || child instanceof HardLineBreak) {
				text.append(' ');
			}
			else if (!(child instanceof Image)) {
				plainText(child, text);
			}
		}
	}

	/** The host of an address on another site, or empty for this site and for relative addresses. */
	static Optional<String> outsideHost(String address) {
		return host(address).filter(host -> !OWN_HOSTS.contains(host));
	}

	/**
	 * Whether a picture at this address comes from this site: it is on one of the site's own hosts,
	 * or names neither a host nor a scheme. Anything unclear counts as another site.
	 */
	private static boolean onThisSite(String address) {
		Optional<String> host = host(address);
		if (host.isPresent()) {
			return OWN_HOSTS.contains(host.get());
		}
		return !WITH_SCHEME.matcher(SKIPPED.matcher(address).replaceAll("")).matches();
	}

	private static Optional<String> host(String address) {
		Matcher matcher = WITH_HOST.matcher(SKIPPED.matcher(address).replaceAll(""));
		return matcher.matches() ? Optional.of(matcher.group(1).toLowerCase(Locale.ROOT)) : Optional.empty();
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
			if (!onThisSite(src)) {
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
