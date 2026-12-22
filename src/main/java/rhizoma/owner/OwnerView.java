package rhizoma.owner;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Who is looking, as other sections need to know it: whether the owner is signed in, and whether
 * the owner has switched to seeing pages as a reader does.
 */
public final class OwnerView {

	/** The owner's name on the site: under their posts and on their comments. */
	public static final String HANDLE = "fl4";

	static final String READER_VIEW = OwnerView.class.getName() + ".readerView";

	private OwnerView() {
	}

	/** Whether the owner is signed in, in either view. */
	public static boolean isOwner() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		return authentication != null && authentication.isAuthenticated()
				&& authentication.getAuthorities().stream().anyMatch(a -> "ROLE_OWNER".equals(a.getAuthority()));
	}

	/** Whether to show the owner's tools: signed in, and not seeing the page as a reader. */
	public static boolean showsOwnerTools(HttpServletRequest request) {
		return isOwner() && !inReaderView(request);
	}

	static boolean inReaderView(HttpServletRequest request) {
		// getSession(false): looking never creates a session, so readers still get no cookie.
		HttpSession session = request.getSession(false);
		return session != null && Boolean.TRUE.equals(session.getAttribute(READER_VIEW));
	}

}
