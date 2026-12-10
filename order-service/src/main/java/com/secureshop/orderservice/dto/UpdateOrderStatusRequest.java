package com.secureshop.orderservice.dto;

import com.secureshop.orderservice.domain.OrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(description = "Solicitud de cambio de estado de una orden existente")
public record UpdateOrderStatusRequest(
        @Schema(
                description = "Nuevo estado destino (PENDING -> CONFIRMED/CANCELLED; CONFIRMED -> COMPLETED/CANCELLED). Un CLIENTE solo puede usar CANCELLED.",
                example = "CONFIRMED"
        )
        @NotNull(message = "status es obligatorio")
        OrderStatus status,

        @Schema(
                description = "Comentario u observación opcional asociada al cambio de estado (sin etiquetas HTML)",
                example = "Pago verificado y pedido confirmado",
                maxLength = 500,
                nullable = true
        )
        @Size(max = 500, message = "observations no puede exceder los 500 caracteres")
        @Pattern(
                regexp = "^[^<>\\p{Cntrl}]*$",
                message = "observations contiene etiquetas HTML o caracteres de control no permitidos"
        )
        String observations
) {}
