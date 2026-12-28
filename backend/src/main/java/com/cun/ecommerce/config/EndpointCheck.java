package com.cun.ecommerce.config;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Runs when Spring MVC has chosen the endpoint, before its controller. The filter chain only compares addresses: the rule of
 * /shops/{id} also matches /shops/mine. So the endpoint must be the one of the rule that let the request in. One without a rule of
 * its own is refused, whatever other rules match.
 */
final class EndpointCheck implements HandlerInterceptor {

    /** Request attribute with the path of the rule that let the request in. */
    static final String PATH = EndpointCheck.class.getName() + ".path";

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // The container forwards to /error itself. A client that asks for it is denied by the filter chain.
        if (request.getDispatcherType() == DispatcherType.ERROR) {
            return true;
        }
        // The method is already compared: the filter chain chose the rule by it.
        var path = request.getAttribute(PATH);
        if (path != null && path.equals(request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE))) {
            return true;
        }
        throw new AccessDeniedException("The endpoint has no rule of its own");
    }
}
