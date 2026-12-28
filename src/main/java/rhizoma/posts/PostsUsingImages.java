package rhizoma.posts;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import rhizoma.images.ImageUses;

/** Finds the images each post shows, drafts included, by their addresses in the post's text. */
@Component
class PostsUsingImages implements ImageUses {

	private static final Pattern ADDRESS = Pattern.compile("/images/([0-9a-f]{16}\\.(?:jpg|png))");

	private final PostEditor editor;

	PostsUsingImages(PostEditor editor) {
		this.editor = editor;
	}

	@Override
	public Map<String, List<Use>> byFileName() {
		Map<String, List<Use>> uses = new HashMap<>();
		for (Post post : editor.all()) {
			Use use = new Use(post.title(), "/write/posts/" + post.id() + "/edit", post.isDraft());
			ADDRESS.matcher(post.bodyMarkdown())
				.results()
				.map((MatchResult found) -> found.group(1))
				.distinct()
				.forEach(name -> uses.computeIfAbsent(name, n -> new ArrayList<>()).add(use));
		}
		return uses;
	}

}
