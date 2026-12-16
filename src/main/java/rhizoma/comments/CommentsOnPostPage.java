package rhizoma.comments;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Component;
import org.springframework.ui.Model;

import rhizoma.owner.OwnerView;
import rhizoma.posts.PostPageSection;
import rhizoma.posts.PublishedPost;

/** The comments and the comment form under a post. */
@Component
class CommentsOnPostPage implements PostPageSection {

	private final CommentService comments;

	private final CommentForms forms;

	CommentsOnPostPage(CommentService comments, CommentForms forms) {
		this.comments = comments;
		this.forms = forms;
	}

	@Override
	public void addTo(PublishedPost post, Model model, HttpServletRequest request) {
		boolean owner = OwnerView.showsOwnerTools(request);
		model.addAttribute("comments", comments.forPost(post.id(), owner));
		model.addAttribute("commentStarted", forms.started());
		model.addAttribute("commenterName", owner ? CommentService.OWNER_NAME
				: CommenterCookie.token(request).flatMap(comments::nameFor).orElse(null));
		model.addAttribute("commentingAsOwner", owner);
		model.addAttribute("commentHeld", request.getParameter("held") != null);
	}

}
