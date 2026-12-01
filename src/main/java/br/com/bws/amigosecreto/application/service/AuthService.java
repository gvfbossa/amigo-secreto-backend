package br.com.bws.amigosecreto.application.service;
import br.com.bws.amigosecreto.application.dto.ApiDtos.*;
import br.com.bws.amigosecreto.application.exception.BusinessException;
import br.com.bws.amigosecreto.config.AccessPrincipal;
import br.com.bws.amigosecreto.domain.entity.*;
import br.com.bws.amigosecreto.domain.repository.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;
@Service
@Transactional(readOnly=true)
public class AuthService {
    private final GroupRepository groups;
    private final SessionRepository sessions;
    private final ParticipantRepository participants;
    private final PasswordEncoder encoder;
    private final TokenService tokens;
    private final long sessionHours;
    private final String dummyHash;
    public AuthService(GroupRepository groups,SessionRepository sessions,ParticipantRepository participants,
                       PasswordEncoder encoder,TokenService tokens,@Value("${app.admin-session-hours:8}") long sessionHours) {
        this.groups=groups; this.sessions=sessions; this.participants=participants; this.encoder=encoder; this.tokens=tokens;
        if(sessionHours<1 || sessionHours>168) throw new IllegalArgumentException("Sessão deve durar entre 1 e 168 horas");
        this.sessionHours=sessionHours; this.dummyHash=encoder.encode(tokens.generate());
    }
    @Transactional
    public SessionResponse login(UUID groupId,LoginRequest input) {
        SecretGroup group=groups.findById(groupId).orElse(null);
        boolean matches=encoder.matches(input.password(),group==null?dummyHash:group.getPasswordHash());
        if(group==null || !matches) throw unauthorized();
        sessions.deleteByExpiresAtBefore(Instant.now());
        String token=tokens.generate(); Instant expiry=Instant.now().plus(Duration.ofHours(sessionHours));
        AdminSession session=new AdminSession(); session.setGroup(group); session.setTokenHash(tokens.hash(token)); session.setExpiresAt(expiry);
        sessions.save(session); return new SessionResponse(token,"Bearer",expiry);
    }
    public Optional<AccessPrincipal> authenticate(String token,boolean participant) {
        if(token==null || !token.matches("[A-Za-z0-9_-]{43}")) return Optional.empty();
        String hash=tokens.hash(token);
        if(participant) return participants.findByTokenHash(hash).map(p->new AccessPrincipal(p.getGroup().getId(),p.getId(),hash));
        return sessions.findByTokenHashAndExpiresAtAfter(hash,Instant.now()).map(s->new AccessPrincipal(s.getGroup().getId(),null,hash));
    }
    @Transactional
    public void logout(String tokenHash) { sessions.deleteByTokenHash(tokenHash); }
    private BusinessException unauthorized() { return new BusinessException(HttpStatus.UNAUTHORIZED,"UNAUTHORIZED","Credencial inválida ou expirada."); }
}
