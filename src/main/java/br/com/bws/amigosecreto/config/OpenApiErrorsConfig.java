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
                boolean login=path.endsWith("/admin/sessions");
                boolean admin=path.contains("/admin") && !login;
                boolean individual=path.equals("/api/v1/me/result");
                if(admin || individual || login) add(operation,"401","Credencial ausente, inválida ou expirada");
                if(admin) add(operation,"403","Sessão não pertence ao grupo");
                if(!path.equals("/api/v1/groups") && !login && !individual) add(operation,"404","Recurso não encontrado no grupo");
                if(path.endsWith("/participants") && method.name().equals("POST") || path.endsWith("/draw") ||
                        path.contains("/restrictions") && !method.name().equals("GET") ||
                        path.endsWith("/token") || path.endsWith("/participants/{participantId}") || method.name().equals("PUT"))
                    add(operation,"409","Grupo sorteado, restrição duplicada, sorteio impossível, participantes insuficientes, limite ou conflito concorrente");
                if(method.name().equals("POST") || method.name().equals("PUT")) {
                    add(operation,"413","Corpo acima de 32 KiB");
                    if(operation.getRequestBody()!=null) add(operation,"415","Content-Type não suportado; use application/json");
                }
                boolean publicWrite=method.name().equals("POST") && (path.equals("/api/v1/groups") || path.equals("/api/v1/groups/{groupId}/participants"));
                if(login || individual || publicWrite) {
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
