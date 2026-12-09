package com.secureshop.orderservice.dto;

import java.util.List;

public record PaginatedResponse<T>(
        List<T> data,
        PaginationMeta meta
) {
    public record PaginationMeta(
            int page,
            int limit,
            long total,
            int totalPages
    ) {}
}
