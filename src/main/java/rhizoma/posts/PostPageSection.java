package rhizoma.posts;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.ui.Model;

/**
 * Something another section shows on a post's page, below the post. Implementations add what
 * their part of the page template needs to the model.
 */
public interface PostPageSection {

	void addTo(PublishedPost post, Model model, HttpServletRequest request);

}
