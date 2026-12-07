package org.linkwave.ws.config;

import tools.jackson.databind.ObjectMapper;
import org.linkwave.shared.auth.BearerAuthenticationConverter;
import org.linkwave.shared.auth.JwtAccessParser;
import org.linkwave.ws.security.JwtAuthConfigurer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationConverter;

import java.security.interfaces.RSAPublicKey;

@Configuration
public class SecurityConfiguration {

    @Value("classpath:keys/access_public_key.pem")
    private RSAPublicKey publicKey;

    @Bean
    public SecurityFilterChain filterChain(@NonNull HttpSecurity httpSecurity,
                                           JwtAuthConfigurer jwtAuthConfigurer,
                                           AuthenticationConverter authenticationConverter,
                                           ObjectMapper objectMapper) throws Exception {
        return httpSecurity
                .csrf(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .securityContext(AbstractHttpConfigurer::disable)
                .sessionManagement(AbstractHttpConfigurer::disable)

                .authorizeHttpRequests(matcherRegistry -> matcherRegistry
                        .requestMatchers("/api/v*/ws-chats/internal/**").permitAll()
                        .requestMatchers("/api/v*/ws-chats/**").hasRole("USER")
                        .anyRequest().permitAll())

                .with(jwtAuthConfigurer, configurer -> configurer
                        .setAuthenticationConverter(authenticationConverter)
                        .setObjectMapper(objectMapper))

                .build();
    }

    @Bean
    public AuthenticationManager authenticationManager(@NonNull AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public AuthenticationConverter authenticationConverter() {
        return new BearerAuthenticationConverter(publicKey);
    }

    @Bean
    public JwtAccessParser jwtAccessParser() {
        return new JwtAccessParser(publicKey);
    }

}
