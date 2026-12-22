package rhizoma.subscribers;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Tells every page whether emails go out yet, for the sign-up box at its corner. Emails go out
 * only once an email service is set up (spring.mail.host). Until then the box says they start later.
 */
@ControllerAdvice
class EmailsStarted {

	private final boolean started;

	EmailsStarted(@Value("${spring.mail.host:}") String mailHost) {
		this.started = !mailHost.isBlank();
	}

	@ModelAttribute("emailsStarted")
	boolean emailsStarted() {
		return started;
	}

}
