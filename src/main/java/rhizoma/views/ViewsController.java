package rhizoma.views;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
class ViewsController {

	private final ViewCounts counts;

	ViewsController(ViewCounts counts) {
		this.counts = counts;
	}

	@GetMapping("/write/views")
	String views(Model model) {
		model.addAttribute("rows", counts.table());
		return "views/desk";
	}

}
