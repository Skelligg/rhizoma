package rhizoma.feed;

import java.net.URI;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import rhizoma.posts.Posts;
import rhizoma.posts.PublishedPost;

/**
 * The RSS feed at /feed.xml. A feed reader app checks it now and then and shows new posts. The
 * site learns nothing about who reads it this way.
 */
@RestController
class FeedController {

	/** The most posts the feed holds: enough for a reader that checks rarely. */
	static final int NEWEST = 20;

	private static final MediaType RSS = MediaType.parseMediaType("application/rss+xml;charset=UTF-8");

	private static final DateTimeFormatter RFC_1123 = DateTimeFormatter.RFC_1123_DATE_TIME.withZone(ZoneOffset.UTC);

	/** An address on this site written from its root, such as src="/images/a.jpg". */
	private static final Pattern SITE_ADDRESS = Pattern.compile("(src|href)=\"/(?!/)");

	/** Characters XML does not allow even when escaped, such as the vertical tab some PDFs hold. */
	private static final Pattern FORBIDDEN_IN_XML = Pattern
		.compile("[^\\t\\n\\r\\x20-\\uD7FF\\uE000-\\uFFFD\\x{10000}-\\x{10FFFF}]");

	private final Posts posts;

	private final String site;

	FeedController(Posts posts, @Value("${rhizoma.site-url}") URI siteUrl) {
		this.posts = posts;
		String base = siteUrl.toString();
		this.site = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
	}

	@GetMapping("/feed.xml")
	ResponseEntity<String> feed() {
		var xml = new StringBuilder("""
				<?xml version="1.0" encoding="UTF-8"?>
				<rss version="2.0">
				<channel>
				<title>rhizoma</title>
				<link>%s/</link>
				<description>Posts from rhizoma.</description>
				<language>en</language>
				""".formatted(site));
		for (PublishedPost post : posts.published().stream().limit(NEWEST).toList()) {
			String link = site + "/posts/" + post.slug();
			String body = SITE_ADDRESS.matcher(post.bodyHtml()).replaceAll("$1=\"" + site + "/");
			xml.append("""
					<item>
					<title>%s</title>
					<link>%s</link>
					<guid isPermaLink="true">%s</guid>
					<pubDate>%s</pubDate>
					<description>%s</description>
					</item>
					""".formatted(escape(post.title()), escape(link), escape(link), RFC_1123.format(post.publishedAt()),
					escape(body)));
		}
		xml.append("</channel>\n</rss>\n");
		return ResponseEntity.ok().contentType(RSS).body(xml.toString());
	}

	/** Makes text safe to place between XML tags. */
	private static String escape(String text) {
		return FORBIDDEN_IN_XML.matcher(text).replaceAll("").replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

}
