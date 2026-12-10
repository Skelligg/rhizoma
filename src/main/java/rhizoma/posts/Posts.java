package rhizoma.posts;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What other sections may ask about posts. Only published posts are ever returned: drafts and
 * posts whose publish time has not come are treated as if they did not exist.
 */
@Service
@Transactional(readOnly = true)
public class Posts {

	private final PostRepository repository;

	private final Markdown markdown;

	private final Clock clock;

	Posts(PostRepository repository, Markdown markdown, Clock clock) {
		this.repository = repository;
		this.markdown = markdown;
		this.clock = clock;
	}

	/** All published posts, newest first. */
	public List<PublishedPost> published() {
		return repository.findByPublishedAtLessThanEqualOrderByPublishedAtDesc(clock.instant())
			.stream()
			.map(this::toPublished)
			.toList();
	}

	public Optional<PublishedPost> publishedBySlug(String slug) {
		return repository.findBySlugAndPublishedAtLessThanEqual(slug, clock.instant()).map(this::toPublished);
	}

	/** The post published just before this one. */
	public Optional<PublishedPost> previous(PublishedPost post) {
		return repository.findFirstByPublishedAtLessThanOrderByPublishedAtDesc(post.publishedAt()).map(this::toPublished);
	}

	/** The post published just after this one, if it is public yet. */
	public Optional<PublishedPost> next(PublishedPost post) {
		return repository
			.findFirstByPublishedAtGreaterThanAndPublishedAtLessThanEqualOrderByPublishedAtAsc(post.publishedAt(),
					clock.instant())
			.map(this::toPublished);
	}

	/** The address name of any one published post, chosen at random. */
	public Optional<String> randomSlug() {
		return repository.findRandomPublishedSlug(clock.instant());
	}

	private PublishedPost toPublished(Post post) {
		return new PublishedPost(post.id(), post.slug(), post.title(), markdown.toHtml(post.bodyMarkdown()), post.publishedAt());
	}

}
