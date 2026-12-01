package br.com.bws.amigosecreto.config;
import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.*;
import org.springframework.context.annotation.*;
@Configuration
public class OpenApiConfig {
    @Bean OpenAPI openAPI() {
        return new OpenAPI().info(new Info().title("Amigo Secreto API").version("1.0.0")
                .description("MVP local. Tokens opacos Bearer; credenciais de administrador e de participante são distintas."))
                .components(new Components().addSecuritySchemes("adminBearer",new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").description("Token da sessão administrativa do grupo"))
                        .addSecuritySchemes("participantBearer",new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").description("Token individual do participante")));
    }
}
