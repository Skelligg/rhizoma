package rhizoma.pages;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import rhizoma.TestcontainersConfiguration;

/** The small "rh" in the browser's tab. Every page has it, and it comes from this site. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class FaviconTests {

	private static final String[] LINKS = { "<link rel=\"icon\" href=\"/favicon.ico\" sizes=\"32x32\">",
			"<link rel=\"icon\" href=\"/favicon.svg\" type=\"image/svg+xml\">",
			"<link rel=\"apple-touch-icon\" href=\"/apple-touch-icon.png\">" };

	@Autowired
	MockMvcTester mvc;

	@ParameterizedTest
	@CsvSource({ "/favicon.ico", "/favicon.svg", "/apple-touch-icon.png" })
	void outsiderCanLoadTheIcon(String path) {
		assertThat(mvc.get().uri(path)).hasStatusOk().doesNotContainHeader("Set-Cookie");
	}

	@Test
	void outsiderSeesTheIconOnAPage() {
		assertThat(mvc.get().uri("/")).hasStatusOk().bodyText().contains(LINKS);
	}

	@Test
	@WithMockUser(username = "owner", roles = "OWNER")
	void ownerSeesTheIconOnTheDesk() {
		assertThat(mvc.get().uri("/write")).hasStatusOk().bodyText().contains(LINKS);
	}

	@Test
	void everyPageHasTheIcon() throws Exception {
		Resource[] templates = new PathMatchingResourcePatternResolver()
			.getResources("classpath:/templates/**/*.html");

		assertThat(templates).isNotEmpty();
		for (Resource template : templates) {
			String html = template.getContentAsString(StandardCharsets.UTF_8);
			if (html.contains("css/site.css")) {
				assertThat(html).as(template.getDescription()).contains("~{pages/icons :: tags}");
			}
		}
	}

}
