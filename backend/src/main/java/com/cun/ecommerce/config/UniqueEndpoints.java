package com.cun.ecommerce.config;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.webmvc.actuate.endpoint.web.AbstractWebMvcEndpointHandlerMapping;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfoHandlerMapping;

/**
 * Stops the start if two controller methods share a method and a path. Spring MVC allows that and chooses by a header, a parameter or
 * a media type. An {@link EndpointRule} knows only method and path, so its decision would also count for a controller method that
 * nobody has thought about. Runs before the server accepts requests.
 */
@Component
class UniqueEndpoints implements SmartInitializingSingleton {

    private record Endpoint(Set<RequestMethod> methods, HandlerMethod handler, boolean ofActuator) {

        /** No method means every method. */
        boolean overlaps(Endpoint other) {
            // Actuator offers its thread dump as JSON and as text. Both are one endpoint of a library, closed without a
            // rule.
            return !(ofActuator && other.ofActuator)
                    && (methods.isEmpty()
                            || other.methods.isEmpty()
                            || methods.stream().anyMatch(other.methods::contains));
        }
    }

    private final ApplicationContext application;

    UniqueEndpoints(ApplicationContext application) {
        this.application = application;
    }

    @Override
    public void afterSingletonsInstantiated() {
        var byPath = new HashMap<String, List<Endpoint>>();
        // All of them together: an endpoint of Actuator is in another mapping than the controllers.
        for (var mapping : application
                .getBeansOfType(RequestMappingInfoHandlerMapping.class)
                .values()) {
            mapping.getHandlerMethods().forEach((info, handler) -> {
                var endpoint = new Endpoint(
                        info.getMethodsCondition().getMethods(),
                        handler,
                        mapping instanceof AbstractWebMvcEndpointHandlerMapping);
                for (var path : info.getPatternValues()) {
                    // The name of a variable makes no difference: /shops/{id} and /shops/{slug} are the same addresses.
                    var others = byPath.computeIfAbsent(path.replaceAll("\\{\\w+}", "{}"), key -> new ArrayList<>());
                    others.stream().filter(endpoint::overlaps).findFirst().ifPresent(other -> {
                        throw new IllegalStateException("Two controller methods for one method and path, " + path + ": "
                                + other.handler() + " and " + handler);
                    });
                    others.add(endpoint);
                }
            });
        }
    }
}
