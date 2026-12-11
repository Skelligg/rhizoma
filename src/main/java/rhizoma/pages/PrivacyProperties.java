package rhizoma.pages;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Who is responsible for the site's data, as the privacy page names them. Kept out of the
 * repository because it names a person.
 *
 * @param owner the name of the person who runs the site
 * @param email where readers write about their data
 */
@Validated
@ConfigurationProperties("rhizoma.privacy")
record PrivacyProperties(@NotBlank String owner, @NotBlank @Email String email) {
}
