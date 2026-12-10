package com.secureshop.orderservice.config;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.secureshop.orderservice.domain.OrderStatus;
import com.secureshop.orderservice.dto.AuthenticatedUser;
import com.secureshop.orderservice.dto.CreateOrderItemRequest;
import com.secureshop.orderservice.dto.CreateOrderRequest;
import com.secureshop.orderservice.dto.OrderResponse;
import com.secureshop.orderservice.dto.UpdateOrderStatusRequest;
import com.secureshop.orderservice.repository.OrderRepository;
import com.secureshop.orderservice.service.OrderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Siembra inicial idempotente de órdenes de ejemplo con referencias UUID reales
 * y coherentes hacia User Service (user_db) y Product Service (product_db).
 * Se ejecuta únicamente cuando ENABLE_SEED=true y la tabla orders está vacía.
 */
@Component
public class OrderDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(OrderDataSeeder.class);

    private final boolean seedEnabled;
    private final String demoPassword;
    private final OrderRepository orderRepository;
    private final OrderService orderService;
    private final RestClient userRestClient;
    private final RestClient productRestClient;

    public OrderDataSeeder(
            @Value("${secureshop.seed.enabled:false}") boolean seedEnabled,
            @Value("${secureshop.seed.demo-password:ClaveSegura2026!}") String demoPassword,
            OrderRepository orderRepository,
            OrderService orderService,
            @Qualifier("userServiceRestClient") RestClient userRestClient,
            @Qualifier("productServiceRestClient") RestClient productRestClient
    ) {
        this.seedEnabled = seedEnabled;
        this.demoPassword = demoPassword;
        this.orderRepository = orderRepository;
        this.orderService = orderService;
        this.userRestClient = userRestClient;
        this.productRestClient = productRestClient;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!seedEnabled) {
            return;
        }

        if (orderRepository.count() > 0) {
            log.info("Siembra de Order Service omitida: ya existen órdenes registradas en MySQL.");
            return;
        }

        try {
            log.info("Iniciando siembra coherente de órdenes de demostración en Order Service...");

            AuthenticatedUser mgomez = loginDemoUser("mgomez");
            AuthenticatedUser lcastro = loginDemoUser("lcastro");
            AuthenticatedUser admin = loginDemoUser("jperez");

            List<SeedProductDto> products = productRestClient.get()
                    .uri("/api/v1/products/?page=1&limit=20")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + mgomez.rawToken())
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});

            if (products == null || products.size() < 3) {
                log.warn("No se encontraron suficientes productos sembrados en Product Service para sembrar órdenes.");
                return;
            }

            Map<String, UUID> bySku = products.stream()
                    .collect(Collectors.toMap(SeedProductDto::sku, SeedProductDto::id, (a, b) -> a));

            UUID p1 = bySku.getOrDefault("PROD-001", products.get(0).id());
            UUID p2 = bySku.getOrDefault("PROD-002", products.get(1).id());
            UUID p3 = bySku.getOrDefault("PROD-003", products.get(2).id());

            // Orden 1: CLIENTE mgomez en estado PENDING
            orderService.createOrder(
                    new CreateOrderRequest(
                            mgomez.userId(),
                            "Orden seed #1: equipo portátil y periférico (pendiente)",
                            List.of(
                                    new CreateOrderItemRequest(p1, 1),
                                    new CreateOrderItemRequest(p2, 2)
                            )
                    ),
                    mgomez,
                    "seed-order-001"
            );

            // Orden 2: CLIENTE mgomez confirmada por ADMIN jperez
            OrderResponse order2 = orderService.createOrder(
                    new CreateOrderRequest(
                            mgomez.userId(),
                            "Orden seed #2: teclado mecánico para estación de trabajo",
                            List.of(new CreateOrderItemRequest(p3, 1))
                    ),
                    mgomez,
                    "seed-order-002"
            );
            orderService.updateOrderStatus(
                    order2.id(),
                    new UpdateOrderStatusRequest(OrderStatus.CONFIRMED, "Pago verificado en siembra inicial"),
                    admin,
                    "seed-order-002-confirm"
            );

            // Orden 3: CLIENTE lcastro completada por ADMIN jperez
            OrderResponse order3 = orderService.createOrder(
                    new CreateOrderRequest(
                            lcastro.userId(),
                            "Orden seed #3: periféricos entregados a segundo cliente",
                            List.of(new CreateOrderItemRequest(p2, 1))
                    ),
                    lcastro,
                    "seed-order-003"
            );
            orderService.updateOrderStatus(
                    order3.id(),
                    new UpdateOrderStatusRequest(OrderStatus.CONFIRMED, "Confirmada en siembra inicial"),
                    admin,
                    "seed-order-003-confirm"
            );
            orderService.updateOrderStatus(
                    order3.id(),
                    new UpdateOrderStatusRequest(OrderStatus.COMPLETED, "Entregada en siembra inicial"),
                    admin,
                    "seed-order-003-complete"
            );

            log.info("Siembra de Order Service completada: 3 órdenes coherentes registradas en MySQL.");
        } catch (Exception ex) {
            log.warn("No fue posible completar la siembra automática de órdenes: {}", ex.getMessage());
        }
    }

    private AuthenticatedUser loginDemoUser(String identifier) {
        SeedLoginResponse resp = userRestClient.post()
                .uri("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("identifier", identifier, "password", demoPassword))
                .retrieve()
                .body(SeedLoginResponse.class);

        if (resp == null || resp.accessToken() == null || resp.user() == null) {
            throw new IllegalStateException("Login fallido para usuario seed: " + identifier);
        }

        return new AuthenticatedUser(
                resp.user().id(),
                resp.user().username(),
                resp.user().email(),
                resp.user().roles(),
                resp.accessToken()
        );
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record SeedLoginResponse(String accessToken, SeedUser user) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record SeedUser(UUID id, String username, String email, List<String> roles) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record SeedProductDto(UUID id, String sku) {}
}
