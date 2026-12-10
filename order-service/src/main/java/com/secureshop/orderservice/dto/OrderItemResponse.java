package com.secureshop.orderservice.dto;

import com.secureshop.orderservice.domain.OrderItem;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.UUID;

@Schema(description = "Detalle e instantánea inmutable (snapshot) de una línea de producto dentro de una orden")
public record OrderItemResponse(
        @Schema(description = "UUID de la línea de detalle en MySQL")
        UUID id,

        @Schema(description = "UUID lógico externo del producto en Product Service")
        UUID productId,

        @Schema(description = "Nombre del producto capturado en snapshot al momento de la compra", example = "Laptop Lenovo ThinkPad")
        String productName,

        @Schema(description = "SKU del producto capturado en snapshot", example = "PROD-001")
        String productSku,

        @Schema(description = "Precio unitario autoritativo capturado en snapshot", example = "1200.00")
        BigDecimal unitPrice,

        @Schema(description = "Cantidad comprada", example = "2")
        Integer quantity,

        @Schema(description = "Subtotal calculado (unitPrice * quantity)", example = "2400.00")
        BigDecimal subtotal
) {
    public static OrderItemResponse fromEntity(OrderItem item) {
        return new OrderItemResponse(
                item.getId(),
                item.getProductId(),
                item.getProductName(),
                item.getProductSku(),
                item.getUnitPrice(),
                item.getQuantity(),
                item.getSubtotal()
        );
    }
}
