package rhizoma.pages;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.WebApplicationContext;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;

import rhizoma.TestcontainersConfiguration;

/**
 * Whatever goes wrong, a visitor sees a page of this site with the error code and a short
 * message. These tests use a real web server, because only that shows error pages.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class ErrorPageTests {

	@LocalServerPort
	int port;

	@Autowired
	ThymeleafViewResolver views;

	@Autowired
	WebApplicationContext context;

	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			/nope                | 404 | Not found          | There is no page at this address.
			/posts/nope          | 404 | Not found          | There is no page at this address.
			//login              | 400 | Bad request        | Something is wrong with this address.
			/a;b                 | 400 | Bad request        | Something is wrong with this address.
			/unsubscribe         | 400 | Bad request        | Something is wrong with this address.
			/subscribe           | 405 | Method not allowed | This address cannot be opened directly.
			/error               | 500 | Server error       | Something went wrong. Please try again later.
			""")
	void outsiderSeesTheErrorCodeAndAMessage(String path, int status, String title, String message) throws Exception {
		HttpResponse<String> response = open(path);

		assertThat(response.statusCode()).isEqualTo(status);
		assertThat(response.headers().firstValue("Set-Cookie")).isEmpty();
		assertThat(response.body()).contains("<title>" + title + " · rhizoma</title>")
			.contains("<h1>" + status + " " + title + "</h1>")
			.contains("<p>" + message + "</p>")
			.contains("<a href=\"/\">All posts</a>")
			.doesNotContain("Whitelabel");
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			403 | Forbidden          | You are not allowed to do this.
			413 | Too large          | What you sent is too large.
			418 | Error              | Something went wrong.
			500 | Server error       | Something went wrong. Please try again later.
			503 | Server error       | Something went wrong. Please try again later.
			""")
	void otherErrorsHaveAMessageToo(int status, String title, String message) throws Exception {
		var request = new MockHttpServletRequest(context.getServletContext());
		var response = new MockHttpServletResponse();
		views.resolveViewName("error", Locale.ENGLISH).render(Map.of("status", status), request, response);

		assertThat(response.getContentAsString()).contains("<h1>" + status + " " + title + "</h1>").contains("<p>" + message + "</p>");
	}

	@Test
	void ownerSeesTheSamePage() throws Exception {
		String site = "http://localhost:" + port;
		try (HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build()) {
			String form = client.send(html(site + "/login").build(), HttpResponse.BodyHandlers.ofString()).body();
			Matcher token = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"").matcher(form);
			assertThat(token.find()).isTrue();
			String login = "username=owner&password=a-long-test-password&_csrf="
					+ URLEncoder.encode(token.group(1), StandardCharsets.UTF_8);
			var signedIn = client.send(html(site + "/login").header("Content-Type", "application/x-www-form-urlencoded")
				.POST(HttpRequest.BodyPublishers.ofString(login))
				.build(), HttpResponse.BodyHandlers.ofString());
			assertThat(signedIn.headers().firstValue("Location")).hasValueSatisfying(to -> assertThat(to).endsWith("/write"));

			var response = client.send(html(site + "/write/posts/999999/edit").build(),
					HttpResponse.BodyHandlers.ofString());

			assertThat(response.statusCode()).isEqualTo(404);
			assertThat(response.body()).contains("<h1>404 Not found</h1>")
				.contains("<p>There is no page at this address.</p>");
		}
	}

	private HttpResponse<String> open(String path) throws IOException, InterruptedException {
		try (HttpClient client = HttpClient.newHttpClient()) {
			return client.send(html("http://localhost:" + port + path).build(), HttpResponse.BodyHandlers.ofString());
		}
	}

	private static HttpRequest.Builder html(String address) {
		return HttpRequest.newBuilder(URI.create(address)).header("Accept", "text/html");
	}

}
