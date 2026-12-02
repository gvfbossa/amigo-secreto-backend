package br.com.bws.amigosecreto.web.controller;
import br.com.bws.amigosecreto.application.dto.ApiDtos.*;
import br.com.bws.amigosecreto.application.service.GroupService;
import br.com.bws.amigosecreto.config.AccessPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.util.UUID;
@RestController
@RequestMapping("/api/v1/groups")
public class PublicGroupController {
    private final GroupService groups;
    public PublicGroupController(GroupService groups) { this.groups=groups; }
    @PostMapping @SecurityRequirement(name="sessionCookie")
    @Operation(summary="Criar grupo do usuário autenticado",description="Participação opcional na mesma transação; não gera credenciais. participationPath é caminho da API, não URL de página.")
    public ResponseEntity<CreatedGroupResponse> create(@AuthenticationPrincipal AccessPrincipal principal,@Valid @RequestBody CreateGroupRequest input) {
        var result=groups.create(principal.userId(),input);
        return ResponseEntity.created(URI.create("/api/v1/groups/"+result.group().id())).body(result);
    }
    @GetMapping("/{groupId}")
    @Operation(summary="Consultar convite público",description="Somente evento e contador; sem usuários, e-mails ou resultados. Quem conhece UUID pode ler endereço/local.")
    public GroupResponse get(@PathVariable UUID groupId) { return groups.get(groupId); }
    @PostMapping("/{groupId}/participants") @ResponseStatus(HttpStatus.CREATED) @SecurityRequirement(name="sessionCookie")
    @Operation(summary="Inscrever usuário autenticado",description="Uma participação por conta/grupo; somente OPEN; até 200 participantes.")
    public ParticipantResponse join(@AuthenticationPrincipal AccessPrincipal principal,@PathVariable UUID groupId,@Valid @RequestBody ParticipantRequest input) {
        return groups.join(principal.userId(),groupId,input);
    }
}
