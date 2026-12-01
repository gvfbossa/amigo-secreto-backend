package br.com.bws.amigosecreto.domain.repository;
import br.com.bws.amigosecreto.domain.entity.DrawResult;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface ResultRepository extends JpaRepository<DrawResult, Long> {
    Optional<DrawResult> findByGroupIdAndSourceId(UUID groupId, Long sourceId);
}
