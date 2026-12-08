package org.linkwave.apigateway;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.cors.reactive.CorsWebFilter;
import reactor.core.publisher.Mono;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class CorsConfigTest {

    private CorsWebFilter filter() {
        CorsConfig config = new CorsConfig();
        ReflectionTestUtils.setField(
                config,
                "allowedOrigins",
                "http://localhost,http://localhost:3000,http://localhost:8080"
        );
        return config.corsWebFilter();
    }

    @Test
    void callbackAllowsARealConfiguredOrigin() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post(
                                "http://localhost:8080/api/v1/room-bookings/respond")
                        .header(HttpHeaders.ORIGIN, "http://localhost:3000")
                        .header(HttpHeaders.CONTENT_TYPE, "application/x-www-form-urlencoded")
                        .build()
        );

        filter().filter(exchange, ignored -> Mono.empty()).block();

        assertEquals(
                "http://localhost:3000",
                exchange.getResponse().getHeaders().getFirst("Access-Control-Allow-Origin")
        );
    }

    @Test
    void callbackAllowsOpaqueNullOriginWithoutCredentials() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post(
                                "http://localhost:8080/api/v1/room-bookings/respond")
                        .header(HttpHeaders.ORIGIN, "null")
                        .header(HttpHeaders.CONTENT_TYPE, "application/x-www-form-urlencoded")
                        .build()
        );

        filter().filter(exchange, ignored -> Mono.empty()).block();

        assertEquals(
                "null",
                exchange.getResponse().getHeaders().getFirst("Access-Control-Allow-Origin")
        );
        assertNull(
                exchange.getResponse().getHeaders().getFirst("Access-Control-Allow-Credentials")
        );
        assertNotEquals(HttpStatus.FORBIDDEN, exchange.getResponse().getStatusCode());
    }

    @Test
    void opaqueNullOriginIsStillRejectedForOtherEndpoints() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("http://localhost:8080/api/v1/chats")
                        .header(HttpHeaders.ORIGIN, "null")
                        .header(HttpHeaders.CONTENT_TYPE, "application/x-www-form-urlencoded")
                        .build()
        );

        filter().filter(exchange, ignored -> Mono.empty()).block();

        assertEquals(HttpStatus.FORBIDDEN, exchange.getResponse().getStatusCode());
    }

    @Test
    void sameOriginFormSubmissionIsNotBlocked() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post(
                                "http://localhost:8080/api/v1/room-bookings/respond")
                        .header(HttpHeaders.ORIGIN, "http://localhost:8080")
                        .header(HttpHeaders.CONTENT_TYPE, "application/x-www-form-urlencoded")
                        .build()
        );

        filter().filter(exchange, ignored -> Mono.empty()).block();

        assertNotEquals(HttpStatus.FORBIDDEN, exchange.getResponse().getStatusCode());
    }
}
