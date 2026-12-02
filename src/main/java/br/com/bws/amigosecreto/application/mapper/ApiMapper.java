package br.com.bws.amigosecreto.application.mapper;
import br.com.bws.amigosecreto.application.dto.ApiDtos.*;
import br.com.bws.amigosecreto.domain.entity.*;
public final class ApiMapper {
    private ApiMapper() {}
    public static GroupResponse group(SecretGroup g, long count) {
        return new GroupResponse(g.getId(),g.getName(),g.getOrganizer().getName(),g.getDescription(),g.getEventDate(),
                g.getLocation(),g.getAddress(),g.getMinGiftAmount(),g.getMaxGiftAmount(),g.getStatus(),g.getCreatedAt(),g.getDrawnAt(),count);
    }
    public static ParticipantResponse participant(Participant p) {
        return new ParticipantResponse(p.getId(),p.getUser().getName(),p.getGiftSuggestions(),p.getCreatedAt());
    }
    public static UserResponse user(AppUser user) {
        return new UserResponse(user.getId(),user.getName(),user.getEmail(),user.getCreatedAt());
    }
    public static RestrictionResponse restriction(DrawRestriction r) {
        return new RestrictionResponse(r.getId(),r.getSource().getId(),r.getTarget().getId());
    }
}
