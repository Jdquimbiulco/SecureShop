package com.secureshop.orderservice.repository;

import com.secureshop.orderservice.domain.Order;
import com.secureshop.orderservice.domain.OrderStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderRepository extends JpaRepository<Order, UUID> {

    @Query("""
            SELECT DISTINCT o FROM Order o
            LEFT JOIN FETCH o.items
            WHERE o.id = :id AND o.deletedAt IS NULL
            """)
    Optional<Order> findActiveByIdWithItems(@Param("id") UUID id);

    @Query(
            value = """
                    SELECT o.id FROM Order o
                    WHERE o.deletedAt IS NULL
                      AND (:userId IS NULL OR o.userId = :userId)
                      AND (:status IS NULL OR o.status = :status)
                    """,
            countQuery = """
                    SELECT COUNT(o) FROM Order o
                    WHERE o.deletedAt IS NULL
                      AND (:userId IS NULL OR o.userId = :userId)
                      AND (:status IS NULL OR o.status = :status)
                    """
    )
    Page<UUID> findActiveOrderIds(
            @Param("userId") UUID userId,
            @Param("status") OrderStatus status,
            Pageable pageable
    );

    @Query("""
            SELECT DISTINCT o FROM Order o
            LEFT JOIN FETCH o.items
            WHERE o.id IN :ids
            ORDER BY o.createdAt DESC
            """)
    List<Order> findAllByIdsWithItems(@Param("ids") List<UUID> ids);
}
