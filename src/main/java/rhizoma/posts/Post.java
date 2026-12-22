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

	/**
	 * Makes the post public from this moment, unless it already has a publish time.
	 *
	 * @return whether the post went from draft to published
	 */
	boolean publish(Instant now) {
		if (publishedAt != null) {
			return false;
		}
		publishedAt = now;
		return true;
	}

	/** @return whether the post went from published to draft */
	boolean unpublish() {
		boolean wasPublished = publishedAt != null;
		publishedAt = null;
		return wasPublished;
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
