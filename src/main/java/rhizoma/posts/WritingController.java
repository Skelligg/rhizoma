package rhizoma.posts;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import rhizoma.posts.PostEditor.Publishing;
import rhizoma.posts.PostEditor.Result;

/** The owner's pages for writing posts. Only the owner reaches them (see the security rules). */
@Controller
@RequestMapping("/write/posts")
class WritingController {

	/** Dates are the day in Belgium, where the site is run. */
	private static final ZoneId BELGIUM = ZoneId.of("Europe/Brussels");

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH)
		.withZone(BELGIUM);

	/** A line in the owner's list of posts. A draft has no date. */
	record Row(long id, String title, String slug, String date, boolean draft) {
	}

	private final PostEditor editor;

	private final Markdown markdown;

	WritingController(PostEditor editor, Markdown markdown) {
		this.editor = editor;
		this.markdown = markdown;
	}

	@GetMapping
	String list(Model model) {
		List<Row> rows = editor.all()
			.stream()
			.map(post -> new Row(post.id(), post.title(), post.slug(),
					post.isDraft() ? null : DATE.format(post.publishedAt()), post.isDraft()))
			.toList();
		model.addAttribute("published", rows.stream().filter(row -> !row.draft()).toList());
		model.addAttribute("drafts", rows.stream().filter(Row::draft).toList());
		return "write/posts";
	}

	@GetMapping("/new")
	String newPost(Model model) {
		return editorPage(model, null, PostForm.empty(), List.of(), null);
	}

	@PostMapping
	String create(PostForm form, @RequestParam String action, Model model, RedirectAttributes redirect) {
		if ("preview".equals(action)) {
			return editorPage(model, null, form, List.of(), markdown.toHtml(form.body()));
		}
		Publishing publishing = "publish".equals(action) ? Publishing.PUBLISH : Publishing.KEEP;
		return afterSave(editor.create(form, publishing), null, form, publishing, model, redirect);
	}

	@GetMapping("/{id}/edit")
	String edit(@PathVariable long id, Model model) {
		Post post = find(id);
		return editorPage(model, post, PostForm.of(post), List.of(), null);
	}

	@PostMapping("/{id}")
	String update(@PathVariable long id, PostForm form, @RequestParam String action, Model model,
			RedirectAttributes redirect) {
		Post post = find(id);
		if ("preview".equals(action)) {
			return editorPage(model, post, form, List.of(), markdown.toHtml(form.body()));
		}
		Publishing publishing = switch (action) {
			case "publish" -> Publishing.PUBLISH;
			case "unpublish" -> Publishing.UNPUBLISH;
			default -> Publishing.KEEP;
		};
		return afterSave(editor.update(post, form, publishing), post, form, publishing, model, redirect);
	}

	@GetMapping("/{id}/delete")
	String confirmDelete(@PathVariable long id, Model model) {
		model.addAttribute("post", PostView.of(find(id)));
		return "write/delete";
	}

	@PostMapping("/{id}/delete")
	String delete(@PathVariable long id, RedirectAttributes redirect) {
		Post post = find(id);
		editor.delete(post);
		redirect.addFlashAttribute("message", "Deleted “" + post.title() + "”.");
		return "redirect:/write/posts";
	}

	private String afterSave(Result result, Post existing, PostForm form, Publishing publishing, Model model,
			RedirectAttributes redirect) {
		if (!result.saved()) {
			return editorPage(model, existing, form, result.problems(), null);
		}
		redirect.addFlashAttribute("message", switch (publishing) {
			case PUBLISH -> "Published.";
			case UNPUBLISH -> "Taken off the site. It is a draft again.";
			case KEEP -> "Saved.";
		});
		return "redirect:/write/posts/" + result.post().id() + "/edit";
	}

	private String editorPage(Model model, Post post, PostForm form, List<String> problems, String previewHtml) {
		model.addAttribute("post", PostView.of(post));
		model.addAttribute("form", form);
		model.addAttribute("problems", problems);
		model.addAttribute("preview", previewHtml);
		return "write/edit";
	}

	private Post find(long id) {
		return editor.find(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
	}

}
