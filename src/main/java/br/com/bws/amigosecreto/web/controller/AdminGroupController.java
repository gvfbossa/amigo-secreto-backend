package br.com.bws.amigosecreto.web.controller;
import br.com.bws.amigosecreto.application.dto.ApiDtos.*;
import br.com.bws.amigosecreto.application.service.*;
import br.com.bws.amigosecreto.config.AccessPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.*;
@RestController
@RequestMapping("/api/v1/groups/{groupId}/admin")
@SecurityRequirement(name="sessionCookie")
@Tag(name="Administração")
public class AdminGroupController {
    private final GroupService groups;
    public AdminGroupController(GroupService groups) { this.groups=groups; }
    @GetMapping
    @Operation(summary="Consultar grupo e status")
    public GroupResponse get(@AuthenticationPrincipal AccessPrincipal principal,@PathVariable UUID groupId) { return groups.admin(principal.userId(),groupId); }
    @PutMapping
    @Operation(summary="Atualizar informações do evento",description="Substitui todos os campos editáveis; permitido também após o sorteio. Não altera propriedade ou resultados.")
    public GroupResponse update(@AuthenticationPrincipal AccessPrincipal principal,@PathVariable UUID groupId,@Valid @RequestBody UpdateGroupRequest input) { return groups.update(principal.userId(),groupId,input); }
    @GetMapping("/participants")
    @Operation(summary="Listar participantes",description="Não contém tokens ou resultados.")
    public List<ParticipantResponse> participants(@AuthenticationPrincipal AccessPrincipal principal,@PathVariable UUID groupId) { return groups.listParticipants(principal.userId(),groupId); }
    @DeleteMapping("/participants/{participantId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary="Remover participante",description="Remove também as restrições que o envolvem. Somente antes do sorteio.")
    public void remove(@AuthenticationPrincipal AccessPrincipal principal,@PathVariable UUID groupId,@PathVariable Long participantId) { groups.removeParticipant(principal.userId(),groupId,participantId); }
    @GetMapping("/restrictions")
    @Operation(summary="Listar restrições direcionais")
    public List<RestrictionResponse> restrictions(@AuthenticationPrincipal AccessPrincipal principal,@PathVariable UUID groupId) { return groups.listRestrictions(principal.userId(),groupId); }
    @PostMapping("/restrictions")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary="Cadastrar restrição direcional",description="sourceId não poderá sortear targetId. Somente antes do sorteio.")
    public RestrictionResponse restrict(@AuthenticationPrincipal AccessPrincipal principal,@PathVariable UUID groupId,@Valid @RequestBody RestrictionRequest input) { return groups.addRestriction(principal.userId(),groupId,input); }
    @DeleteMapping("/restrictions/{restrictionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary="Remover restrição direcional",description="Somente antes do sorteio.")
    public void removeRestriction(@AuthenticationPrincipal AccessPrincipal principal,@PathVariable UUID groupId,@PathVariable Long restrictionId) { groups.removeRestriction(principal.userId(),groupId,restrictionId); }
    @PostMapping("/draw")
    @Operation(summary="Realizar sorteio",description="Operação atômica; exige ao menos 3 participantes e combinação válida. Não retorna resultados individuais.")
    public GroupResponse draw(@AuthenticationPrincipal AccessPrincipal principal,@PathVariable UUID groupId) { return groups.draw(principal.userId(),groupId); }
}
