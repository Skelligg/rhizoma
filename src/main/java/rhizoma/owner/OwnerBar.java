package rhizoma.owner;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/** What the owner's bar at the top of the site's pages needs, and the owner's handle. Readers never see the bar. */
@ControllerAdvice
class OwnerBar {

	@ModelAttribute
	void addTo(Model model, HttpServletRequest request) {
		boolean owner = OwnerView.isOwner();
		model.addAttribute("ownerSignedIn", owner);
		model.addAttribute("ownerTools", owner && !OwnerView.inReaderView(request));
		model.addAttribute("currentPath", request.getRequestURI());
		model.addAttribute("ownerHandle", OwnerView.HANDLE);
	}

}
