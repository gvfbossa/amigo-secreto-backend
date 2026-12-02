package br.com.bws.amigosecreto.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import static org.assertj.core.api.Assertions.*;

class DeploymentConfigurationTest {
    private MockEnvironment published() { MockEnvironment env=new MockEnvironment(); env.setActiveProfiles("container"); return env; }
    @Test void publishedCorsRequiresExplicitExactHttpsOrigins() {
        SecurityConfig config=new SecurityConfig();
        for(String invalid:new String[]{"", "*", "https://*.web.app", "http://frontend.example", "https://frontend.example/", "https://user@frontend.example", "https://frontend.example?q=1"})
            assertThatIllegalArgumentException().isThrownBy(()->config.cors(invalid,published()));
        assertThatCode(()->config.cors("https://frontend.example,https://second.example",published())).doesNotThrowAnyException();
        assertThatCode(()->config.cors("http://localhost:4200",new MockEnvironment())).doesNotThrowAnyException();
    }
    @Test void proxiesRequireExplicitLiteralAddressesAndNeverImplicitPrivateRanges() {
        TrustedProxyConfig config=new TrustedProxyConfig();
        for(String invalid:new String[]{"", "*", "172.16.0.0/12", "localhost", "999.1.1.1", "1.2.3"})
            assertThatIllegalArgumentException().isThrownBy(()->config.trustedProxies(invalid,published()));
        assertThatCode(()->config.trustedProxies("172.30.0.1,::1",published())).doesNotThrowAnyException();
        assertThatCode(()->config.trustedProxies("",new MockEnvironment())).doesNotThrowAnyException();
    }
    @Test void publishedRejectsInsecureCookiesAndSessionsOver30Days() {
        assertThatIllegalArgumentException().isThrownBy(()->new SessionCookies(false,java.time.Clock.systemUTC(),published()));
        assertThatCode(()->new SessionCookies(true,java.time.Clock.systemUTC(),published())).doesNotThrowAnyException();
        for(long days:new long[]{0,31}) assertThatIllegalArgumentException().isThrownBy(()->new br.com.bws.amigosecreto.application.service.AuthService(null,null,null,null,java.time.Clock.systemUTC(),days));
    }
}
