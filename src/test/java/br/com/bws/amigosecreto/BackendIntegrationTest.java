package br.com.bws.amigosecreto;

import br.com.bws.amigosecreto.application.dto.ApiDtos.*;
import br.com.bws.amigosecreto.application.exception.BusinessException;
import br.com.bws.amigosecreto.application.service.*;
import br.com.bws.amigosecreto.domain.entity.GroupStatus;
import br.com.bws.amigosecreto.domain.repository.*;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.*;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestConstructor(autowireMode=TestConstructor.AutowireMode.ALL)
class BackendIntegrationTest {
    private final MockMvc mvc;
    private final ObjectMapper json;
    private final GroupService groups;
    private final GroupRepository groupRepository;
    private final ParticipantRepository participantRepository;
    private final ResultRepository resultRepository;
    private final SessionRepository sessionRepository;
    private final TokenService tokens;
    BackendIntegrationTest(MockMvc mvc,ObjectMapper json,GroupService groups,GroupRepository groupRepository,
                           ParticipantRepository participantRepository,ResultRepository resultRepository,
                           SessionRepository sessionRepository,TokenService tokens) {
        this.mvc=mvc; this.json=json; this.groups=groups; this.groupRepository=groupRepository;
        this.participantRepository=participantRepository; this.resultRepository=resultRepository;
        this.sessionRepository=sessionRepository; this.tokens=tokens;
    }
    private record Group(UUID id,String admin) {}
    private record Person(long id,String name,String token) {}
    private Map<String,Object> event() {
        return Map.of("name","Equipe BWS","organizerName","Ana","description","Confraternização",
                "eventDate",LocalDate.now().plusDays(30).toString(),"location","Salão","minGiftAmount",100.00);
    }
    private Group createGroup() throws Exception {
        Map<String,Object> input=new HashMap<>(event()); input.put("adminPassword","Segredo-Forte-123");
        JsonNode created=body(mvc.perform(post("/api/v1/groups").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(input)))
                .andExpect(status().isCreated()).andExpect(header().exists("Location")).andReturn());
        UUID id=UUID.fromString(created.path("group").path("id").asText());
        JsonNode session=body(mvc.perform(post("/api/v1/groups/"+id+"/admin/sessions").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"Segredo-Forte-123\"}"))
                .andExpect(status().isCreated()).andReturn());
        return new Group(id,session.path("accessToken").asText());
    }
    private String adminPath(Group g) { return "/api/v1/groups/"+g.id()+"/admin"; }
    private Person join(Group g,String name) throws Exception {
        JsonNode node=body(mvc.perform(post("/api/v1/groups/"+g.id()+"/participants").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("name",name,"giftSuggestions","Livro de "+name))))
                .andExpect(status().isCreated()).andReturn());
        return new Person(node.path("participant").path("id").asLong(),name,node.path("token").asText());
    }
    private void restriction(Group g,Person source,Person target) throws Exception {
        mvc.perform(post(adminPath(g)+"/restrictions").header("Authorization","Bearer "+g.admin()).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("sourceId",source.id(),"targetId",target.id()))))
                .andExpect(status().isCreated());
    }
    private void draw(Group g) throws Exception {
        mvc.perform(post(adminPath(g)+"/draw").header("Authorization","Bearer "+g.admin()))
                .andExpect(status().isOk()).andExpect(jsonPath("status").value("DRAWN"));
    }
    private JsonNode individual(Person p) throws Exception {
        return body(mvc.perform(get("/api/v1/me/result").header("Authorization","Bearer "+p.token()))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control",org.hamcrest.Matchers.containsString("no-store"))).andReturn());
    }
    private JsonNode body(MvcResult result) throws Exception { return json.readTree(result.getResponse().getContentAsByteArray()); }

    @Test void createsGroupAndPersistsOnlyPasswordHash() throws Exception {
        Group g=createGroup();
        var saved=groupRepository.findById(g.id()).orElseThrow();
        assertThat(saved.getPasswordHash()).startsWith("$2a$12$").doesNotContain("Segredo");
        mvc.perform(get("/api/v1/groups/"+g.id())).andExpect(status().isOk())
                .andExpect(jsonPath("status").value("OPEN")).andExpect(jsonPath("participantCount").value(0))
                .andExpect(jsonPath("passwordHash").doesNotExist()).andExpect(jsonPath("adminPassword").doesNotExist());
    }
    @Test void rejectsInvalidInputAndUnknownFieldsWithoutEchoingSecrets() throws Exception {
        mvc.perform(post("/api/v1/groups").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("errors").isArray());
        Map<String,Object> input=new HashMap<>(event()); input.put("adminPassword","x".repeat(73));
        String response=mvc.perform(post("/api/v1/groups").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(input)))
                .andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();
        assertThat(response).doesNotContain("x".repeat(73));
        input.put("adminPassword","Segredo-Forte-123"); input.put("status","DRAWN");
        mvc.perform(post("/api/v1/groups").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(input)))
                .andExpect(status().isBadRequest());
    }
    @Test void joinsAndReceivesPrivateTokenOnce() throws Exception {
        Group g=createGroup(); Person p=join(g,"Bruna");
        assertThat(p.token()).matches("[A-Za-z0-9_-]{43}");
        assertThat(participantRepository.findById(p.id()).orElseThrow().getTokenHash()).hasSize(64).isNotEqualTo(p.token());
        JsonNode result=individual(p);
        assertThat(result.path("status").asText()).isEqualTo("OPEN"); assertThat(result.path("recipient").isNull()).isTrue();
    }
    @Test void validDrawHasNoSelfDrawNoDuplicatesAndConsistentPrivateResults() throws Exception {
        Group g=createGroup(); List<Person> people=new ArrayList<>();
        for(String name:List.of("Ana","Bruna","Carlos","Davi","Eva")) people.add(join(g,name));
        draw(g); Set<String> targets=new HashSet<>();
        for(Person p:people) {
            JsonNode result=individual(p);
            assertThat(result.path("recipient").path("name").asText()).isNotEqualTo(p.name());
            assertThat(result.path("recipient").path("giftSuggestions").asText()).startsWith("Livro de ");
            targets.add(result.path("recipient").path("name").asText());
            assertThat(individual(p)).isEqualTo(result);
        }
        assertThat(targets).containsExactlyInAnyOrder("Ana","Bruna","Carlos","Davi","Eva");
    }
    @Test void respectsDirectionalAndReciprocalRestrictions() throws Exception {
        Group g=createGroup(); Person a=join(g,"Ana"),b=join(g,"Bruna"),c=join(g,"Carlos"),d=join(g,"Davi");
        restriction(g,a,b); restriction(g,b,a); restriction(g,c,d);
        draw(g);
        assertThat(individual(a).path("recipient").path("name").asText()).isNotEqualTo("Bruna");
        assertThat(individual(b).path("recipient").path("name").asText()).isNotEqualTo("Ana");
        assertThat(individual(c).path("recipient").path("name").asText()).isNotEqualTo("Davi");
    }
    @Test void impossibleDrawRollsBackAndCanBeFixed() throws Exception {
        Group g=createGroup(); Person a=join(g,"Ana"),b=join(g,"Bruna"),c=join(g,"Carlos");
        restriction(g,a,b); restriction(g,a,c);
        mvc.perform(post(adminPath(g)+"/draw").header("Authorization","Bearer "+g.admin()))
                .andExpect(status().isConflict()).andExpect(jsonPath("code").value("IMPOSSIBLE_DRAW"));
        assertThat(groupRepository.findById(g.id()).orElseThrow().getStatus()).isEqualTo(GroupStatus.OPEN);
        assertThat(resultRepository.findByGroupIdAndSourceId(g.id(),a.id())).isEmpty();
        assertThat(individual(a).path("recipient").isNull()).isTrue();
        JsonNode list=body(mvc.perform(get(adminPath(g)+"/restrictions").header("Authorization","Bearer "+g.admin())).andReturn());
        mvc.perform(delete(adminPath(g)+"/restrictions/"+list.get(0).path("id").asLong()).header("Authorization","Bearer "+g.admin()))
                .andExpect(status().isNoContent());
        draw(g);
    }
    @Test void rejectsTooFewParticipants() throws Exception {
        Group g=createGroup(); join(g,"Ana"); join(g,"Bruna");
        mvc.perform(post(adminPath(g)+"/draw").header("Authorization","Bearer "+g.admin()))
                .andExpect(status().isConflict()).andExpect(jsonPath("code").value("INSUFFICIENT_PARTICIPANTS"));
    }
    @Test void duplicateDrawAndMembershipRestrictionAndRotationChangesAreBlocked() throws Exception {
        Group g=createGroup(); Person a=join(g,"Ana"),b=join(g,"Bruna"); join(g,"Carlos");
        restriction(g,a,b);
        JsonNode list=body(mvc.perform(get(adminPath(g)+"/restrictions").header("Authorization","Bearer "+g.admin())).andReturn());
        draw(g);
        mvc.perform(post(adminPath(g)+"/draw").header("Authorization","Bearer "+g.admin())).andExpect(status().isConflict());
        mvc.perform(post("/api/v1/groups/"+g.id()+"/participants").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Novo\"}"))
                .andExpect(status().isConflict());
        mvc.perform(post(adminPath(g)+"/participants").header("Authorization","Bearer "+g.admin()).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Novo\"}"))
                .andExpect(status().isConflict());
        mvc.perform(delete(adminPath(g)+"/participants/"+a.id()).header("Authorization","Bearer "+g.admin())).andExpect(status().isConflict());
        mvc.perform(post(adminPath(g)+"/participants/"+a.id()+"/token").header("Authorization","Bearer "+g.admin())).andExpect(status().isConflict());
        mvc.perform(post(adminPath(g)+"/restrictions").header("Authorization","Bearer "+g.admin()).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("sourceId",b.id(),"targetId",a.id())))).andExpect(status().isConflict());
        mvc.perform(delete(adminPath(g)+"/restrictions/"+list.get(0).path("id").asLong()).header("Authorization","Bearer "+g.admin())).andExpect(status().isConflict());
    }
    @Test void simultaneousDrawsHaveExactlyOneWinner() throws Exception {
        Group g=createGroup(); List<Person> people=List.of(join(g,"Ana"),join(g,"Bruna"),join(g,"Carlos"));
        CountDownLatch start=new CountDownLatch(1);
        try(ExecutorService pool=Executors.newFixedThreadPool(2)) {
            Callable<String> task=()-> { start.await(); try { groups.draw(g.id()); return "OK"; } catch(BusinessException e) { return e.code(); } };
            Future<String> first=pool.submit(task),second=pool.submit(task); start.countDown();
            assertThat(List.of(first.get(15,TimeUnit.SECONDS),second.get(15,TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("OK","GROUP_DRAWN");
        }
        Set<String> names=new HashSet<>(); for(Person p:people) names.add(individual(p).path("recipient").path("name").asText());
        assertThat(names).hasSize(3);
    }
    @Test void adminAuthenticationIsScopedAndInvalidCredentialsAreGeneric() throws Exception {
        Group g=createGroup();
        mvc.perform(get(adminPath(g))).andExpect(status().isUnauthorized());
        mvc.perform(get(adminPath(g)).header("Authorization","Bearer invalid")).andExpect(status().isUnauthorized());
        mvc.perform(post(adminPath(g)+"/sessions").contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"Senha-Errada-123\"}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("code").value("UNAUTHORIZED"));
        mvc.perform(post("/api/v1/groups/"+UUID.randomUUID()+"/admin/sessions").contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"Senha-Errada-123\"}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("code").value("UNAUTHORIZED"));
        mvc.perform(get(adminPath(g)).header("Authorization","Bearer "+g.admin())).andExpect(status().isOk());
    }
    @Test void groupsAreIsolatedAcrossAllAdministrativeRoutes() throws Exception {
        Group a=createGroup(),b=createGroup(); Person p=join(b,"Participante");
        String auth="Bearer "+a.admin(); String base=adminPath(b);
        mvc.perform(get(base).header("Authorization",auth)).andExpect(status().isForbidden());
        mvc.perform(put(base).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(event()))).andExpect(status().isForbidden());
        mvc.perform(get(base+"/participants").header("Authorization",auth)).andExpect(status().isForbidden());
        mvc.perform(post(base+"/participants").header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Intruso\"}")).andExpect(status().isForbidden());
        mvc.perform(delete(base+"/participants/"+p.id()).header("Authorization",auth)).andExpect(status().isForbidden());
        mvc.perform(post(base+"/participants/"+p.id()+"/token").header("Authorization",auth)).andExpect(status().isForbidden());
        mvc.perform(get(base+"/restrictions").header("Authorization",auth)).andExpect(status().isForbidden());
        mvc.perform(post(base+"/restrictions").header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content("{\"sourceId\":1,\"targetId\":2}")).andExpect(status().isForbidden());
        mvc.perform(delete(base+"/restrictions/1").header("Authorization",auth)).andExpect(status().isForbidden());
        mvc.perform(post(base+"/draw").header("Authorization",auth)).andExpect(status().isForbidden());
        mvc.perform(delete(base+"/sessions/current").header("Authorization",auth)).andExpect(status().isForbidden());
    }
    @Test void participantIdsFromAnotherGroupCannotBeUsedForRestrictionsRemovalOrRotation() throws Exception {
        Group a=createGroup(),b=createGroup(); Person pa=join(a,"Ana"),pb=join(b,"Bruna");
        mvc.perform(post(adminPath(a)+"/restrictions").header("Authorization","Bearer "+a.admin()).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("sourceId",pa.id(),"targetId",pb.id())))).andExpect(status().isNotFound());
        mvc.perform(delete(adminPath(a)+"/participants/"+pb.id()).header("Authorization","Bearer "+a.admin())).andExpect(status().isNotFound());
        mvc.perform(post(adminPath(a)+"/participants/"+pb.id()+"/token").header("Authorization","Bearer "+a.admin())).andExpect(status().isNotFound());
    }
    @Test void noAdminOrPublicResponseExposesTokensOrAssignments() throws Exception {
        Group g=createGroup(); Person a=join(g,"Ana"); join(g,"Bruna"); join(g,"Carlos"); draw(g);
        for(String endpoint:List.of(adminPath(g),adminPath(g)+"/participants",adminPath(g)+"/restrictions","/api/v1/groups/"+g.id())) {
            String response=mvc.perform(get(endpoint).header("Authorization","Bearer "+g.admin())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertThat(response).doesNotContain(a.token(),"tokenHash","passwordHash","recipient","targetName");
        }
        mvc.perform(get("/api/v1/groups/"+g.id()+"/participants")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me/result").header("Authorization","Bearer "+g.admin())).andExpect(status().isUnauthorized());
        mvc.perform(get(adminPath(g)).header("Authorization","Bearer "+a.token())).andExpect(status().isUnauthorized());
    }
    @Test void tokenRotationInvalidatesOldTokenAndDoesNotExposeItInLists() throws Exception {
        Group g=createGroup(); Person p=join(g,"Ana");
        JsonNode response=body(mvc.perform(post(adminPath(g)+"/participants/"+p.id()+"/token").header("Authorization","Bearer "+g.admin()))
                .andExpect(status().isOk()).andReturn());
        String replacement=response.path("token").asText(); assertThat(replacement).isNotEqualTo(p.token());
        mvc.perform(get("/api/v1/me/result").header("Authorization","Bearer "+p.token())).andExpect(status().isUnauthorized());
        individual(new Person(p.id(),p.name(),replacement));
    }
    @Test void invalidAndMissingIndividualTokensAreRejectedIncludingQueryTokens() throws Exception {
        mvc.perform(get("/api/v1/me/result")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me/result").header("Authorization","Bearer "+"A".repeat(43))).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me/result").param("token","A".repeat(43))).andExpect(status().isUnauthorized());
    }
    @Test void adminCanAddAndRemoveParticipantsAndRelatedRestrictions() throws Exception {
        Group g=createGroup(); Person a=join(g,"Ana"),b=join(g,"Bruna"); restriction(g,a,b);
        mvc.perform(post(adminPath(g)+"/participants").header("Authorization","Bearer "+g.admin()).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Carlos\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("token").isString());
        mvc.perform(delete(adminPath(g)+"/participants/"+a.id()).header("Authorization","Bearer "+g.admin())).andExpect(status().isNoContent());
        mvc.perform(get(adminPath(g)+"/restrictions").header("Authorization","Bearer "+g.admin())).andExpect(jsonPath("$").isEmpty());
        mvc.perform(get("/api/v1/me/result").header("Authorization","Bearer "+a.token())).andExpect(status().isUnauthorized());
    }
    @Test void duplicateSelfAndNonexistentRestrictionsAreRejected() throws Exception {
        Group g=createGroup(); Person a=join(g,"Ana"),b=join(g,"Bruna"); restriction(g,a,b);
        mvc.perform(post(adminPath(g)+"/restrictions").header("Authorization","Bearer "+g.admin()).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("sourceId",a.id(),"targetId",b.id())))).andExpect(status().isConflict());
        mvc.perform(post(adminPath(g)+"/restrictions").header("Authorization","Bearer "+g.admin()).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("sourceId",a.id(),"targetId",a.id())))).andExpect(status().isBadRequest());
        mvc.perform(post(adminPath(g)+"/restrictions").header("Authorization","Bearer "+g.admin()).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("sourceId",a.id(),"targetId",Long.MAX_VALUE)))).andExpect(status().isNotFound());
    }
    @Test void logoutAndExpiryInvalidateAdminSession() throws Exception {
        Group g=createGroup();
        mvc.perform(delete(adminPath(g)+"/sessions/current").header("Authorization","Bearer "+g.admin())).andExpect(status().isNoContent());
        mvc.perform(get(adminPath(g)).header("Authorization","Bearer "+g.admin())).andExpect(status().isUnauthorized());
        Group expired=createGroup(); var session=sessionRepository.findByTokenHashAndExpiresAtAfter(tokens.hash(expired.admin()),Instant.now()).orElseThrow();
        session.setExpiresAt(Instant.now().minusSeconds(1)); sessionRepository.save(session);
        mvc.perform(get(adminPath(expired)).header("Authorization","Bearer "+expired.admin())).andExpect(status().isUnauthorized());
    }
    @Test void eventCanBeUpdatedAfterDrawWithoutChangingAssignments() throws Exception {
        Group g=createGroup(); Person p=join(g,"Ana"); join(g,"Bruna"); join(g,"Carlos"); draw(g);
        JsonNode recipient=individual(p).path("recipient"); Map<String,Object> input=new HashMap<>(event()); input.put("location","Novo salão");
        mvc.perform(put(adminPath(g)).header("Authorization","Bearer "+g.admin()).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(input)))
                .andExpect(status().isOk()).andExpect(jsonPath("location").value("Novo salão")).andExpect(jsonPath("status").value("DRAWN"));
        assertThat(individual(p).path("recipient")).isEqualTo(recipient);
    }
    @Test void corsAndSecurityHeadersAreConfiguredAndH2ConsoleIsUnavailable() throws Exception {
        mvc.perform(options("/api/v1/groups").header("Origin","http://localhost:4200").header("Access-Control-Request-Method","POST")
                        .header("Access-Control-Request-Headers","Content-Type,Authorization"))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin","http://localhost:4200"));
        mvc.perform(options("/api/v1/groups").header("Origin","https://untrusted.example").header("Access-Control-Request-Method","POST"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/me/result")).andExpect(header().string("X-Content-Type-Options","nosniff"))
                .andExpect(header().string("X-Frame-Options","DENY")).andExpect(header().exists("Content-Security-Policy"));
        mvc.perform(get("/h2-console/")).andExpect(status().isUnauthorized());
    }
    @Test void openApiAndSwaggerAreAvailable() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andExpect(jsonPath("paths['/api/v1/me/result']").exists())
                .andExpect(jsonPath("components.schemas.IndividualResultResponse.properties.recipient.oneOf").isArray())
                .andExpect(jsonPath("components.schemas.IndividualResultResponse.properties.recipient.oneOf[0]['$ref']")
                        .value("#/components/schemas/RecipientResponse"));
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
    }
    @Test void simultaneousDrawsCommitExactlyOnce() throws Exception {
        Group g=createGroup(); List<Person> people=List.of(join(g,"Ana"),join(g,"Bruna"),join(g,"Carlos"));
        CountDownLatch ready=new CountDownLatch(2),start=new CountDownLatch(1);
        try(ExecutorService executor=Executors.newFixedThreadPool(2)) {
            Callable<String> attempt=()-> {
                ready.countDown(); if(!start.await(10,TimeUnit.SECONDS)) throw new IllegalStateException("Timeout");
                try { groups.draw(g.id()); return "SUCCESS"; }
                catch(BusinessException e) { return e.code(); }
            };
            Future<String> first=executor.submit(attempt),second=executor.submit(attempt);
            assertThat(ready.await(10,TimeUnit.SECONDS)).isTrue(); start.countDown();
            assertThat(List.of(first.get(20,TimeUnit.SECONDS),second.get(20,TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("SUCCESS","GROUP_DRAWN");
        }
        for(Person p:people) assertThat(resultRepository.findByGroupIdAndSourceId(g.id(),p.id())).isPresent();
        Set<String> names=new HashSet<>(); for(Person p:people) names.add(individual(p).path("recipient").path("name").asText());
        assertThat(names).hasSize(3);
    }
    @Test void duplicateSelfAndMissingRestrictionsAreRejected() throws Exception {
        Group g=createGroup(); Person a=join(g,"Ana"),b=join(g,"Bruna"); restriction(g,a,b);
        String base=adminPath(g)+"/restrictions";
        mvc.perform(post(base).header("Authorization","Bearer "+g.admin()).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("sourceId",a.id(),"targetId",b.id()))))
                .andExpect(status().isConflict()).andExpect(jsonPath("code").value("DUPLICATE_RESTRICTION"));
        mvc.perform(post(base).header("Authorization","Bearer "+g.admin()).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("sourceId",a.id(),"targetId",a.id()))))
                .andExpect(status().isBadRequest());
        mvc.perform(post(base).header("Authorization","Bearer "+g.admin()).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("sourceId",a.id(),"targetId",Long.MAX_VALUE))))
                .andExpect(status().isNotFound());
    }
    @Test void logoutAndExpiredSessionsAreRejected() throws Exception {
        Group g=createGroup();
        mvc.perform(delete(adminPath(g)+"/sessions/current").header("Authorization","Bearer "+g.admin())).andExpect(status().isNoContent());
        mvc.perform(get(adminPath(g)).header("Authorization","Bearer "+g.admin())).andExpect(status().isUnauthorized());
        Group other=createGroup();
        var session=sessionRepository.findByTokenHashAndExpiresAtAfter(tokens.hash(other.admin()),Instant.now()).orElseThrow();
        session.setExpiresAt(Instant.now().minusSeconds(1)); sessionRepository.save(session);
        mvc.perform(get(adminPath(other)).header("Authorization","Bearer "+other.admin())).andExpect(status().isUnauthorized());
    }
    @Test void encodedPathCannotBypassRequestSizeLimit() throws Exception {
        mvc.perform(post(java.net.URI.create("/%61pi/v1/groups"))
                        .contentType(MediaType.APPLICATION_JSON).content("x".repeat(33000)))
                .andExpect(status().isPayloadTooLarge()).andExpect(jsonPath("code").value("PAYLOAD_TOO_LARGE"));
    }
    @Test void oversizedJsonReturnsStandard413() throws Exception {
        mvc.perform(post("/api/v1/groups").contentType(MediaType.APPLICATION_JSON).content("x".repeat(33000)))
                .andExpect(status().isPayloadTooLarge()).andExpect(jsonPath("code").value("PAYLOAD_TOO_LARGE"));
    }
    @Test void wrongContentTypeReturnsStandard415() throws Exception {
        mvc.perform(post("/api/v1/groups").contentType(MediaType.TEXT_PLAIN).content("hello"))
                .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("code").value("UNSUPPORTED_MEDIA_TYPE"));
    }

}
