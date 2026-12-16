package rhizoma.comments;

import java.time.Duration;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * The anti-abuse limits for comments. They are not in the repository: they come from
 * environment variables on the server, or from a private file in development.
 *
 * @param perAddress how many comments one address may send within the window
 * @param window how long comments from an address are counted
 * @param minSeconds how long a form must have been open before it is sent
 */
@Validated
@ConfigurationProperties("rhizoma.comments")
record CommentProperties(@Positive int perAddress, @NotNull Duration window, @PositiveOrZero int minSeconds) {
}
