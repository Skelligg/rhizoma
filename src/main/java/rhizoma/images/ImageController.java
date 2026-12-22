package rhizoma.images;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import rhizoma.images.ImageProcessor.Refused;

@Controller
class ImageController {

	private final Images images;

	ImageController(Images images) {
		this.images = images;
	}

	/** An image as readers get it. A stored image never changes, so browsers may keep it for a year. */
	@GetMapping("/images/{fileName}")
	ResponseEntity<Resource> image(@PathVariable String fileName) {
		return images.file(fileName)
			.map(file -> ResponseEntity.ok()
				.contentType(contentType(file))
				.cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable())
				.body((Resource) new FileSystemResource(file)))
			.orElse(ResponseEntity.notFound().build());
	}

	@GetMapping("/write/images")
	String list(Model model) {
		model.addAttribute("images", images.all());
		return "write/images";
	}

	@PostMapping("/write/images")
	String upload(@RequestParam("file") MultipartFile file, Model model, RedirectAttributes redirect)
			throws IOException {
		try {
			images.store(file.getOriginalFilename(), file.getBytes());
		}
		catch (Refused refused) {
			model.addAttribute("problem", refused.getMessage());
			return list(model);
		}
		redirect.addFlashAttribute("message", "Uploaded. Copy its Markdown into a post.");
		return "redirect:/write/images";
	}

	/**
	 * An upload from the button in the editor. Answers with the new image's address as plain
	 * text, or with the reason it was refused, so the page can put it into the post.
	 */
	@PostMapping(path = "/write/images/add", produces = MediaType.TEXT_PLAIN_VALUE)
	@ResponseBody
	ResponseEntity<String> add(@RequestParam("file") MultipartFile file) throws IOException {
		try {
			return ResponseEntity.ok("/images/" + images.store(file.getOriginalFilename(), file.getBytes()).fileName());
		}
		catch (Refused refused) {
			return ResponseEntity.badRequest().body(refused.getMessage());
		}
	}

	@PostMapping("/write/images/{fileName}/delete")
	String delete(@PathVariable String fileName, RedirectAttributes redirect) {
		if (images.delete(fileName)) {
			redirect.addFlashAttribute("message", "Deleted. Posts that show it now show a missing image.");
		}
		return "redirect:/write/images";
	}

	private static MediaType contentType(Path file) {
		return file.getFileName().toString().endsWith(".png") ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG;
	}

}
