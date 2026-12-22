package rhizoma.posts;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import rhizoma.posts.NoteImporter.Imported;
import rhizoma.posts.NoteImporter.Refused;
import rhizoma.posts.NoteImporter.Upload;

/** The owner imports a note from Obsidian. Only the owner reaches it (see the security rules). */
@Controller
class ImportController {

	private final NoteImporter importer;

	ImportController(NoteImporter importer) {
		this.importer = importer;
	}

	@GetMapping("/write/import")
	String page() {
		return "write/import";
	}

	@PostMapping("/write/import")
	String importNote(@RequestParam(name = "files", required = false) List<MultipartFile> files, Model model,
			RedirectAttributes redirect) throws IOException {
		List<Upload> uploads = new ArrayList<>();
		for (MultipartFile file : files == null ? List.<MultipartFile>of() : files) {
			if (!file.isEmpty()) {
				uploads.add(new Upload(file.getOriginalFilename() == null ? "" : file.getOriginalFilename(), file.getBytes()));
			}
		}
		return switch (importer.importNote(uploads)) {
			case Refused refused -> {
				model.addAttribute("problem", refused.message());
				yield "write/import";
			}
			case Imported imported -> {
				redirect.addFlashAttribute("message", imported.created()
						? "Imported as a draft. Press Preview to check it, then Publish."
						: imported.draft() ? "Updated from the note. It is still a draft."
								: "Updated from the note. The changes are on the site.");
				yield "redirect:/write/posts/" + imported.id() + "/edit";
			}
		};
	}

}
