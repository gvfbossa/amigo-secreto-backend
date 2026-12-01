package br.com.bws.amigosecreto.web.controller;
import br.com.bws.amigosecreto.application.dto.ApiDtos.*;
import br.com.bws.amigosecreto.application.service.*;
import br.com.bws.amigosecreto.config.AccessPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.*;
@RestController
@RequestMapping("/api/v1/groups/{groupId}/admin")
@PreAuthorize("hasRole('ADMIN') and #groupId == authentication.principal.groupId")
@SecurityRequirement(name="adminBearer")
@Tag(name="Administração")
public class AdminGroupController {
    private final GroupService groups;
    private final AuthService auth;
    public AdminGroupController(GroupService groups,AuthService auth) { this.groups=groups; this.auth=auth; }
    @GetMapping
    @Operation(summary="Consultar grupo e status")
    public GroupResponse get(@PathVariable UUID groupId) { return groups.get(groupId); }
    @PutMapping
    @Operation(summary="Atualizar informações do evento",description="Substitui todos os campos editáveis; permitido também após o sorteio. Não altera senha ou resultados.")
    public GroupResponse update(@PathVariable UUID groupId,@Valid @RequestBody UpdateGroupRequest input) { return groups.update(groupId,input); }
    @DeleteMapping("/sessions/current")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary="Encerrar sessão atual")
    public void logout(@PathVariable UUID groupId,@AuthenticationPrincipal AccessPrincipal principal) { auth.logout(principal.tokenHash()); }
    @GetMapping("/participants")
    @Operation(summary="Listar participantes",description="Não contém tokens ou resultados.")
    public List<ParticipantResponse> participants(@PathVariable UUID groupId) { return groups.listParticipants(groupId); }
    @PostMapping("/participants")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary="Adicionar participante",description="O token retornado deve ser entregue privadamente ao participante. Somente antes do sorteio.")
    public ParticipantAccessResponse add(@PathVariable UUID groupId,@Valid @RequestBody ParticipantRequest input) { return groups.join(groupId,input); }
    @DeleteMapping("/participants/{participantId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary="Remover participante",description="Remove também as restrições que o envolvem. Somente antes do sorteio.")
    public void remove(@PathVariable UUID groupId,@PathVariable Long participantId) { groups.removeParticipant(groupId,participantId); }
    @PostMapping("/participants/{participantId}/token")
    @Operation(summary="Reemitir token individual",description="Invalida o token anterior. Somente antes do sorteio.")
    public TokenResponse rotate(@PathVariable UUID groupId,@PathVariable Long participantId) { return groups.rotateToken(groupId,participantId); }
    @GetMapping("/restrictions")
    @Operation(summary="Listar restrições direcionais")
    public List<RestrictionResponse> restrictions(@PathVariable UUID groupId) { return groups.listRestrictions(groupId); }
    @PostMapping("/restrictions")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary="Cadastrar restrição direcional",description="sourceId não poderá sortear targetId. Somente antes do sorteio.")
    public RestrictionResponse restrict(@PathVariable UUID groupId,@Valid @RequestBody RestrictionRequest input) { return groups.addRestriction(groupId,input); }
    @DeleteMapping("/restrictions/{restrictionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary="Remover restrição direcional",description="Somente antes do sorteio.")
    public void removeRestriction(@PathVariable UUID groupId,@PathVariable Long restrictionId) { groups.removeRestriction(groupId,restrictionId); }
    @PostMapping("/draw")
    @Operation(summary="Realizar sorteio",description="Operação atômica; exige ao menos 3 participantes e combinação válida. Não retorna resultados individuais.")
    public GroupResponse draw(@PathVariable UUID groupId) { return groups.draw(groupId); }
}
