# Evidencias Reproducibles de Pruebas — SecureShop

Este documento registra las evidencias de ejecución real de las pruebas **Shift-Left** (unitarias, integración, seguridad, restricciones físicas de base de datos y reversión transaccional) y de las pruebas **End-to-End** sobre el ecosistema completo levantado con `compose.yaml` desde una base de datos vacía.

---

## 1. Evidencia de Pruebas Automatizadas Shift-Left (JUnit 5 + Spring Boot Test)

**Archivo de pruebas:**
- `order-service/src/test/java/com/secureshop/orderservice/service/OrderServiceTest.java`
- `order-service/src/test/java/com/secureshop/orderservice/OrderSecurityAndIntegrityIntegrationTest.java`

**Comando ejecutado:**
```bash
docker run --rm -v "$PWD/order-service":/app -w /app maven:3.9-eclipse-temurin-21-alpine mvn -B test
```

**Resultado real observado:**
```text
[INFO] Running com.secureshop.orderservice.service.OrderServiceTest
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 2.165 s -- in com.secureshop.orderservice.service.OrderServiceTest
[INFO] Running com.secureshop.orderservice.OrderSecurityAndIntegrityIntegrationTest
[INFO] Tests run: 5, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 10.92 s -- in com.secureshop.orderservice.OrderSecurityAndIntegrityIntegrationTest
[INFO] Tests run: 8, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

### Cobertura verificada en la suite Shift-Left
1. **Creación válida con aritmética decimal exacta:** Calcula `subtotal` y `total` con `BigDecimal` en servidor y persiste `orders`, `order_items` y `order_audit_logs` en una sola transacción.
2. **Rechazos por falta de autorización (`401` / `403`):** Verifica que peticiones sin JWT, spoofing de `userId` (`S-03`), acceso horizontal BOLA (`E-01`) y escalada BFLA (`E-02`) sean bloqueados manteniendo intacto el conteo de filas en la base de datos.
3. **Rechazos por datos inválidos (`400 Bad Request`):** Rechaza *Mass Assignment* (`unitPrice: 0.01`), cantidades `<= 0`, listas de ítems vacías y etiquetas HTML/XSS en `observations` (`0` filas insertadas).
4. **Aplicación directa de restricciones SQL:** Inserciones directas vía `JdbcTemplate` comprueban que el motor SQL rechaza `total < 0` (`CHECK`), `quantity <= 0` (`CHECK`), `order_id` inexistente (`FOREIGN KEY`) y duplicados `(order_id, product_id)` (`UNIQUE`).
5. **Reversión de transacción ante fallo (`@Transactional` Rollback):** Simula fallo de `Product Service` (`503`) a mitad de una orden multi-ítem y fallo post-flush tras `saveAndFlush(order)`, verificando `0` registros parciales en `orders`, `order_items` y `order_audit_logs`.

---

## 2. Evidencia de Despliegue Reproducible desde Base Vacía y Pruebas E2E / SQL

**Comandos ejecutados:**
```bash
docker compose down -v && docker compose up --build -d
python3 scripts/verify_e2e.py
```

**Resultado real observado:**
```text
========================================================================
   VERIFICACIÓN E2E, STRIDE, SEEDS Y RESTRICCIONES SQL — SECURESHOP
========================================================================

✅ Healthcheck API Gateway (/health) -> HTTP 200
✅ Healthcheck User Service (NestJS) (/health/users) -> HTTP 200
✅ Healthcheck Product Service (FastAPI) (/health/products) -> HTTP 200
✅ Healthcheck Order Service (Spring Boot) (/health/orders) -> HTTP 200
✅ Swagger UI + OpenAPI (User Service — SecureShop API) -> paths=24
✅ Swagger UI + OpenAPI (Product Service — SecureShop API) -> paths=10
✅ Swagger UI + OpenAPI (Order Service — SecureShop API) -> paths=5
✅ [STRIDE T-04/R-01/I-04] X-Request-Id y Security Headers -> clean=stride-trace-001, sanitized=732ff282bbcbc6373fdbb3b2897ecce4
✅ Siembra inicial coherente entre User, Product y Order Service -> órdenes sembradas disponibles=3
✅ [STRIDE S-04/E-04] Bloqueo /internal/* en Gateway y validación X-Internal-Api-Key -> gateway=403, user-direct=403, product-direct=403
✅ [STRIDE I-01] Exclusión de passwordHash en User Service
✅ Rechazos de autorización/validación y verificación de estado intacto en MySQL -> 401=401, S3=403, T1=400, T3=400, qty0=400, D2=400, MySQL counts=(3, 4, 6)
✅ Creación transaccional válida en MySQL (orders + order_items + order_audit_logs) -> orderId=19167ffb-5601-4137-83f8-04d5c619329a, total=2400.0, MySQL counts=(4, 5, 7)
✅ [STRIDE E-01/E-02] Protección BOLA (403) y BFLA (403)
✅ [STRIDE T-02/R-03] Control @Version y bitácora inmutable /audit -> version=1, actions=['ORDER_CREATED', 'ORDER_STATUS_UPDATED']
✅ Aplicación directa de restricciones SQL en MySQL (CHECK, UNIQUE, FK) + BD intacta -> chk_total_denied=True, chk_qty_denied=True, unique_denied=True, fk_denied=True, counts=(4, 5, 8)
✅ Reversión transaccional SQL en MySQL verificando 0 registros parciales -> counts=(4, 5, 8)
✅ [STRIDE E-04/R-02/R-03] Mínimo privilegio en MySQL (order_user sin DELETE/DROP) y contenedor no-root -> order_user DELETE/DROP=DENIED, containerUser=appuser
✅ [STRIDE S-01] Revocación inmediata de JWT tras /auth/logout

🎉 TODAS LAS PRUEBAS FUNCIONALES, STRIDE, RESTRICCIONES SQL Y ROLLBACK PASARON CON ÉXITO.
```
