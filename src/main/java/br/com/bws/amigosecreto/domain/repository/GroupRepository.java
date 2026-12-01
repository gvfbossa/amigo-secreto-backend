package br.com.bws.amigosecreto.domain.repository;
import br.com.bws.amigosecreto.domain.entity.SecretGroup;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.util.*;
public interface GroupRepository extends JpaRepository<SecretGroup, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from SecretGroup g where g.id = :id")
    Optional<SecretGroup> findLockedById(@Param("id") UUID id);
}
