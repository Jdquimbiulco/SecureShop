package com.secureshop.orderservice.service;

import com.secureshop.orderservice.client.ProductServiceClient;
import com.secureshop.orderservice.client.UserServiceClient;
import com.secureshop.orderservice.domain.Order;
import com.secureshop.orderservice.domain.OrderItem;
import com.secureshop.orderservice.domain.OrderStatus;
import com.secureshop.orderservice.dto.AuthenticatedUser;
import com.secureshop.orderservice.dto.CreateOrderItemRequest;
import com.secureshop.orderservice.dto.CreateOrderRequest;
import com.secureshop.orderservice.dto.InternalProductDto;
import com.secureshop.orderservice.dto.InternalUserDto;
import com.secureshop.orderservice.dto.OrderResponse;
import com.secureshop.orderservice.dto.PaginatedResponse;
import com.secureshop.orderservice.dto.UpdateOrderStatusRequest;
import com.secureshop.orderservice.exception.BusinessConflictException;
import com.secureshop.orderservice.exception.ForbiddenOperationException;
import com.secureshop.orderservice.exception.ResourceNotFoundException;
import com.secureshop.orderservice.repository.OrderRepository;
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

@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final UserServiceClient userServiceClient;
    private final ProductServiceClient productServiceClient;

    public OrderService(
            OrderRepository orderRepository,
            UserServiceClient userServiceClient,
            ProductServiceClient productServiceClient
    ) {
        this.orderRepository = orderRepository;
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

        if (!currentUser.isAdminOrOperator() && !targetUserId.equals(currentUser.userId())) {
            throw new ForbiddenOperationException(
                    "Un cliente únicamente puede registrar órdenes para su propio usuario"
            );
        }

        Set<UUID> seenProducts = new HashSet<>();
        for (CreateOrderItemRequest item : request.items()) {
            if (!seenProducts.add(item.productId())) {
                throw new IllegalArgumentException(
                        "No se permiten productos duplicados en la misma orden: " + item.productId()
                );
            }
        }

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
        return OrderResponse.fromEntity(saved);
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrderById(UUID orderId, AuthenticatedUser currentUser) {
        Order order = orderRepository.findActiveByIdWithItems(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Orden no encontrada"));

        if (!currentUser.isAdminOrOperator() && !order.getUserId().equals(currentUser.userId())) {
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
            AuthenticatedUser currentUser
    ) {
        Order order = orderRepository.findActiveByIdWithItems(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Orden no encontrada"));

        if (!currentUser.isAdminOrOperator()) {
            if (!order.getUserId().equals(currentUser.userId())) {
                throw new ForbiddenOperationException("No tiene permisos para modificar esta orden");
            }
            if (request.status() != OrderStatus.CANCELLED) {
                throw new ForbiddenOperationException("Un cliente únicamente puede cancelar sus órdenes pendientes");
            }
        }

        if (!order.getStatus().canTransitionTo(request.status())) {
            throw new BusinessConflictException(
                    "Transición de estado inválida de " + order.getStatus() + " a " + request.status()
            );
        }

        order.setStatus(request.status());
        if (request.observations() != null) {
            order.setObservations(request.observations().isBlank() ? null : request.observations().trim());
        }

        Order updated = orderRepository.saveAndFlush(order);
        return OrderResponse.fromEntity(updated);
    }

    @Transactional
    public void softDeleteOrder(UUID orderId) {
        Order order = orderRepository.findActiveByIdWithItems(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Orden no encontrada"));

        if (order.getStatus() == OrderStatus.PENDING) {
            order.setStatus(OrderStatus.CANCELLED);
        }
        order.setDeletedAt(LocalDateTime.now());
        orderRepository.saveAndFlush(order);
    }
}
