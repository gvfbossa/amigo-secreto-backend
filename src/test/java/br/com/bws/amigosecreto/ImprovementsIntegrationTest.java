package br.com.bws.amigosecreto;

import br.com.bws.amigosecreto.domain.entity.Participant;
import br.com.bws.amigosecreto.domain.repository.*;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties="spring.datasource.url=jdbc:h2:mem:mel-improvements;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestConstructor(autowireMode=TestConstructor.AutowireMode.ALL)
@MockitoSpyBean(types=ParticipantRepository.class)
class ImprovementsIntegrationTest {
    private final MockMvc mvc;
    private final ObjectMapper json;
    private final GroupRepository groups;
    private final ParticipantRepository participants;
    private final PasswordEncoder encoder;
    ImprovementsIntegrationTest(MockMvc mvc,ObjectMapper json,GroupRepository groups,
                                ParticipantRepository participants,PasswordEncoder encoder) {
        this.mvc=mvc; this.json=json; this.groups=groups; this.participants=participants; this.encoder=encoder;
    }
    private Map<String,Object> input() {
        Map<String,Object> value=new LinkedHashMap<>();
        value.put("name","Natal de teste MEL"); value.put("organizerName","Organizadora");
        value.put("eventDate",LocalDate.now().plusDays(30).toString()); value.put("adminPassword","Senha-Mel-123");
        return value;
    }
    private Map<String,Object> updateInput() {
        Map<String,Object> value=input(); value.remove("adminPassword"); return value;
    }
    private JsonNode body(MvcResult result) throws Exception { return json.readTree(result.getResponse().getContentAsByteArray()); }
    private JsonNode create(Map<String,Object> value) throws Exception {
        return body(mvc.perform(post("/api/v1/groups").contentType("application/json").content(json.writeValueAsBytes(value)))
                .andExpect(status().isCreated()).andReturn());
    }
    private String id(JsonNode created) { return created.path("group").path("id").asText(); }
    private String login(String id,String password) throws Exception {
        return body(mvc.perform(post("/api/v1/groups/"+id+"/admin/sessions").contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("password",password))))
                .andExpect(status().isCreated()).andReturn()).path("accessToken").asText();
    }
    private ResultActions update(String id,String admin,Map<String,Object> value) throws Exception {
        return mvc.perform(put("/api/v1/groups/"+id+"/admin").header("Authorization","Bearer "+admin)
                .contentType("application/json").content(json.writeValueAsBytes(value)));
    }
    static Stream<Arguments> validAmounts() {
        return Stream.of(Arguments.of(null,null),Arguments.of("0.01",null),Arguments.of(null,"120.50"),
                Arguments.of("50.00","120.50"),Arguments.of("100.00","100.0"),
                Arguments.of("9999999999.99","9999999999.99"));
    }
    private void assertAmount(JsonNode node,String field,String expected) {
        assertThat(node.has(field)).isTrue();
        if(expected==null) assertThat(node.path(field).isNull()).isTrue();
        else assertThat(node.path(field).decimalValue()).isEqualByComparingTo(expected);
    }
    @ParameterizedTest @MethodSource("validAmounts")
    void acceptsIndependentOptionalAmountsAndCanUpdateAndClearThem(String min,String max) throws Exception {
        Map<String,Object> value=input();
        if(min!=null) value.put("minGiftAmount",new BigDecimal(min));
        if(max!=null) value.put("maxGiftAmount",new BigDecimal(max));
        JsonNode created=create(value); String id=id(created);
        assertAmount(created.path("group"),"minGiftAmount",min); assertAmount(created.path("group"),"maxGiftAmount",max);
        assertThat(created.path("group").has("giftAmount")).isFalse();
        var saved=groups.findById(UUID.fromString(id)).orElseThrow();
        if(min==null) assertThat(saved.getMinGiftAmount()).isNull(); else assertThat(saved.getMinGiftAmount()).isEqualByComparingTo(min);
        if(max==null) assertThat(saved.getMaxGiftAmount()).isNull(); else assertThat(saved.getMaxGiftAmount()).isEqualByComparingTo(max);
        String admin=login(id,"Senha-Mel-123");
        Map<String,Object> update=updateInput(); update.put("minGiftAmount",min==null?null:new BigDecimal(min)); update.put("maxGiftAmount",max==null?null:new BigDecimal(max));
        JsonNode changed=body(update(id,admin,update).andExpect(status().isOk()).andReturn());
        assertAmount(changed,"minGiftAmount",min); assertAmount(changed,"maxGiftAmount",max);
        JsonNode cleared=body(update(id,admin,updateInput()).andExpect(status().isOk()).andReturn());
        assertAmount(cleared,"minGiftAmount",null); assertAmount(cleared,"maxGiftAmount",null);
    }
    static Stream<Arguments> invalidAmounts() {
        return Stream.concat(Stream.of("minGiftAmount","maxGiftAmount").flatMap(field->
                        Stream.of("0","-0.01","100.001","1.000","10000000000.00").map(value->Arguments.of(field,value))),
                Stream.of(Arguments.of("range","99.99")));
    }
    @ParameterizedTest @MethodSource("invalidAmounts")
    void rejectsInvalidMoneyOnCreationAndUpdateWithoutChangingState(String field,String amount) throws Exception {
        JsonNode baseline=create(input()); String id=id(baseline),admin=login(id,"Senha-Mel-123");
        long count=groups.count(); Map<String,Object> value=input(),update=updateInput();
        if(field.equals("range")) {
            value.put("minGiftAmount",100); value.put("maxGiftAmount",new BigDecimal(amount));
            update.put("minGiftAmount",100); update.put("maxGiftAmount",new BigDecimal(amount));
        } else { value.put(field,new BigDecimal(amount)); update.put(field,new BigDecimal(amount)); }
        JsonNode rejected=body(mvc.perform(post("/api/v1/groups").contentType("application/json").content(json.writeValueAsBytes(value)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("code").value("VALIDATION_ERROR")).andReturn());
        if(field.equals("range")) {
            assertThat(rejected.path("errors").get(0).path("field").asText()).isEqualTo("maxGiftAmount");
            assertThat(rejected.path("errors").get(0).path("message").asText()).contains("não pode ser inferior");
        }
        update(id,admin,update).andExpect(status().isBadRequest());
        assertThat(groups.count()).isEqualTo(count);
        assertThat(groups.findById(UUID.fromString(id)).orElseThrow().getMinGiftAmount()).isNull();
    }
    @Test void rejectsLegacyAmountAndPhoneAtEveryRelevantInput() throws Exception {
        for(String field:List.of("giftAmount","phone")) {
            Map<String,Object> value=input(); value.put(field,"100");
            mvc.perform(post("/api/v1/groups").contentType("application/json").content(json.writeValueAsBytes(value)))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("code").value("INVALID_REQUEST"));
        }
        Map<String,Object> value=input(); value.put("organizerParticipant",Map.of("name","Ana","phone","5500000000000"));
        mvc.perform(post("/api/v1/groups").contentType("application/json").content(json.writeValueAsBytes(value))).andExpect(status().isBadRequest());
        String id=id(create(input()));
        mvc.perform(post("/api/v1/groups/"+id+"/participants").contentType("application/json").content("{\"name\":\"Ana\",\"phone\":\"5500000000000\"}"))
                .andExpect(status().isBadRequest());
    }
    @Test void addressIsIndependentPersistedAndAvailableAfterUpdatingADrawnGroup() throws Exception {
        Map<String,Object> value=input(); value.put("address","  Rua das Flores, 10\nBloco B, apartamento 23 — São Paulo/SP  ");
        value.put("organizerParticipant",Map.of("name","Organizadora")); value.put("minGiftAmount",50); value.put("maxGiftAmount",100);
        JsonNode created=create(value); String id=id(created),individual=created.path("organizerParticipant").path("token").asText();
        assertThat(created.path("group").path("location").isNull()).isTrue();
        String address="Rua das Flores, 10\nBloco B, apartamento 23 — São Paulo/SP";
        assertThat(groups.findById(UUID.fromString(id)).orElseThrow().getAddress()).isEqualTo(address);
        String admin=login(id,"Senha-Mel-123");
        for(String name:List.of("Bruna","Carlos")) mvc.perform(post("/api/v1/groups/"+id+"/participants").contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("name",name)))).andExpect(status().isCreated());
        mvc.perform(post("/api/v1/groups/"+id+"/admin/draw").header("Authorization","Bearer "+admin)).andExpect(status().isOk());
        JsonNode before=body(mvc.perform(get("/api/v1/me/result").header("Authorization","Bearer "+individual)).andExpect(status().isOk()).andReturn());
        Map<String,Object> update=updateInput(); update.put("location","Salão da família"); update.put("address","Novo endereço completo");
        update.put("minGiftAmount",75); update.put("maxGiftAmount",125);
        update(id,admin,update).andExpect(status().isOk()).andExpect(jsonPath("address").value("Novo endereço completo"));
        for(String path:List.of("/api/v1/groups/"+id,"/api/v1/groups/"+id+"/admin"))
            mvc.perform(get(path).header("Authorization","Bearer "+admin)).andExpect(status().isOk())
                    .andExpect(jsonPath("location").value("Salão da família")).andExpect(jsonPath("address").value("Novo endereço completo"))
                    .andExpect(jsonPath("minGiftAmount").value(75)).andExpect(jsonPath("maxGiftAmount").value(125));
        JsonNode after=body(mvc.perform(get("/api/v1/me/result").header("Authorization","Bearer "+individual)).andExpect(status().isOk())
                .andExpect(jsonPath("event.address").value("Novo endereço completo")).andExpect(jsonPath("event.minGiftAmount").value(75)).andReturn());
        assertThat(after.path("recipient")).isEqualTo(before.path("recipient"));
        update.put("address",null); update(id,admin,update).andExpect(status().isOk()).andExpect(jsonPath("address").isEmpty());
        assertThat(groups.findById(UUID.fromString(id)).orElseThrow().getLocation()).isEqualTo("Salão da família");
    }
    @Test void enforcesAddressLimitAndAllowsEmptyLocationAndAddressIndependently() throws Exception {
        Map<String,Object> value=input(); value.put("address","a".repeat(1000)); String id=id(create(value));
        assertThat(groups.findById(UUID.fromString(id)).orElseThrow().getAddress()).hasSize(1000);
        value.put("address","a".repeat(1001));
        mvc.perform(post("/api/v1/groups").contentType("application/json").content(json.writeValueAsBytes(value))).andExpect(status().isBadRequest());
        String admin=login(id,"Senha-Mel-123"); Map<String,Object> update=updateInput(); update.put("location","Local sem endereço"); update.put("address","  ");
        update(id,admin,update).andExpect(status().isOk()).andExpect(jsonPath("address").isEmpty()).andExpect(jsonPath("location").value("Local sem endereço"));
        update.put("address","a".repeat(1001)); update(id,admin,update).andExpect(status().isBadRequest());
    }
    static Stream<String> invalidPasswords() {
        return Stream.of("Ab1!abc","abcde1!x","ABCDE1!X","Abcdef!x","Abcdef12","Abcde12 ",
                "Aa1!"+"a".repeat(69),"Aa1!"+"é".repeat(35));
    }
    @ParameterizedTest @MethodSource("invalidPasswords")
    void rejectsEachMissingPasswordRequirementWithoutEchoingPassword(String password) throws Exception {
        Map<String,Object> value=input(); value.put("adminPassword",password);
        JsonNode response=body(mvc.perform(post("/api/v1/groups").contentType("application/json").content(json.writeValueAsBytes(value)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("code").value("VALIDATION_ERROR")).andReturn());
        assertThat(response.path("errors").get(0).path("message").asText()).contains("8 caracteres","maiúscula","minúscula","número","especial","72 bytes");
        assertThat(response.toString()).doesNotContain(password);
    }
    static Stream<String> validPasswords() {
        return Stream.of("Aa1!abcd","Áé1!abcd","Aa1!"+"a".repeat(68),"Aa1!"+"é".repeat(34),"Aa1!"+"a".repeat(64)+"😀"," Aa1!abcd ");
    }
    @ParameterizedTest @MethodSource("validPasswords")
    void acceptsEightCharactersUnicodeAndExactly72Utf8BytesWithoutTruncation(String password) throws Exception {
        Map<String,Object> value=input(); value.put("adminPassword",password); String id=id(create(value));
        assertThat(encoder.matches(password,groups.findById(UUID.fromString(id)).orElseThrow().getPasswordHash())).isTrue();
        assertThat(login(id,password)).hasSize(43);
        mvc.perform(post("/api/v1/groups/"+id+"/admin/sessions").contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("password",password+"x"))))
                .andExpect(password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length==72?status().isBadRequest():status().isUnauthorized());
    }
    @ParameterizedTest @ValueSource(strings={"segredofraco","AAAAAAAAAA","1234567890","          "})
    void legacyPasswordsStillAuthenticateEvenThoughTheyCannotBeUsedForNewGroups(String password) throws Exception {
        String id=id(create(input())); var group=groups.findById(UUID.fromString(id)).orElseThrow();
        group.setPasswordHash(encoder.encode(password)); groups.save(group);
        assertThat(login(id,password)).hasSize(43);
        Map<String,Object> newInput=input(); newInput.put("adminPassword",password);
        mvc.perform(post("/api/v1/groups").contentType("application/json").content(json.writeValueAsBytes(newInput))).andExpect(status().isBadRequest());
    }
    @Test void organizerParticipationDefaultsToAbsentAndCanUseNormalSignupLater() throws Exception {
        for(boolean explicitNull:List.of(false,true)) {
            Map<String,Object> value=input(); if(explicitNull) value.put("organizerParticipant",null);
            JsonNode response=create(value); String id=id(response);
            assertThat(response.has("organizerParticipant")).isTrue(); assertThat(response.path("organizerParticipant").isNull()).isTrue();
            assertThat(response.path("group").path("participantCount").asInt()).isZero();
            mvc.perform(post("/api/v1/groups/"+id+"/participants").contentType("application/json").content("{\"name\":\"Organizadora\"}"))
                    .andExpect(status().isCreated()).andExpect(jsonPath("token").isString());
        }
    }
    @Test void organizerHasIndependentCredentialAndRotationRevokesOnlyTheIndividualKey() throws Exception {
        Map<String,Object> value=input(); value.put("organizerParticipant",Map.of("name","  Organizadora  ","giftSuggestions","  Livros  "));
        JsonNode response=create(value); String id=id(response),token=response.path("organizerParticipant").path("token").asText();
        long participantId=response.path("organizerParticipant").path("participant").path("id").asLong();
        assertThat(response.path("group").path("participantCount").asInt()).isEqualTo(1);
        assertThat(response.path("organizerParticipant").path("participant").path("name").asText()).isEqualTo("Organizadora");
        assertThat(response.toString()).doesNotContain("Senha-Mel-123","passwordHash","tokenHash");
        assertThat(participants.findById(participantId).orElseThrow().getTokenHash()).hasSize(64).isNotEqualTo(token);
        String admin=login(id,"Senha-Mel-123"); assertThat(admin).isNotEqualTo(token);
        mvc.perform(get("/api/v1/me/result").header("Authorization","Bearer "+token)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/me/result").header("Authorization","Bearer "+admin)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/groups/"+id+"/admin").header("Authorization","Bearer "+token)).andExpect(status().isUnauthorized());
        for(String path:List.of("/api/v1/groups/"+id,"/api/v1/groups/"+id+"/admin","/api/v1/groups/"+id+"/admin/participants")) {
            String visible=mvc.perform(get(path).header("Authorization","Bearer "+admin)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertThat(visible).doesNotContain(token,"organizerParticipant","tokenHash","passwordHash");
        }
        String replacement=body(mvc.perform(post("/api/v1/groups/"+id+"/admin/participants/"+participantId+"/token").header("Authorization","Bearer "+admin))
                .andExpect(status().isOk()).andReturn()).path("token").asText();
        mvc.perform(get("/api/v1/me/result").header("Authorization","Bearer "+token)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me/result").header("Authorization","Bearer "+replacement)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/groups/"+id+"/admin").header("Authorization","Bearer "+admin)).andExpect(status().isOk());
    }
    @Test void nestedParticipantValidationUsesTheSameConstraintsAsNormalSignup() throws Exception {
        long groupCount=groups.count(),participantCount=participants.count();
        for(Map<String,String> participant:List.of(Map.<String,String>of(),Map.of("name"," "),Map.of("name","a".repeat(101)),Map.of("name","Ana","giftSuggestions","a".repeat(2001)))) {
            Map<String,Object> value=input(); value.put("organizerParticipant",participant);
            mvc.perform(post("/api/v1/groups").contentType("application/json").content(json.writeValueAsBytes(value)))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("code").value("VALIDATION_ERROR"));
        }
        assertThat(groups.count()).isEqualTo(groupCount); assertThat(participants.count()).isEqualTo(participantCount);
    }
    @Test void persistenceFailureDuringOrganizerSignupRollsBackEvenAnAlreadyFlushedGroup() throws Exception {
        long groupCount=groups.count(),participantCount=participants.count(); AtomicReference<UUID> writtenId=new AtomicReference<>();
        doAnswer(invocation->{
            Participant participant=invocation.getArgument(0); writtenId.set(participant.getGroup().getId());
            assertThat(groups.existsById(writtenId.get())).isTrue(); // Força flush do INSERT do grupo antes da falha.
            throw new DataIntegrityViolationException("Falha sintética de persistência do participante");
        }).when(participants).save(any(Participant.class));
        try {
            Map<String,Object> value=input(); value.put("organizerParticipant",Map.of("name","Organizadora"));
            mvc.perform(post("/api/v1/groups").contentType("application/json").content(json.writeValueAsBytes(value)))
                    .andExpect(status().isConflict()).andExpect(jsonPath("code").value("CONFLICT"));
        } finally { reset(participants); }
        assertThat(writtenId.get()).isNotNull(); assertThat(groups.existsById(writtenId.get())).isFalse();
        assertThat(groups.count()).isEqualTo(groupCount); assertThat(participants.count()).isEqualTo(participantCount);
    }
    @Test void publicGroupEnumerationAndQueryCredentialsRemainUnavailable() throws Exception {
        mvc.perform(get("/api/v1/groups")).andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/v1/groups/"+UUID.randomUUID())).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me/result").param("token","A".repeat(43))).andExpect(status().isUnauthorized());
    }
    @Test void newContractIsDocumentedWithNullableBoundsAndOrganizerCredential() throws Exception {
        JsonNode api=body(mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn());
        JsonNode request=api.path("components").path("schemas").path("CreateGroupRequest");
        assertThat(request.path("properties").has("giftAmount")).isFalse();
        assertThat(request.path("required").toString()).doesNotContain("minGiftAmount","maxGiftAmount","address","organizerParticipant");
        assertThat(request.path("properties").has("organizerParticipant")).isTrue();
        assertThat(api.path("components").path("schemas").path("CreatedGroupResponse").path("properties").path("organizerParticipant").path("oneOf").isArray()).isTrue();
    }
}
