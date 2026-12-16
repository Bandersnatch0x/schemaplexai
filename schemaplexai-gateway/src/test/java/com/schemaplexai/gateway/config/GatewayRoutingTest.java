package com.schemaplexai.gateway.config;

import com.schemaplexai.gateway.GatewayApplication;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.context.ConfigurableApplicationContext;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GatewayRoutingTest {

    @Test
    void routesUseDirectHttpTargetsWithoutDuplicateLbRegistration() {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(GatewayApplication.class)
                .run(
                        "--server.port=0",
                        "--jwt.secret=this-is-a-very-long-test-secret-for-gateway"
                )) {
            RouteLocator routeLocator = context.getBean("cachedCompositeRouteLocator", RouteLocator.class);
            List<Route> routes = routeLocator.getRoutes().collectList().block(Duration.ofSeconds(10));

            assertThat(routes).isNotNull().isNotEmpty();
            assertThat(routes).noneMatch(route -> "lb".equalsIgnoreCase(route.getUri().getScheme()));
            assertThat(routes).noneMatch(route -> "system-service".equals(route.getId()));
            assertThat(routes.stream().filter(route -> "system-route".equals(route.getId())))
                    .singleElement()
                    .satisfies(route -> assertThat(route.getUri().toString()).isEqualTo("http://localhost:8081"));
            assertThat(routes.stream().filter(route -> "web-route".equals(route.getId())))
                    .singleElement()
                    .satisfies(route -> assertThat(route.getUri().toString()).isEqualTo("http://localhost:8082"));
            assertThat(routes).anyMatch(route -> "admin-route".equals(route.getId()));
        }
    }
}
