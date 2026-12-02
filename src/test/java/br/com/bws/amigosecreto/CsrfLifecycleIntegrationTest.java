package br.com.bws.amigosecreto;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestConstructor;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Real Tomcat + browser-like cookie jar: every Set-Cookie, including deletion, is applied. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1", "spring.datasource.url=jdbc:h2:mem:csrf-lifecycle;DB_CLOSE_DELAY=-1"})
@ActiveProfiles("test")
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class CsrfLifecycleIntegrationTest {
    private static final String PASSWORD = "Synthetic!2026";
    private final URI base;
    private final ObjectMapper json;
    private final SecurityFilterChain chain;

    CsrfLifecycleIntegrationTest(@LocalServerPort int port, ObjectMapper json, SecurityFilterChain chain) {
        this.base = URI.create("http://127.0.0.1:" + port);
        this.json = json;
        this.chain = chain;
    }

    private final class Browser {
        private final CookieManager jar = new CookieManager(null, CookiePolicy.ACCEPT_ORIGINAL_SERVER);
        private final HttpClient http = HttpClient.newBuilder().cookieHandler(jar)
                .connectTimeout(Duration.ofSeconds(10)).build();
        private final String email = UUID.randomUUID() + "@example.test";
        private String masked;

        Reply call(String method, String path, Object input) throws Exception {
            return callWithToken(method, path, input, masked);
        }

        Reply callWithToken(String method, String path, Object input, String token) throws Exception {
            var request = HttpRequest.newBuilder(base.resolve(path)).timeout(Duration.ofSeconds(15))
                    .header("Accept", "application/json");
            if (token != null && !method.equals("GET")) request.header("X-CSRF-TOKEN", token);
            var content = input == null ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(input));
            if (input != null) request.header("Content-Type", "application/json");
            var response = http.send(request.method(method, content).build(), HttpResponse.BodyHandlers.ofByteArray());
            return new Reply(response.statusCode(), response.body().length == 0 ? null : json.readTree(response.body()),
                    response.headers().allValues("Set-Cookie"));
        }

        String cookie(String name) {
            return jar.getCookieStore().getCookies().stream().filter(c -> name.equals(c.getName()) && !c.hasExpired())
                    .map(HttpCookie::getValue).findFirst().orElse(null);
        }

        String bootstrap() throws Exception {
            Reply response = call("GET", "/api/v1/auth/csrf", null);
            assertThat(response.status()).isEqualTo(200);
            assertThat(response.body().path("headerName").asText()).isEqualTo("X-CSRF-TOKEN");
            masked = response.body().path("token").asText();
            assertThat(masked.isEmpty()).isFalse();
            assertThat(cookie("noel-csrf") != null).isTrue();
            return masked;
        }

        Reply register(String name) throws Exception {
            if (masked == null) bootstrap();
            Reply response = call("POST", "/api/v1/auth/register", Map.of("name", name, "email", email,
                    "password", PASSWORD, "passwordConfirmation", PASSWORD));
            assertThat(response.status()).isEqualTo(201);
            assertThat(cookie("noel-session") != null).isTrue();
            assertThat(cookie("noel-csrf") == null).isTrue();
            return response;
        }

        void unchanged(Reply response, String expectedCookie, int status) {
            assertThat(response.status()).isEqualTo(status);
            // Avoid printing cookie values on a regression failure.
            assertThat(expectedCookie != null).as("CSRF cookie must still be present").isTrue();
            assertThat(expectedCookie.equals(cookie("noel-csrf")))
                    .as("ordinary request must preserve the underlying CSRF cookie").isTrue();
            assertThat(response.cookies().stream().anyMatch(v -> v.startsWith("noel-csrf=")))
                    .as("ordinary request must not set or clear CSRF").isFalse();
            assertThat(cookie("JSESSIONID") == null).isTrue();
        }
    }

    private record Reply(int status, JsonNode body, List<String> cookies) {
        @Override public String toString() { return "HTTP " + status; }
    }

    private Map<String, Object> event(String name) {
        return Map.of("name", name, "eventDate", "2100-12-25", "location", "Salão fictício",
                "address", "Rua Fictícia, 10", "minGiftAmount", 50, "maxGiftAmount", 100);
    }

    @Test void registrationBootstrapThenIdentityReadsPreserveCsrfAndAllowGroupCreation() throws Exception {
        Path evidence = Path.of("target/validation/csrf-filter-chain.txt");
        Files.createDirectories(evidence.getParent());
        Files.write(evidence, chain.getFilters().stream().map(f -> f.getClass().getName()).toList());
        Browser browser = new Browser();
        Reply registered = browser.register("Ana");
        browser.bootstrap();
        String cookie = browser.cookie("noel-csrf");
        JsonNode persistedExpiry = null;
        for (int i = 0; i < 3; i++) {
            Reply me = browser.call("GET", "/api/v1/auth/me", null);
            browser.unchanged(me, cookie, 200);
            // H2 TIMESTAMP(6) rounds the initially issued nanosecond Instant to microseconds.
            var issued = java.time.Instant.parse(registered.body().path("expiresAt").asText());
            var stored = java.time.Instant.parse(me.body().path("expiresAt").asText());
            assertThat(Duration.between(issued, stored).abs()).isLessThanOrEqualTo(Duration.ofNanos(1000));
            if (persistedExpiry != null) assertThat(me.body().path("expiresAt")).isEqualTo(persistedExpiry);
            persistedExpiry = me.body().path("expiresAt");
            browser.unchanged(browser.call("GET", "/api/v1/me/groups", null), cookie, 200);
        }
        browser.unchanged(browser.call("POST", "/api/v1/groups", event("Família")), cookie, 201);
    }

    @Test void sameMaskedTokenSurvivesAdministrativeReadsRestrictionsEditsAndDraw() throws Exception {
        Browser owner = new Browser(); owner.register("Ana"); owner.bootstrap();
        String cookie = owner.cookie("noel-csrf");
        var input = new java.util.HashMap<>(event("Natal")); input.put("participate", true);
        Reply creation = owner.call("POST", "/api/v1/groups", input); owner.unchanged(creation, cookie, 201);
        String group = "/api/v1/groups/" + creation.body().path("group").path("id").asText();
        long own = creation.body().path("organizerParticipant").path("id").asLong();
        long[] ids = new long[2];
        for (int i = 0; i < 2; i++) {
            Browser person = new Browser(); person.register("Participante " + i); person.bootstrap();
            Reply joined = person.call("POST", group + "/participants", Map.of("giftSuggestions", "Livros"));
            assertThat(joined.status()).isEqualTo(201); ids[i] = joined.body().path("id").asLong();
        }
        for (String path : List.of(group, group + "/admin", group + "/admin/participants", group + "/admin/restrictions", group + "/result"))
            owner.unchanged(owner.call("GET", path, null), cookie, 200);
        long restriction = 0;
        for (long id : ids) {
            Reply added = owner.call("POST", group + "/admin/restrictions", Map.of("sourceId", own, "targetId", id));
            owner.unchanged(added, cookie, 201); restriction = added.body().path("id").asLong();
        }
        owner.unchanged(owner.call("PUT", group + "/admin", event("Natal atualizado")), cookie, 200);
        Reply impossible = owner.call("POST", group + "/admin/draw", null);
        owner.unchanged(impossible, cookie, 409); assertThat(impossible.body().path("code").asText()).isEqualTo("IMPOSSIBLE_DRAW");
        owner.unchanged(owner.call("DELETE", group + "/admin/restrictions/" + restriction, null), cookie, 204);
        Reply drawn = owner.call("POST", group + "/admin/draw", null); owner.unchanged(drawn, cookie, 200);
        assertThat(drawn.body().path("status").asText()).isEqualTo("DRAWN");
        Reply result = owner.call("GET", group + "/result", null); owner.unchanged(result, cookie, 200);
        owner.unchanged(owner.call("PUT", group + "/admin", event("Novo encontro")), cookie, 200);
        Reply after = owner.call("GET", group + "/result", null); owner.unchanged(after, cookie, 200);
        assertThat(after.body().path("recipient")).isEqualTo(result.body().path("recipient"));
    }

    @Test void loginRotatesOnlyOnSuccessAndRequiresNewBootstrap() throws Exception {
        Browser browser = new Browser(); browser.register("Ana"); browser.bootstrap();
        String originalSession = browser.cookie("noel-session"), csrf = browser.cookie("noel-csrf"), oldMask = browser.masked;
        Reply failed = browser.call("POST", "/api/v1/auth/login", Map.of("email", browser.email, "password", "Incorreta!2026"));
        browser.unchanged(failed, csrf, 401);
        assertThat(originalSession.equals(browser.cookie("noel-session"))).isTrue();
        Reply login = browser.call("POST", "/api/v1/auth/login", Map.of("email", browser.email, "password", PASSWORD));
        assertThat(login.status()).isEqualTo(200);
        assertThat(originalSession.equals(browser.cookie("noel-session"))).isFalse();
        assertThat(browser.cookie("noel-csrf") == null).isTrue();
        rejectsCsrf(browser.callWithToken("POST", "/api/v1/groups", event("Inválido"), oldMask));
        browser.bootstrap();
        rejectsCsrf(browser.callWithToken("POST", "/api/v1/groups", event("Inválido"), oldMask));
        browser.unchanged(browser.call("POST", "/api/v1/groups", event("Após login")), browser.cookie("noel-csrf"), 201);
        assertThat(replaySession(originalSession)).isEqualTo(401);
    }

    @Test void registrationOfAnotherAccountRotatesSessionAndCsrf() throws Exception {
        Browser browser = new Browser(); browser.register("Ana"); browser.bootstrap();
        String oldSession = browser.cookie("noel-session"), oldMask = browser.masked;
        Reply registered = browser.call("POST", "/api/v1/auth/register", Map.of("name", "Bruna", "email", UUID.randomUUID() + "@example.test",
                "password", PASSWORD, "passwordConfirmation", PASSWORD));
        assertThat(registered.status()).isEqualTo(201); assertThat(browser.cookie("noel-csrf") == null).isTrue();
        browser.bootstrap();
        rejectsCsrf(browser.callWithToken("POST", "/api/v1/groups", event("Inválido"), oldMask));
        assertThat(replaySession(oldSession)).isEqualTo(401);
        Reply me = browser.call("GET", "/api/v1/auth/me", null);
        browser.unchanged(me, browser.cookie("noel-csrf"), 200);
        assertThat(me.body().path("user").path("name").asText()).isEqualTo("Bruna");
    }

    @Test void logoutDeletesCookiesRevokesOnlyCurrentSessionAndInvalidatesPreviousCsrf() throws Exception {
        Browser one = new Browser(); one.register("Ana"); one.bootstrap();
        Browser two = new Browser(); two.bootstrap();
        assertThat(two.call("POST", "/api/v1/auth/login", Map.of("email", one.email, "password", PASSWORD)).status()).isEqualTo(200);
        two.bootstrap();
        String oldSession = one.cookie("noel-session"), oldMask = one.masked;
        assertThat(one.call("POST", "/api/v1/auth/logout", null).status()).isEqualTo(204);
        assertThat(one.cookie("noel-session") == null && one.cookie("noel-csrf") == null).isTrue();
        rejectsCsrf(one.callWithToken("POST", "/api/v1/auth/login", Map.of("email", one.email, "password", PASSWORD), oldMask));
        one.bootstrap();
        rejectsCsrf(one.callWithToken("POST", "/api/v1/auth/login", Map.of("email", one.email, "password", PASSWORD), oldMask));
        assertThat(one.call("GET", "/api/v1/auth/me", null).status()).isEqualTo(401);
        assertThat(replaySession(oldSession)).isEqualTo(401);
        two.unchanged(two.call("GET", "/api/v1/auth/me", null), two.cookie("noel-csrf"), 200);
    }

    @Test void missingForgedRawAndOtherBrowsersTokensAreRejectedWithoutLosingValidSession() throws Exception {
        Browser one = new Browser(); one.register("Ana"); one.bootstrap();
        Browser two = new Browser(); two.register("Bruna"); two.bootstrap();
        String cookie = one.cookie("noel-csrf");
        for (String invalid : new String[]{null, "forged", cookie, two.masked})
            rejectsCsrf(one.callWithToken("POST", "/api/v1/groups", event("Inválido"), invalid));
        rejectsCsrf(one.callWithToken("POST", "/api/v1/groups?token=forged&_csrf=forged", event("Inválido"), null));
        Reply group = one.call("POST", "/api/v1/groups", event("Privado")); one.unchanged(group, cookie, 201);
        String id = group.body().path("group").path("id").asText();
        Reply denied = two.call("PUT", "/api/v1/groups/" + id + "/admin", event("Outro usuário"));
        two.unchanged(denied, two.cookie("noel-csrf"), 403);
        assertThat(denied.body().path("code").asText()).isEqualTo("FORBIDDEN");
        assertThat(two.call("GET", "/api/v1/me/groups", null).body().path("administered").isEmpty()).isTrue();
    }

    @Test void differentXorMasksForSameUnderlyingCookieRemainValid() throws Exception {
        Browser browser = new Browser(); browser.register("Ana"); String first = browser.bootstrap();
        String cookie = browser.cookie("noel-csrf"), second = browser.bootstrap();
        assertThat(first.equals(second)).isFalse(); assertThat(cookie.equals(browser.cookie("noel-csrf"))).isTrue();
        browser.unchanged(browser.callWithToken("POST", "/api/v1/groups", event("Primeiro"), first), cookie, 201);
        browser.unchanged(browser.callWithToken("POST", "/api/v1/groups", event("Segundo"), second), cookie, 201);
        browser.unchanged(browser.callWithToken("POST", "/api/v1/groups", event("Terceiro"), first), cookie, 201);
    }

    @Test void openApiCsrfBootstrapHasNoQueryOrRequestBody() throws Exception {
        Reply response = new Browser().call("GET", "/v3/api-docs", null);
        assertThat(response.status()).isEqualTo(200);
        JsonNode operation = response.body().path("paths").path("/api/v1/auth/csrf").path("get");
        assertThat(operation.path("parameters").isMissingNode() || operation.path("parameters").isEmpty()).isTrue();
        assertThat(operation.has("requestBody")).isFalse();
        assertThat(response.body().path("components").path("schemas").has("CsrfToken")).isFalse();
    }

    private void rejectsCsrf(Reply response) {
        assertThat(response.status()).isEqualTo(403);
        assertThat(response.body().path("code").asText()).isEqualTo("CSRF_INVALID");
    }

    private int replaySession(String revoked) throws Exception {
        // Deliberate attacker replay in a separate client, not persistence of a deleted jar cookie.
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(base.resolve("/api/v1/auth/me"))
                .header("Cookie", "noel-session=" + revoked).GET().build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }
}
