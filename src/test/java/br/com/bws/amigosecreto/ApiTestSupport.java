package br.com.bws.amigosecreto;

import com.fasterxml.jackson.databind.*;
import jakarta.servlet.http.Cookie;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real CSRF handshake; no test-only authentication or disabled filters. */
class ApiTestSupport {
    protected final MockMvc mvc;
    protected final ObjectMapper json;
    ApiTestSupport(MockMvc mvc,ObjectMapper json) { this.mvc=mvc; this.json=json; }
    protected record Account(String id,String email,String secret) {}
    protected JsonNode body(MvcResult result) throws Exception { return json.readTree(result.getResponse().getContentAsByteArray()); }
    protected MockHttpServletRequestBuilder request(MockHttpServletRequestBuilder request,String secret) throws Exception {
        var bootstrap=mvc.perform(get("/api/v1/auth/csrf")).andExpect(status().isOk()).andReturn();
        String token=body(bootstrap).path("token").asText();
        Cookie csrf=bootstrap.getResponse().getCookie("noel-csrf");
        assertThat(csrf).isNotNull();
        request.cookie(csrf).header("X-CSRF-TOKEN",token);
        if(secret!=null) request.cookie(new Cookie("noel-session",secret));
        return request;
    }
    protected MockHttpServletRequestBuilder payload(MockHttpServletRequestBuilder request,String secret,Object value) throws Exception {
        return request(request,secret).contentType("application/json").content(json.writeValueAsBytes(value));
    }
    protected Account register(String name) throws Exception {
        String email="person-"+UUID.randomUUID()+"@example.test";
        var response=mvc.perform(payload(post("/api/v1/auth/register"),null,Map.of("name",name,"email",email,"password","Senha!2026","passwordConfirmation","Senha!2026")))
                .andExpect(status().isCreated()).andReturn();
        return new Account(body(response).path("user").path("id").asText(),email,response.getResponse().getCookie("noel-session").getValue());
    }
    protected JsonNode getAs(String path,Account account) throws Exception {
        return body(mvc.perform(get(path).cookie(new Cookie("noel-session",account.secret()))).andExpect(status().isOk()).andReturn());
    }
    protected Map<String,Object> event() {
        Map<String,Object> value=new LinkedHashMap<>(); value.put("name","Natal fictício"); value.put("eventDate","2100-12-20"); return value;
    }
    protected String group(Account owner,boolean participate) throws Exception {
        Map<String,Object> value=event(); value.put("participate",participate);
        return body(mvc.perform(payload(post("/api/v1/groups"),owner.secret(),value)).andExpect(status().isCreated()).andReturn())
                .path("group").path("id").asText();
    }
    protected long join(String group,Account person) throws Exception {
        return body(mvc.perform(payload(post("/api/v1/groups/"+group+"/participants"),person.secret(),Map.of("giftSuggestions","Livro")))
                .andExpect(status().isCreated()).andExpect(jsonPath("token").doesNotExist()).andReturn()).path("id").asLong();
    }
}
