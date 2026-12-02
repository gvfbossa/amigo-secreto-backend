package br.com.bws.amigosecreto;

import br.com.bws.amigosecreto.application.service.PublicRateLimiter;
import br.com.bws.amigosecreto.application.service.PublicRateLimiter.Operation;
import org.junit.jupiter.api.Test;
import java.time.*;
import static org.assertj.core.api.Assertions.*;

class PublicRateLimiterTest {
    private static class MutableClock extends Clock {
        private Instant now=Instant.parse("2026-01-01T00:00:00Z");
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return this; }
        public Instant instant() { return now; }
    }
    @Test void separatesOperationsAndClientsAndExpiresWindows() {
        MutableClock clock=new MutableClock();
        PublicRateLimiter limiter=new PublicRateLimiter(2,240,600,30,900,clock);
        assertThat(limiter.allow(Operation.CREATE,"a")).isTrue();
        assertThat(limiter.allow(Operation.CREATE,"a")).isTrue();
        assertThat(limiter.allow(Operation.CREATE,"a")).isFalse();
        assertThat(limiter.allow(Operation.CREATE,"b")).isTrue();
        // Uma família inteira na mesma conexão pode inscrever 200 pessoas.
        for(int i=0;i<240;i++) assertThat(limiter.allow(Operation.JOIN,"a")).isTrue();
        assertThat(limiter.allow(Operation.JOIN,"a")).isFalse();
        assertThat(limiter.allow(Operation.RESULT,"a")).isTrue();
        clock.now=clock.now.plusSeconds(900);
        assertThat(limiter.allow(Operation.CREATE,"a")).isTrue();
    }
    @Test void boundsMemoryButKeepsExistingClientsUsable() {
        PublicRateLimiter limiter=new PublicRateLimiter(2,240,600,30,900,Clock.systemUTC());
        for(int i=0;i<10000;i++) assertThat(limiter.allow(Operation.CREATE,"ip-"+i)).isTrue();
        assertThat(limiter.allow(Operation.CREATE,"new-ip")).isFalse();
        assertThat(limiter.allow(Operation.CREATE,"ip-0")).isTrue();
    }
    @Test void rejectsNonPositiveSettings() {
        assertThatIllegalArgumentException().isThrownBy(()->new PublicRateLimiter(0,1,1,1,1,Clock.systemUTC()));
    }
}
