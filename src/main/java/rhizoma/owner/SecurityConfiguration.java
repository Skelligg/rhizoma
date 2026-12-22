package rhizoma.owner;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Who may do what. Everything is public except the owner's desk under {@code /write}.
 * Readers get no session and no cookie: a session starts only when someone opens the login page.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(OwnerProperties.class)
class SecurityConfiguration {

	private static final Logger log = LoggerFactory.getLogger(SecurityConfiguration.class);

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, LoginAttempts attempts) throws Exception {
		http.authorizeHttpRequests(requests -> requests.requestMatchers("/write", "/write/**")
			.hasRole("OWNER")
			.anyRequest()
			.permitAll())
			.formLogin(login -> login.loginPage("/login").defaultSuccessUrl("/write", true).failureUrl("/login?error"))
			.logout(logout -> logout.logoutSuccessUrl("/"))
			// Readers' forms (comments, email sign-up) carry no CSRF token: a token would need a
			// session, and so a cookie, for every reader. Those sections check where a form came
			// from instead. Links in emails must also work without a session.
			.csrf(csrf -> csrf.ignoringRequestMatchers("/posts/*/comments", "/subscribe",
					"/subscribe/confirm", "/unsubscribe"))
			// Remembering the page an outsider tried to open would need a session for every such visit.
			.requestCache(cache -> cache.disable())
			.addFilterBefore(new BlockedLoginFilter(attempts), UsernamePasswordAuthenticationFilter.class);
		return http.build();
	}

	@Bean
	PasswordEncoder passwordEncoder() {
		return PasswordEncoderFactories.createDelegatingPasswordEncoder();
	}

	/** The one account. The password is hashed in memory as the application starts and stored nowhere. */
	@Bean
	UserDetailsService owner(OwnerProperties properties, PasswordEncoder encoder) {
		log.info("The owner signs in as '{}'.", properties.username());
		return new InMemoryUserDetailsManager(User.withUsername(properties.username())
			.password(encoder.encode(properties.password()))
			.roles("OWNER")
			.build());
	}

	/** Turns away sign-in attempts from an address that has sent too many wrong passwords. */
	static final class BlockedLoginFilter extends OncePerRequestFilter {

		/** Matches exactly what the sign-in filter matches, so no spelling of the address slips past. */
		private final RequestMatcher signIn = PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/login");

		private final LoginAttempts attempts;

		BlockedLoginFilter(LoginAttempts attempts) {
			this.attempts = attempts;
		}

		@Override
		protected boolean shouldNotFilter(HttpServletRequest request) {
			return !signIn.matches(request);
		}

		@Override
		protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
				throws ServletException, IOException {
			if (attempts.isBlocked(request.getRemoteAddr())) {
				response.sendRedirect(request.getContextPath() + "/login?blocked");
				return;
			}
			chain.doFilter(request, response);
		}

	}

}
