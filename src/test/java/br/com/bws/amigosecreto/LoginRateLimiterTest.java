package br.com.bws.amigosecreto;
import br.com.bws.amigosecreto.application.exception.BusinessException;
import br.com.bws.amigosecreto.application.service.LoginRateLimiter;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;
class LoginRateLimiterTest {
    private static class MutableClock extends Clock {
        private Instant now=Instant.parse("2026-01-01T00:00:00Z");
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return this; }
        public Instant instant() { return now; }
        void advance(long seconds) { now=now.plusSeconds(seconds); }
    }
    @Test void limitsAttemptsPerAccountIpAndAllowsAgainAfterWindow() {
        MutableClock clock=new MutableClock(); LoginRateLimiter limiter=new LoginRateLimiter(2,900,clock);
        String group="account-hash"; limiter.check(group,"127.0.0.1"); limiter.check(group,"127.0.0.1");
        assertThatThrownBy(()->limiter.check(group,"127.0.0.1")).isInstanceOf(BusinessException.class)
                .extracting(e->((BusinessException)e).status().value()).isEqualTo(429);
        assertThatCode(()->limiter.check(group,"127.0.0.2")).doesNotThrowAnyException();
        clock.advance(900);
        assertThatCode(()->limiter.check(group,"127.0.0.1")).doesNotThrowAnyException();
    }
    @Test void globalIpLimitPreventsBypassUsingMultipleAccountHashes() {
        LoginRateLimiter limiter=new LoginRateLimiter(1,900,new MutableClock());
        for(int i=0;i<3;i++) limiter.check(UUID.randomUUID().toString(),"127.0.0.1");
        assertThatThrownBy(()->limiter.check(UUID.randomUUID().toString(),"127.0.0.1")).isInstanceOf(BusinessException.class);
    }
}
