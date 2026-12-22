package rhizoma.owner;

import java.time.Duration;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * The owner's account and the limit on wrong passwords. None of these are in the repository:
 * they come from environment variables on the server, or from a private file in development.
 *
 * @param username the name the owner signs in with
 * @param password the owner's password, at least 12 characters
 * @param loginAttempts how many wrong passwords one address may send within the window
 * @param loginWindow how long wrong passwords are counted
 */
@Validated
@ConfigurationProperties("rhizoma.owner")
record OwnerProperties(@NotBlank String username, @NotNull @Size(min = 12) String password,
		@Positive int loginAttempts, @NotNull Duration loginWindow) {
}
