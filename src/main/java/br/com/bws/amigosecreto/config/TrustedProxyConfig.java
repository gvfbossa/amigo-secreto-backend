package br.com.bws.amigosecreto.config;

import org.apache.catalina.valves.RemoteIpValve;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.*;
import java.util.regex.Pattern;

/** Apenas IPs literais exatos. Não herda a confiança padrão do Tomcat em redes privadas. */
@Configuration
public class TrustedProxyConfig {
    @Bean
    WebServerFactoryCustomizer<TomcatServletWebServerFactory> trustedProxies(
            @Value("${app.trusted-proxy-ips:}") String addresses,Environment environment) {
        List<String> ips=Arrays.stream(addresses.split(",")).map(String::strip).filter(s->!s.isEmpty()).toList();
        if(environment.matchesProfiles("container") && ips.isEmpty())
            throw new IllegalArgumentException("TRUSTED_PROXY_IPS é obrigatório no profile container");
        Set<String> literals=new HashSet<>();
        for(String ip:ips) {
            if(!ip.matches("[0-9.]+|[0-9a-fA-F:]+") || (!ip.contains(":") && ip.split("\\.",-1).length!=4))
                throw new IllegalArgumentException("Proxy deve ser um IP literal exato, sem CIDR ou hostname");
            try { literals.add(InetAddress.getByName(ip).getHostAddress()); literals.add(ip); }
            catch(UnknownHostException e) { throw new IllegalArgumentException("IP de proxy inválido"); }
        }
        return factory-> {
            if(literals.isEmpty()) return; // Execução local ignora todos os headers encaminhados.
            RemoteIpValve valve=new RemoteIpValve();
            valve.setInternalProxies(literals.stream().map(Pattern::quote).collect(java.util.stream.Collectors.joining("|")));
            valve.setTrustedProxies(null);
            valve.setRemoteIpHeader("X-Forwarded-For");
            valve.setProtocolHeader("X-Forwarded-Proto");
            valve.setHostHeader(null);
            valve.setPortHeader(null);
            factory.addEngineValves(valve);
        };
    }
}
