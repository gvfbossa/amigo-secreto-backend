package br.com.bws.amigosecreto.domain.repository;
import br.com.bws.amigosecreto.domain.entity.DrawRestriction;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.util.*;
public interface RestrictionRepository extends JpaRepository<DrawRestriction, Long> {
    List<DrawRestriction> findByGroupIdOrderById(UUID groupId);
    Optional<DrawRestriction> findByIdAndGroupId(Long id, UUID groupId);
    boolean existsByGroupIdAndSourceIdAndTargetId(UUID groupId, Long sourceId, Long targetId);
    @Modifying
    @Query("delete from DrawRestriction r where r.group.id = :groupId and (r.source.id = :id or r.target.id = :id)")
    void deleteForParticipant(@Param("groupId") UUID groupId, @Param("id") Long id);
}
