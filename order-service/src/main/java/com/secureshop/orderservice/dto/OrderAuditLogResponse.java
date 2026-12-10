package com.secureshop.orderservice.dto;

import com.secureshop.orderservice.domain.OrderAuditLog;
import com.secureshop.orderservice.domain.OrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.UUID;

@Schema(description = "Registro inmutable de la bitácora de auditoría de una orden [STRIDE - R3]")
public record OrderAuditLogResponse(
        @Schema(description = "UUID del evento de auditoría")
        UUID id,

        @Schema(description = "UUID de la orden auditada")
        UUID orderId,

        @Schema(description = "Acción registrada", example = "ORDER_STATUS_UPDATED")
        String action,

        @Schema(description = "Estado previo de la orden (null al crearse)", nullable = true)
        OrderStatus previousStatus,

        @Schema(description = "Nuevo estado resultante", example = "CONFIRMED")
        OrderStatus newStatus,

        @Schema(description = "UUID del usuario autenticado que ejecutó la acción")
        UUID actorUserId,

        @Schema(description = "Username del usuario que ejecutó la acción", example = "jperez")
        String actorUsername,

        @Schema(description = "Identificador de correlación X-Request-Id de la petición")
        String requestId,

        @Schema(description = "Resumen descriptivo del evento")
        String details,

        @Schema(description = "Fecha y hora exacta del evento")
        LocalDateTime createdAt
) {
    public static OrderAuditLogResponse fromEntity(OrderAuditLog entity) {
        return new OrderAuditLogResponse(
                entity.getId(),
                entity.getOrderId(),
                entity.getAction(),
                entity.getPreviousStatus(),
                entity.getNewStatus(),
                entity.getActorUserId(),
                entity.getActorUsername(),
                entity.getRequestId(),
                entity.getDetails(),
                entity.getCreatedAt()
        );
    }
}
