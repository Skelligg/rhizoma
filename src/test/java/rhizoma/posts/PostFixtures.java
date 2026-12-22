package rhizoma.posts;

import java.time.Instant;

import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Puts posts straight into the database for tests, without going through the application.
 */
public final class PostFixtures {

	private PostFixtures() {
	}

	public static void published(JdbcClient jdbc, String slug, String title, String bodyMarkdown, Instant publishedAt) {
		insert(jdbc, slug, title, bodyMarkdown, publishedAt);
	}

	public static void draft(JdbcClient jdbc, String slug, String title, String bodyMarkdown) {
		insert(jdbc, slug, title, bodyMarkdown, null);
	}

	private static void insert(JdbcClient jdbc, String slug, String title, String bodyMarkdown, Instant publishedAt) {
		jdbc.sql("""
				insert into post (slug, title, body_markdown, published_at)
				values (:slug, :title, :body, :publishedAt)
				""")
			.param("slug", slug)
			.param("title", title)
			.param("body", bodyMarkdown)
			.param("publishedAt", publishedAt == null ? null : java.sql.Timestamp.from(publishedAt))
			.update();
	}

}
