package com.secureshop.orderservice.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.util.UUID;

@JsonIgnoreProperties(ignoreUnknown = true)
public record InternalProductDto(
        UUID id,
        String sku,
        String nombre,
        @JsonProperty("precio_venta") BigDecimal precioVenta,
        int stock,
        @JsonProperty("stock_minimo") Integer stockMinimo,
        boolean estado
) {}
