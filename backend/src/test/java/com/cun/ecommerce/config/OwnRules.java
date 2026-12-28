package com.cun.ecommerce.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import org.springframework.web.servlet.HandlerMapping;

/** For a filter chain of a test that decides about access itself. Without this, {@link EndpointCheck} refuses its endpoints. */
public final class OwnRules {

    private OwnRules() {}

    public static HttpServletRequest accept(HttpServletRequest request) {
        return new HttpServletRequestWrapper(request) {
            @Override
            public Object getAttribute(String name) {
                return super.getAttribute(
                        name.equals(EndpointCheck.PATH) ? HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE : name);
            }
        };
    }
}
