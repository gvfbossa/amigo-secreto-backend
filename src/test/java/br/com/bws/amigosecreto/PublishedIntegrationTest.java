package br.com.bws.amigosecreto;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.*;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.env.Environment;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import java.net.*;
import java.nio.charset.StandardCharsets;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
        "server.address=127.0.0.1", "spring.datasource.url=jdbc:h2:mem:published-test;DB_CLOSE_DELAY=-1",
        "DB_USERNAME=deploy_test", "DB_PASSWORD=synthetic-test-only", "CORS_ORIGINS=https://frontend.example",
        "TRUSTED_PROXY_IPS=127.0.0.1", "app.public-rate.create-limit=1", "app.public-rate.join-limit=1",
        "app.public-rate.result-limit=1", "app.login-max-attempts=1"})
@ActiveProfiles("container")
@AutoConfigureMockMvc(print=org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint.NONE)
@TestConstructor(autowireMode=TestConstructor.AutowireMode.ALL)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@DirtiesContext
class PublishedIntegrationTest {
    private final MockMvc mvc;
    private final int port;
    private final HikariDataSource datasource;
    private final Environment environment;
    PublishedIntegrationTest(MockMvc mvc,@LocalServerPort int port,HikariDataSource datasource,Environment environment) {
        this.mvc=mvc; this.port=port; this.datasource=datasource; this.environment=environment;
    }
    @Test @Order(1) void publishedDisablesDocsAndInternalEndpointsAndHidesErrors() throws Exception {
        assertThat(environment.getProperty("springdoc.api-docs.enabled",Boolean.class)).isFalse();
        assertThat(environment.getProperty("spring.h2.console.enabled",Boolean.class)).isFalse();
        assertThat(environment.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
        for(String path:new String[]{"/swagger-ui/index.html","/v3/api-docs"}) mvc.perform(get(path)).andExpect(status().isNotFound());
        for(String path:new String[]{"/actuator/env","/actuator/beans","/actuator/health/db","/h2-console/"})
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/groups").with(r->{r.setRemoteAddr("192.0.2.200");return r;})
                        .contentType("application/json").content("{\"password\":\"never-echo-this\"}"))
                .andExpect(status().isForbidden()).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("never-echo-this"))));
    }
    @Test @Order(1) void corsSupportsFrontendMethodsAndHeadersWithCredentials() throws Exception {
        for(String method:new String[]{"GET","POST","PUT","DELETE","OPTIONS"})
            mvc.perform(options("/api/v1/groups").header("Origin","https://frontend.example")
                            .header("Access-Control-Request-Method",method).header("Access-Control-Request-Headers","X-CSRF-TOKEN,Content-Type,Accept"))
                    .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin","https://frontend.example"))
                    .andExpect(header().string("Access-Control-Allow-Credentials","true"));
        for(String origin:new String[]{"https://evil.example","http://localhost:4200","https://frontend.example.evil.example"})
            mvc.perform(options("/api/v1/groups").header("Origin",origin).header("Access-Control-Request-Method","POST"))
                    .andExpect(status().isForbidden()).andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
        mvc.perform(get("/api/v1/groups/00000000-0000-0000-0000-000000000000").header("Origin","https://frontend.example"))
                .andExpect(status().isNotFound()).andExpect(header().string("Access-Control-Expose-Headers","Location, Retry-After"));
    }
    @Test @Order(1) void limitsCreateJoinAndIndividualBeforeValidationAndAuthentication() throws Exception {
        String[] paths={"/api/v1/groups","/api/v1/groups/00000000-0000-0000-0000-000000000001/participants","/api/v1/groups/00000000-0000-0000-0000-000000000001/result"};
        for(int index=0;index<paths.length;index++) {
            final String ip="192.0.2."+(index+1);
            for(int attempt=0;attempt<2;attempt++) {
                var request=index==2?get(paths[index]):post(paths[index]).contentType("application/json").content("{}");
                var result=mvc.perform(request.with(r->{r.setRemoteAddr(ip);return r;}).header("Origin","https://frontend.example"));
                if(attempt==0) result.andExpect(status().is(index==2?401:403));
                else result.andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After","900"))
                        .andExpect(jsonPath("code").value("RATE_LIMITED")).andExpect(header().string("Access-Control-Allow-Origin","https://frontend.example"));
            }
        }
    }
    @Test @Order(1) void realTomcatTrustsOnlyTheConfiguredPeerAndHonorsHttps() throws Exception {
        // Mesmo proxy, dois clientes: cada um tem sua própria janela.
        assertThat(http("127.0.0.1","X-Forwarded-For: 198.51.100.10\r\nX-Forwarded-Proto: https\r\n")).contains(" 401 ","Strict-Transport-Security:");
        assertThat(http("127.0.0.1","X-Forwarded-For: 198.51.100.11\r\n")).contains(" 401 ");
        assertThat(http("127.0.0.1","X-Forwarded-For: 198.51.100.10\r\n")).contains(" 429 ");
        // Cliente direto não autorizado não muda de IP nem protocolo com headers falsificados.
        String forged="X-Forwarded-For: 203.0.113.1\r\nX-Forwarded-Proto: https\r\nForwarded: for=203.0.113.2;proto=https\r\nX-Real-IP: 203.0.113.3\r\n";
        assertThat(http("127.0.0.2",forged)).contains(" 401 ").doesNotContain("Strict-Transport-Security:");
        assertThat(http("127.0.0.2",forged.replace("203.0.113.1","203.0.113.4"))).contains(" 429 ");
        // Cadeia é percorrida da direita; um IP não autorizado interrompe a confiança.
        assertThat(http("127.0.0.1","X-Forwarded-For: 203.0.113.20, 198.51.100.12\r\n")).contains(" 401 ");
        assertThat(http("127.0.0.1","X-Forwarded-For: 203.0.113.21, 198.51.100.12\r\n")).contains(" 429 ");
    }
    @Test @Order(1) void loginRateLimitUsesClientIpAfterTrustedProxy() throws Exception {
        String path="/api/v1/auth/login";
        var bootstrap=mvc.perform(get("/api/v1/auth/csrf")).andExpect(status().isOk()).andReturn();
        String csrf=new com.fasterxml.jackson.databind.ObjectMapper().readTree(bootstrap.getResponse().getContentAsString()).path("token").asText();
        String headers="Cookie: __Host-noel-csrf="+bootstrap.getResponse().getCookie("__Host-noel-csrf").getValue()+"\r\nX-CSRF-TOKEN: "+csrf+"\r\nX-Forwarded-For: 198.51.100.30\r\nContent-Type: application/json\r\n";
        String body="{\"email\":\"nobody@example.test\",\"password\":\"Wrong-password-123\"}";
        assertThat(http("127.0.0.1",headers,"POST",path,body)).contains(" 401 ");
        assertThat(http("127.0.0.1",headers,"POST",path,body)).contains(" 429 ","Retry-After: 900");
        assertThat(http("127.0.0.1",headers.replace(".30",".31"),"POST",path,body)).contains(" 401 ");
    }
    @Test @Order(1) void containerCookiesAreSecureHttpOnlyHostOnlyAndLax() throws Exception {
        var bootstrap=mvc.perform(get("/api/v1/auth/csrf")).andReturn();
        String set=bootstrap.getResponse().getHeader("Set-Cookie");
        assertThat(set).contains("__Host-noel-csrf=","Secure","HttpOnly","Path=/").doesNotContain("Domain=");
        // MockHttpServletResponse não serializa SameSite de jakarta Cookie; verificar atributo e HTTP real.
        assertThat(bootstrap.getResponse().getCookie("__Host-noel-csrf").getAttribute("SameSite")).isEqualTo("Lax");
        assertThat(http("127.0.0.1","","GET","/api/v1/auth/csrf","")).contains("SameSite=Lax","Secure","HttpOnly");
        var parsed=new com.fasterxml.jackson.databind.ObjectMapper();
        var response=mvc.perform(post("/api/v1/auth/register").with(r->{r.setRemoteAddr("192.0.2.250"); return r;})
                .cookie(bootstrap.getResponse().getCookie("__Host-noel-csrf"))
                .header("X-CSRF-TOKEN",parsed.readTree(bootstrap.getResponse().getContentAsString()).path("token").asText())
                .contentType("application/json").content("{\"name\":\"Pessoa\",\"email\":\"published-test@example.test\",\"password\":\"Senha!2026\",\"passwordConfirmation\":\"Senha!2026\"}"))
                .andExpect(status().isCreated()).andReturn();
        assertThat(response.getResponse().getHeaders("Set-Cookie").getFirst()).contains("__Host-noel-session=","Secure","HttpOnly","SameSite=Lax","Max-Age=").doesNotContain("Domain=");
    }
    @Test @Order(100) void healthIsMinimalAndDetectsUnavailableDatabase() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(content().json("{\"status\":\"UP\"}",true));
        assertThat(http("127.0.0.1","","GET","/actuator/health","")).contains(" 200 ","\"status\":\"UP\"");
        datasource.close();
        mvc.perform(get("/actuator/health")).andExpect(status().isServiceUnavailable()).andExpect(content().json("{\"status\":\"DOWN\"}",true));
    }
    private String http(String source,String headers) throws Exception { return http(source,headers,"GET","/api/v1/groups/00000000-0000-0000-0000-000000000001/result",""); }
    private String http(String source,String headers,String method,String path,String body) throws Exception {
        try(Socket socket=new Socket("127.0.0.1",port,InetAddress.getByName(source),0)) {
            socket.setSoTimeout(10000);
            String request=method+" "+path+" HTTP/1.1\r\nHost: api.amigosecreto.bossawebsolutions.com.br\r\nConnection: close\r\n"+headers+
                    "Content-Length: "+body.getBytes(StandardCharsets.UTF_8).length+"\r\n\r\n"+body;
            socket.getOutputStream().write(request.getBytes(StandardCharsets.UTF_8));
            return new String(socket.getInputStream().readAllBytes(),StandardCharsets.UTF_8);
        }
    }
}
