package br.com.bws.amigosecreto.domain.repository;
import br.com.bws.amigosecreto.domain.entity.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface UserRepository extends JpaRepository<AppUser,UUID> {
    Optional<AppUser> findByEmail(String email);
    boolean existsByEmail(String email);
}
