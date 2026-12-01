package br.com.bws.amigosecreto;
import br.com.bws.amigosecreto.application.exception.BusinessException;
import br.com.bws.amigosecreto.application.service.DrawAlgorithm;
import org.junit.jupiter.api.Test;
import java.security.SecureRandom;
import java.util.*;
import java.util.stream.LongStream;
import static org.assertj.core.api.Assertions.*;
class DrawAlgorithmTest {
    private final DrawAlgorithm algorithm;
    DrawAlgorithmTest() { this.algorithm=new DrawAlgorithm(new SecureRandom()); }
    @Test void allRestrictionGraphsWithThreeParticipantsMatchExhaustiveOracle() {
        List<Long> ids=List.of(1L,2L,3L);
        List<List<Long>> permutations=List.of(List.of(2L,3L,1L),List.of(3L,1L,2L));
        List<long[]> edges=new ArrayList<>();
        for(long a:ids) for(long b:ids) if(a!=b) edges.add(new long[]{a,b});
        for(int mask=0;mask<64;mask++) {
            Map<Long,Set<Long>> blocked=new HashMap<>();
            for(int i=0;i<6;i++) if((mask&(1<<i))!=0) blocked.computeIfAbsent(edges.get(i)[0],k->new HashSet<>()).add(edges.get(i)[1]);
            boolean possible=permutations.stream().anyMatch(p-> {
                for(int i=0;i<3;i++) if(blocked.getOrDefault(ids.get(i),Set.of()).contains(p.get(i))) return false;
                return true;
            });
            if(possible) verify(ids,blocked,algorithm.draw(ids,blocked));
            else assertThatThrownBy(()->algorithm.draw(ids,blocked)).isInstanceOf(BusinessException.class)
                    .extracting(e->((BusinessException)e).code()).isEqualTo("IMPOSSIBLE_DRAW");
        }
    }
    @Test void hallViolationIsDetectedEvenWhenEverySourceHasCandidate() {
        Map<Long,Set<Long>> blocked=Map.of(1L,Set.of(3L,4L),2L,Set.of(1L,4L),3L,Set.of(1L,4L));
        // No source can choose target 4; every source still has another candidate.
        assertThatThrownBy(()->algorithm.draw(List.of(1L,2L,3L,4L),blocked)).isInstanceOf(BusinessException.class);
    }
    @Test void maximumGroupSizeWorksAndDifferentValidCombinationsAreProduced() {
        List<Long> ids=LongStream.rangeClosed(1,200).boxed().toList();
        for(int i=0;i<5;i++) verify(ids,Map.of(),algorithm.draw(ids,Map.of()));
        Set<Map<Long,Long>> combinations=new HashSet<>();
        for(int i=0;i<40;i++) combinations.add(algorithm.draw(List.of(1L,2L,3L,4L),Map.of()));
        assertThat(combinations.size()).isGreaterThan(1);
    }
    private void verify(List<Long> ids,Map<Long,Set<Long>> blocked,Map<Long,Long> matching) {
        assertThat(matching.keySet()).containsExactlyInAnyOrderElementsOf(ids);
        assertThat(new HashSet<>(matching.values())).containsExactlyInAnyOrderElementsOf(ids);
        matching.forEach((source,target)-> { assertThat(target).isNotEqualTo(source); assertThat(blocked.getOrDefault(source,Set.of())).doesNotContain(target); });
    }
}
