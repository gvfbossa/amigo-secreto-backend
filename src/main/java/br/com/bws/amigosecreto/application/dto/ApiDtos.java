package br.com.bws.amigosecreto.application.dto;

import br.com.bws.amigosecreto.domain.entity.GroupStatus;
import br.com.bws.amigosecreto.application.validation.AccountPassword;
import br.com.bws.amigosecreto.application.validation.ValidGiftRange;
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
            @Schema(nullable=true) @Size(max=2000) String description,
            @NotNull @FutureOrPresent LocalDate eventDate,
            @Schema(nullable=true) @Size(max=250) String location,
            @Schema(nullable=true, description="Endereço completo em texto livre; opcional e independente do local") @Size(max=1000) String address,
            @Schema(nullable=true, description="Valor mínimo opcional, positivo, até duas casas decimais",maximum="9999999999.99",multipleOf=0.01)
            @DecimalMin(value="0.00",inclusive=false) @Digits(integer=10, fraction=2) BigDecimal minGiftAmount,
            @Schema(nullable=true, description="Valor máximo opcional, positivo e não inferior ao mínimo, até duas casas decimais",maximum="9999999999.99",multipleOf=0.01)
            @DecimalMin(value="0.00",inclusive=false) @Digits(integer=10, fraction=2) BigDecimal maxGiftAmount,
            @Schema(description="Padrão false: somente organiza") boolean participate,
            @Schema(nullable=true,description="Sugestões próprias; somente quando participate=true") @Size(max=2000) String giftSuggestions) implements GiftRange {
        @AssertTrue(message="Sugestões do organizador exigem participate=true.")
        @com.fasterxml.jackson.annotation.JsonIgnore
        public boolean isParticipationConsistent() { return participate || giftSuggestions==null || giftSuggestions.isBlank(); }
    }
    @ValidGiftRange
    public record UpdateGroupRequest(
            @NotBlank @Size(max=100) String name,
            @Schema(nullable=true) @Size(max=2000) String description,
            @NotNull @FutureOrPresent LocalDate eventDate,
            @Schema(nullable=true) @Size(max=250) String location,
            @Schema(nullable=true,description="Endereço completo em texto livre") @Size(max=1000) String address,
            @Schema(nullable=true,description="Valor mínimo opcional e positivo",maximum="9999999999.99",multipleOf=0.01)
            @DecimalMin(value="0.00",inclusive=false) @Digits(integer=10, fraction=2) BigDecimal minGiftAmount,
            @Schema(nullable=true,description="Valor máximo opcional e positivo, não inferior ao mínimo",maximum="9999999999.99",multipleOf=0.01)
            @DecimalMin(value="0.00",inclusive=false) @Digits(integer=10, fraction=2) BigDecimal maxGiftAmount) implements GiftRange {}
    public record RegisterRequest(
            @NotBlank @Size(max=100) String name,
            @NotBlank @Email @Size(max=254) String email,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED,format="password",accessMode=Schema.AccessMode.WRITE_ONLY) @AccountPassword String password,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED,format="password",accessMode=Schema.AccessMode.WRITE_ONLY) @NotNull String passwordConfirmation) {
        public RegisterRequest { email=normalizeEmail(email); }
        @AssertTrue(message="A confirmação de senha deve ser igual à senha.")
        @com.fasterxml.jackson.annotation.JsonIgnore
        public boolean isPasswordConfirmed() { return password!=null && password.equals(passwordConfirmation); }
        @Override public String toString() { return "RegisterRequest[REDACTED]"; }
    }
    public record LoginRequest(@NotBlank @Email @Size(max=254) String email,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED,format="password",accessMode=Schema.AccessMode.WRITE_ONLY)
            @AccountPassword(strong=false,message="Informe uma senha válida de até 72 bytes UTF-8.") String password) {
        public LoginRequest { email=normalizeEmail(email); }
        @Override public String toString() { return "LoginRequest[REDACTED]"; }
    }
    public static String normalizeEmail(String value) { return value==null?null:value.strip().toLowerCase(java.util.Locale.ROOT); }
    public record UpdateProfileRequest(@NotBlank @Size(max=100) String name,
            @NotBlank @Email @Size(max=254) String email) {
        public UpdateProfileRequest { email=normalizeEmail(email); }
    }
    public record ParticipantRequest(@Schema(nullable=true) @Size(max=2000) String giftSuggestions) {}
    public record UserResponse(@Schema(requiredMode=Schema.RequiredMode.REQUIRED) UUID id,@Schema(requiredMode=Schema.RequiredMode.REQUIRED) String name,@Schema(requiredMode=Schema.RequiredMode.REQUIRED) String email,@Schema(requiredMode=Schema.RequiredMode.REQUIRED) Instant createdAt) {}
    public record AuthResponse(@Schema(requiredMode=Schema.RequiredMode.REQUIRED) UserResponse user,@Schema(requiredMode=Schema.RequiredMode.REQUIRED) Instant expiresAt) {}
    public record CsrfResponse(@Schema(requiredMode=Schema.RequiredMode.REQUIRED) String headerName,@Schema(requiredMode=Schema.RequiredMode.REQUIRED) String token) {
        @Override public String toString() { return "CsrfResponse[REDACTED]"; }
    }
    public record MyGroupsResponse(@Schema(requiredMode=Schema.RequiredMode.REQUIRED) java.util.List<GroupResponse> administered,@Schema(requiredMode=Schema.RequiredMode.REQUIRED) java.util.List<GroupResponse> participating) {}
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
    public record CreatedGroupResponse(@Schema(requiredMode=Schema.RequiredMode.REQUIRED) GroupResponse group,@Schema(requiredMode=Schema.RequiredMode.REQUIRED) String participationPath,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED,nullable=true) ParticipantResponse organizerParticipant) {}
    public record ParticipantResponse(
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) Long id,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED, nullable=true) String giftSuggestions,
            @Schema(requiredMode=Schema.RequiredMode.REQUIRED) Instant createdAt) {}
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
