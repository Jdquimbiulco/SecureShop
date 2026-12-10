package com.secureshop.orderservice.controller;

import com.secureshop.orderservice.config.RequestIdFilter;
import com.secureshop.orderservice.domain.OrderStatus;
import com.secureshop.orderservice.dto.AuthenticatedUser;
import com.secureshop.orderservice.dto.CreateOrderRequest;
import com.secureshop.orderservice.dto.OrderAuditLogResponse;
import com.secureshop.orderservice.dto.OrderResponse;
import com.secureshop.orderservice.dto.PaginatedResponse;
import com.secureshop.orderservice.dto.UpdateOrderStatusRequest;
import com.secureshop.orderservice.security.CurrentUser;
import com.secureshop.orderservice.security.RequireRoles;
import com.secureshop.orderservice.security.RoleConstants;
import com.secureshop.orderservice.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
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

import java.util.List;
import java.util.UUID;

/**
 * Controlador REST de órdenes con paginación acotada [STRIDE - D2] y RBAC [STRIDE - E2].
 * Módulo: order-service/.../controller/OrderController.java
 */
@Validated
@RestController
@RequestMapping("/api/v1/orders")
@Tag(name = "Orders", description = "Gestión, orquestación síncrona y auditoría de pedidos de SecureShop")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequireRoles({RoleConstants.ADMIN, RoleConstants.OPERADOR, RoleConstants.CLIENTE})
    @Operation(
            summary = "Crear un nuevo pedido con validación síncrona",
            description = "Orquesta validación de usuario en User Service (/api/v1/internal/users/{id}) y de productos/stock/precio en Product Service (/api/v1/internal/products/{id}) enviando X-Internal-Api-Key [STRIDE S4]. Registra el snapshot autoritativo [STRIDE T1/R4] y evento ORDER_CREATED en MySQL [STRIDE R3]."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Orden creada exitosamente en MySQL con estado PENDING."),
            @ApiResponse(responseCode = "400", description = "JSON inválido, campos extra no permitidos (ej. unitPrice) o HTML en observations [STRIDE T1/T3]."),
            @ApiResponse(responseCode = "401", description = "Token JWT ausente, inválido o sesión cerrada [STRIDE S1]."),
            @ApiResponse(responseCode = "403", description = "Intento de suplantar userId de otro cliente [STRIDE S3]."),
            @ApiResponse(responseCode = "404", description = "Usuario o producto inexistente."),
            @ApiResponse(responseCode = "409", description = "Stock insuficiente, producto inactivo o usuario inactivo."),
            @ApiResponse(responseCode = "503", description = "User Service o Product Service no disponible (Fail-Closed [STRIDE D4]).")
    })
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
    @Operation(
            summary = "Listar pedidos con paginación segura",
            description = "ADMIN y OPERADOR consultan todas las órdenes activas; CLIENTE visualiza únicamente sus propias órdenes [STRIDE E1]. Límite máximo de 100 registros por página [STRIDE D2]."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Listado paginado de órdenes con metadatos."),
            @ApiResponse(responseCode = "400", description = "Parámetros de paginación fuera de rango (limit > 100)."),
            @ApiResponse(responseCode = "401", description = "Token JWT ausente o inválido."),
            @ApiResponse(responseCode = "403", description = "CLIENTE intentando filtrar por el userId de otro usuario [STRIDE E1].")
    })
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
    @Operation(
            summary = "Consultar detalle de un pedido por UUID",
            description = "Retorna la cabecera de la orden y todas sus líneas de snapshot. Aplica verificación de propiedad BOLA/IDOR para usuarios con rol CLIENTE [STRIDE E1]."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Detalle completo de la orden."),
            @ApiResponse(responseCode = "401", description = "Token JWT ausente o inválido."),
            @ApiResponse(responseCode = "403", description = "Orden perteneciente a otro cliente (BOLA bloqueado [STRIDE E1])."),
            @ApiResponse(responseCode = "404", description = "Orden inexistente o eliminada lógicamente.")
    })
    public OrderResponse getOrder(
            @PathVariable UUID orderId,
            @Parameter(hidden = true) @CurrentUser AuthenticatedUser currentUser
    ) {
        return orderService.getOrderById(orderId, currentUser);
    }

    @PatchMapping("/{orderId}/status")
    @RequireRoles({RoleConstants.ADMIN, RoleConstants.OPERADOR, RoleConstants.CLIENTE})
    @Operation(
            summary = "Actualizar estado del ciclo de vida del pedido",
            description = "Aplica máquina de estados estricta (PENDING -> CONFIRMED/CANCELLED; CONFIRMED -> COMPLETED/CANCELLED) con control optimista @Version [STRIDE T2] y registro en bitácora [STRIDE R3]. Un CLIENTE solo puede cancelar órdenes propias pendientes [STRIDE E2]."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Estado actualizado e incremento de version."),
            @ApiResponse(responseCode = "403", description = "Rol insuficiente o intento de alterar orden ajena."),
            @ApiResponse(responseCode = "404", description = "Orden no encontrada."),
            @ApiResponse(responseCode = "409", description = "Transición de estado ilegal o conflicto de concurrencia optimista (@Version).")
    })
    public OrderResponse updateStatus(
            @PathVariable UUID orderId,
            @Valid @RequestBody UpdateOrderStatusRequest payload,
            @Parameter(hidden = true) @CurrentUser AuthenticatedUser currentUser,
            HttpServletRequest servletRequest
    ) {
        Object reqIdAttr = servletRequest.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE);
        String requestId = reqIdAttr != null ? reqIdAttr.toString() : null;
        return orderService.updateOrderStatus(orderId, payload, currentUser, requestId);
    }

    @GetMapping("/{orderId}/audit")
    @RequireRoles({RoleConstants.ADMIN, RoleConstants.OPERADOR})
    @Operation(
            summary = "Consultar bitácora inmutable de auditoría de una orden",
            description = "Devuelve cronológicamente todos los eventos registrados en order_audit_logs (ORDER_CREATED, ORDER_STATUS_UPDATED, ORDER_SOFT_DELETED) con usuario actor y X-Request-Id [STRIDE R3]. Roles: ADMIN, OPERADOR."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Historial de auditoría de la orden."),
            @ApiResponse(responseCode = "403", description = "Requiere rol ADMIN u OPERADOR [STRIDE E2]."),
            @ApiResponse(responseCode = "404", description = "Orden no encontrada.")
    })
    public List<OrderAuditLogResponse> getOrderAudit(
            @PathVariable UUID orderId
    ) {
        return orderService.getOrderAuditTrail(orderId);
    }

    @DeleteMapping("/{orderId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @RequireRoles({RoleConstants.ADMIN})
    @Operation(
            summary = "Eliminación lógica de un pedido (Solo ADMIN)",
            description = "Marca deleted_at en MySQL sin borrar físicamente el registro ni su bitácora para garantizar no repudio [STRIDE R2/R3]."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Orden eliminada lógicamente."),
            @ApiResponse(responseCode = "403", description = "Requiere exclusivamente rol ADMIN [STRIDE E2]."),
            @ApiResponse(responseCode = "404", description = "Orden no encontrada.")
    })
    public void deleteOrder(
            @PathVariable UUID orderId,
            @Parameter(hidden = true) @CurrentUser AuthenticatedUser currentUser,
            HttpServletRequest servletRequest
    ) {
        Object reqIdAttr = servletRequest.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE);
        String requestId = reqIdAttr != null ? reqIdAttr.toString() : null;
        orderService.softDeleteOrder(orderId, currentUser, requestId);
    }
}
