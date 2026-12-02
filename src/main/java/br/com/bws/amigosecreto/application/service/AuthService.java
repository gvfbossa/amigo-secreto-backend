package br.com.bws.amigosecreto.application.service;

import br.com.bws.amigosecreto.application.dto.ApiDtos.*;
import br.com.bws.amigosecreto.application.exception.BusinessException;
import br.com.bws.amigosecreto.application.mapper.ApiMapper;
import br.com.bws.amigosecreto.config.AccessPrincipal;
import br.com.bws.amigosecreto.domain.entity.*;
import br.com.bws.amigosecreto.domain.repository.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;

@Service
@Transactional(readOnly=true)
public class AuthService {
    public record IssuedSession(AuthResponse response,String secret) {
        @Override public String toString() { return "IssuedSession[REDACTED]"; }
    }
    private final UserRepository users;
    private final SessionRepository sessions;
    private final PasswordEncoder encoder;
    private final TokenService tokens;
    private final Clock clock;
    private final long sessionDays;
    private final String dummyHash;
    public AuthService(UserRepository users,SessionRepository sessions,PasswordEncoder encoder,TokenService tokens,
                       Clock clock,@Value("${app.session-days:30}") long sessionDays) {
        if(sessionDays<1 || sessionDays>30) throw new IllegalArgumentException("Sessão deve durar de 1 a 30 dias");
        this.users=users; this.sessions=sessions; this.encoder=encoder; this.tokens=tokens;
        this.clock=clock; this.sessionDays=sessionDays; this.dummyHash=encoder.encode(tokens.generate());
    }
    @Transactional
    public IssuedSession register(RegisterRequest input,String previousSecret) {
        if(users.existsByEmail(input.email())) throw duplicateEmail();
        AppUser user=new AppUser(); user.setId(tokens.publicId()); user.setName(input.name().strip());
        user.setEmail(input.email()); user.setPasswordHash(encoder.encode(input.password())); user.setCreatedAt(clock.instant());
        // A constraint, e não o exists, arbitra cadastros concorrentes. Flush antes de emitir cookie/sessão.
        try { users.saveAndFlush(user); }
        catch(DataIntegrityViolationException e) { throw duplicateEmail(); }
        return issue(user,previousSecret);
    }
    @Transactional
    public IssuedSession login(LoginRequest input,String previousSecret) {
        AppUser user=users.findByEmail(input.email()).orElse(null);
        boolean matches=encoder.matches(input.password(),user==null?dummyHash:user.getPasswordHash());
        if(user==null || !matches) throw new BusinessException(HttpStatus.UNAUTHORIZED,"INVALID_CREDENTIALS","E-mail ou senha inválidos.");
        return issue(user,previousSecret);
    }
    private IssuedSession issue(AppUser user,String previousSecret) {
        String previousHash=hashIfValid(previousSecret);
        if(previousHash!=null) sessions.deleteByTokenHash(previousHash);
        Instant now=clock.instant(); sessions.deleteByExpiresAtBefore(now);
        String secret=tokens.generate(); UserSession session=new UserSession();
        session.setUser(user); session.setTokenHash(tokens.hash(secret)); session.setCreatedAt(now);
        session.setExpiresAt(now.plus(Duration.ofDays(sessionDays))); sessions.save(session);
        return new IssuedSession(new AuthResponse(ApiMapper.user(user),session.getExpiresAt()),secret);
    }
    public Optional<AccessPrincipal> authenticate(String secret) {
        String hash=hashIfValid(secret);
        return hash==null?Optional.empty():sessions.findByTokenHashAndExpiresAtAfter(hash,clock.instant())
                .map(s->new AccessPrincipal(s.getUser().getId(),hash));
    }
    public AuthResponse me(AccessPrincipal principal) {
        var session=currentSession(principal);
        return new AuthResponse(ApiMapper.user(session.getUser()),session.getExpiresAt());
    }
    @Transactional
    public AuthResponse updateMe(AccessPrincipal principal,UpdateProfileRequest input) {
        var session=currentSession(principal);
        AppUser user=session.getUser();
        if(!user.getEmail().equals(input.email()) && users.existsByEmail(input.email())) throw duplicateEmail();
        user.setName(input.name().strip()); user.setEmail(input.email());
        // A constraint existente arbitra disputas entre contas pelo mesmo e-mail.
        try { users.saveAndFlush(user); }
        catch(DataIntegrityViolationException e) { throw duplicateEmail(); }
        return new AuthResponse(ApiMapper.user(user),session.getExpiresAt());
    }
    private UserSession currentSession(AccessPrincipal principal) {
        return sessions.findByTokenHashAndExpiresAtAfter(principal.sessionHash(),clock.instant()).orElseThrow(AuthService::unauthorized);
    }
    @Transactional public void logout(AccessPrincipal principal) { sessions.deleteByTokenHash(principal.sessionHash()); }
    private String hashIfValid(String value) { return value!=null && value.matches("[A-Za-z0-9_-]{43}")?tokens.hash(value):null; }
    private static BusinessException duplicateEmail() { return new BusinessException(HttpStatus.CONFLICT,"EMAIL_UNAVAILABLE","Não foi possível cadastrar este e-mail."); }
    private static BusinessException unauthorized() { return new BusinessException(HttpStatus.UNAUTHORIZED,"UNAUTHORIZED","Sessão inválida ou expirada."); }
}
