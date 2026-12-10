package com.secureshop.orderservice.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "secureshop")
public record AppProperties(
        @Valid @NotNull CorsProperties cors,
        @Valid @NotNull SecurityProperties security,
        @Valid @NotNull ServicesProperties services
) {

    public record CorsProperties(
            @NotBlank String allowedOrigins
    ) {}

    public record SecurityProperties(
            @NotBlank @Size(min = 32) String internalApiKey
    ) {}

    public record ServicesProperties(
            @Valid @NotNull UserServiceProperties userService,
            @Valid @NotNull ProductServiceProperties productService
    ) {}

    public record UserServiceProperties(
            @NotBlank String baseUrl,
            @NotBlank String authMePath,
            @NotBlank String internalUsersPath,
            @Min(100) int connectTimeoutMs,
            @Min(100) int readTimeoutMs
    ) {}

    public record ProductServiceProperties(
            @NotBlank String baseUrl,
            @NotBlank String internalProductsPath,
            @Min(100) int connectTimeoutMs,
            @Min(100) int readTimeoutMs
    ) {}
}
