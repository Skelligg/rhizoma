package rhizoma.posts;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.CustomBlock;
import org.commonmark.node.Link;
import org.commonmark.node.Node;
import org.commonmark.node.Paragraph;
import org.commonmark.node.Text;
import org.commonmark.parser.PostProcessor;

/**
 * A YouTube video in a post. It is written as the video's address on a line of its own, and
 * shown as a link that loads the player only when clicked.
 */
final class Video extends CustomBlock {

	private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{11}");

	private static final Set<String> HOSTS = Set.of("youtube.com", "www.youtube.com", "m.youtube.com");

	final String id;

	private Video(String id) {
		this.id = id;
	}

	/** The video's id, if the address is one of YouTube's forms of a video address. */
	static Optional<String> idOf(String address) {
		try {
			URI uri = new URI(address.strip());
			String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
			String path = uri.getPath() == null ? "" : uri.getPath();
			String id = null;
			if (host.equals("youtu.be")) {
				id = path.replaceFirst("^/", "");
			}
			else if (HOSTS.contains(host) && path.equals("/watch") && uri.getQuery() != null) {
				for (String pair : uri.getQuery().split("&")) {
					if (pair.startsWith("v=")) {
						id = pair.substring(2);
					}
				}
			}
			else if (HOSTS.contains(host) && path.startsWith("/shorts/")) {
				id = path.substring("/shorts/".length());
			}
			return id != null && ID.matcher(id).matches() ? Optional.of(id) : Optional.empty();
		}
		catch (URISyntaxException ex) {
			return Optional.empty();
		}
	}

	/** Turns each paragraph that holds nothing but a YouTube address into a video. */
	static final class Finder implements PostProcessor {

		@Override
		public Node process(Node document) {
			document.accept(new AbstractVisitor() {
				@Override
				public void visit(Paragraph paragraph) {
					addressAlone(paragraph).flatMap(Video::idOf).ifPresent(id -> {
						paragraph.insertAfter(new Video(id));
						paragraph.unlink();
					});
				}
			});
			return document;
		}

		private static Optional<String> addressAlone(Paragraph paragraph) {
			Node only = paragraph.getFirstChild();
			if (only == null || only.getNext() != null) {
				return Optional.empty();
			}
			if (only instanceof Text text) {
				return Optional.of(text.getLiteral());
			}
			if (only instanceof Link link && link.getFirstChild() instanceof Text text
					&& text.getNext() == null && text.getLiteral().equals(link.getDestination())) {
				return Optional.of(link.getDestination());
			}
			return Optional.empty();
		}

	}

}
