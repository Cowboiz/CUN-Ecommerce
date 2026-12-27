package com.cun.fixture;

import com.cun.fixture.ApiClient.Answer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import tools.jackson.databind.json.JsonMapper;

/** Keeps cookies between requests and sends the CSRF token, as the frontend does. Checks every answer against the contract. */
public final class Browser {

    private static final String AUTH = "/api/v1/auth/";
    private static final String TOKEN = "XSRF-TOKEN";

    private final ApiClient api;
    public final Map<String, String> cookies = new LinkedHashMap<>();

    private final boolean checked;

    public Browser(int port) {
        this(port, true);
    }

    /** @param checked false in a process that cannot reach the document of the contract */
    public Browser(int port, boolean checked) {
        api = new ApiClient(port);
        this.checked = checked;
    }

    public Answer me(String... headers) {
        return send(HttpMethod.GET, AUTH + "me", null, headers);
    }

    public Answer login(String email, String password, String... headers) {
        fetchToken();
        return send(
                HttpMethod.POST,
                AUTH + "login",
                JsonMapper.shared().writeValueAsString(Map.of("email", email, "password", password)),
                headers);
    }

    public Answer logout() {
        fetchToken();
        return send(HttpMethod.POST, AUTH + "logout", null);
    }

    public String session() {
        return cookies.entrySet().stream()
                .filter(cookie -> cookie.getKey().endsWith("CUN_SESSION"))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(null);
    }

    public String token() {
        return cookies.get(TOKEN);
    }

    private void fetchToken() {
        if (token() == null) {
            me();
        }
    }

    /** With exactly the present cookies. The header with the token is sent only if the cookie exists. */
    public Answer send(HttpMethod method, String path, String body, String... headers) {
        var all = new ArrayList<>(List.of(headers));
        if (!cookies.isEmpty()) {
            all.add("Cookie");
            all.add(String.join(
                    "; ",
                    cookies.entrySet().stream()
                            .map(it -> it.getKey() + "=" + it.getValue())
                            .toList()));
        }
        if (token() != null && method != HttpMethod.GET) {
            all.addAll(List.of("X-XSRF-TOKEN", token()));
        }
        if (body != null) {
            all.addAll(List.of("Content-Type", "application/json"));
        }
        var answer = api.send(method, path, body, all.toArray(String[]::new));
        for (var cookie : answer.headers().getOrEmpty(HttpHeaders.SET_COOKIE)) {
            var name = cookie.substring(0, cookie.indexOf('='));
            // Spring Session writes an age, Tomcat a date.
            if (cookie.contains("Max-Age=0") || cookie.contains("Expires=Thu, 01 Jan 1970")) {
                cookies.remove(name);
            } else {
                cookies.put(name, cookie.substring(name.length() + 1).replaceFirst(";.*", ""));
            }
        }
        return checked ? OpenApiContract.check(method, path, answer) : answer;
    }
}
