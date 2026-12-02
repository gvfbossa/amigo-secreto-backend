package br.com.bws.amigosecreto;

import com.fasterxml.jackson.databind.*;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import br.com.bws.amigosecreto.domain.repository.UserRepository;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties="spring.datasource.url=jdbc:h2:mem:profile-suggestions;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000")
@AutoConfigureMockMvc(print=org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint.NONE)
@ActiveProfiles("test") @TestConstructor(autowireMode=TestConstructor.AutowireMode.ALL)
class ProfileAndSuggestionsIntegrationTest extends ApiTestSupport {
    private final UserRepository users;
    ProfileAndSuggestionsIntegrationTest(MockMvc mvc,ObjectMapper json,UserRepository users) {
        super(mvc,json); this.users=users;
    }
    private String mine(String group) { return "/api/v1/groups/"+group+"/participants/me"; }
    private JsonNode update(Account account,String name,String email) throws Exception {
        return body(mvc.perform(payload(put("/api/v1/auth/me"),account.secret(),Map.of("name",name,"email",email)))
                .andExpect(status().isOk()).andExpect(header().doesNotExist("Set-Cookie")).andReturn());
    }
    @Test void profileUpdatePreservesIdentityPasswordSessionsAndGlobalNames() throws Exception {
        Account account=register("Ana"); String first=group(account,true),second=group(account,true);
        String hash=users.findById(UUID.fromString(account.id())).orElseThrow().getPasswordHash();
        JsonNode before=getAs("/api/v1/auth/me",account);
        String email="updated-"+UUID.randomUUID()+"@example.test";
        JsonNode updated=update(account,"  Ana Atualizada  "," "+email.toUpperCase(Locale.ROOT)+" ");
        assertThat(updated.path("user").path("id").asText()).isEqualTo(account.id());
        assertThat(updated.path("user").path("name").asText()).isEqualTo("Ana Atualizada");
        assertThat(updated.path("user").path("email").asText()).isEqualTo(email);
        assertThat(updated.path("expiresAt")).isEqualTo(before.path("expiresAt"));
        assertThat(updated.path("user").path("createdAt")).isEqualTo(before.path("user").path("createdAt"));
        assertThat(getAs("/api/v1/auth/me",account)).isEqualTo(updated);
        assertThat(hash.equals(users.findById(UUID.fromString(account.id())).orElseThrow().getPasswordHash())).isTrue();
        for(String group:List.of(first,second)) {
            mvc.perform(get("/api/v1/groups/"+group)).andExpect(jsonPath("organizerName").value("Ana Atualizada"));
            assertThat(getAs(mine(group),account).path("name").asText()).isEqualTo("Ana Atualizada");
        }
        var otherSession=mvc.perform(payload(post("/api/v1/auth/login"),null,Map.of("email",email,"password","Senha!2026")))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("noel-session");
        update(account,"Ana Final",email);
        mvc.perform(get("/api/v1/auth/me").cookie(otherSession)).andExpect(status().isOk()).andExpect(jsonPath("user.name").value("Ana Final"));
        mvc.perform(payload(post("/api/v1/auth/login"),null,Map.of("email",account.email(),"password","Senha!2026")))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("code").value("INVALID_CREDENTIALS"));
        assertThat(updated.toString()).doesNotContain("password","Hash","token");
    }
    @Test void profileCanKeepItsOwnNormalizedEmail() throws Exception {
        Account account=register("Ana");
        assertThat(update(account,"Ana", " "+account.email().toUpperCase(Locale.ROOT)+" ").path("user").path("email").asText()).isEqualTo(account.email());
    }
    @Test void duplicateEmailRollsBackAllProfileChangesAndDoesNotAlterOtherAccount() throws Exception {
        Account one=register("Ana"),two=register("Bruna"); JsonNode original=getAs("/api/v1/auth/me",one);
        mvc.perform(payload(put("/api/v1/auth/me"),one.secret(),Map.of("name","Não deve persistir","email"," "+two.email().toUpperCase(Locale.ROOT)+" ")))
                .andExpect(status().isConflict()).andExpect(jsonPath("code").value("EMAIL_UNAVAILABLE"));
        assertThat(getAs("/api/v1/auth/me",one)).isEqualTo(original);
        assertThat(getAs("/api/v1/auth/me",two).path("user").path("name").asText()).isEqualTo("Bruna");
    }
    @Test void profileValidationRejectsMissingInvalidOrForeignFields() throws Exception {
        Account account=register("Ana"); JsonNode original=getAs("/api/v1/auth/me",account);
        List<Map<String,Object>> invalid=List.of(Map.of(),Map.of("name","Ana"),Map.of("email",account.email()),
                Map.of("name"," ","email",account.email()),Map.of("name","a".repeat(101),"email",account.email()),
                Map.of("name","Ana","email","invalid"),Map.of("name","Ana","email"," "),
                Map.of("name","Ana","email","a".repeat(255)+"@example.test"));
        for(var input:invalid) mvc.perform(payload(put("/api/v1/auth/me"),account.secret(),input))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("code").value("VALIDATION_ERROR"));
        for(String field:List.of("id","userId","password","passwordHash"))
            mvc.perform(payload(put("/api/v1/auth/me"),account.secret(),Map.of("name","Ana","email",account.email(),field,"arbitrary")))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("code").value("INVALID_REQUEST"));
        assertThat(getAs("/api/v1/auth/me",account)).isEqualTo(original);
        update(account,"a".repeat(100),account.email());
    }
    @Test void concurrentUpdatesCannotClaimSameEmail() throws Exception {
        Account one=register("Ana"),two=register("Bruna"); String target="shared-"+UUID.randomUUID()+"@example.test";
        CountDownLatch start=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(2)) {
            var a=pool.submit(()->{start.await();return mvc.perform(payload(put("/api/v1/auth/me"),one.secret(),Map.of("name","Atualizada","email",target))).andReturn().getResponse().getStatus();});
            var b=pool.submit(()->{start.await();return mvc.perform(payload(put("/api/v1/auth/me"),two.secret(),Map.of("name","Atualizada","email",target))).andReturn().getResponse().getStatus();});
            start.countDown(); int first=a.get(20,TimeUnit.SECONDS),second=b.get(20,TimeUnit.SECONDS);
            assertThat(List.of(first,second)).containsExactlyInAnyOrder(200,409);
            Account loser=first==409?one:two;
            JsonNode unchanged=getAs("/api/v1/auth/me",loser).path("user");
            assertThat(unchanged.path("email").asText()).isEqualTo(loser.email());
            assertThat(unchanged.path("name").asText()).isEqualTo(first==409?"Ana":"Bruna");
        }
        assertThat(users.findByEmail(target)).isPresent();
    }
    @Test void newWritesRequireSessionAndCsrfAndPreserveReusableToken() throws Exception {
        Account account=register("Ana"); String group=group(account,true);
        for(String path:List.of("/api/v1/auth/me",mine(group))) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
            mvc.perform(payload(put(path),null,Map.of())).andExpect(status().isUnauthorized());
            mvc.perform(put(path).cookie(new Cookie("noel-session",account.secret())).contentType("application/json").content("{}"))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("code").value("CSRF_INVALID"));
            mvc.perform(payload(put(path),account.secret(),Map.of()).with(r->{
                        r.removeHeader("X-CSRF-TOKEN"); r.addHeader("X-CSRF-TOKEN","forged"); return r;
                    }))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("code").value("CSRF_INVALID"));
        }
        var bootstrap=mvc.perform(get("/api/v1/auth/csrf")).andReturn();
        Cookie csrf=bootstrap.getResponse().getCookie("noel-csrf"),session=new Cookie("noel-session",account.secret());
        String token=body(bootstrap).path("token").asText();
        mvc.perform(put("/api/v1/auth/me").cookie(csrf,session).header("X-CSRF-TOKEN",token).contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("name","Nova Ana","email",account.email()))))
                .andExpect(status().isOk()).andExpect(header().doesNotExist("Set-Cookie"));
        mvc.perform(put(mine(group)).cookie(csrf,session).header("X-CSRF-TOKEN",token).contentType("application/json").content("{\"giftSuggestions\":\"Livros\"}"))
                .andExpect(status().isOk()).andExpect(header().doesNotExist("Set-Cookie"));
    }
    @Test void suggestionsAreOwnAndScopedToGroup() throws Exception {
        Account owner=register("Ana"),person=register("Bruna"),other=register("Carlos");
        String first=group(owner,false),second=group(owner,false); join(first,person);join(second,person);join(first,other);
        JsonNode original=getAs(mine(first),person);
        mvc.perform(payload(put(mine(first)+"?participantId="+getAs(mine(first),other).path("id").asLong()),person.secret(),Map.of("giftSuggestions","  Bicicleta  ")))
                .andExpect(status().isOk()).andExpect(jsonPath("giftSuggestions").value("Bicicleta"));
        JsonNode updated=getAs(mine(first),person);
        assertThat(updated.path("id")).isEqualTo(original.path("id"));assertThat(updated.path("createdAt")).isEqualTo(original.path("createdAt"));
        assertThat(getAs(mine(second),person).path("giftSuggestions").asText()).isEqualTo("Livro");
        assertThat(getAs(mine(first),other).path("giftSuggestions").asText()).isEqualTo("Livro");
        assertThat(getAs("/api/v1/auth/me",person).path("user").path("name").asText()).isEqualTo("Bruna");
        mvc.perform(get("/api/v1/groups/"+first+"/admin/participants").cookie(new Cookie("noel-session",owner.secret())))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("Bicicleta")));
        assertThat(updated.toString()).doesNotContain("email","Hash","token");
    }
    @Test void suggestionsCanBeClearedAndRespectUtf16Limit() throws Exception {
        Account person=register("Ana"); String group=group(person,true),path=mine(group);
        String boundary="🎁".repeat(1000);
        mvc.perform(payload(put(path),person.secret(),Map.of("giftSuggestions",boundary))).andExpect(status().isOk());
        assertThat(getAs(path,person).path("giftSuggestions").asText()).isEqualTo(boundary);
        for(String invalid:List.of("a".repeat(2001),"🎁".repeat(1001)))
            mvc.perform(payload(put(path),person.secret(),Map.of("giftSuggestions",invalid))).andExpect(status().isBadRequest());
        assertThat(getAs(path,person).path("giftSuggestions").asText()).isEqualTo(boundary);
        for(String input:List.of("{}","{\"giftSuggestions\":null}","{\"giftSuggestions\":\"   \"}")) {
            mvc.perform(payload(put(path),person.secret(),Map.of("giftSuggestions","Livro"))).andExpect(status().isOk());
            mvc.perform(request(put(path),person.secret()).contentType("application/json").content(input))
                    .andExpect(status().isOk()).andExpect(jsonPath("giftSuggestions").value(org.hamcrest.Matchers.nullValue()));
            assertThat(getAs(path,person).path("giftSuggestions").isNull()).isTrue();
        }
    }
    @Test void nonParticipantsIncludingOrganizerCannotReadOrUpdateSuggestions() throws Exception {
        Account owner=register("Ana"),outside=register("Bruna");String group=group(owner,false);
        for(Account account:List.of(owner,outside)) {
            mvc.perform(get(mine(group)).cookie(new Cookie("noel-session",account.secret())))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("code").value("NOT_PARTICIPATING"));
            mvc.perform(payload(put(mine(group)),account.secret(),Map.of("giftSuggestions","Livro")))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("code").value("NOT_PARTICIPATING"));
        }
        String absent=mine(UUID.randomUUID().toString());
        mvc.perform(get(absent).cookie(new Cookie("noel-session",owner.secret()))).andExpect(status().isNotFound());
        mvc.perform(payload(put(absent),owner.secret(),Map.of())).andExpect(status().isNotFound());
    }
    @Test void suggestionsRejectAttemptsToChangeIdentity() throws Exception {
        Account person=register("Ana");String path=mine(group(person,true));
        for(String field:List.of("id","userId","participantId","name","email"))
            mvc.perform(payload(put(path),person.secret(),Map.of("giftSuggestions","Livro",field,"arbitrary")))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("code").value("INVALID_REQUEST"));
        assertThat(getAs(path,person).path("giftSuggestions").isNull()).isTrue();
    }
    @Test void suggestionsRemainEditableAfterDrawWithoutChangingMatching() throws Exception {
        Account owner=register("Ana"),b=register("Bruna"),c=register("Carlos");String group=group(owner,true);join(group,b);join(group,c);
        mvc.perform(request(post("/api/v1/groups/"+group+"/admin/draw"),owner.secret())).andExpect(status().isOk());
        Map<String,JsonNode> before=new HashMap<>();
        for(Account p:List.of(owner,b,c))before.put(p.id(),getAs("/api/v1/groups/"+group+"/result",p).path("recipient"));
        mvc.perform(payload(put(mine(group)),owner.secret(),Map.of("giftSuggestions","Novo livro")))
                .andExpect(status().isOk()).andExpect(jsonPath("giftSuggestions").value("Novo livro"));
        for(Account p:List.of(owner,b,c)) {
            JsonNode after=getAs("/api/v1/groups/"+group+"/result",p);
            assertThat(after.path("status").asText()).isEqualTo("DRAWN");
            assertThat(after.path("recipient").path("name")).isEqualTo(before.get(p.id()).path("name"));
            if(after.path("recipient").path("name").asText().equals("Ana"))
                assertThat(after.path("recipient").path("giftSuggestions").asText()).isEqualTo("Novo livro");
            else assertThat(after.path("recipient")).isEqualTo(before.get(p.id()));
        }
        assertThat(getAs(mine(group),owner).path("giftSuggestions").asText()).isEqualTo("Novo livro");
    }
    @Test void documentsAndExportsOnlyTheNewSelfServiceContracts() throws Exception {
        var response=mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn();
        var spec=(com.fasterxml.jackson.databind.node.ObjectNode)body(response);
        assertThat(spec.path("paths").path("/api/v1/auth/me").has("put")).isTrue();
        JsonNode own=spec.path("paths").path("/api/v1/groups/{groupId}/participants/me");
        assertThat(own.has("get") && own.has("put")).isTrue();
        assertThat(own.path("put").path("security").toString()).contains("sessionCookie","csrfHeader");
        assertThat(spec.path("paths").path("/api/v1/auth/me").path("put").path("responses").has("409")).isTrue();
        spec.set("servers",json.valueToTree(List.of(Map.of("url","/","description","Origem da API; caminhos incluem /api/v1"))));
        Path file=Path.of("target/validation/profile-suggestions-openapi.json");Files.createDirectories(file.getParent());
        Files.writeString(file,json.writerWithDefaultPrettyPrinter().writeValueAsString(spec));
    }
}
