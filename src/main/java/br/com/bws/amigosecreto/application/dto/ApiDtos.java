package br.com.bws.amigosecreto.application.dto;

import br.com.bws.amigosecreto.domain.entity.GroupStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.UUID;

public final class ApiDtos {
    private ApiDtos() {}
    public record CreateGroupRequest(
            @NotBlank @Size(max=100) String name,
            @NotBlank @Size(max=100) String organizerName,
            @Schema(nullable=true) @Size(max=2000) String description,
            @NotNull @FutureOrPresent LocalDate eventDate,
            @Schema(nullable=true) @Size(max=250) String location,
            @NotNull @DecimalMin("0.00") @Digits(integer=10, fraction=2) BigDecimal giftAmount,
            @Schema(format="password", description="10 a 72 caracteres ASCII imprimíveis")
            @NotNull @Pattern(regexp="[\\x20-\\x7E]{10,72}") String adminPassword) {}
    public record UpdateGroupRequest(
            @NotBlank @Size(max=100) String name,
            @NotBlank @Size(max=100) String organizerName,
            @Schema(nullable=true) @Size(max=2000) String description,
            @NotNull @FutureOrPresent LocalDate eventDate,
            @Schema(nullable=true) @Size(max=250) String location,
            @NotNull @DecimalMin("0.00") @Digits(integer=10, fraction=2) BigDecimal giftAmount) {}
    public record LoginRequest(
            @Schema(format="password") @NotNull @Pattern(regexp="[\\x20-\\x7E]{10,72}") String password) {}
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
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) BigDecimal giftAmount,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) GroupStatus status,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) Instant createdAt,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED, nullable=true) Instant drawnAt,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) long participantCount) {}
    public record CreatedGroupResponse(
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) GroupResponse group,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) String participationPath,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) String adminLoginPath) {}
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
