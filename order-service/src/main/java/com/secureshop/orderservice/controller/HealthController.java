package com.secureshop.orderservice.controller;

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

    @GetMapping({"/health", "/api/v1/health"})
    @SecurityRequirements
    @Operation(summary = "Comprueba la disponibilidad de Order Service")
    public Map<String, Object> health() {
        return Map.of(
                "status", "ok",
                "service", serviceName,
                "timestamp", Instant.now().toString()
        );
    }
}
