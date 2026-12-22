package rhizoma.posts;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Writing posts: what the owner does from the desk. */
@Service
@Transactional
class PostEditor {

	/** What saving does to whether the post is public. */
	enum Publishing {

		KEEP, PUBLISH, UNPUBLISH

	}

	/** The outcome of saving: the saved post, or the problems that stopped it. */
	record Result(Post post, List<String> problems) {

		boolean saved() {
			return problems.isEmpty();
		}

	}

	private final PostRepository repository;

	private final Clock clock;

	private final ApplicationEventPublisher events;

	PostEditor(PostRepository repository, Clock clock, ApplicationEventPublisher events) {
		this.repository = repository;
		this.clock = clock;
		this.events = events;
	}

	@Transactional(readOnly = true)
	List<Post> all() {
		return repository.findAllForOwner();
	}

	@Transactional(readOnly = true)
	Optional<Post> find(long id) {
		return repository.findById(id);
	}

	Result create(PostForm form, Publishing publishing) {
		return save(null, form, publishing);
	}

	Result update(Post post, PostForm form, Publishing publishing) {
		return save(post, form, publishing);
	}

	void delete(Post post) {
		repository.delete(post);
	}

	private Result save(Post existing, PostForm form, Publishing publishing) {
		List<String> problems = new ArrayList<>(form.problems());
		String slug = form.slug();
		if (problems.isEmpty()) {
			if (slug.isEmpty()) {
				slug = freeSlug(Slugs.fromTitle(form.title()), existing);
			}
			else if (taken(slug, existing)) {
				problems.add("That address is already used by another post.");
			}
		}
		if (!problems.isEmpty()) {
			return new Result(existing, problems);
		}
		Post post = existing == null ? new Post(slug, form.title(), form.body()) : existing;
		post.rewrite(slug, form.title(), form.body());
		boolean newlyPublished = false;
		boolean takenOff = false;
		switch (publishing) {
			case PUBLISH -> newlyPublished = post.publish(clock.instant());
			case UNPUBLISH -> takenOff = post.unpublish();
			case KEEP -> {
			}
		}
		Post saved = repository.save(post);
		if (newlyPublished) {
			events.publishEvent(new PostPublished(saved.id(), saved.slug(), saved.title()));
		}
		if (takenOff) {
			events.publishEvent(new PostUnpublished(saved.id()));
		}
		return new Result(saved, List.of());
	}

	private String freeSlug(String base, Post existing) {
		String slug = base;
		for (int n = 2; taken(slug, existing); n++) {
			slug = base + "-" + n;
		}
		return slug;
	}

	private boolean taken(String slug, Post existing) {
		return existing == null ? repository.existsBySlug(slug) : repository.existsBySlugAndIdNot(slug, existing.id());
	}

}
