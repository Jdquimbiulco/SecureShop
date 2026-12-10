-- ============================================================================
-- SecureShop - Order Service (MySQL 8.4: order_db)
-- Esquema relacional con restricciones de integridad (PK, FK, NOT NULL, UNIQUE,
-- CHECK) y configuración de Mínimo Privilegio para la cuenta 'order_user'.
-- ============================================================================

USE `order_db`;

CREATE TABLE IF NOT EXISTS `orders` (
    `id`           CHAR(36)       NOT NULL,
    `user_id`      CHAR(36)       NOT NULL,
    `status`       VARCHAR(20)    NOT NULL,
    `observations` VARCHAR(500)   DEFAULT NULL,
    `total`        DECIMAL(14, 2) NOT NULL,
    `version`      INT            NOT NULL DEFAULT 0,
    `created_at`   DATETIME(6)    NOT NULL,
    `updated_at`   DATETIME(6)    NOT NULL,
    `deleted_at`   DATETIME(6)    DEFAULT NULL,
    PRIMARY KEY (`id`),
    KEY `idx_orders_user_id` (`user_id`),
    KEY `idx_orders_status` (`status`),
    KEY `idx_orders_deleted_at` (`deleted_at`),
    CONSTRAINT `chk_orders_total_non_negative` CHECK (`total` >= 0),
    CONSTRAINT `chk_orders_version_non_negative` CHECK (`version` >= 0),
    CONSTRAINT `chk_orders_status_valid` CHECK (`status` IN ('PENDING', 'CONFIRMED', 'COMPLETED', 'CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `order_items` (
    `id`           CHAR(36)       NOT NULL,
    `order_id`     CHAR(36)       NOT NULL,
    `product_id`   CHAR(36)       NOT NULL,
    `product_name` VARCHAR(150)   NOT NULL,
    `product_sku`  VARCHAR(50)    NOT NULL,
    `unit_price`   DECIMAL(14, 2) NOT NULL,
    `quantity`     INT            NOT NULL,
    `subtotal`     DECIMAL(14, 2) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_order_items_order_product` (`order_id`, `product_id`),
    KEY `idx_order_items_product_id` (`product_id`),
    CONSTRAINT `fk_order_items_order` FOREIGN KEY (`order_id`) REFERENCES `orders` (`id`),
    CONSTRAINT `chk_order_items_quantity_positive` CHECK (`quantity` > 0),
    CONSTRAINT `chk_order_items_unit_price_positive` CHECK (`unit_price` > 0),
    CONSTRAINT `chk_order_items_subtotal_positive` CHECK (`subtotal` > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `order_audit_logs` (
    `id`              CHAR(36)     NOT NULL,
    `order_id`        CHAR(36)     NOT NULL,
    `action`          VARCHAR(40)  NOT NULL,
    `previous_status` VARCHAR(20)  DEFAULT NULL,
    `new_status`      VARCHAR(20)  DEFAULT NULL,
    `actor_user_id`   CHAR(36)     NOT NULL,
    `actor_username`  VARCHAR(50)  NOT NULL,
    `request_id`      VARCHAR(64)  DEFAULT NULL,
    `details`         VARCHAR(500) DEFAULT NULL,
    `created_at`      DATETIME(6)  NOT NULL,
    PRIMARY KEY (`id`),
    KEY `idx_order_audit_order_id` (`order_id`),
    KEY `idx_order_audit_actor_id` (`actor_user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- ============================================================================
-- [STRIDE - R-02, R-03, E-04] PRINCIPIO DE MÍNIMO PRIVILEGIO EN BASE DE DATOS
-- Se revocan los permisos amplios otorgados por el entrypoint de MySQL y se
-- asignan únicamente los privilegios DML estrictamente necesarios por tabla:
--  1. orders y order_items: únicamente SELECT, INSERT, UPDATE (obliga soft-delete).
--  2. order_audit_logs: únicamente SELECT, INSERT (bitácora append-only inmutable).
-- ============================================================================
DELETE FROM `mysql`.`db` WHERE `User` = 'order_user';
FLUSH PRIVILEGES;

GRANT SELECT, INSERT, UPDATE ON `order_db`.`orders` TO 'order_user'@'%';
GRANT SELECT, INSERT, UPDATE ON `order_db`.`order_items` TO 'order_user'@'%';
GRANT SELECT, INSERT ON `order_db`.`order_audit_logs` TO 'order_user'@'%';

FLUSH PRIVILEGES;
