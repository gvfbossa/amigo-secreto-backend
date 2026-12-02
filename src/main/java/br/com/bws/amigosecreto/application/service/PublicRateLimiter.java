package br.com.bws.amigosecreto.application.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.time.*;
import java.util.*;

/** Janelas por operação/IP, compartilhadas entre grupos, com memória limitada. */
@Component
public class PublicRateLimiter {
    public enum Operation { CREATE, JOIN, RESULT, REGISTER }
    private record Window(Instant expiresAt,int count) {}
    private final Map<String,Window> windows=new HashMap<>();
    private final Map<Operation,Integer> limits;
    private final Clock clock;
    private final long windowSeconds;
    public PublicRateLimiter(@Value("${app.public-rate.create-limit:20}") int create,
                             @Value("${app.public-rate.join-limit:240}") int join,
                             @Value("${app.public-rate.result-limit:600}") int result,
                             @Value("${app.public-rate.register-limit:30}") int register,
                             @Value("${app.public-rate.window-seconds:900}") long seconds,Clock clock) {
        if(create<1 || join<1 || result<1 || register<1 || seconds<1) throw new IllegalArgumentException("Limites devem ser positivos");
        this.limits=Map.of(Operation.CREATE,create,Operation.JOIN,join,Operation.RESULT,result,Operation.REGISTER,register);
        this.windowSeconds=seconds; this.clock=clock;
    }
    public synchronized boolean allow(Operation operation,String address) {
        Instant now=clock.instant();
        windows.entrySet().removeIf(e->!e.getValue().expiresAt().isAfter(now));
        String key=operation+":"+address;
        Window current=windows.get(key);
        if(current==null) {
            if(windows.size()>=10000) return false;
            current=new Window(now.plusSeconds(windowSeconds),0);
        }
        if(current.count()>=limits.get(operation)) return false;
        windows.put(key,new Window(current.expiresAt(),current.count()+1));
        return true;
    }
    public long retrySeconds() { return windowSeconds; }
}
