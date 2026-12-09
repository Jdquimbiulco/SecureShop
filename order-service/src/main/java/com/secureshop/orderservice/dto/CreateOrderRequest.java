package com.secureshop.orderservice.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record CreateOrderRequest(
        UUID userId,

        @Size(max = 500, message = "observations no puede exceder los 500 caracteres")
        String observations,

        @NotEmpty(message = "La orden debe contener al menos un producto")
        @Size(max = 50, message = "La orden no puede contener más de 50 líneas de productos")
        List<@Valid CreateOrderItemRequest> items
) {}
