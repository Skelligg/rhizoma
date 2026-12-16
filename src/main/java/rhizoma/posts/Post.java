package rhizoma.posts;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

@Entity
class Post {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private String slug;

	private String title;

	@Column(name = "body_markdown")
	private String bodyMarkdown;

	@Column(name = "published_at")
	private Instant publishedAt;

	protected Post() {
	}

	String slug() {
		return slug;
	}

	String title() {
		return title;
	}

	String bodyMarkdown() {
		return bodyMarkdown;
	}

	Instant publishedAt() {
		return publishedAt;
	}

}
