package rhizoma.images;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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
import rhizoma.images.ImageUses.Use;

@Controller
class ImageController {

	/** Dates are the day in Belgium, where the site is run. */
	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH)
		.withZone(ZoneId.of("Europe/Brussels"));

	/** An image on the owner's page, with the posts that show it. */
	record Row(String fileName, String originalName, String date, List<Use> posts) {
	}

	private final Images images;

	private final ImageUses uses;

	ImageController(Images images, ImageUses uses) {
		this.images = images;
		this.uses = uses;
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
		Map<String, List<Use>> posts = uses.byFileName();
		List<Row> rows = images.all()
			.stream()
			.map(image -> new Row(image.fileName(), image.originalName(), DATE.format(image.createdAt()),
					posts.getOrDefault(image.fileName(), List.of())))
			.toList();
		model.addAttribute("unused", rows.stream().filter(row -> row.posts().isEmpty()).toList());
		model.addAttribute("used", rows.stream().filter(row -> !row.posts().isEmpty()).toList());
		return "write/images";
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
