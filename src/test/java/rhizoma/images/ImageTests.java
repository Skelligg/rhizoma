package rhizoma.images;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import rhizoma.TestcontainersConfiguration;
import rhizoma.posts.PostFixtures;

/**
 * The owner uploads images for posts. Every upload is resized and re-encoded on the server,
 * which removes its metadata (location, device). Anyone can see an uploaded image.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ImageTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcClient jdbc;

	@BeforeEach
	@AfterEach
	void noImages() {
		jdbc.sql("delete from image").update();
		jdbc.sql("delete from post").update();
	}

	// Outsiders

	@Test
	void outsiderCannotSeeTheImagesPage() {
		assertThat(mvc.get().uri("/write/images")).hasStatus3xxRedirection().redirectedUrl().endsWith("/login");
	}

	@Test
	void outsiderCannotDelete() {
		String name = uploadAsOwner(TestImages.jpeg(10, 10));

		assertThat(mvc.post().uri("/write/images/" + name + "/delete").with(csrf())).hasStatus3xxRedirection();
		assertThat(count()).isEqualTo(1);
	}

	@Test
	void outsiderCannotAddAnImageFromTheEditor() {
		assertThat(mvc.post().uri("/write/images/add").multipart().file(file("a.jpg", TestImages.jpeg(10, 10))).with(csrf()))
			.hasStatus3xxRedirection()
			.redirectedUrl()
			.endsWith("/login");
		assertThat(count()).isZero();
	}

	@Test
	void outsiderCanSeeAnUploadedImage() {
		String name = uploadAsOwner(TestImages.jpeg(10, 10));

		assertThat(mvc.get().uri("/images/" + name)).hasStatusOk().hasContentType("image/jpeg");
	}

	@Test
	void unknownImageIsNotFound() {
		assertThat(mvc.get().uri("/images/0123456789abcdef.jpg")).hasStatus(404);
	}

	// The owner

	@Test
	@WithMockUser(roles = "OWNER")
	void imagesPageShowsWhichPostsUseAnImage() {
		String name = upload(TestImages.jpeg(10, 10));
		PostFixtures.published(jdbc, "on-seams", "On seams", "![a coat](/images/" + name + ")",
				Instant.parse("2026-01-01T09:00:00Z"));
		PostFixtures.draft(jdbc, "on-wax", "On wax", "![a coat](/images/" + name + ")");
		PostFixtures.draft(jdbc, "no-picture", "No picture", "Only words.");

		assertThat(mvc.get().uri("/write/images")).hasStatusOk()
			.bodyText()
			.containsSubsequence("In posts (1)</summary>", "/images/" + name, "photo.jpg", "fl4", "Delete")
			.contains("/write/posts/" + postId("on-seams") + "/edit\">On seams</a>")
			.contains("/write/posts/" + postId("on-wax") + "/edit\">On wax</a> (draft)")
			.doesNotContain("No picture")
			.doesNotContain("Not in any post");
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void imagesPageShowsWhichImagesNoPostUses() {
		String name = upload(TestImages.jpeg(10, 10));

		assertThat(mvc.get().uri("/write/images")).bodyText()
			.containsSubsequence("Not in any post (1)</summary>", "/images/" + name, "photo.jpg", "Delete")
			.doesNotContain("In posts (");
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void imagesPageOffersNoUpload() {
		assertThat(mvc.get().uri("/write/images")).bodyText().doesNotContain("type=\"file\"");
		assertThat(mvc.post().uri("/write/images").multipart().file(file("coat.jpg", TestImages.jpeg(10, 10))).with(csrf()))
			.hasStatus(405);
		assertThat(count()).isZero();
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void addingFromTheEditorAnswersWithTheImageAddress() {
		MvcTestResult result = mvc.post().uri("/write/images/add").multipart()
			.file(file("coat.jpg", TestImages.jpeg(10, 10))).with(csrf()).exchange();

		assertThat(result).hasStatusOk().hasContentType("text/plain;charset=UTF-8").bodyText()
			.isEqualTo("/images/" + onlyName());
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void addingSomethingThatIsNotAnImageFromTheEditorSaysWhy() {
		assertThat(mvc.post().uri("/write/images/add").multipart().file(file("notes.txt", "hello".getBytes())).with(csrf()))
			.hasStatus(400)
			.bodyText()
			.contains("JPEG, PNG or GIF");
		assertThat(count()).isZero();
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void addingFromTheEditorNeedsTheFormToken() {
		assertThat(mvc.post().uri("/write/images/add").multipart().file(file("coat.jpg", TestImages.jpeg(10, 10))))
			.hasStatus(403);
		assertThat(count()).isZero();
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void largeImageIsMadeSmaller() throws IOException {
		String name = upload(TestImages.jpeg(3000, 1500));

		BufferedImage stored = read(name);
		assertThat(stored.getWidth()).isEqualTo(2000);
		assertThat(stored.getHeight()).isEqualTo(1000);
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void smallImageKeepsItsSize() throws IOException {
		String name = upload(TestImages.jpeg(400, 300));

		assertThat(read(name).getWidth()).isEqualTo(400);
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void metadataIsRemoved() {
		String name = upload(TestImages.jpegWithExif(40, 20, 1, "SECRET-LOCATION"));

		String stored = new String(bytes(name), StandardCharsets.ISO_8859_1);
		assertThat(stored).doesNotContain("SECRET-LOCATION").doesNotContain("Exif");
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void photoTakenSidewaysIsTurnedUpright() throws IOException {
		String name = upload(TestImages.jpegWithExif(300, 100, 6, "x"));

		BufferedImage stored = read(name);
		assertThat(stored.getWidth()).isEqualTo(100);
		assertThat(stored.getHeight()).isEqualTo(300);
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void imageWithTransparencyStaysPng() {
		String name = upload(TestImages.png(20, 20));

		assertThat(name).endsWith(".png");
	}

	@Test
	@WithMockUser(roles = "OWNER")
	void deletingRemovesTheImage() {
		String name = upload(TestImages.jpeg(10, 10));

		assertThat(mvc.post().uri("/write/images/" + name + "/delete").with(csrf())).hasRedirectedUrl("/write/images");
		assertThat(count()).isZero();
		assertThat(mvc.get().uri("/images/" + name)).hasStatus(404);
	}

	private String uploadAsOwner(byte[] bytes) {
		mvc.post().uri("/write/images/add").multipart().file(file("photo.jpg", bytes)).with(csrf())
			.with(user("owner").roles("OWNER")).exchange();
		return onlyName();
	}

	private String upload(byte[] bytes) {
		mvc.post().uri("/write/images/add").multipart().file(file("photo.jpg", bytes)).with(csrf()).exchange();
		return onlyName();
	}

	private long postId(String slug) {
		return jdbc.sql("select id from post where slug = ?").param(slug).query(Long.class).single();
	}

	private String onlyName() {
		return jdbc.sql("select file_name from image").query(String.class).single();
	}

	private byte[] bytes(String name) {
		MvcTestResult result = mvc.get().uri("/images/" + name).exchange();
		assertThat(result).hasStatusOk();
		return result.getResponse().getContentAsByteArray();
	}

	private BufferedImage read(String name) throws IOException {
		return ImageIO.read(new ByteArrayInputStream(bytes(name)));
	}

	private long count() {
		return jdbc.sql("select count(*) from image").query(Long.class).single();
	}

	private static MockMultipartFile file(String name, byte[] bytes) {
		return new MockMultipartFile("file", name, "application/octet-stream", bytes);
	}

}
