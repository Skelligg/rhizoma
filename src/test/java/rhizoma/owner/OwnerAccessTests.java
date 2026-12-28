package rhizoma.owner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;

import java.net.URI;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import rhizoma.TestcontainersConfiguration;

/**
 * The owner signs in with the one account, whose name and password come from configuration.
 * Stage 0 has two kinds of visitor: outsiders and the owner.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class OwnerAccessTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	LoginAttempts attempts;

	@Test
	void outsiderSeesTheLoginPage() {
		assertThat(mvc.get().uri("/login")).hasStatusOk()
			.bodyText()
			.contains("name=\"username\"")
			.contains("name=\"password\"");
	}

	@Test
	void outsiderIsSentToTheLoginPageFromTheDesk() {
		assertThat(mvc.get().uri("/write")).hasStatus3xxRedirection().redirectedUrl().endsWith("/login");
	}

	@Test
	@WithMockUser(username = "owner", roles = "OWNER")
	void ownerSeesTheDesk() {
		assertThat(mvc.get().uri("/write")).hasStatusOk().bodyText().contains("Sign out");
	}

	@Test
	@WithMockUser(username = "owner", roles = "OWNER")
	void deskKeepsEverythingAboutPostsBehindOneLink() {
		assertThat(mvc.get().uri("/write")).bodyText()
			.containsSubsequence("<details", "<summary>Posts</summary>", "href=\"/write/posts\">All posts</a>",
					"href=\"/write/posts/new\">Write a new post</a>",
					"href=\"/write/import\">Import from Obsidian</a>", "href=\"/write/images\">Images</a>",
					"</details>", "href=\"/write/comments\">Comments</a>", "href=\"/write/views\">Stats</a>",
					"href=\"/\">Site</a>");
	}

	@Test
	void ownerSignsInWithTheConfiguredPassword() {
		MvcTestResult result = login("10.0.0.1", "a-long-test-password");

		assertThat(result).matches(authenticated().withUsername("owner").withRoles("OWNER"));
		assertThat(result).hasRedirectedUrl("/write");
	}

	@Test
	void wrongPasswordIsRefused() {
		MvcTestResult result = login("10.0.0.2", "not-the-password");

		assertThat(result).matches(unauthenticated());
		assertThat(result).hasRedirectedUrl("/login?error");
	}

	@Test
	void tooManyWrongPasswordsFromOneAddressBlockEvenTheRightOne() {
		for (int i = 0; i < 5; i++) {
			login("10.0.0.3", "guess-" + i);
		}

		MvcTestResult result = login("10.0.0.3", "a-long-test-password");

		assertThat(result).matches(unauthenticated());
		assertThat(result).hasRedirectedUrl("/login?blocked");
	}

	@Test
	void theBlockCannotBeAvoidedByEncodingTheAddress() {
		// "%6c" is the letter "l": the sign-in filter reads this address as /login.
		for (int i = 0; i < 5; i++) {
			login("10.0.0.6", "guess-" + i);
		}

		MvcTestResult result = mvc.post()
			.uri(URI.create("/%6cogin"))
			.param("username", "owner")
			.param("password", "a-long-test-password")
			.with(csrf())
			.with(from("10.0.0.6"))
			.exchange();

		assertThat(result).matches(unauthenticated());
		assertThat(result).hasRedirectedUrl("/login?blocked");
	}

	@Test
	void wrongPasswordsFromOneAddressDoNotBlockAnother() {
		for (int i = 0; i < 5; i++) {
			login("10.0.0.4", "guess-" + i);
		}

		assertThat(login("10.0.0.5", "a-long-test-password")).matches(authenticated());
	}

	@Test
	void signingInForgetsEarlierWrongPasswords() {
		for (int round = 0; round < 2; round++) {
			for (int i = 0; i < 4; i++) {
				login("10.0.0.7", "guess-" + i);
			}
			assertThat(login("10.0.0.7", "a-long-test-password")).matches(authenticated());
		}
	}

	@Test
	void loginPageSaysWhenSignInIsBlocked() {
		assertThat(mvc.get().uri("/login?blocked")).bodyText().contains("Too many attempts");
	}

	@Test
	@WithMockUser(username = "owner", roles = "OWNER")
	void ownerSignsOut() {
		assertThat(mvc.post().uri("/logout").with(csrf())).hasRedirectedUrl("/");
	}

	private MvcTestResult login(String address, String password) {
		return mvc.post()
			.uri("/login")
			.param("username", "owner")
			.param("password", password)
			.with(csrf())
			.with(from(address))
			.exchange();
	}

	static RequestPostProcessor from(String address) {
		return request -> {
			request.setRemoteAddr(address);
			return request;
		};
	}

}
