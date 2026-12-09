package com.secureshop.orderservice.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.UUID;

@JsonIgnoreProperties(ignoreUnknown = true)
public record InternalUserDto(
        UUID id,
        String username,
        boolean estado
) {}
