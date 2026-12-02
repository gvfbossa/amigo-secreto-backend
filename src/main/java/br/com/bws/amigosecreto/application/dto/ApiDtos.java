package br.com.bws.amigosecreto.application.dto;

import br.com.bws.amigosecreto.domain.entity.GroupStatus;
import br.com.bws.amigosecreto.application.validation.AdminPassword;
import br.com.bws.amigosecreto.application.validation.ValidGiftRange;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.UUID;

public final class ApiDtos {
    private ApiDtos() {}
    public interface GiftRange {
        BigDecimal minGiftAmount();
        BigDecimal maxGiftAmount();
    }
    @ValidGiftRange
    public record CreateGroupRequest(
            @NotBlank @Size(max=100) String name,
            @NotBlank @Size(max=100) String organizerName,
            @Schema(nullable=true) @Size(max=2000) String description,
            @NotNull @FutureOrPresent LocalDate eventDate,
            @Schema(nullable=true) @Size(max=250) String location,
            @Schema(nullable=true, description="Endereço completo em texto livre; opcional e independente do local") @Size(max=1000) String address,
            @Schema(nullable=true, description="Valor mínimo opcional, positivo, até duas casas decimais")
            @DecimalMin(value="0.00",inclusive=false) @Digits(integer=10, fraction=2) BigDecimal minGiftAmount,
            @Schema(nullable=true, description="Valor máximo opcional, positivo e não inferior ao mínimo, até duas casas decimais")
            @DecimalMin(value="0.00",inclusive=false) @Digits(integer=10, fraction=2) BigDecimal maxGiftAmount,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED,format="password",minLength=8,description="Mínimo de 8 caracteres, maiúscula, minúscula, número e pontuação/símbolo; máximo de 72 bytes UTF-8")
            @AdminPassword String adminPassword,
            @Schema(nullable=true,description="Omitido ou null: organizador não participa. Objeto válido: inscreve na mesma transação e retorna a chave individual somente nesta resposta")
            @Valid ParticipantRequest organizerParticipant) implements GiftRange {}
    @ValidGiftRange
    public record UpdateGroupRequest(
            @NotBlank @Size(max=100) String name,
            @NotBlank @Size(max=100) String organizerName,
            @Schema(nullable=true) @Size(max=2000) String description,
            @NotNull @FutureOrPresent LocalDate eventDate,
            @Schema(nullable=true) @Size(max=250) String location,
            @Schema(nullable=true,description="Endereço completo em texto livre") @Size(max=1000) String address,
            @Schema(nullable=true,description="Valor mínimo opcional e positivo")
            @DecimalMin(value="0.00",inclusive=false) @Digits(integer=10, fraction=2) BigDecimal minGiftAmount,
            @Schema(nullable=true,description="Valor máximo opcional e positivo, não inferior ao mínimo")
            @DecimalMin(value="0.00",inclusive=false) @Digits(integer=10, fraction=2) BigDecimal maxGiftAmount) implements GiftRange {}
    public record LoginRequest(
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED,format="password",minLength=1,description="Senha cadastrada, sem exigir a nova complexidade; até 72 bytes UTF-8, sem normalizar ou aparar")
            @AdminPassword(strong=false,message="Informe a senha cadastrada, com no máximo 72 bytes em UTF-8.") String password) {}
    public record ParticipantRequest(@NotBlank @Size(max=100) String name,
                 @Schema(nullable=true) @Size(max=2000) String giftSuggestions) {}
    public record RestrictionRequest(@NotNull @Positive Long sourceId, @NotNull @Positive Long targetId) {}
    public record GroupResponse(
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) String organizerName,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED, nullable=true) String description,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) LocalDate eventDate,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED, nullable=true) String location,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED,nullable=true) String address,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED,nullable=true) BigDecimal minGiftAmount,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED,nullable=true) BigDecimal maxGiftAmount,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) GroupStatus status,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) Instant createdAt,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED, nullable=true) Instant drawnAt,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) long participantCount) {}
    public record CreatedGroupResponse(
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) GroupResponse group,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) String participationPath,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) String adminLoginPath,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED,nullable=true,description="Acesso individual do organizador, apenas quando solicitado; não é uma sessão administrativa")
            ParticipantAccessResponse organizerParticipant) {}
    public record ParticipantResponse(
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) Long id,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED, nullable=true) String giftSuggestions,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) Instant createdAt) {}
    public record ParticipantAccessResponse(
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) ParticipantResponse participant,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) String token) {}
    public record TokenResponse(
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) String token) {}
    public record SessionResponse(
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) String accessToken,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) String tokenType,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) Instant expiresAt) {}
    public record RestrictionResponse(
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) Long id,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) Long sourceId,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) Long targetId) {}
    public record RecipientResponse(
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED, nullable=true) String giftSuggestions) {}
    public record IndividualResultResponse(
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) GroupStatus status,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) GroupResponse event,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED, nullable=true) RecipientResponse recipient) {}
}
