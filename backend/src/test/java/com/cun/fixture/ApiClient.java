package com.cun.fixture;

import java.io.IOException;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.client.RestTestClient;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Sends real HTTP requests and returns the complete answer. */
public final class ApiClient {

    private final int port;
    private final RestTestClient client;

    public ApiClient(int port) {
        this.port = port;
        client = RestTestClient.bindToServer()
                .baseUrl("http://localhost:" + port)
                .build();
    }

    public record Answer(int status, HttpHeaders headers, String body) {

        public Map<String, Object> json() {
            return JsonMapper.shared().readValue(body, new TypeReference<>() {});
        }

        public String requestId() {
            return headers.getFirst("X-Request-ID");
        }
    }

    public Answer get(String uri, String... headers) {
        return send(HttpMethod.GET, uri, null, headers);
    }

    /** Everything the server sends until it closes the connection, as it is on the wire. */
    public String raw(String uri, String... headers) throws IOException {
        var request = new StringBuilder("GET " + uri + " HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n");
        for (int i = 0; i < headers.length; i += 2) {
            request.append(headers[i]).append(": ").append(headers[i + 1]).append("\r\n");
        }
        try (var socket = new Socket("localhost", port)) {
            socket.setSoTimeout(10_000);
            socket.getOutputStream().write(request.append("\r\n").toString().getBytes(StandardCharsets.US_ASCII));
            return new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** Sends a valid CSRF token. */
    public Answer post(String uri, String body, String... headers) {
        var all = new String[headers.length + 4];
        System.arraycopy(headers, 0, all, 4, headers.length);
        all[0] = "Cookie";
        all[1] = "XSRF-TOKEN=test-token";
        all[2] = "X-XSRF-TOKEN";
        all[3] = "test-token";
        return send(HttpMethod.POST, uri, body, all);
    }

    public Answer send(HttpMethod method, String uri, String body, String... headers) {
        var request = client.method(method).uri(base -> base.path("").build().resolve(URI.create(uri)));
        for (int i = 0; i < headers.length; i += 2) {
            request = request.header(headers[i], headers[i + 1]);
        }
        var result = (body == null ? request : request.body(body))
                .exchange()
                .expectBody(String.class)
                .returnResult();
        return new Answer(result.getStatus().value(), result.getResponseHeaders(), result.getResponseBody());
    }
}
