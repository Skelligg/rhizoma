package rhizoma.posts;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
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
 * Makes a post from a note written in Obsidian and the pictures it uses. A note with the same
 * title as an existing post updates that post instead, so the note stays the copy the owner
 * edits. A refused import saves nothing, pictures included.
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

		if (note.markdown(Map.of(), name -> Optional.empty()).isBlank()) {
			return new Refused("The note is empty.");
		}

		Map<String, String> addresses = new LinkedHashMap<>();
		List<String> storedNow = new ArrayList<>();
		for (var picture : pictures.entrySet()) {
			try {
				ImageStore.Stored stored = images.store(picture.getValue().name(), picture.getValue().bytes());
				addresses.put(picture.getKey(), stored.address());
				if (stored.created()) {
					storedNow.add(stored.address());
				}
			}
			catch (NotAnImage refused) {
				storedNow.forEach(images::delete);
				return new Refused(picture.getKey() + ": " + refused.getMessage());
			}
		}

		String body = note.markdown(addresses, name -> repository
			.findFirstByTitleIgnoreCaseAndPublishedAtLessThanEqualOrderByPublishedAtDesc(name, clock.instant())
			.map(post -> "/posts/" + post.slug()));

		Optional<Post> existing = repository.findFirstByTitleIgnoreCaseOrderByIdAsc(note.title());
		Post post = existing.orElseGet(() -> new Post(freeSlug(Slugs.fromTitle(note.title())), note.title(), body));
		post.rewrite(post.slug(), note.title(), body);
		Post saved = repository.save(post);
		return new Imported(saved.id(), existing.isEmpty(), saved.isDraft());
	}

	/** The address made from the title, with a number added if another post has it. */
	private String freeSlug(String base) {
		String slug = base;
		for (int n = 2; repository.existsBySlug(slug); n++) {
			slug = base + "-" + n;
		}
		return slug;
	}

	/** The chosen file for a picture: by its exact name, or else ignoring capitals. */
	private static Optional<Upload> picture(List<Upload> uploads, String name) {
		return uploads.stream()
			.filter(upload -> upload.name().equals(name))
			.findFirst()
			.or(() -> uploads.stream().filter(upload -> upload.name().equalsIgnoreCase(name)).findFirst());
	}

}
