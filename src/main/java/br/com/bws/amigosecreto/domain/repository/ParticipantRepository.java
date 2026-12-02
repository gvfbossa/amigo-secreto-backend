package br.com.bws.amigosecreto.domain.repository;
import br.com.bws.amigosecreto.domain.entity.Participant;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface ParticipantRepository extends JpaRepository<Participant, Long> {
    List<Participant> findByGroupIdOrderById(UUID groupId);
    Optional<Participant> findByIdAndGroupId(Long id, UUID groupId);
    Optional<Participant> findByGroupIdAndUserId(UUID groupId,UUID userId);
    boolean existsByGroupIdAndUserId(UUID groupId,UUID userId);
    long countByGroupId(UUID groupId);
}
