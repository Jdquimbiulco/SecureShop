package com.secureshop.orderservice.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record CreateOrderItemRequest(
        @NotNull(message = "productId es obligatorio")
        UUID productId,

        @NotNull(message = "quantity es obligatorio")
        @Min(value = 1, message = "quantity debe ser al menos 1")
        @Max(value = 1000, message = "quantity no puede superar 1000 unidades por línea")
        Integer quantity
) {}
