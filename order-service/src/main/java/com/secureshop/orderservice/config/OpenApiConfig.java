package com.secureshop.orderservice.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    public static final String BEARER_AUTH_SCHEME = "BearerAuth";

    @Bean
    public OpenAPI orderServiceOpenAPI() {
        String description = String.join("\n",
                "Microservicio de **Gestión, Orquestación Síncrona y Auditoría de Órdenes** de **SecureShop** (Spring Boot 3.4 + MySQL 8.4 `order_db`).",
                "",
                "### Flujo de Orquestación al Crear un Pedido (`POST /api/v1/orders`)",
                "1. **Introspección JWT (`STRIDE S1 / E3`):** Valida sesión y roles activos contra `User Service (/api/v1/auth/me)` sin compartir `JWT_SECRET` (*Fail-Closed* `503`).",
                "2. **Validación de Referencia de Usuario (`STRIDE S3 / S4 / I2`):** Comprueba existencia y estado activo en `/api/v1/internal/users/{id}` enviando `X-Internal-Api-Key`.",
                "3. **Validación de Productos y Snapshot (`STRIDE T1 / R4`):** Verifica existencia, estado y `stock >= quantity` en `Product Service (/api/v1/internal/products/{id})` y captura el *snapshot* autoritativo (`productName`, `productSku`, `unitPrice`, `subtotal`).",
                "4. **Persistencia Transaccional y Auditoría (`STRIDE T2 / R3`):** Registra `orders`, `order_items` (`UNIQUE(order_id, product_id)`, `@Version`) y `order_audit_logs` en MySQL.",
                "",
                "### Cómo autenticarse en este Swagger UI",
                "Obtén un `accessToken` en `POST http://localhost:8080/api/v1/auth/login` (ej. `mgomez` o `jperez` con clave `ClaveSegura2026!`), pulsa **Authorize** y pega el token."
        );

        return new OpenAPI()
                .info(new Info()
                        .title("Order Service — SecureShop API")
                        .description(description)
                        .version("1.0.0")
                        .contact(new Contact().name("SecureShop - Software Seguro")))
                .servers(List.of(
                        new Server().url("http://localhost:8001").description("Acceso directo a Order Service"),
                        new Server().url("http://localhost:8080").description("Acceso a través del API Gateway")
                ))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH_SCHEME))
                .components(new Components()
                        .addSecuritySchemes(BEARER_AUTH_SCHEME, new SecurityScheme()
                                .name(BEARER_AUTH_SCHEME)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Ingrese el JWT emitido por User Service (/api/v1/auth/login)")));
    }
}
