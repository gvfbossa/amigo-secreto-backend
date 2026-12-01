package br.com.bws.amigosecreto.application.service;

import br.com.bws.amigosecreto.application.exception.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import java.security.SecureRandom;
import java.util.*;

/** Matching bipartido por caminhos aumentantes. O(n³), sem tentativas ilimitadas. */
@Service
public class DrawAlgorithm {
    private final SecureRandom random;
    public DrawAlgorithm(SecureRandom random) { this.random=random; }
    public Map<Long,Long> draw(List<Long> ids, Map<Long,Set<Long>> forbidden) {
        if(ids.size()<3) throw new BusinessException(HttpStatus.CONFLICT,"INSUFFICIENT_PARTICIPANTS","São necessários pelo menos três participantes.");
        List<Long> sources=new ArrayList<>(ids);
        Collections.shuffle(sources,random);
        Map<Long,List<Long>> edges=new HashMap<>();
        for(Long source: sources) {
            List<Long> candidates=new ArrayList<>();
            for(Long target:ids) if(!source.equals(target) && !forbidden.getOrDefault(source,Set.of()).contains(target)) candidates.add(target);
            Collections.shuffle(candidates,random);
            edges.put(source,candidates);
        }
        Map<Long,Long> targetToSource=new HashMap<>();
        for(Long source:sources) {
            if(!augment(source,edges,targetToSource,new HashSet<>()))
                throw new BusinessException(HttpStatus.CONFLICT,"IMPOSSIBLE_DRAW","As restrições impedem uma combinação válida.");
        }
        Map<Long,Long> result=new LinkedHashMap<>();
        targetToSource.forEach((target,source)->result.put(source,target));
        return result;
    }
    private boolean augment(Long source, Map<Long,List<Long>> edges, Map<Long,Long> matching, Set<Long> visited) {
        for(Long target:edges.get(source)) {
            if(!visited.add(target)) continue;
            Long previous=matching.get(target);
            if(previous==null || augment(previous,edges,matching,visited)) {
                matching.put(target,source);
                return true;
            }
        }
        return false;
    }
}
