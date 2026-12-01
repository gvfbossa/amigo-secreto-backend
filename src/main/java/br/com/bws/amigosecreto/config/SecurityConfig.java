package br.com.bws.amigosecreto.config;
import br.com.bws.amigosecreto.application.exception.ApiError;
import br.com.bws.amigosecreto.application.service.AuthService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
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
@EnableMethodSecurity
public class SecurityConfig {
    @Bean SecureRandom secureRandom() { return new SecureRandom(); }
    @Bean Clock clock() { return Clock.systemUTC(); }
    @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(12); }
    @Bean
    SecurityFilterChain security(HttpSecurity http,AuthService auth,ObjectMapper mapper,CorsConfigurationSource cors,
                                 br.com.bws.amigosecreto.application.service.PublicRateLimiter publicLimiter) throws Exception {
        http.csrf(c->c.disable()).cors(c->c.configurationSource(cors))
                .sessionManagement(s->s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(c->c.disable())
                .authorizeHttpRequests(a->a
                        .requestMatchers(HttpMethod.GET,"/actuator/health").permitAll()
                        .requestMatchers("/v3/api-docs/**","/swagger-ui/**","/swagger-ui.html").permitAll()
                        .requestMatchers(HttpMethod.POST,"/api/v1/groups","/api/v1/groups/*/participants","/api/v1/groups/*/admin/sessions").permitAll()
                        .requestMatchers(HttpMethod.GET,"/api/v1/groups/*").permitAll()
                        .requestMatchers("/api/v1/me/result").hasRole("PARTICIPANT")
                        .requestMatchers("/api/v1/groups/*/admin/**").hasRole("ADMIN")
                        .anyRequest().denyAll())
                .headers(h->h.contentSecurityPolicy(c->c.policyDirectives("default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; frame-ancestors 'none'; object-src 'none'; base-uri 'self'")))
                .exceptionHandling(e->e.authenticationEntryPoint((req,res,ex)-> {
                    res.setStatus(401); res.setContentType("application/json");
                    res.setHeader("WWW-Authenticate","Bearer");
                    mapper.writeValue(res.getOutputStream(),ApiError.of(401,"UNAUTHORIZED","Credencial inválida ou expirada."));
                }).accessDeniedHandler((req,res,ex)-> {
                    res.setStatus(403); res.setContentType("application/json");
                    mapper.writeValue(res.getOutputStream(),ApiError.of(403,"FORBIDDEN","Acesso não autorizado."));
                }))
                .addFilterBefore(new BearerTokenFilter(auth),UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(new RequestSizeFilter(mapper),BearerTokenFilter.class)
                .addFilterBefore(new PublicRateLimitFilter(publicLimiter,mapper),RequestSizeFilter.class);
        return http.build();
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
        cors.setAllowedHeaders(List.of("Authorization","Content-Type","Accept"));
        cors.setExposedHeaders(List.of("Location","Retry-After"));
        cors.setAllowCredentials(false); cors.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source=new UrlBasedCorsConfigurationSource(); source.registerCorsConfiguration("/api/**",cors); return source;
    }
}
