package org.linkwave.apigateway;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsWebFilter;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

@Configuration
public class CorsConfig {

    /**
     * Comma-separated browser origins, supplied by backend/.env (ORIGINS).
     */
    @Value("${ORIGINS:http://localhost,http://localhost:3000,http://localhost:8080}")
    private String allowedOrigins;

    @Bean
    public CorsWebFilter corsWebFilter() {
        final List<String> origins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .distinct()
                .toList();

        if (origins.isEmpty()) {
            throw new IllegalStateException(
                    "ORIGINS must contain at least one allowed browser origin.");
        }

        // Normal application endpoints: only explicitly configured web origins.
        final CorsConfiguration defaultConfig = new CorsConfiguration();
        defaultConfig.setAllowedOrigins(origins);
        defaultConfig.setAllowedMethods(List.of(
                "GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"
        ));
        defaultConfig.setAllowedHeaders(List.of("*"));
        defaultConfig.setAllowCredentials(true);

        /*
         * Email callback compatibility:
         * Some mail clients / embedded email views submit HTML forms with
         * Origin: null. Permit that opaque origin ONLY for this single-use-token
         * endpoint. Do not allow cookies or session credentials on this route.
         */
        final List<String> callbackOrigins = Stream.concat(
                        origins.stream(), Stream.of("null"))
                .distinct()
                .toList();

        final CorsConfiguration callbackConfig = new CorsConfiguration();
        callbackConfig.setAllowedOrigins(callbackOrigins);
        callbackConfig.setAllowedMethods(List.of("GET", "POST", "OPTIONS"));
        callbackConfig.setAllowedHeaders(List.of("*"));
        callbackConfig.setAllowCredentials(false);
        callbackConfig.setMaxAge(3600L);

        final UrlBasedCorsConfigurationSource source =
                new UrlBasedCorsConfigurationSource();

        // More-specific mapping is selected for this endpoint instead of /**.
        source.registerCorsConfiguration(
                "/api/v1/room-bookings/respond",
                callbackConfig
        );
        source.registerCorsConfiguration("/**", defaultConfig);

        return new CorsWebFilter(source);
    }
}
