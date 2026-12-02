package br.com.bws.amigosecreto.application.service;
import br.com.bws.amigosecreto.application.exception.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import java.time.*;
import java.util.*;
@Component
public class LoginRateLimiter {
    private record Window(Instant expiresAt, int count) {}
    private final Map<String,Window> windows=new HashMap<>();
    private final int limit;
    private final Clock clock;
    private final long windowSeconds;
    public LoginRateLimiter(@Value("${app.login-max-attempts:10}") int limit,
                            @Value("${app.login-window-seconds:900}") long windowSeconds,Clock clock) {
        if(limit<1 || windowSeconds<1) throw new IllegalArgumentException("Limites devem ser positivos");
        this.limit=limit; this.windowSeconds=windowSeconds; this.clock=clock;
    }
    public synchronized void check(String normalizedEmailHash,String address) {
        Instant now=clock.instant();
        windows.entrySet().removeIf(e->!e.getValue().expiresAt().isAfter(now));
        if(windows.size()>=10000) throw limited();
        consume("ip:"+address,limit*3,now);
        consume("account:"+normalizedEmailHash+":"+address,limit,now);
    }
    private void consume(String key,int max,Instant now) {
        Window current=windows.getOrDefault(key,new Window(now.plusSeconds(windowSeconds),0));
        if(current.count()>=max) throw limited();
        windows.put(key,new Window(current.expiresAt(),current.count()+1));
    }
    private BusinessException limited() { return new BusinessException(HttpStatus.TOO_MANY_REQUESTS,"RATE_LIMITED","Muitas tentativas. Aguarde a janela de autenticação."); }
}
