package rhizoma.pages;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * How readers reach the owner about their data, as the privacy page gives it.
 *
 * @param email where readers write about their data
 */
@Validated
@ConfigurationProperties("rhizoma.privacy")
record PrivacyProperties(@NotBlank @Email String email) {
}
