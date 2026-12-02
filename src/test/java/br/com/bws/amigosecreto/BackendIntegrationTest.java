package br.com.bws.amigosecreto;

import br.com.bws.amigosecreto.application.service.GroupService;
import br.com.bws.amigosecreto.application.exception.BusinessException;
import br.com.bws.amigosecreto.domain.entity.*;
import br.com.bws.amigosecreto.domain.repository.*;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.*;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc(print=org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint.NONE) @ActiveProfiles("test")
@TestConstructor(autowireMode=TestConstructor.AutowireMode.ALL)
class BackendIntegrationTest extends ApiTestSupport {
    private final GroupService service;
    private final GroupRepository groups;
    private final ParticipantRepository participants;
    private final ResultRepository results;
    private final UserRepository users;
    BackendIntegrationTest(org.springframework.test.web.servlet.MockMvc mvc,ObjectMapper json,GroupService service,
            GroupRepository groups,ParticipantRepository participants,ResultRepository results,UserRepository users) {
        super(mvc,json); this.service=service; this.groups=groups; this.participants=participants; this.results=results; this.users=users;
    }
    private String admin(String id) { return "/api/v1/groups/"+id+"/admin"; }
    private String result(String id) { return "/api/v1/groups/"+id+"/result"; }
    private long restrict(String id,Account owner,long source,long target) throws Exception {
        return body(mvc.perform(payload(post(admin(id)+"/restrictions"),owner.secret(),Map.of("sourceId",source,"targetId",target)))
                .andExpect(status().isCreated()).andReturn()).path("id").asLong();
    }
    private void draw(String id,Account owner) throws Exception {
        mvc.perform(request(post(admin(id)+"/draw"),owner.secret())).andExpect(status().isOk()).andExpect(jsonPath("status").value("DRAWN"));
    }
    @Test void creationRequiresSessionAndUsesOnlyAuthenticatedOwner() throws Exception {
        mvc.perform(payload(post("/api/v1/groups"),null,event())).andExpect(status().isUnauthorized());
        Account owner=register("Organizadora"); String id=group(owner,false);
        assertThat(getAs(admin(id),owner).path("organizerName").asText()).isEqualTo("Organizadora");
        assertThat(getAs(admin(id),owner).path("participantCount").asInt()).isZero();
        for(String field:List.of("organizerId","organizerName","userId","adminPassword","organizerParticipant")) {
            var input=event(); input.put(field,"valor arbitrário");
            mvc.perform(payload(post("/api/v1/groups"),owner.secret(),input)).andExpect(status().isBadRequest());
        }
        mvc.perform(get("/api/v1/groups/"+id)).andExpect(status().isOk()).andExpect(jsonPath("email").doesNotExist());
    }
    @Test void organizerMayParticipateImmediatelyOrJoinLater() throws Exception {
        Account owner=register("Ana"); String with=group(owner,true),without=group(owner,false);
        assertThat(getAs(result(with),owner).path("recipient").isNull()).isTrue();
        assertThat(getAs(admin(with),owner).path("participantCount").asInt()).isEqualTo(1);
        mvc.perform(get(result(without)).cookie(new jakarta.servlet.http.Cookie("noel-session",owner.secret()))).andExpect(status().isForbidden());
        join(without,owner); assertThat(getAs(result(without),owner).path("status").asText()).isEqualTo("OPEN");
    }
    @Test void joinRequiresSessionAndRejectsImpersonationAndDuplicateMembership() throws Exception {
        Account owner=register("Ana"),person=register("Bruna"); String id=group(owner,false);
        mvc.perform(payload(post("/api/v1/groups/"+id+"/participants"),null,Map.of())).andExpect(status().isUnauthorized());
        for(String field:List.of("name","userId","participantId","phone","token"))
            mvc.perform(payload(post("/api/v1/groups/"+id+"/participants"),person.secret(),Map.of(field,"arbitrário"))).andExpect(status().isBadRequest());
        join(id,person);
        mvc.perform(payload(post("/api/v1/groups/"+id+"/participants"),person.secret(),Map.of())).andExpect(status().isConflict()).andExpect(jsonPath("code").value("ALREADY_PARTICIPATING"));
    }
    @Test void myGroupsArePrivateAndOrganizerParticipantAppearsInBothLists() throws Exception {
        Account a=register("Ana"),b=register("Bruna"),empty=register("Vazio"); String owned=group(a,true),other=group(b,false); join(other,a);
        JsonNode list=getAs("/api/v1/me/groups",a);
        assertThat(list.path("administered")).hasSize(1); assertThat(list.path("administered").get(0).path("id").asText()).isEqualTo(owned);
        assertThat(list.path("participating")).hasSize(2);
        assertThat(getAs("/api/v1/me/groups",b).path("participating")).isEmpty();
        assertThat(getAs("/api/v1/me/groups",empty).path("administered")).isEmpty();
        assertThat(getAs("/api/v1/me/groups",empty).path("participating")).isEmpty();
        mvc.perform(get("/api/v1/me/groups")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/groups")).andExpect(status().isUnauthorized());
    }
    @Test void allAdministrativeOperationsRequireOwnerIncludingParticipantAndExternalUser() throws Exception {
        Account owner=register("Ana"),member=register("Bruna"),external=register("Carlos"); String id=group(owner,true); long pid=join(id,member);
        for(Account intruder:List.of(member,external)) {
            for(String path:List.of(admin(id),admin(id)+"/participants",admin(id)+"/restrictions"))
                mvc.perform(request(get(path),intruder.secret())).andExpect(status().isForbidden());
            mvc.perform(payload(put(admin(id)),intruder.secret(),event())).andExpect(status().isForbidden());
            mvc.perform(request(delete(admin(id)+"/participants/"+pid),intruder.secret())).andExpect(status().isForbidden());
            mvc.perform(payload(post(admin(id)+"/restrictions"),intruder.secret(),Map.of("sourceId",pid,"targetId",pid))).andExpect(status().isForbidden());
            mvc.perform(request(delete(admin(id)+"/restrictions/1"),intruder.secret())).andExpect(status().isForbidden());
            mvc.perform(request(post(admin(id)+"/draw"),intruder.secret())).andExpect(status().isForbidden());
        }
        assertThat(getAs(admin(id),owner).path("participantCount").asInt()).isEqualTo(2);
    }
    @Test void participantAndRestrictionIdsCannotCrossGroups() throws Exception {
        Account owner=register("Ana"),person=register("Bruna"); String a=group(owner,true),b=group(owner,false); long pb=join(b,person);
        long pa=getAs(admin(a)+"/participants",owner).get(0).path("id").asLong();
        mvc.perform(payload(post(admin(a)+"/restrictions"),owner.secret(),Map.of("sourceId",pa,"targetId",pb))).andExpect(status().isNotFound());
        mvc.perform(request(delete(admin(a)+"/participants/"+pb),owner.secret())).andExpect(status().isNotFound());
        long pa2=join(a,person),r=restrict(a,owner,pa,pa2);
        mvc.perform(request(delete(admin(b)+"/restrictions/"+r),owner.secret())).andExpect(status().isNotFound());
    }
    @Test void drawIsPrivateStableAndSatisfiesDirectionalAndReciprocalRestrictions() throws Exception {
        Account owner=register("Ana"),b=register("Bruna"),c=register("Carlos"),d=register("Davi"); String id=group(owner,true);
        long a=getAs(admin(id)+"/participants",owner).get(0).path("id").asLong(),pb=join(id,b),pc=join(id,c),pd=join(id,d);
        restrict(id,owner,a,pb); restrict(id,owner,pb,a); restrict(id,owner,pc,pd); draw(id,owner);
        Set<String> recipients=new HashSet<>();
        for(Account person:List.of(owner,b,c,d)) {
            JsonNode response=getAs(result(id),person); String name=response.path("recipient").path("name").asText();
            assertThat(response).isEqualTo(getAs(result(id),person)); assertThat(response.path("recipient").has("id")).isFalse();
            assertThat(name).isNotEqualTo(users.findById(UUID.fromString(person.id())).orElseThrow().getName()); recipients.add(name);
        }
        assertThat(recipients).hasSize(4);
        assertThat(getAs(result(id),owner).path("recipient").path("name").asText()).isNotEqualTo("Bruna");
        assertThat(getAs(result(id),b).path("recipient").path("name").asText()).isNotEqualTo("Ana");
        assertThat(getAs(result(id),c).path("recipient").path("name").asText()).isNotEqualTo("Davi");
        for(String path:List.of(admin(id),admin(id)+"/participants",admin(id)+"/restrictions","/api/v1/groups/"+id))
            assertThat(getAs(path,owner).toString()).doesNotContain("recipient","password","Hash","token","email");
    }
    @Test void impossibleDrawRollsBackAndCanBeFixed() throws Exception {
        Account owner=register("Ana"),b=register("Bruna"),c=register("Carlos"); String id=group(owner,true);
        long a=getAs(admin(id)+"/participants",owner).get(0).path("id").asLong(),pb=join(id,b),pc=join(id,c);
        long restriction=restrict(id,owner,a,pb); restrict(id,owner,a,pc);
        mvc.perform(request(post(admin(id)+"/draw"),owner.secret())).andExpect(status().isConflict()).andExpect(jsonPath("code").value("IMPOSSIBLE_DRAW"));
        assertThat(groups.findById(UUID.fromString(id)).orElseThrow().getStatus()).isEqualTo(GroupStatus.OPEN);
        assertThat(results.findByGroupIdAndSourceId(UUID.fromString(id),a)).isEmpty();
        assertThat(getAs(result(id),owner).path("recipient").isNull()).isTrue();
        mvc.perform(request(delete(admin(id)+"/restrictions/"+restriction),owner.secret())).andExpect(status().isNoContent()); draw(id,owner);
    }
    @Test void tooFewParticipantsAndInvalidRestrictionsRemainRejected() throws Exception {
        Account owner=register("Ana"),b=register("Bruna"); String id=group(owner,true);
        long a=getAs(admin(id)+"/participants",owner).get(0).path("id").asLong(),pb=join(id,b); restrict(id,owner,a,pb);
        mvc.perform(request(post(admin(id)+"/draw"),owner.secret())).andExpect(status().isConflict()).andExpect(jsonPath("code").value("INSUFFICIENT_PARTICIPANTS"));
        for(long target:List.of(a,pb,Long.MAX_VALUE)) {
            int expected=target==a?400:target==pb?409:404;
            mvc.perform(payload(post(admin(id)+"/restrictions"),owner.secret(),Map.of("sourceId",a,"targetId",target))).andExpect(status().is(expected));
        }
    }
    @Test void drawnGroupFreezesMembershipRestrictionsAndDrawButAllowsEventEdits() throws Exception {
        Account owner=register("Ana"),b=register("Bruna"),c=register("Carlos"),d=register("Davi"); String id=group(owner,true);
        long a=getAs(admin(id)+"/participants",owner).get(0).path("id").asLong(),pb=join(id,b); join(id,c); long r=restrict(id,owner,a,pb); draw(id,owner);
        JsonNode before=getAs(result(id),owner).path("recipient");
        mvc.perform(request(post(admin(id)+"/draw"),owner.secret())).andExpect(status().isConflict());
        mvc.perform(payload(post("/api/v1/groups/"+id+"/participants"),d.secret(),Map.of())).andExpect(status().isConflict());
        mvc.perform(request(delete(admin(id)+"/participants/"+a),owner.secret())).andExpect(status().isConflict());
        mvc.perform(payload(post(admin(id)+"/restrictions"),owner.secret(),Map.of("sourceId",pb,"targetId",a))).andExpect(status().isConflict());
        mvc.perform(request(delete(admin(id)+"/restrictions/"+r),owner.secret())).andExpect(status().isConflict());
        var value=event(); value.put("address","Novo endereço"); value.put("minGiftAmount",50); value.put("maxGiftAmount",100);
        mvc.perform(payload(put(admin(id)),owner.secret(),value)).andExpect(status().isOk()).andExpect(jsonPath("status").value("DRAWN"));
        JsonNode after=getAs(result(id),owner); assertThat(after.path("recipient")).isEqualTo(before); assertThat(after.path("event").path("address").asText()).isEqualTo("Novo endereço");
    }
    @Test void ownerMayRemoveParticipantAndRelatedRestrictionsButNotChangeAccount() throws Exception {
        Account owner=register("Ana"),b=register("Bruna"); String id=group(owner,true); long pb=join(id,b),a=getAs(admin(id)+"/participants",owner).get(0).path("id").asLong(); restrict(id,owner,a,pb);
        mvc.perform(request(delete(admin(id)+"/participants/"+pb),owner.secret())).andExpect(status().isNoContent());
        assertThat(getAs(admin(id)+"/restrictions",owner)).isEmpty(); assertThat(getAs("/api/v1/auth/me",b).path("user").path("name").asText()).isEqualTo("Bruna");
        mvc.perform(request(get(result(id)),b.secret())).andExpect(status().isForbidden());
        mvc.perform(request(delete(admin(id)+"/participants/"+pb),owner.secret())).andExpect(status().isNotFound());
    }
    @Test void resultUsesSessionAndMembershipOnlyAndIgnoresArbitraryQueryIds() throws Exception {
        Account owner=register("Ana"),b=register("Bruna"),c=register("Carlos"),external=register("Davi"); String id=group(owner,false); join(id,b); join(id,c); join(id,external); draw(id,owner);
        mvc.perform(request(get(result(id)),owner.secret())).andExpect(status().isForbidden()).andExpect(jsonPath("code").value("NOT_PARTICIPATING"));
        JsonNode own=getAs(result(id),b);
        assertThat(body(mvc.perform(request(get(result(id)).param("participantId",c.id()).param("userId",c.id()),b.secret())).andExpect(status().isOk()).andReturn())).isEqualTo(own);
        mvc.perform(get(result(id)).header("Authorization","Bearer "+b.secret())).andExpect(status().isUnauthorized());
        mvc.perform(get(result(id)).param("token",b.secret())).andExpect(status().isUnauthorized());
    }
    @Test void concurrentJoinsDeduplicateAndConcurrentDrawsCommitExactlyOnce() throws Exception {
        Account owner=register("Ana"),b=register("Bruna"),c=register("Carlos"); String id=group(owner,true); join(id,c);
        UUID user=UUID.fromString(b.id()),group=UUID.fromString(id),ownerId=UUID.fromString(owner.id());
        assertThat(concurrent(()-> { service.join(user,group,new br.com.bws.amigosecreto.application.dto.ApiDtos.ParticipantRequest(null)); return "OK"; }))
                .containsExactlyInAnyOrder("OK","ALREADY_PARTICIPATING");
        assertThat(concurrent(()-> { service.draw(ownerId,group); return "OK"; })).containsExactlyInAnyOrder("OK","GROUP_DRAWN");
        for(var person:participants.findByGroupIdOrderById(group)) assertThat(results.findByGroupIdAndSourceId(group,person.getId())).isPresent();
    }
    private List<String> concurrent(Callable<String> action) throws Exception {
        CountDownLatch start=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(2)) {
            Callable<String> task=()-> { start.await(); try { return action.call(); } catch(BusinessException e) { return e.code(); } };
            Future<String> one=pool.submit(task),two=pool.submit(task); start.countDown(); return List.of(one.get(20,TimeUnit.SECONDS),two.get(20,TimeUnit.SECONDS));
        }
    }
    @Test void participantLimitRemains200() throws Exception {
        Account owner=register("Ana"),next=register("Nova"); String id=group(owner,false); SecretGroup g=groups.findById(UUID.fromString(id)).orElseThrow();
        // Setup fictício direto evita 200 BCrypts; a 201a inscrição passa pelo HTTP real.
        for(int i=0;i<200;i++) {
            AppUser u=new AppUser(); u.setId(UUID.randomUUID()); u.setName("Pessoa "+i); u.setEmail(UUID.randomUUID()+"@example.test"); u.setPasswordHash("synthetic-unused-hash"); u.setCreatedAt(java.time.Instant.now()); users.save(u);
            Participant p=new Participant(); p.setGroup(g); p.setUser(u); p.setCreatedAt(java.time.Instant.now()); participants.save(p);
        }
        mvc.perform(payload(post("/api/v1/groups/"+id+"/participants"),next.secret(),Map.of())).andExpect(status().isConflict()).andExpect(jsonPath("code").value("PARTICIPANT_LIMIT"));
        assertThat(participants.countByGroupId(g.getId())).isEqualTo(200);
    }
    @Test void oversizedEncodedRequestsAndWrongContentTypeRemainRejected() throws Exception {
        for(String path:List.of("/api/v1/groups","/%61pi/v1/groups"))
            mvc.perform(post(java.net.URI.create(path)).contentType("application/json").content("x".repeat(33000))).andExpect(status().isPayloadTooLarge()).andExpect(jsonPath("code").value("PAYLOAD_TOO_LARGE"));
        Account owner=register("Ana"); mvc.perform(request(post("/api/v1/groups"),owner.secret()).contentType("text/plain").content("hello")).andExpect(status().isUnsupportedMediaType());
    }
    @Test void oldEndpointsAndAdminParticipantCreationAreRemoved() throws Exception {
        Account owner=register("Ana"); String id=group(owner,true);
        for(String path:List.of(admin(id)+"/sessions",admin(id)+"/sessions/current",admin(id)+"/participants",admin(id)+"/participants/1/token"))
            mvc.perform(payload(post(path),owner.secret(),Map.of())).andExpect(status().is(org.hamcrest.Matchers.anyOf(org.hamcrest.Matchers.is(404),org.hamcrest.Matchers.is(405))));
        mvc.perform(request(get("/api/v1/me/result"),owner.secret())).andExpect(status().isNotFound());
    }
}
