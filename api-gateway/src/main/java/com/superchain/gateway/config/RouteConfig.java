package com.superchain.gateway.config;

import com.superchain.gateway.filter.JwtAuthFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.publisher.Mono;

@Configuration
public class RouteConfig {

    @Value("${services.order.url:http://order-service:8080}")
    private String orderServiceUrl;

    @Value("${services.inventory.url:http://inventory-service:8080}")
    private String inventoryServiceUrl;

    @Value("${services.notification.url:http://notification-service:8080}")
    private String notificationServiceUrl;

    @Bean
    public KeyResolver userKeyResolver() {
        // Use X-User-Id injected by JwtAuthFilter; fall back to remote IP for unauthenticated paths
        return exchange -> {
            String userId = exchange.getRequest().getHeaders().getFirst("X-User-Id");
            if (userId != null && !userId.isBlank()) {
                return Mono.just(userId);
            }
            String remote = exchange.getRequest().getRemoteAddress() != null
                    ? exchange.getRequest().getRemoteAddress().getAddress().getHostAddress()
                    : "anonymous";
            return Mono.just(remote);
        };
    }

    @Bean
    public RouteLocator routes(RouteLocatorBuilder builder,
                               JwtAuthFilter jwtAuthFilter,
                               RedisRateLimiter redisRateLimiter,
                               KeyResolver userKeyResolver) {
        return builder.routes()

                // Order Service
                .route("order-service", r -> r
                        .path("/api/v1/orders/**")
                        .filters(f -> f
                                .filter(jwtAuthFilter)
                                .requestRateLimiter(c -> c
                                        .setRateLimiter(redisRateLimiter)
                                        .setKeyResolver(userKeyResolver)))
                        .uri(orderServiceUrl))

                // Inventory Service
                .route("inventory-service", r -> r
                        .path("/api/v1/inventory/**")
                        .filters(f -> f
                                .filter(jwtAuthFilter)
                                .requestRateLimiter(c -> c
                                        .setRateLimiter(redisRateLimiter)
                                        .setKeyResolver(userKeyResolver)))
                        .uri(inventoryServiceUrl))

                // Notification Service
                .route("notification-service", r -> r
                        .path("/api/v1/notifications/**")
                        .filters(f -> f.filter(jwtAuthFilter))
                        .uri(notificationServiceUrl))

                .build();
    }

    @Bean
    public RedisRateLimiter redisRateLimiter() {
        // 20 requests/second replenish, burst of 40
        return new RedisRateLimiter(20, 40, 1);
    }
}
