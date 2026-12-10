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

	Post(String slug, String title, String bodyMarkdown) {
		this.slug = slug;
		this.title = title;
		this.bodyMarkdown = bodyMarkdown;
	}

	Long id() {
		return id;
	}

	void rewrite(String slug, String title, String bodyMarkdown) {
		this.slug = slug;
		this.title = title;
		this.bodyMarkdown = bodyMarkdown;
	}

	/** Makes the post public from this moment, unless it already has a publish time. */
	void publish(Instant now) {
		if (publishedAt == null) {
			publishedAt = now;
		}
	}

	void unpublish() {
		publishedAt = null;
	}

	boolean isDraft() {
		return publishedAt == null;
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
