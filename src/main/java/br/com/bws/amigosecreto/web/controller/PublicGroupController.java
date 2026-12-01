package br.com.bws.amigosecreto.web.controller;
import br.com.bws.amigosecreto.application.dto.ApiDtos.*;
import br.com.bws.amigosecreto.application.service.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.util.UUID;
@RestController
@RequestMapping("/api/v1/groups")
@Tag(name="Grupos públicos")
public class PublicGroupController {
    private final GroupService groups;
    private final AuthService auth;
    private final LoginRateLimiter limiter;
    public PublicGroupController(GroupService groups,AuthService auth,LoginRateLimiter limiter) {
        this.groups=groups; this.auth=auth; this.limiter=limiter;
    }
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary="Criar grupo",description="Retorna o identificador público e os caminhos para participação e login; a senha não é retornada.")
    public ResponseEntity<CreatedGroupResponse> create(@Valid @RequestBody CreateGroupRequest input) {
        CreatedGroupResponse result=groups.create(input);
        return ResponseEntity.created(URI.create("/api/v1/groups/"+result.group().id())).body(result);
    }
    @GetMapping("/{groupId}")
    @Operation(summary="Consultar evento público",description="Não inclui lista de participantes, credenciais ou resultados.")
    public GroupResponse get(@PathVariable UUID groupId) { return groups.get(groupId); }
    @PostMapping("/{groupId}/participants")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary="Participar do grupo",description="Guarde o token retornado: ele só será mostrado nesta resposta. Limite de 200 participantes por grupo.")
    public ParticipantAccessResponse join(@PathVariable UUID groupId,@Valid @RequestBody ParticipantRequest input) { return groups.join(groupId,input); }
    @PostMapping("/{groupId}/admin/sessions")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary="Autenticar administrador",description="10 tentativas por IP/grupo e 30 por IP a cada 15 minutos. Token válido por 8 horas por padrão.")
    public SessionResponse login(@PathVariable UUID groupId,@Valid @RequestBody LoginRequest input,HttpServletRequest request) {
        limiter.check(groupId,request.getRemoteAddr()); return auth.login(groupId,input);
    }
}
