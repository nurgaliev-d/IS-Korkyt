package edu.korkyt.webnotes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "LAB12_PASSWORD=local-test-phrase", "spring.datasource.url=jdbc:h2:mem:security-test;DB_CLOSE_DELAY=-1"
})
class NotesSecurityTest {
    private static final JsonMapper JSON = new JsonMapper();
    private static final String NOTE_URL = "/api/notes";

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void requiresAuthenticationAndSendsSecurityHeaders() throws Exception {
        var client = new Session();
        assertEquals(401, client.get(NOTE_URL).statusCode());
        assertEquals(302, client.get("/").statusCode());
        var token = new Session().get("/csrf");
        String cookie = token.headers().firstValue("Set-Cookie").orElseThrow();
        assertTrue(cookie.contains("HttpOnly"));
        assertTrue(cookie.contains("SameSite=Lax"));
        assertTrue(token.headers().firstValue("Cache-Control").orElseThrow().contains("no-store"));
        String policy = client.get("/login.html").headers().firstValue("Content-Security-Policy").orElseThrow();
        assertTrue(policy.contains("script-src 'self'"));
        assertTrue(policy.contains("frame-ancestors 'none'"));
        assertFalse(policy.contains("unsafe-inline"));
    }

    @Test
    void treatsQuotesAndWildcardCharactersAsLiteralSearchText() throws Exception {
        var client = signedIn();
        var token = client.token();
        String literal = "O'Connor 100%_notes";
        String first = create(client, token, literal, "First test note");
        String second = create(client, token, "OConnor 100XAnotes", "Second test note");
        try {
            var results = search(client, literal);
            assertEquals(1, results.size());
            assertEquals(first, results.get(0).get("id").asString());
            assertEquals(1, search(client, "%_").size());
            assertEquals(0, search(client, "'quoted'; -- memo").size());
        } finally {
            client.delete(first, token);
            client.delete(second, token);
        }
    }

    @Test
    void requiresMatchingSessionCsrfTokenToCreateAndDelete() throws Exception {
        var client = signedIn();
        var token = client.token();
        var wrongSession = signedIn().token();
        String title = "CSRF demonstration note";
        assertEquals(403, client.create(title, "Body", null).statusCode());
        assertEquals(403, client.create(title, "Body", new Token(token.header(), "invalid")).statusCode());
        assertEquals(403, client.create(title, "Body", wrongSession).statusCode());
        assertEquals(0, search(client, title).size());

        String id = create(client, token, title, "Body");
        assertEquals(403, client.delete(id, null).statusCode());
        assertEquals(403, client.delete(id, wrongSession).statusCode());
        assertEquals(id, search(client, title).get(0).get("id").asString());
        assertEquals(204, client.delete(id, token).statusCode());
        assertEquals(0, search(client, title).size());
    }

    @Test
    void rejectsBlankNotesAndOverlongSearches() throws Exception {
        var client = signedIn();
        var token = client.token();
        assertEquals(400, client.create(" ", "Body", token).statusCode());
        assertEquals(400, client.create("Title", " ", token).statusCode());
        assertEquals(400, client.get(NOTE_URL + "?q=" + "a".repeat(101)).statusCode());
    }

    @Test
    void readsExistingRowsAndScopesSearchAndDeleteToTheOwner() throws Exception {
        UUID ownId = UUID.randomUUID();
        UUID otherId = UUID.randomUUID();
        String insert = "INSERT INTO notes (id, owner, title, body) VALUES (?, ?, ?, ?)";
        jdbc.update(insert, ownId, "student", "Existing note", "Legacy BODY");
        try {
            jdbc.update(insert, otherId, "other", "Existing note", "Legacy BODY");
            var client = signedIn();
            var token = client.token();
            var results = search(client, "legacy body");
            assertEquals(1, results.size());
            assertEquals(ownId.toString(), results.get(0).get("id").asString());
            assertEquals(3, results.get(0).size());
            assertEquals(404, client.delete(otherId.toString(), token).statusCode());
            assertEquals(204, client.delete(ownId.toString(), token).statusCode());
            assertEquals(0, search(client, "legacy body").size());
            assertEquals("other", jdbc.queryForObject("SELECT owner FROM notes WHERE id = ?", String.class, otherId));
        } finally {
            jdbc.update("DELETE FROM notes WHERE id IN (?, ?)", ownId, otherId);
        }
    }

    @Test
    void protectsSignInAndSignOutWithCsrf() throws Exception {
        var client = new Session();
        assertEquals(403, client.login(null).statusCode());
        assertLogin(client);
        assertEquals(403, client.post("/logout", "application/x-www-form-urlencoded", "", null).statusCode());
        assertEquals(200, client.get(NOTE_URL).statusCode());
        assertEquals(302, client.post("/logout", "application/x-www-form-urlencoded", "", client.token()).statusCode());
        assertEquals(401, client.get(NOTE_URL).statusCode());
    }

    private Session signedIn() throws Exception {
        var client = new Session();
        assertLogin(client);
        return client;
    }

    private void assertLogin(Session client) throws Exception {
        var response = client.login(client.token());
        assertEquals(302, response.statusCode());
        assertEquals("/", URI.create(response.headers().firstValue("Location").orElseThrow()).getPath());
    }

    private String create(Session client, Token token, String title, String body) throws Exception {
        var response = client.create(title, body, token);
        assertEquals(201, response.statusCode());
        return JSON.readTree(response.body()).get("id").asString();
    }

    private JsonNode search(Session client, String text) throws Exception {
        var response = client.get(NOTE_URL + "?q=" + URLEncoder.encode(text, StandardCharsets.UTF_8));
        assertEquals(200, response.statusCode());
        return JSON.readTree(response.body());
    }

    private record Token(String header, String value) {}

    private final class Session {
        private final HttpClient http = HttpClient.newBuilder()
                .cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL))
                .connectTimeout(Duration.ofSeconds(5))
                .build();

        Token token() throws Exception {
            var response = get("/csrf");
            assertEquals(200, response.statusCode());
            var payload = JSON.readTree(response.body());
            return new Token(payload.get("headerName").asString(), payload.get("token").asString());
        }

        HttpResponse<String> get(String path) throws Exception {
            return send(request(path));
        }

        HttpResponse<String> login(Token token) throws Exception {
            return post("/login", "application/x-www-form-urlencoded",
                    "username=student&password=local-test-phrase", token);
        }

        HttpResponse<String> create(String title, String text, Token token) throws Exception {
            return post(NOTE_URL, "application/json",
                    JSON.writeValueAsString(Map.of("title", title, "body", text)), token);
        }

        HttpResponse<String> delete(String id, Token token) throws Exception {
            return send(withToken(request(NOTE_URL + "/" + id).DELETE(), token));
        }

        HttpResponse<String> post(String path, String contentType, String body, Token token) throws Exception {
            var builder = request(path).header("Content-Type", contentType)
                    .POST(HttpRequest.BodyPublishers.ofString(body));
            return send(withToken(builder, token));
        }

        private HttpRequest.Builder request(String path) {
            return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                    .timeout(Duration.ofSeconds(10));
        }

        private HttpRequest.Builder withToken(HttpRequest.Builder builder, Token token) {
            return token == null ? builder : builder.header(token.header(), token.value());
        }

        private HttpResponse<String> send(HttpRequest.Builder builder) throws Exception {
            return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        }
    }
}
