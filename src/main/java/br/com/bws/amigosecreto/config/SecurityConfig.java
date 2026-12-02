package br.com.bws.amigosecreto.config;
import br.com.bws.amigosecreto.application.exception.ApiError;
import br.com.bws.amigosecreto.application.service.AuthService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.*;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.*;
@Configuration
public class SecurityConfig {
    @Bean SecureRandom secureRandom() { return new SecureRandom(); }
    @Bean Clock clock() { return Clock.systemUTC(); }
    @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(12); }
    @Bean
    org.springframework.security.web.csrf.CookieCsrfTokenRepository csrfRepository(SessionCookies cookies) {
        var repository=new org.springframework.security.web.csrf.CookieCsrfTokenRepository();
        repository.setCookieName(cookies.csrfName()); repository.setHeaderName("X-CSRF-TOKEN");
        repository.setCookieCustomizer(b->b.httpOnly(true).secure(cookies.secure()).sameSite("Lax").path("/"));
        return repository;
    }
    @Bean
    SecurityFilterChain security(HttpSecurity http,AuthService auth,SessionCookies cookies,ObjectMapper mapper,
            CorsConfigurationSource cors,org.springframework.security.web.csrf.CookieCsrfTokenRepository csrfRepository,
            br.com.bws.amigosecreto.application.service.PublicRateLimiter publicLimiter) throws Exception {
        var csrfHandler=new org.springframework.security.web.csrf.CsrfTokenRequestHandler() {
            private final org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler delegate=new org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler();
            @Override public void handle(jakarta.servlet.http.HttpServletRequest request,jakarta.servlet.http.HttpServletResponse response,java.util.function.Supplier<org.springframework.security.web.csrf.CsrfToken> token) { delegate.handle(request,response,token); }
            @Override public String resolveCsrfTokenValue(jakarta.servlet.http.HttpServletRequest request,
                    org.springframework.security.web.csrf.CsrfToken token) {
                // Não aceitar parâmetros de formulário/query: somente o header explícito da SPA.
                return request.getHeader(token.getHeaderName())==null?null:delegate.resolveCsrfTokenValue(request,token);
            }
        };
        // Restauração por cookie não é login. AuthController controla as transições reais.
        // Em 6.5.11, o setter sessionCreationPolicy ativa detecção implícita e conflita
        // com requireExplicitAuthenticationStrategy(true); o configurer também lê esta política compartilhada.
        http.setSharedObject(SessionCreationPolicy.class,SessionCreationPolicy.STATELESS);
        http.csrf(c->c.csrfTokenRepository(csrfRepository).csrfTokenRequestHandler(csrfHandler))
                .cors(c->c.configurationSource(cors))
                .sessionManagement(s->s.requireExplicitAuthenticationStrategy(true))
                .requestCache(c->c.disable()).logout(c->c.disable())
                .authorizeHttpRequests(a->a
                        .requestMatchers(HttpMethod.GET,"/actuator/health").permitAll()
                        .requestMatchers("/v3/api-docs/**","/swagger-ui/**","/swagger-ui.html").permitAll()
                        .requestMatchers(HttpMethod.GET,"/api/v1/auth/csrf").permitAll()
                        .requestMatchers(HttpMethod.POST,"/api/v1/auth/register","/api/v1/auth/login").permitAll()
                        .requestMatchers(HttpMethod.GET,"/api/v1/groups/*").permitAll()
                        .requestMatchers("/api/v1/**").authenticated()
                        .anyRequest().denyAll())
                .headers(h->h.contentSecurityPolicy(c->c.policyDirectives("default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; frame-ancestors 'none'; object-src 'none'; base-uri 'self'")))
                .exceptionHandling(e->e.authenticationEntryPoint((req,res,ex)->writeError(mapper,res,401,"UNAUTHORIZED","Sessão inválida ou expirada."))
                        .accessDeniedHandler((req,res,ex)->writeError(mapper,res,403,ex instanceof org.springframework.security.web.csrf.CsrfException?"CSRF_INVALID":"FORBIDDEN",ex instanceof org.springframework.security.web.csrf.CsrfException?"Atualize a proteção da sessão antes de tentar novamente.":"Acesso não autorizado.")))
                .addFilterBefore(new SessionAuthenticationFilter(auth,cookies),UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(new RequestSizeFilter(mapper),org.springframework.security.web.csrf.CsrfFilter.class)
                .addFilterBefore(new PublicRateLimitFilter(publicLimiter,mapper),RequestSizeFilter.class);
        return http.build();
    }
    private static void writeError(ObjectMapper mapper,jakarta.servlet.http.HttpServletResponse response,int status,String code,String message) throws java.io.IOException {
        response.setStatus(status); response.setContentType("application/json");
        mapper.writeValue(response.getOutputStream(),ApiError.of(status,code,message));
    }
    @Bean
    CorsConfigurationSource cors(@Value("${app.cors-origins}") String origins,org.springframework.core.env.Environment environment) {
        CorsConfiguration cors=new CorsConfiguration();
        List<String> allowed=Arrays.stream(origins.split(",")).map(String::strip).filter(s->!s.isEmpty()).toList();
        boolean published=environment.matchesProfiles("container");
        if(published && allowed.isEmpty()) throw new IllegalArgumentException("CORS_ORIGINS é obrigatório no profile container");
        for(String origin:allowed) {
            java.net.URI uri=java.net.URI.create(origin);
            if(origin.contains("*") || uri.getHost()==null || uri.getUserInfo()!=null ||
                    uri.getRawQuery()!=null || uri.getRawFragment()!=null ||
                    (uri.getRawPath()!=null && !uri.getRawPath().isEmpty()) ||
                    !("https".equals(uri.getScheme()) || !published && "http".equals(uri.getScheme())))
                throw new IllegalArgumentException("CORS exige origens exatas; no container, somente HTTPS");
        }
        cors.setAllowedOrigins(allowed);
        cors.setAllowedMethods(List.of("GET","POST","PUT","DELETE","OPTIONS"));
        cors.setAllowedHeaders(List.of("Content-Type","Accept","X-CSRF-TOKEN"));
        cors.setExposedHeaders(List.of("Location","Retry-After"));
        cors.setAllowCredentials(true); cors.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source=new UrlBasedCorsConfigurationSource(); source.registerCorsConfiguration("/api/**",cors); return source;
    }
}
