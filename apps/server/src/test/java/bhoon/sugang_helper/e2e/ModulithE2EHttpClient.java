package bhoon.sugang_helper.e2e;

import static bhoon.sugang_helper.e2e.ModulithE2EFixture.PREFIX;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;

class ModulithE2EHttpClient {

    private static final String CSRF_HEADER = "X-CSRF-TOKEN";

    private final int port;
    private final ObjectMapper mapper;
    private final HttpClient browser;
    private String csrf;

    ModulithE2EHttpClient(int port, ObjectMapper mapper) {
        this.port = port;
        this.mapper = mapper;
        browser = HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL))
                .connectTimeout(Duration.ofSeconds(5)).build();
    }

    void refreshCsrf() throws Exception {
        HttpResponse<String> token = get("/api/auth/csrf");
        assertThat(token.statusCode()).isEqualTo(200);
        csrf = mapper.readTree(token.body()).path("token").asText();
        assertThat(csrf).isNotBlank();
    }

    HttpResponse<String> get(String path) throws Exception {
        return browser.send(HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(15)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    HttpResponse<String> post(String path) throws Exception {
        return browser.send(HttpRequest.newBuilder(uri(PREFIX + path)).timeout(Duration.ofSeconds(20))
                .header(CSRF_HEADER, csrf).POST(HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    HttpResponse<String> apiMutation(String method, String path) throws Exception {
        return browser.send(HttpRequest.newBuilder(uri(path))
                .timeout(Duration.ofSeconds(15)).header(CSRF_HEADER, csrf)
                .method(method, HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
    }

    HttpResponse<String> apiPost(String path, Map<String, Object> body) throws Exception {
        return browser.send(HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(20))
                .header(CSRF_HEADER, csrf).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body))).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    HttpResponse<String> delete(String path) throws Exception {
        return browser.send(HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(20))
                .header(CSRF_HEADER, csrf).DELETE().build(), HttpResponse.BodyHandlers.ofString());
    }

    String sessionId() {
        CookieManager manager = (CookieManager) browser.cookieHandler().orElseThrow();
        String encoded = manager.getCookieStore().getCookies().stream()
                .filter(cookie -> "SESSION".equals(cookie.getName()))
                .map(HttpCookie::getValue)
                .findFirst()
                .orElseThrow();
        return new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }
}
