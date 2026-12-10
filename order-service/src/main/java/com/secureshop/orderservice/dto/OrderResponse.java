package com.secureshop.orderservice.dto;

import com.secureshop.orderservice.domain.Order;
import com.secureshop.orderservice.domain.OrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Schema(description = "Representación completa de una orden y sus líneas de detalle almacenadas en MySQL")
public record OrderResponse(
        @Schema(description = "UUID único de la orden")
        UUID id,

        @Schema(description = "UUID lógico externo del usuario propietario en User Service")
        UUID userId,

        @Schema(description = "Estado actual del ciclo de vida del pedido", example = "PENDING")
        OrderStatus status,

        @Schema(description = "Observaciones registradas en la orden", nullable = true)
        String observations,

        @Schema(description = "Importe total de la orden calculado en servidor", example = "2400.00")
        BigDecimal total,

        @Schema(description = "Versión de control de concurrencia optimista (@Version)", example = "0")
        Integer version,

        @Schema(description = "Fecha y hora UTC de creación")
        LocalDateTime createdAt,

        @Schema(description = "Fecha y hora UTC de última actualización")
        LocalDateTime updatedAt,

        @Schema(description = "Líneas de detalle del pedido con snapshot de productos")
        List<OrderItemResponse> items
) {
    public static OrderResponse fromEntity(Order order) {
        List<OrderItemResponse> itemResponses = order.getItems()
                .stream()
                .map(OrderItemResponse::fromEntity)
                .toList();

        return new OrderResponse(
                order.getId(),
                order.getUserId(),
                order.getStatus(),
                order.getObservations(),
                order.getTotal(),
                order.getVersion(),
                order.getCreatedAt(),
                order.getUpdatedAt(),
                itemResponses
        );
    }
}
