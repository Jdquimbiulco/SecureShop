package com.secureshop.orderservice.controller;

import com.secureshop.orderservice.config.RequestIdFilter;
import com.secureshop.orderservice.domain.OrderStatus;
import com.secureshop.orderservice.dto.AuthenticatedUser;
import com.secureshop.orderservice.dto.CreateOrderRequest;
import com.secureshop.orderservice.dto.OrderResponse;
import com.secureshop.orderservice.dto.PaginatedResponse;
import com.secureshop.orderservice.dto.UpdateOrderStatusRequest;
import com.secureshop.orderservice.security.CurrentUser;
import com.secureshop.orderservice.security.RequireRoles;
import com.secureshop.orderservice.security.RoleConstants;
import com.secureshop.orderservice.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@Validated
@RestController
@RequestMapping({"/api/v1/orders", "/api/v1/orders/"})
@Tag(name = "Orders", description = "Gestión y orquestación de pedidos de SecureShop")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequireRoles({RoleConstants.ADMIN, RoleConstants.OPERADOR, RoleConstants.CLIENTE})
    @Operation(summary = "Crear un nuevo pedido validando usuario y productos síncronamente")
    public OrderResponse createOrder(
            @Valid @RequestBody CreateOrderRequest payload,
            @Parameter(hidden = true) @CurrentUser AuthenticatedUser currentUser,
            HttpServletRequest servletRequest
    ) {
        Object reqIdAttr = servletRequest.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE);
        String requestId = reqIdAttr != null ? reqIdAttr.toString() : null;
        return orderService.createOrder(payload, currentUser, requestId);
    }

    @GetMapping
    @RequireRoles({RoleConstants.ADMIN, RoleConstants.OPERADOR, RoleConstants.CLIENTE})
    @Operation(summary = "Listar pedidos con paginación segura")
    public PaginatedResponse<OrderResponse> listOrders(
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "page debe ser >= 1") int page,
            @RequestParam(defaultValue = "20")
            @Min(value = 1, message = "limit debe ser >= 1")
            @Max(value = 100, message = "limit no puede superar 100") int limit,
            @RequestParam(required = false) UUID userId,
            @RequestParam(required = false) OrderStatus status,
            @Parameter(hidden = true) @CurrentUser AuthenticatedUser currentUser
    ) {
        return orderService.listOrders(page, limit, userId, status, currentUser);
    }

    @GetMapping("/{orderId}")
    @RequireRoles({RoleConstants.ADMIN, RoleConstants.OPERADOR, RoleConstants.CLIENTE})
    @Operation(summary = "Consultar un pedido por UUID")
    public OrderResponse getOrder(
            @PathVariable UUID orderId,
            @Parameter(hidden = true) @CurrentUser AuthenticatedUser currentUser
    ) {
        return orderService.getOrderById(orderId, currentUser);
    }

    @PatchMapping("/{orderId}/status")
    @RequireRoles({RoleConstants.ADMIN, RoleConstants.OPERADOR, RoleConstants.CLIENTE})
    @Operation(summary = "Actualizar el estado de un pedido")
    public OrderResponse updateStatus(
            @PathVariable UUID orderId,
            @Valid @RequestBody UpdateOrderStatusRequest payload,
            @Parameter(hidden = true) @CurrentUser AuthenticatedUser currentUser
    ) {
        return orderService.updateOrderStatus(orderId, payload, currentUser);
    }

    @DeleteMapping("/{orderId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @RequireRoles({RoleConstants.ADMIN})
    @Operation(summary = "Eliminación lógica de un pedido (solo ADMIN)")
    public void deleteOrder(@PathVariable UUID orderId) {
        orderService.softDeleteOrder(orderId);
    }
}
