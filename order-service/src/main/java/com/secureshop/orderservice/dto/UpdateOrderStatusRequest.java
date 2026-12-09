package com.secureshop.orderservice.dto;

import com.secureshop.orderservice.domain.OrderStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateOrderStatusRequest(
        @NotNull(message = "status es obligatorio")
        OrderStatus status,

        @Size(max = 500, message = "observations no puede exceder los 500 caracteres")
        String observations
) {}
