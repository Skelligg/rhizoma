package rhizoma.pages;

import java.net.URI;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Gives every page the site's full address, without a slash at the end, for the link preview tags
 * that must name pages and pictures by their full address.
 */
@ControllerAdvice
class SiteAddress {

	private final String site;

	SiteAddress(@Value("${rhizoma.site-url}") URI siteUrl) {
		String base = siteUrl.toString();
		this.site = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
	}

	@ModelAttribute("site")
	String site() {
		return site;
	}

}
