package rhizoma.views;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import rhizoma.owner.OwnerView;

/**
 * Notes on the request that the owner sent it. {@link ViewFilter} runs outside the security
 * filters, where it can no longer tell.
 */
@Component
class OwnerMarker implements HandlerInterceptor, WebMvcConfigurer {

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		registry.addInterceptor(this);
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		if (OwnerView.isOwner()) {
			request.setAttribute(ViewFilter.BY_OWNER, true);
		}
		return true;
	}

}
