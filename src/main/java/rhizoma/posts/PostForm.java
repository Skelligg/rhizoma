package rhizoma.posts;

import java.util.ArrayList;
import java.util.List;

/**
 * What the owner typed into the editor.
 *
 * @param slug the chosen address name, or blank to make one from the title
 */
record PostForm(String title, String slug, String body) {

	PostForm {
		title = title == null ? "" : title.strip();
		slug = slug == null ? "" : slug.strip();
		body = body == null ? "" : body;
	}

	static PostForm empty() {
		return new PostForm("", "", "");
	}

	static PostForm of(Post post) {
		return new PostForm(post.title(), post.slug(), post.bodyMarkdown());
	}

	/** Problems that stop the post being saved, in plain words. Empty when it can be saved. */
	List<String> problems() {
		List<String> problems = new ArrayList<>();
		if (title.isEmpty()) {
			problems.add("The post needs a title.");
		}
		if (body.isBlank()) {
			problems.add("The post needs some writing.");
		}
		if (!slug.isEmpty() && !Slugs.isValid(slug)) {
			problems.add("The address may only use small letters, digits and single hyphens, for example on-seams.");
		}
		return problems;
	}

}
