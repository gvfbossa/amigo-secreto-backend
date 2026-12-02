package br.com.bws.amigosecreto.domain.repository;
import br.com.bws.amigosecreto.domain.entity.UserSession;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant;
import java.util.*;
public interface SessionRepository extends JpaRepository<UserSession, Long> {
    Optional<UserSession> findByTokenHashAndExpiresAtAfter(String tokenHash, Instant now);
    void deleteByTokenHash(String tokenHash);
    void deleteByExpiresAtBefore(Instant now);
}
