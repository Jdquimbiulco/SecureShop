package com.secureshop.orderservice.controller;

import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

@RestController
@Tag(name = "Health", description = "Estado operativo del microservicio")
public class HealthController {

    private final String serviceName;

    public HealthController(@Value("${spring.application.name:order-service}") String serviceName) {
        this.serviceName = serviceName;
    }

    @GetMapping("/health")
    @SecurityRequirements
    @Operation(
            summary = "Verificar estado operativo de Order Service",
            description = "Endpoint público sin JWT utilizado por Docker healthchecks y el API Gateway (/health/orders)."
    )
    public Map<String, Object> health() {
        return Map.of(
                "status", "ok",
                "service", serviceName,
                "timestamp", Instant.now().toString()
        );
    }

    @Hidden
    @GetMapping("/api/v1/health")
    public Map<String, Object> healthV1() {
        return health();
    }
}
