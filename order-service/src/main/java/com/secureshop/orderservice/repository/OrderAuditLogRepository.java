package com.secureshop.orderservice.repository;

import com.secureshop.orderservice.domain.OrderAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface OrderAuditLogRepository extends JpaRepository<OrderAuditLog, UUID> {

    List<OrderAuditLog> findByOrderIdOrderByCreatedAtAsc(UUID orderId);
}
