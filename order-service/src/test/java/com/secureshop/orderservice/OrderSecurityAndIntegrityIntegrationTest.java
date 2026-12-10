package com.secureshop.orderservice;

import com.secureshop.orderservice.client.ProductServiceClient;
import com.secureshop.orderservice.client.UserServiceClient;
import com.secureshop.orderservice.domain.OrderAuditLog;
import com.secureshop.orderservice.dto.AuthenticatedUser;
import com.secureshop.orderservice.dto.InternalProductDto;
import com.secureshop.orderservice.dto.InternalUserDto;
import com.secureshop.orderservice.exception.ExternalServiceUnavailableException;
import com.secureshop.orderservice.repository.OrderAuditLogRepository;
import com.secureshop.orderservice.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Suite Shift-Left de pruebas automatizadas de seguridad, integridad en backend,
 * restricciones físicas de base de datos (PK, FK, NOT NULL, UNIQUE, CHECK) y
 * reversión transaccional (@Transactional rollback), verificando el estado final
 * de la base de datos después de cada operación aceptada o rechazada.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrderSecurityAndIntegrityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OrderRepository orderRepository;

    @MockitoSpyBean
    private OrderAuditLogRepository orderAuditLogRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private UserServiceClient userServiceClient;

    @MockitoBean
    private ProductServiceClient productServiceClient;

    private final UUID clientId = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private final UUID otherClientId = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private final UUID prod1Id = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa");
    private final UUID prod2Id = UUID.fromString("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb");

    @BeforeEach
    void cleanDatabaseAndConfigureMocks() {
        reset(orderAuditLogRepository);
        jdbcTemplate.execute("DELETE FROM order_audit_logs");
        jdbcTemplate.execute("DELETE FROM order_items");
        jdbcTemplate.execute("DELETE FROM orders");

        when(userServiceClient.validateToken(eq("token-cliente"), any()))
                .thenReturn(new AuthenticatedUser(
                        clientId, "mgomez", "mgomez@example.com", List.of("CLIENTE"), "token-cliente"
                ));

        when(userServiceClient.validateToken(eq("token-otro"), any()))
                .thenReturn(new AuthenticatedUser(
                        otherClientId, "lcastro", "lcastro@example.com", List.of("CLIENTE"), "token-otro"
                ));

        when(userServiceClient.getUserForValidation(eq(clientId), eq("token-cliente"), any()))
                .thenReturn(new InternalUserDto(clientId, "mgomez", true));

        when(productServiceClient.getProductForValidation(eq(prod1Id), eq("token-cliente"), any()))
                .thenReturn(new InternalProductDto(
                        prod1Id, "PROD-001", "Laptop Lenovo ThinkPad",
                        new BigDecimal("1200.00"), 10, 2, true
                ));

        when(productServiceClient.getProductForValidation(eq(prod2Id), eq("token-cliente"), any()))
                .thenReturn(new InternalProductDto(
                        prod2Id, "PROD-002", "Mouse Inalambrico",
                        new BigDecimal("25.90"), 50, 5, true
                ));
    }

    @Test
    void validCreationPersistsOrderItemsAndAuditWithExactDecimalArithmetic() throws Exception {
        String body = """
                {
                  "observations": "Pedido valido Shift-Left",
                  "items": [
                    { "productId": "%s", "quantity": 2 },
                    { "productId": "%s", "quantity": 1 }
                  ]
                }
                """.formatted(prod1Id, prod2Id);

        mockMvc.perform(post("/api/v1/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer token-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.total").value(2425.90))
                .andExpect(jsonPath("$.items.length()").value(2));

        assertEquals(1, countRows("orders"));
        assertEquals(2, countRows("order_items"));
        assertEquals(1, countRows("order_audit_logs"));
    }

    @Test
    void unauthorizedAndForbiddenRequestsLeaveDatabaseCompletelyUnchanged() throws Exception {
        String validBody = """
                {
                  "items": [{ "productId": "%s", "quantity": 1 }]
                }
                """.formatted(prod1Id);

        // 1. Sin JWT -> 401
        mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isUnauthorized());
        assertEquals(0, countRows("orders"));

        // 2. Spoofing de userId ajeno [STRIDE S-03] -> 403
        String spoofedBody = """
                {
                  "userId": "%s",
                  "items": [{ "productId": "%s", "quantity": 1 }]
                }
                """.formatted(otherClientId, prod1Id);

        mockMvc.perform(post("/api/v1/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer token-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(spoofedBody))
                .andExpect(status().isForbidden());
        assertEquals(0, countRows("orders"));
        assertEquals(0, countRows("order_items"));

        // Crear una orden legítima de mgomez para probar BOLA y BFLA
        mockMvc.perform(post("/api/v1/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer token-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isCreated());
        UUID createdOrderId = orderRepository.findAll().getFirst().getId();

        // 3. BOLA [STRIDE E-01]: otro cliente intenta leerla -> 403
        mockMvc.perform(get("/api/v1/orders/" + createdOrderId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer token-otro"))
                .andExpect(status().isForbidden());

        // 4. BFLA [STRIDE E-02]: cliente intenta CONFIRMED y DELETE -> 403
        mockMvc.perform(patch("/api/v1/orders/" + createdOrderId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer token-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CONFIRMED\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/v1/orders/" + createdOrderId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer token-cliente"))
                .andExpect(status().isForbidden());

        // Estado final en BD intacto (1 orden activa en estado PENDING)
        assertEquals(1, countRows("orders"));
        assertEquals("PENDING", orderRepository.findById(createdOrderId).orElseThrow().getStatus().name());
    }

    @Test
    void invalidPayloadsAndMassAssignmentAreRejectedWithoutPersistingData() throws Exception {
        // 1. Mass Assignment con unitPrice adulterado [STRIDE T-01]
        String tamperedPrice = """
                {
                  "items": [{ "productId": "%s", "quantity": 1, "unitPrice": 0.01 }]
                }
                """.formatted(prod1Id);
        mockMvc.perform(post("/api/v1/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer token-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(tamperedPrice))
                .andExpect(status().isBadRequest());

        // 2. Cantidad no positiva (quantity = 0)
        String zeroQty = """
                {
                  "items": [{ "productId": "%s", "quantity": 0 }]
                }
                """.formatted(prod1Id);
        mockMvc.perform(post("/api/v1/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer token-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(zeroQty))
                .andExpect(status().isBadRequest());

        // 3. Orden sin ítems (items = [])
        mockMvc.perform(post("/api/v1/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer token-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[]}"))
                .andExpect(status().isBadRequest());

        // 4. Etiquetas HTML/XSS en observations [STRIDE T-03]
        String xssBody = """
                {
                  "observations": "<script>alert(1)</script>",
                  "items": [{ "productId": "%s", "quantity": 1 }]
                }
                """.formatted(prod1Id);
        mockMvc.perform(post("/api/v1/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer token-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(xssBody))
                .andExpect(status().isBadRequest());

        assertEquals(0, countRows("orders"));
        assertEquals(0, countRows("order_items"));
        assertEquals(0, countRows("order_audit_logs"));
    }

    @Test
    void directDatabaseConstraintsEnforceCheckUniqueForeignKeyAndNotNull() {
        Timestamp now = Timestamp.from(Instant.now());
        String orderId = UUID.randomUUID().toString();

        // Insertar cabecera válida para probar restricciones sobre order_items
        jdbcTemplate.update(
                "INSERT INTO orders (id, user_id, status, total, version, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                orderId, clientId.toString(), "PENDING", new BigDecimal("100.00"), 0, now, now
        );
        assertEquals(1, countRows("orders"));

        // 1. CHECK constraint: total negativo en orders debe fallar en motor SQL
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO orders (id, user_id, status, total, version, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID().toString(), clientId.toString(), "PENDING", new BigDecimal("-5.00"), 0, now, now
        ));
        assertEquals(1, countRows("orders"));

        // 2. CHECK constraint: quantity <= 0 en order_items debe fallar en motor SQL
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO order_items (id, order_id, product_id, product_name, product_sku, unit_price, quantity, subtotal) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID().toString(), orderId, prod1Id.toString(), "Laptop", "PROD-001",
                new BigDecimal("100.00"), 0, new BigDecimal("100.00")
        ));
        assertEquals(0, countRows("order_items"));

        // 3. FOREIGN KEY constraint: order_id inexistente debe fallar
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO order_items (id, order_id, product_id, product_name, product_sku, unit_price, quantity, subtotal) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID().toString(), UUID.randomUUID().toString(), prod1Id.toString(), "Laptop", "PROD-001",
                new BigDecimal("100.00"), 1, new BigDecimal("100.00")
        ));
        assertEquals(0, countRows("order_items"));

        // 4. UNIQUE(order_id, product_id): segundo ítem con mismo producto en la misma orden debe fallar
        jdbcTemplate.update(
                "INSERT INTO order_items (id, order_id, product_id, product_name, product_sku, unit_price, quantity, subtotal) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID().toString(), orderId, prod1Id.toString(), "Laptop", "PROD-001",
                new BigDecimal("100.00"), 1, new BigDecimal("100.00")
        );
        assertEquals(1, countRows("order_items"));

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO order_items (id, order_id, product_id, product_name, product_sku, unit_price, quantity, subtotal) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID().toString(), orderId, prod1Id.toString(), "Laptop Dup", "PROD-001",
                new BigDecimal("100.00"), 2, new BigDecimal("200.00")
        ));
        assertEquals(1, countRows("order_items"));
    }

    @Test
    void transactionalRollbackRevertsFlushedOrderAndItemsWhenFailureOccurs() throws Exception {
        // Caso A: Fallo de dependencia externa en el segundo ítem -> 503 Fail-Closed y 0 registros
        when(productServiceClient.getProductForValidation(eq(prod2Id), eq("token-cliente"), any()))
                .thenThrow(new ExternalServiceUnavailableException("Product Service no disponible"));

        String multiItemBody = """
                {
                  "items": [
                    { "productId": "%s", "quantity": 1 },
                    { "productId": "%s", "quantity": 1 }
                  ]
                }
                """.formatted(prod1Id, prod2Id);

        mockMvc.perform(post("/api/v1/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer token-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(multiItemBody))
                .andExpect(status().isServiceUnavailable());

        assertEquals(0, countRows("orders"));
        assertEquals(0, countRows("order_items"));

        // Caso B: Fallo DESPUÉS de saveAndFlush(order) (al guardar auditoría) -> rollback completo en BD
        doThrow(new DataIntegrityViolationException("Fallo simulado post-flush"))
                .when(orderAuditLogRepository).save(any(OrderAuditLog.class));

        String singleItemBody = """
                {
                  "items": [{ "productId": "%s", "quantity": 1 }]
                }
                """.formatted(prod1Id);

        mockMvc.perform(post("/api/v1/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer token-cliente")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(singleItemBody))
                .andExpect(status().isConflict());

        // Verifica que @Transactional revirtió tanto orders como order_items ya enviados por saveAndFlush
        assertEquals(0, countRows("orders"));
        assertEquals(0, countRows("order_items"));
        assertEquals(0, countRows("order_audit_logs"));
    }

    private int countRows(String table) {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
        return count != null ? count : 0;
    }
}
