package br.com.bws.amigosecreto.config;
import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.*;
import org.springframework.context.annotation.*;
@Configuration
public class OpenApiConfig {
    @Bean OpenAPI openAPI(SessionCookies cookies) {
        return new OpenAPI().info(new Info().title("Operação Noel API").version("2.0.0")
                .description("Contas por e-mail/senha; sessão revogável em cookie HttpOnly, Secure no container, SameSite=Lax, host-only, até 30 dias. Mutações exigem X-CSRF-TOKEN obtido em GET /api/v1/auth/csrf. Não há Bearer, chaves individuais ou senha por grupo. Publicação exige frontend HTTPS no mesmo site da API."))
                .components(new Components().addSecuritySchemes("sessionCookie",new SecurityScheme().type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.COOKIE).name(cookies.sessionName()).description("Cookie gerenciado pelo navegador; não ler nem armazenar em JavaScript. Nome local noel-session; container __Host-noel-session."))
                        .addSecuritySchemes("csrfHeader",new SecurityScheme().type(SecurityScheme.Type.APIKEY).in(SecurityScheme.In.HEADER)
                                .name("X-CSRF-TOKEN").description("Token mascarado em memória, obtido via GET /auth/csrf com credentials. Exige também cookie CSRF HttpOnly correspondente.")));
    }
}
