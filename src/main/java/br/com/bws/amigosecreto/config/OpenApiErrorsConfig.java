package br.com.bws.amigosecreto.config;

import br.com.bws.amigosecreto.application.exception.ApiError;
import io.swagger.v3.core.converter.*;
import io.swagger.v3.oas.models.media.*;
import io.swagger.v3.oas.models.responses.ApiResponse;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.*;

@Configuration
public class OpenApiErrorsConfig {
    @Bean
    OpenApiCustomizer errorResponses() {
        return api-> {
            var schemas=ModelConverters.getInstance().resolveAsResolvedSchema(new AnnotatedType(ApiError.class));
            schemas.referencedSchemas.forEach(api.getComponents()::addSchemas);
            // OpenAPI 3.1: a nullable $ref must be a union, rather than null AND object.
            api.getComponents().getSchemas().values().forEach(schema-> {
                if(schema.getProperties()==null) return;
                schema.getProperties().values().forEach(value-> {
                    Schema<?> property=(Schema<?>) value;
                    if(property.get$ref()!=null && ("null".equals(property.getType()) ||
                            property.getTypes()!=null && property.getTypes().contains("null"))) {
                        String reference=property.get$ref();
                        property.set$ref(null); property.setType(null); property.setTypes(null);
                        Schema<Object> nullType=new Schema<>(); nullType.setTypes(java.util.Set.of("null"));
                        property.setOneOf(java.util.List.of(new Schema<>().$ref(reference),nullType));
                    }
                });
            });
            api.getPaths().forEach((path,item)->item.readOperationsMap().forEach((method,operation)-> {
                add(operation,"400","Requisição ou campos inválidos");
                add(operation,"500","Erro interno sem detalhes sensíveis");
                if(operation.getResponses().values().stream().anyMatch(r->r.getContent()!=null))
                    add(operation,"406","Formato de resposta não suportado; aceite application/json");
                boolean auth=path.startsWith("/api/v1/auth/");
                boolean publicRead=path.equals("/api/v1/groups/{groupId}") && method.name().equals("GET") || path.equals("/api/v1/auth/csrf");
                boolean anonymous=publicRead || path.equals("/api/v1/auth/register") || path.equals("/api/v1/auth/login");
                boolean mutation=!method.name().equals("GET");
                if(!anonymous || path.equals("/api/v1/auth/login")) add(operation,"401","Sessão ausente/expirada/revogada ou credenciais inválidas");
                if(!anonymous || mutation) add(operation,"403","Sem permissão, sem participação ou CSRF inválido");
                if(!auth && path.contains("{groupId}")) add(operation,"404","Recurso não encontrado no grupo");
                if(mutation && !auth || path.equals("/api/v1/auth/register") || mutation && path.equals("/api/v1/auth/me"))
                    add(operation,"409","E-mail indisponível, participação duplicada, grupo sorteado, restrição duplicada, sorteio impossível, limite ou conflito");
                if(mutation) {
                    if(operation.getSecurity()==null) operation.setSecurity(new java.util.ArrayList<>());
                    if(operation.getSecurity().isEmpty()) operation.addSecurityItem(new io.swagger.v3.oas.models.security.SecurityRequirement().addList("csrfHeader"));
                    else operation.getSecurity().forEach(requirement->requirement.addList("csrfHeader"));
                }
                if(method.name().equals("POST") || method.name().equals("PUT")) {
                    add(operation,"413","Corpo acima de 32 KiB");
                    if(operation.getRequestBody()!=null) add(operation,"415","Content-Type não suportado; use application/json");
                }
                boolean limited=path.equals("/api/v1/auth/login") || path.equals("/api/v1/auth/register") ||
                        path.endsWith("/result") || mutation && (path.equals("/api/v1/groups") || path.endsWith("/participants"));
                if(limited) {
                    add(operation,"429","Limite de requisições por IP atingido");
                    operation.getResponses().get("429").addHeaderObject("Retry-After",new io.swagger.v3.oas.models.headers.Header()
                            .description("Segundos de espera conservadora; janela configurável, 900 por padrão").schema(new IntegerSchema()));
                }
            }));
        };
    }
    private static void add(io.swagger.v3.oas.models.Operation operation,String status,String description) {
        operation.getResponses().addApiResponse(status,new ApiResponse().description(description)
                .content(new Content().addMediaType("application/json",new MediaType().schema(new Schema<>().$ref("#/components/schemas/ApiError")))));
    }
}
