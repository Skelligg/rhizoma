package rhizoma.posts;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import rhizoma.images.ImageStore;
import rhizoma.images.ImageStore.NotAnImage;

/**
 * Makes a post from a note written in Obsidian and the pictures it uses. A note whose title
 * matches an existing post's address updates that post instead, so the note stays the copy the
 * owner edits.
 */
@Service
@Transactional
class NoteImporter {

	/** A file the owner chose. */
	record Upload(String name, byte[] bytes) {
	}

	sealed interface Outcome {
	}

	/** The post was made or updated. */
	record Imported(long id, boolean created, boolean draft) implements Outcome {
	}

	/** Nothing was saved, for this reason in plain words. */
	record Refused(String message) implements Outcome {
	}

	private final PostRepository repository;

	private final ImageStore images;

	private final Clock clock;

	NoteImporter(PostRepository repository, ImageStore images, Clock clock) {
		this.repository = repository;
		this.images = images;
		this.clock = clock;
	}

	Outcome importNote(List<Upload> uploads) {
		List<Upload> notes = uploads.stream().filter(upload -> upload.name().toLowerCase(Locale.ROOT).endsWith(".md")).toList();
		if (notes.size() != 1) {
			return new Refused("Choose one note (its .md file) and the pictures it uses.");
		}
		ObsidianNote note = ObsidianNote.read(notes.getFirst().name(),
				new String(notes.getFirst().bytes(), StandardCharsets.UTF_8));
		if (note.title().isEmpty()) {
			return new Refused("The note needs a name.");
		}

		Map<String, Upload> pictures = new LinkedHashMap<>();
		List<String> missing = note.images().stream().filter(name -> {
			Optional<Upload> chosen = picture(uploads, name);
			chosen.ifPresent(upload -> pictures.put(name, upload));
			return chosen.isEmpty();
		}).toList();
		if (!missing.isEmpty()) {
			return new Refused("These pictures are in the note but were not chosen: " + String.join(", ", missing)
					+ ". Choose them together with the note and import again.");
		}

		Map<String, String> addresses = new LinkedHashMap<>();
		for (var picture : pictures.entrySet()) {
			try {
				addresses.put(picture.getKey(), images.store(picture.getValue().name(), picture.getValue().bytes()));
			}
			catch (NotAnImage refused) {
				return new Refused(picture.getKey() + ": " + refused.getMessage());
			}
		}

		String body = note.markdown(addresses, name -> repository
			.findFirstByTitleIgnoreCaseAndPublishedAtLessThanEqualOrderByPublishedAtDesc(name, clock.instant())
			.map(post -> "/posts/" + post.slug()));
		if (body.isBlank()) {
			return new Refused("The note is empty.");
		}

		String slug = Slugs.fromTitle(note.title());
		Optional<Post> existing = repository.findBySlug(slug);
		Post post = existing.orElseGet(() -> new Post(slug, note.title(), body));
		post.rewrite(slug, note.title(), body);
		Post saved = repository.save(post);
		return new Imported(saved.id(), existing.isEmpty(), saved.isDraft());
	}

	/** The chosen file for a picture: by its exact name, or else ignoring capitals. */
	private static Optional<Upload> picture(List<Upload> uploads, String name) {
		return uploads.stream()
			.filter(upload -> upload.name().equals(name))
			.findFirst()
			.or(() -> uploads.stream().filter(upload -> upload.name().equalsIgnoreCase(name)).findFirst());
	}

}
