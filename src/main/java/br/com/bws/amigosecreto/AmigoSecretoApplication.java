package br.com.bws.amigosecreto;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(exclude = org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration.class)
public class AmigoSecretoApplication {
    public static void main(String[] args) {
        SpringApplication.run(AmigoSecretoApplication.class, args);
    }
}
