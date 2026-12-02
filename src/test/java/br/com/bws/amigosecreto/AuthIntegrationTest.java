package br.com.bws.amigosecreto;

import br.com.bws.amigosecreto.application.dto.ApiDtos.*;
import br.com.bws.amigosecreto.application.service.*;
import br.com.bws.amigosecreto.application.exception.BusinessException;
import br.com.bws.amigosecreto.domain.repository.*;
import com.fasterxml.jackson.databind.*;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Stream;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.any;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties="spring.datasource.url=jdbc:h2:mem:auth;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000")
@AutoConfigureMockMvc(print=org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint.NONE) @ActiveProfiles("test") @TestConstructor(autowireMode=TestConstructor.AutowireMode.ALL)
@MockitoSpyBean(types=SessionRepository.class)
class AuthIntegrationTest extends ApiTestSupport {
    private final UserRepository users;
    private final SessionRepository sessions;
    private final AuthService auth;
    private final PasswordEncoder encoder;
    private final TokenService tokens;
    AuthIntegrationTest(org.springframework.test.web.servlet.MockMvc mvc,ObjectMapper json,UserRepository users,SessionRepository sessions,
            AuthService auth,PasswordEncoder encoder,TokenService tokens) {
        super(mvc,json); this.users=users; this.sessions=sessions; this.auth=auth; this.encoder=encoder; this.tokens=tokens;
    }
    private Map<String,Object> registration(String email,String password) {
        return new HashMap<>(Map.of("name","  Ana  ","email",email,"password",password,"passwordConfirmation",password));
    }
    @Test void registrationNormalizesEmailCreatesSessionAndNeverReturnsCredentials() throws Exception {
        String local="ana-"+UUID.randomUUID(); String email="  "+local.toUpperCase(Locale.ROOT)+"@EXAMPLE.TEST  ";
        var response=mvc.perform(payload(post("/api/v1/auth/register"),null,registration(email,"Senha!2026"))).andExpect(status().isCreated()).andReturn();
        JsonNode body=body(response); assertThat(body.path("user").path("email").asText()).isEqualTo(local+"@example.test");
        assertThat(body.path("user").path("name").asText()).isEqualTo("Ana"); assertThat(body.toString()).doesNotContain("Senha!2026","Hash","token","verified");
        Cookie cookie=response.getResponse().getCookie("noel-session"); assertThat(cookie.isHttpOnly()).isTrue(); assertThat(cookie.getPath()).isEqualTo("/");
        assertThat(cookie.getDomain()).isNull(); assertThat(cookie.getMaxAge()).isBetween(2591998,2592000);
        String secret=cookie.getValue(); assertThat(secret).matches("[A-Za-z0-9_-]{43}");
        var saved=users.findByEmail(local+"@example.test").orElseThrow(); assertThat(saved.getPasswordHash()).startsWith("$2a$12$"); assertThat(encoder.matches("Senha!2026",saved.getPasswordHash())).isTrue();
        var session=sessions.findByTokenHashAndExpiresAtAfter(tokens.hash(secret),Instant.now()).orElseThrow();
        assertThat(session.getTokenHash()).hasSize(64).isNotEqualTo(secret); assertThat(Duration.between(session.getCreatedAt(),session.getExpiresAt())).isEqualTo(Duration.ofDays(30));
        mvc.perform(get("/api/v1/auth/me").cookie(cookie)).andExpect(status().isOk()).andExpect(jsonPath("user.id").value(saved.getId().toString()))
                .andExpect(header().string("Cache-Control",org.hamcrest.Matchers.containsString("no-store")));
        // Same persisted cookie re-used with a fresh HTTP request, no HttpSession/JSESSIONID.
        mvc.perform(get("/api/v1/auth/me").cookie(new Cookie("noel-session",secret))).andExpect(status().isOk());
    }
    @Test void duplicateEmailUsesNormalizedConstraint() throws Exception {
        Account person=register("Ana"); long count=users.count();
        mvc.perform(payload(post("/api/v1/auth/register"),null,registration(" "+person.email().toUpperCase(Locale.ROOT)+" ","Senha!2026")))
                .andExpect(status().isConflict()).andExpect(jsonPath("code").value("EMAIL_UNAVAILABLE"));
        assertThat(users.count()).isEqualTo(count);
    }
    @Test void simultaneousRegistrationsCommitOnlyOneAccountAndSession() throws Exception {
        String email="race-"+UUID.randomUUID()+"@example.test"; long count=users.count(),sessionCount=sessions.count(); CountDownLatch start=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(2)) {
            Callable<String> task=()-> { start.await(); try { auth.register(new RegisterRequest("Ana",email,"Senha!2026","Senha!2026"),null); return "CREATED"; } catch(BusinessException e) { return e.code(); } };
            var one=pool.submit(task); var two=pool.submit(task); start.countDown();
            assertThat(List.of(one.get(20,TimeUnit.SECONDS),two.get(20,TimeUnit.SECONDS))).containsExactlyInAnyOrder("CREATED","EMAIL_UNAVAILABLE");
        }
        assertThat(users.count()).isEqualTo(count+1); assertThat(sessions.count()).isEqualTo(sessionCount+1);
    }
    @Test void sessionPersistenceFailureRollsBackNewAccount() throws Exception {
        String email="rollback-"+UUID.randomUUID()+"@example.test";
        doThrow(new org.springframework.dao.DataIntegrityViolationException("Synthetic session failure")).when(sessions).save(any());
        try {
            mvc.perform(payload(post("/api/v1/auth/register"),null,registration(email,"Senha!2026"))).andExpect(status().isConflict());
        } finally { reset(sessions); }
        assertThat(users.findByEmail(email)).isEmpty();
    }
    static Stream<String> invalidPasswords() { return Stream.of("Ab1!abc","abcde1!x","ABCDE1!X","Abcdef!x","Abcdef12","Abcde12 ","Aa1!"+"a".repeat(69),"Aa1!"+"é".repeat(35),"Aa1!\ud800abcd","Aa1!😀bc","Abcdefg1\u0301"); }
    @ParameterizedTest @MethodSource("invalidPasswords")
    void rejectsEveryPasswordRequirementWithoutEcho(String password) throws Exception {
        var response=mvc.perform(payload(post("/api/v1/auth/register"),null,registration(UUID.randomUUID()+"@example.test",password)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("code").value("VALIDATION_ERROR")).andReturn();
        assertThat(body(response).path("errors").toString()).contains("72 bytes","maiúscula","minúscula","especial");
        assertThat(body(response).toString()).doesNotContain(password);
    }
    static Stream<String> validPasswords() { return Stream.of("Aa1!abcd","Áé1!abcd","Aa1!"+"a".repeat(68),"Aa1!"+"é".repeat(34),"Aa1!"+"a".repeat(64)+"😀"," Aa1!abcd "); }
    @ParameterizedTest @MethodSource("validPasswords")
    void preservesExactPasswordUnicodeAnd72ByteBoundary(String password) throws Exception {
        String email=UUID.randomUUID()+"@example.test";
        mvc.perform(payload(post("/api/v1/auth/register"),null,registration(email,password))).andExpect(status().isCreated());
        assertThat(encoder.matches(password,users.findByEmail(email).orElseThrow().getPasswordHash())).isTrue();
        mvc.perform(payload(post("/api/v1/auth/login"),null,Map.of("email",email,"password",password))).andExpect(status().isOk());
        mvc.perform(payload(post("/api/v1/auth/login"),null,Map.of("email",email,"password",password+"x")))
                .andExpect(password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length==72?status().isBadRequest():status().isUnauthorized());
    }
    @Test void requiresMatchingConfirmationAndValidNameAndEmail() throws Exception {
        var input=registration(UUID.randomUUID()+"@example.test","Senha!2026"); input.put("passwordConfirmation","Diferente!2026");
        mvc.perform(payload(post("/api/v1/auth/register"),null,input)).andExpect(status().isBadRequest());
        for(String email:List.of("","sem-arroba","a@","a".repeat(255)+"@example.test"))
            mvc.perform(payload(post("/api/v1/auth/register"),null,registration(email,"Senha!2026"))).andExpect(status().isBadRequest());
        input=registration(UUID.randomUUID()+"@example.test","Senha!2026"); input.put("name"," ");
        mvc.perform(payload(post("/api/v1/auth/register"),null,input)).andExpect(status().isBadRequest());
    }
    @Test void loginErrorsAreGenericAndSuccessfulLoginRotatesAndRevokesPreviousCookie() throws Exception {
        Account person=register("Ana");
        for(String email:List.of(person.email(),"unknown-"+UUID.randomUUID()+"@example.test"))
            mvc.perform(payload(post("/api/v1/auth/login"),null,Map.of("email",email,"password","Incorreta!2026")))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("code").value("INVALID_CREDENTIALS")).andExpect(jsonPath("message").value("E-mail ou senha inválidos."));
        var response=mvc.perform(payload(post("/api/v1/auth/login"),person.secret(),Map.of("email"," "+person.email().toUpperCase(Locale.ROOT)+" ","password","Senha!2026")))
                .andExpect(status().isOk()).andReturn();
        Cookie next=response.getResponse().getCookie("noel-session"); assertThat(next.getValue()).isNotEqualTo(person.secret());
        mvc.perform(get("/api/v1/auth/me").cookie(new Cookie("noel-session",person.secret()))).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/auth/me").cookie(next)).andExpect(status().isOk());
    }
    @Test void logoutRevokesCurrentSessionAndExpiryRejectsPersistedCookie() throws Exception {
        Account person=register("Ana");
        mvc.perform(request(post("/api/v1/auth/logout"),person.secret())).andExpect(status().isNoContent()).andExpect(cookie().maxAge("noel-session",0));
        assertThat(sessions.findByTokenHashAndExpiresAtAfter(tokens.hash(person.secret()),Instant.now())).isEmpty();
        mvc.perform(get("/api/v1/auth/me").cookie(new Cookie("noel-session",person.secret()))).andExpect(status().isUnauthorized());
        Account expired=register("Bruna"); var session=sessions.findByTokenHashAndExpiresAtAfter(tokens.hash(expired.secret()),Instant.now()).orElseThrow();
        session.setCreatedAt(Instant.now().minus(Duration.ofDays(2))); session.setExpiresAt(Instant.now().minusSeconds(1)); sessions.save(session);
        mvc.perform(get("/api/v1/auth/me").cookie(new Cookie("noel-session",expired.secret()))).andExpect(status().isUnauthorized()).andExpect(cookie().maxAge("noel-session",0));
    }
    @Test void csrfRequiredEvenForLoginRegistrationAndLogoutAndCannotUseQueryToken() throws Exception {
        for(String path:List.of("/api/v1/auth/register","/api/v1/auth/login","/api/v1/auth/logout","/api/v1/groups"))
            mvc.perform(post(path).contentType("application/json").content("{}")).andExpect(status().isForbidden()).andExpect(jsonPath("code").value("CSRF_INVALID"));
        var bootstrap=mvc.perform(get("/api/v1/auth/csrf")).andExpect(status().isOk()).andReturn(); Cookie cookie=bootstrap.getResponse().getCookie("noel-csrf"); String token=body(bootstrap).path("token").asText();
        assertThat(cookie.isHttpOnly()).isTrue();
        mvc.perform(post("/api/v1/auth/login").cookie(cookie).param("_csrf",token).contentType("application/json").content("{}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/auth/login").cookie(cookie).header("X-CSRF-TOKEN","forged").contentType("application/json").content("{}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/auth/login").header("X-CSRF-TOKEN",token).contentType("application/json").content("{}")).andExpect(status().isForbidden());
        Account person=register("Ana");
        mvc.perform(request(post("/api/v1/auth/logout"),person.secret()).header("Origin","https://evil.example")).andExpect(status().isForbidden());
        assertThat(getAs("/api/v1/auth/me",person).path("user").path("id").asText()).isEqualTo(person.id());
    }
    @Test void csrfRotatesAtLoginAndInvalidCookiesAndBearerNeverAuthenticate() throws Exception {
        var bootstrap=mvc.perform(get("/api/v1/auth/csrf")).andReturn(); Cookie old=bootstrap.getResponse().getCookie("noel-csrf");
        var value=registration(UUID.randomUUID()+"@example.test","Senha!2026");
        var response=mvc.perform(post("/api/v1/auth/register").cookie(old).header("X-CSRF-TOKEN",body(bootstrap).path("token").asText()).contentType("application/json").content(json.writeValueAsBytes(value))).andExpect(status().isCreated()).andReturn();
        assertThat(response.getResponse().getCookie("noel-csrf").getMaxAge()).isZero();
        for(String secret:List.of("forged","A".repeat(43))) mvc.perform(get("/api/v1/auth/me").cookie(new Cookie("noel-session",secret))).andExpect(status().isUnauthorized());
        String secret=response.getResponse().getCookie("noel-session").getValue();
        mvc.perform(get("/api/v1/auth/me").header("Authorization","Bearer "+secret)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/auth/me").cookie(new Cookie("noel-session",secret),new Cookie("noel-session",secret))).andExpect(status().isUnauthorized());
    }
}
