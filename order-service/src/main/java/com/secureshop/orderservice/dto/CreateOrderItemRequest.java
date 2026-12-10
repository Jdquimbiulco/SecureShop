package com.secureshop.orderservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

@Schema(description = "Línea de producto solicitada al crear una orden (el precio se obtiene en servidor desde Product Service)")
public record CreateOrderItemRequest(
        @Schema(
                description = "UUID del producto registrado y activo en Product Service",
                example = "fdc3402e-c163-468f-b415-e57c1ab63732"
        )
        @NotNull(message = "productId es obligatorio")
        UUID productId,

        @Schema(
                description = "Cantidad de unidades solicitadas (1 a 1000, sujeta a stock disponible)",
                example = "2",
                minimum = "1",
                maximum = "1000"
        )
        @NotNull(message = "quantity es obligatorio")
        @Min(value = 1, message = "quantity debe ser al menos 1")
        @Max(value = 1000, message = "quantity no puede superar 1000 unidades por línea")
        Integer quantity
) {}
