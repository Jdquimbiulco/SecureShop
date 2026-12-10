package com.secureshop.orderservice.service;

import com.secureshop.orderservice.client.ProductServiceClient;
import com.secureshop.orderservice.client.UserServiceClient;
import com.secureshop.orderservice.domain.Order;
import com.secureshop.orderservice.domain.OrderAuditLog;
import com.secureshop.orderservice.domain.OrderItem;
import com.secureshop.orderservice.domain.OrderStatus;
import com.secureshop.orderservice.dto.AuthenticatedUser;
import com.secureshop.orderservice.dto.CreateOrderItemRequest;
import com.secureshop.orderservice.dto.CreateOrderRequest;
import com.secureshop.orderservice.dto.InternalProductDto;
import com.secureshop.orderservice.dto.InternalUserDto;
import com.secureshop.orderservice.dto.OrderAuditLogResponse;
import com.secureshop.orderservice.dto.OrderResponse;
import com.secureshop.orderservice.dto.PaginatedResponse;
import com.secureshop.orderservice.dto.UpdateOrderStatusRequest;
import com.secureshop.orderservice.exception.BusinessConflictException;
import com.secureshop.orderservice.exception.ForbiddenOperationException;
import com.secureshop.orderservice.exception.ResourceNotFoundException;
import com.secureshop.orderservice.repository.OrderAuditLogRepository;
import com.secureshop.orderservice.repository.OrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Orquestador central de pedidos con controles STRIDE integrados.
 * Módulo: order-service/.../service/OrderService.java
 */
@Service
public class OrderService {

    private static final Logger auditLogger = LoggerFactory.getLogger("SECURITY_AUDIT");

    private final OrderRepository orderRepository;
    private final OrderAuditLogRepository orderAuditLogRepository;
    private final UserServiceClient userServiceClient;
    private final ProductServiceClient productServiceClient;

    public OrderService(
            OrderRepository orderRepository,
            OrderAuditLogRepository orderAuditLogRepository,
            UserServiceClient userServiceClient,
            ProductServiceClient productServiceClient
    ) {
        this.orderRepository = orderRepository;
        this.orderAuditLogRepository = orderAuditLogRepository;
        this.userServiceClient = userServiceClient;
        this.productServiceClient = productServiceClient;
    }

    @Transactional
    public OrderResponse createOrder(
            CreateOrderRequest request,
            AuthenticatedUser currentUser,
            String requestId
    ) {
        UUID targetUserId = request.userId() != null ? request.userId() : currentUser.userId();

        // [STRIDE - S3 (Spoofing de userId) y E1 (BOLA)]
        // Impide que un CLIENTE cree pedidos suplantando el UUID de otro usuario.
        if (!currentUser.isAdminOrOperator() && !targetUserId.equals(currentUser.userId())) {
            auditLogger.warn("SPOOFING_USER_ID_BLOCKED actor={} attemptedTargetUser={} requestId={}",
                    currentUser.username(), targetUserId, requestId);
            throw new ForbiddenOperationException(
                    "Un cliente únicamente puede registrar órdenes para su propio usuario"
            );
        }

        // [STRIDE - T2 (Integridad)] Previene duplicados antes de la restricción UNIQUE(order_id, product_id)
        Set<UUID> seenProducts = new HashSet<>();
        for (CreateOrderItemRequest item : request.items()) {
            if (!seenProducts.add(item.productId())) {
                throw new IllegalArgumentException(
                        "No se permiten productos duplicados en la misma orden: " + item.productId()
                );
            }
        }

        // [STRIDE - S4 / I2] Validación síncrona de existencia y estado activo en User Service
        InternalUserDto validatedUser = userServiceClient.getUserForValidation(
                targetUserId,
                currentUser.rawToken(),
                requestId
        );
        if (!validatedUser.estado()) {
            throw new BusinessConflictException("El usuario asociado a la orden se encuentra inactivo");
        }

        Order order = new Order();
        order.setUserId(validatedUser.id());
        order.setStatus(OrderStatus.PENDING);
        order.setObservations(
                request.observations() != null && !request.observations().isBlank()
                        ? request.observations().trim()
                        : null
        );

        BigDecimal total = BigDecimal.ZERO;

        for (CreateOrderItemRequest itemReq : request.items()) {
            // [STRIDE - T1 (Price Tampering) y R4 (Snapshot Inmutable)]
            // El precio, SKU y nombre se obtienen exclusivamente desde Product Service, nunca del cliente.
            InternalProductDto product = productServiceClient.getProductForValidation(
                    itemReq.productId(),
                    currentUser.rawToken(),
                    requestId
            );

            if (!product.estado()) {
                throw new BusinessConflictException(
                        "El producto '" + product.nombre() + "' (" + product.sku() + ") no se encuentra activo"
                );
            }

            if (product.stock() < itemReq.quantity()) {
                throw new BusinessConflictException(
                        "Stock insuficiente para '" + product.nombre() + "' (" + product.sku()
                                + "): disponible " + product.stock() + ", solicitado " + itemReq.quantity()
                );
            }

            BigDecimal unitPrice = product.precioVenta().setScale(2, RoundingMode.HALF_UP);
            BigDecimal subtotal = unitPrice
                    .multiply(BigDecimal.valueOf(itemReq.quantity()))
                    .setScale(2, RoundingMode.HALF_UP);

            OrderItem orderItem = new OrderItem();
            orderItem.setProductId(product.id());
            orderItem.setProductName(product.nombre());
            orderItem.setProductSku(product.sku());
            orderItem.setUnitPrice(unitPrice);
            orderItem.setQuantity(itemReq.quantity());
            orderItem.setSubtotal(subtotal);

            order.addItem(orderItem);
            total = total.add(subtotal);
        }

        order.setTotal(total.setScale(2, RoundingMode.HALF_UP));
        Order saved = orderRepository.saveAndFlush(order);

        // [STRIDE - R3 (No Repudio)] Registro inmutable de creación en order_audit_logs
        recordAudit(
                saved.getId(),
                "ORDER_CREATED",
                null,
                OrderStatus.PENDING,
                currentUser,
                requestId,
                "Orden creada por total $" + saved.getTotal() + " con " + saved.getItems().size() + " ítems"
        );

        return OrderResponse.fromEntity(saved);
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrderById(UUID orderId, AuthenticatedUser currentUser) {
        Order order = orderRepository.findActiveByIdWithItems(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Orden no encontrada"));

        // [STRIDE - E1 (BOLA / IDOR)] Un CLIENTE solo puede consultar sus propias órdenes
        if (!currentUser.isAdminOrOperator() && !order.getUserId().equals(currentUser.userId())) {
            auditLogger.warn("BOLA_READ_DENIED actor={} orderId={} ownerId={}",
                    currentUser.username(), orderId, order.getUserId());
            throw new ForbiddenOperationException("No tiene permisos para consultar esta orden");
        }

        return OrderResponse.fromEntity(order);
    }

    @Transactional(readOnly = true)
    public PaginatedResponse<OrderResponse> listOrders(
            int page,
            int limit,
            UUID filterUserId,
            OrderStatus filterStatus,
            AuthenticatedUser currentUser
    ) {
        UUID effectiveUserId;
        if (currentUser.isAdminOrOperator()) {
            effectiveUserId = filterUserId;
        } else {
            // [STRIDE - E1 (BOLA / IDOR)] Fuerza aislamiento de listado al usuario propietario
            if (filterUserId != null && !filterUserId.equals(currentUser.userId())) {
                throw new ForbiddenOperationException("No tiene permisos para listar órdenes de otro usuario");
            }
            effectiveUserId = currentUser.userId();
        }

        PageRequest pageable = PageRequest.of(
                page - 1,
                limit,
                Sort.by(Sort.Direction.DESC, "createdAt")
        );

        Page<UUID> idPage = orderRepository.findActiveOrderIds(effectiveUserId, filterStatus, pageable);
        List<UUID> ids = idPage.getContent();

        List<OrderResponse> data;
        if (ids.isEmpty()) {
            data = List.of();
        } else {
            Map<UUID, Order> byId = orderRepository.findAllByIdsWithItems(ids)
                    .stream()
                    .collect(Collectors.toMap(Order::getId, Function.identity()));

            data = ids.stream()
                    .map(byId::get)
                    .filter(o -> o != null)
                    .map(OrderResponse::fromEntity)
                    .toList();
        }

        return new PaginatedResponse<>(
                data,
                new PaginatedResponse.PaginationMeta(
                        page,
                        limit,
                        idPage.getTotalElements(),
                        idPage.getTotalPages()
                )
        );
    }

    @Transactional
    public OrderResponse updateOrderStatus(
            UUID orderId,
            UpdateOrderStatusRequest request,
            AuthenticatedUser currentUser,
            String requestId
    ) {
        Order order = orderRepository.findActiveByIdWithItems(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Orden no encontrada"));

        // [STRIDE - E1 (BOLA) y E2 (BFLA)] Un CLIENTE solo puede cancelar una orden propia pendiente
        if (!currentUser.isAdminOrOperator()) {
            if (!order.getUserId().equals(currentUser.userId())) {
                throw new ForbiddenOperationException("No tiene permisos para modificar esta orden");
            }
            if (request.status() != OrderStatus.CANCELLED) {
                throw new ForbiddenOperationException("Un cliente únicamente puede cancelar sus órdenes pendientes");
            }
        }

        // [STRIDE - T2 (Tampering de máquina de estados)] Bloquea transiciones ilegales
        OrderStatus previousStatus = order.getStatus();
        if (!previousStatus.canTransitionTo(request.status())) {
            throw new BusinessConflictException(
                    "Transición de estado inválida de " + previousStatus + " a " + request.status()
            );
        }

        order.setStatus(request.status());
        if (request.observations() != null) {
            order.setObservations(request.observations().isBlank() ? null : request.observations().trim());
        }

        Order updated = orderRepository.saveAndFlush(order);

        // [STRIDE - R3 (No Repudio)] Bitácora de cambio de estado
        recordAudit(
                updated.getId(),
                "ORDER_STATUS_UPDATED",
                previousStatus,
                updated.getStatus(),
                currentUser,
                requestId,
                "Transición de estado " + previousStatus + " -> " + updated.getStatus()
        );

        return OrderResponse.fromEntity(updated);
    }

    @Transactional
    public void softDeleteOrder(UUID orderId, AuthenticatedUser currentUser, String requestId) {
        Order order = orderRepository.findActiveByIdWithItems(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Orden no encontrada"));

        OrderStatus previousStatus = order.getStatus();
        if (order.getStatus() == OrderStatus.PENDING) {
            order.setStatus(OrderStatus.CANCELLED);
        }
        // [STRIDE - R2 (Eliminación lógica)] Conserva el registro histórico en MySQL
        order.setDeletedAt(LocalDateTime.now());
        orderRepository.saveAndFlush(order);

        // [STRIDE - R3 (No Repudio)] Bitácora de eliminación lógica
        recordAudit(
                order.getId(),
                "ORDER_SOFT_DELETED",
                previousStatus,
                order.getStatus(),
                currentUser,
                requestId,
                "Eliminación lógica ejecutada por ADMIN"
        );
    }

    @Transactional(readOnly = true)
    public List<OrderAuditLogResponse> getOrderAuditTrail(UUID orderId) {
        if (!orderRepository.existsById(orderId)) {
            throw new ResourceNotFoundException("Orden no encontrada");
        }
        return orderAuditLogRepository.findByOrderIdOrderByCreatedAtAsc(orderId)
                .stream()
                .map(OrderAuditLogResponse::fromEntity)
                .toList();
    }

    private void recordAudit(
            UUID orderId,
            String action,
            OrderStatus previousStatus,
            OrderStatus newStatus,
            AuthenticatedUser actor,
            String requestId,
            String details
    ) {
        OrderAuditLog entry = new OrderAuditLog();
        entry.setOrderId(orderId);
        entry.setAction(action);
        entry.setPreviousStatus(previousStatus);
        entry.setNewStatus(newStatus);
        entry.setActorUserId(actor.userId());
        entry.setActorUsername(actor.username());
        entry.setRequestId(requestId);
        entry.setDetails(details);
        orderAuditLogRepository.save(entry);

        auditLogger.info("action={} orderId={} actor={} ({}) prevStatus={} newStatus={} requestId={}",
                action, orderId, actor.username(), actor.userId(), previousStatus, newStatus, requestId);
    }
}
