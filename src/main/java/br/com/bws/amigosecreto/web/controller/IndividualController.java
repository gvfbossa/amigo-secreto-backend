package br.com.bws.amigosecreto.web.controller;
import br.com.bws.amigosecreto.application.dto.ApiDtos.IndividualResultResponse;
import br.com.bws.amigosecreto.application.service.GroupService;
import br.com.bws.amigosecreto.config.AccessPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/v1/me")
public class IndividualController {
    private final GroupService groups;
    public IndividualController(GroupService groups) { this.groups=groups; }
    @GetMapping("/result")
    @SecurityRequirement(name="participantBearer")
    @Operation(summary="Consultar exclusivamente o próprio resultado",description="Antes do sorteio: status OPEN e recipient null. Após: DRAWN e destinatário estável. Use o token individual, nunca o administrativo.")
    public IndividualResultResponse result(@AuthenticationPrincipal AccessPrincipal principal) { return groups.individual(principal.participantId()); }
}
