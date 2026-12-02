package br.com.bws.amigosecreto.web.controller;
import br.com.bws.amigosecreto.application.dto.ApiDtos.*;
import br.com.bws.amigosecreto.application.service.GroupService;
import br.com.bws.amigosecreto.config.AccessPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;
@RestController
@RequestMapping("/api/v1")
@SecurityRequirement(name="sessionCookie")
public class IndividualController {
    private final GroupService groups;
    public IndividualController(GroupService groups) { this.groups=groups; }
    @GetMapping("/me/groups")
    @Operation(summary="Listar meus grupos",description="Arrays administered e participating; somente vínculos do usuário autenticado, sem histórico local ou listagem pública.")
    public MyGroupsResponse mine(@AuthenticationPrincipal AccessPrincipal principal) { return groups.mine(principal.userId()); }
    @GetMapping("/groups/{groupId}/result")
    @Operation(summary="Consultar meu resultado neste grupo",description="Exige participação própria; organizador sem participação recebe 403. OPEN: recipient null; DRAWN: próprio destinatário sem ID ou e-mail.")
    public IndividualResultResponse result(@AuthenticationPrincipal AccessPrincipal principal,@PathVariable UUID groupId) {
        return groups.individual(principal.userId(),groupId);
    }
}
