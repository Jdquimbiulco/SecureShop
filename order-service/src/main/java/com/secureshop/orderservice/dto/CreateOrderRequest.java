package com.secureshop.orderservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/**
 * [STRIDE - T1 (Mass Assignment), T3 (Inyección HTML/Control), D2 (Límites)]
 * Módulo: order-service/.../dto/CreateOrderRequest.java
 */
@Schema(description = "Solicitud para crear un nuevo pedido. Rechaza cualquier propiedad JSON no declarada (ej. unitPrice o total).")
public record CreateOrderRequest(
        @Schema(
                description = "UUID opcional del usuario comprador. Si se omite se usa el titular del JWT; un CLIENTE solo puede indicar su propio UUID [STRIDE - S3].",
                nullable = true
        )
        UUID userId,

        @Schema(
                description = "Observaciones opcionales de entrega (máx. 500 caracteres, sin etiquetas HTML ni caracteres de control [STRIDE - T3])",
                example = "Entregar en recepción en horario de oficina",
                maxLength = 500,
                nullable = true
        )
        @Size(max = 500, message = "observations no puede exceder los 500 caracteres")
        @Pattern(
                regexp = "^[^<>\\p{Cntrl}]*$",
                message = "observations contiene etiquetas HTML o caracteres de control no permitidos"
        )
        String observations,

        @Schema(description = "Lista de productos y cantidades del pedido (1 a 50 líneas sin productos duplicados)")
        @NotEmpty(message = "La orden debe contener al menos un producto")
        @Size(max = 50, message = "La orden no puede contener más de 50 líneas de productos")
        List<@Valid CreateOrderItemRequest> items
) {}
