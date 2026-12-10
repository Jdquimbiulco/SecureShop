package com.secureshop.orderservice.service;

import com.secureshop.orderservice.client.ProductServiceClient;
import com.secureshop.orderservice.client.UserServiceClient;
import com.secureshop.orderservice.domain.Order;
import com.secureshop.orderservice.domain.OrderAuditLog;
import com.secureshop.orderservice.domain.OrderStatus;
import com.secureshop.orderservice.dto.AuthenticatedUser;
import com.secureshop.orderservice.dto.CreateOrderItemRequest;
import com.secureshop.orderservice.dto.CreateOrderRequest;
import com.secureshop.orderservice.dto.InternalProductDto;
import com.secureshop.orderservice.dto.InternalUserDto;
import com.secureshop.orderservice.dto.OrderResponse;
import com.secureshop.orderservice.exception.BusinessConflictException;
import com.secureshop.orderservice.exception.ForbiddenOperationException;
import com.secureshop.orderservice.repository.OrderAuditLogRepository;
import com.secureshop.orderservice.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private OrderAuditLogRepository orderAuditLogRepository;

    @Mock
    private UserServiceClient userServiceClient;

    @Mock
    private ProductServiceClient productServiceClient;

    private OrderService orderService;

    @BeforeEach
    void setUp() {
        orderService = new OrderService(
                orderRepository,
                orderAuditLogRepository,
                userServiceClient,
                productServiceClient
        );
    }

    @Test
    void createOrderCalculatesSnapshotAndTotal() {
        UUID userId = UUID.randomUUID();
        UUID prodId = UUID.randomUUID();

        AuthenticatedUser authUser = new AuthenticatedUser(
                userId, "mgomez", "mgomez@example.com", List.of("CLIENTE"), "jwt-token"
        );

        when(userServiceClient.getUserForValidation(userId, "jwt-token", "req-1"))
                .thenReturn(new InternalUserDto(userId, "mgomez", true));

        when(productServiceClient.getProductForValidation(prodId, "jwt-token", "req-1"))
                .thenReturn(new InternalProductDto(
                        prodId, "PROD-001", "Laptop Lenovo ThinkPad",
                        new BigDecimal("1200.00"), 10, 2, true
                ));

        when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(inv -> {
            Order o = inv.getArgument(0);
            o.setId(UUID.randomUUID());
            o.setVersion(0);
            return o;
        });

        CreateOrderRequest req = new CreateOrderRequest(
                null,
                "Entregar en recepción",
                List.of(new CreateOrderItemRequest(prodId, 2))
        );

        OrderResponse res = orderService.createOrder(req, authUser, "req-1");

        assertEquals(OrderStatus.PENDING, res.status());
        assertEquals(new BigDecimal("2400.00"), res.total());
        assertEquals(1, res.items().size());
        assertEquals("PROD-001", res.items().getFirst().productSku());
        assertEquals(new BigDecimal("1200.00"), res.items().getFirst().unitPrice());
        verify(orderAuditLogRepository).save(any(OrderAuditLog.class));
    }

    @Test
    void createOrderRejectsClientCreatingForAnotherUser() {
        UUID clientId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();

        AuthenticatedUser authUser = new AuthenticatedUser(
                clientId, "mgomez", "mgomez@example.com", List.of("CLIENTE"), "jwt-token"
        );

        CreateOrderRequest req = new CreateOrderRequest(
                otherUserId,
                null,
                List.of(new CreateOrderItemRequest(UUID.randomUUID(), 1))
        );

        assertThrows(ForbiddenOperationException.class,
                () -> orderService.createOrder(req, authUser, "req-2"));
    }

    @Test
    void createOrderRejectsInsufficientStock() {
        UUID userId = UUID.randomUUID();
        UUID prodId = UUID.randomUUID();

        AuthenticatedUser authUser = new AuthenticatedUser(
                userId, "mgomez", "mgomez@example.com", List.of("CLIENTE"), "jwt-token"
        );

        when(userServiceClient.getUserForValidation(userId, "jwt-token", "req-3"))
                .thenReturn(new InternalUserDto(userId, "mgomez", true));

        when(productServiceClient.getProductForValidation(prodId, "jwt-token", "req-3"))
                .thenReturn(new InternalProductDto(
                        prodId, "PROD-002", "Mouse Inalámbrico",
                        new BigDecimal("25.90"), 3, 1, true
                ));

        CreateOrderRequest req = new CreateOrderRequest(
                userId,
                null,
                List.of(new CreateOrderItemRequest(prodId, 5))
        );

        assertThrows(BusinessConflictException.class,
                () -> orderService.createOrder(req, authUser, "req-3"));
    }
}
