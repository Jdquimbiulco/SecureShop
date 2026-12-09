# Order Service - SecureShop

Microservicio de gestión y orquestación de órdenes desarrollado con **Spring Boot 3.4 (Java 21) + Spring Data JPA + MySQL 8.4**.

## Responsabilidades
- Crear pedidos (`POST /api/v1/orders`) orquestando validación síncrona:
  1. Autenticación remota contra `User Service` (`GET /api/v1/auth/me`).
  2. Validación de existencia y estado del usuario (`GET /api/v1/internal/users/{id}`).
  3. Validación de existencia, estado, stock y captura de *snapshot* (nombre, SKU y precio autoritativo) desde `Product Service` (`GET /api/v1/internal/products/{id}`).
  4. Persistencia transaccional en MySQL (`orders` y `order_items`) con control de concurrencia optimista (`version`) y restricción `UNIQUE(order_id, product_id)`.
- Consultar pedido por UUID (`GET /api/v1/orders/{id}`) con protección BOLA/IDOR.
- Listar pedidos paginados (`GET /api/v1/orders?page=1&limit=20`).
- Actualizar estado (`PATCH /api/v1/orders/{id}/status`) y eliminación lógica (`DELETE /api/v1/orders/{id}`).

## URLs en desarrollo
- **API Base:** `http://localhost:8001/api/v1/orders`
- **Health:** `http://localhost:8001/health`
- **Swagger UI:** `http://localhost:8001/docs`
