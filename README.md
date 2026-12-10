# SecureShop — Plataforma de Microservicios con Desarrollo Seguro (STRIDE + Zero Trust)

Proyecto de evaluación conjunta de **Software Seguro** centrado en el desarrollo, aseguramiento y verificación integral del microservicio de **Órdenes (`Order Service`)** integrado con **API Gateway**, **User Service** y **Product Service** bajo los marcos **Microsoft STRIDE**, **MITRE CWE**, **NIST SP 800-207 (Zero Trust Architecture)** y **NIST SP 800-218 (SSDF)**.

---

## 1. Integrantes del Equipo y Aportes

| Integrante | Usuario / Contacto | Aportes Técnicos en el Proyecto |
|---|---|---|
| **Juan Diego Quimbiulco Carrión** | `@Jdquimbiulco` (`juandiegoq21@gmail.com`) | Diseño e implementación de `Order Service` en Spring Boot 3.4 / Java 21, esquema MySQL 8.4 con restricciones `CHECK`/`UNIQUE`/`FK` y mínimo privilegio (`order_user`), bitácora inmutable `order_audit_logs`, integración con `API Gateway` y `compose.yaml`. |
| **Pablo Zurita** | `@zurupe(pablozurita.jr@outlook.com` | Modelado de amenazas STRIDE (24 escenarios con asociación CWE), integración de endpoints internos S2S (`X-Internal-Api-Key` en tiempo constante) en `User Service` y `Product Service`, seeds coherentes entre microservicios, colecciones Postman/Thunder Client y suite Shift-Left de pruebas automatizadas. |

---

## 2. Arquitectura y Estructura del Repositorio

```text
SecureShop/
├── compose.yaml                # Orquestación reproducible de los 7 contenedores y healthchecks
├── .env.example                # Plantilla de variables con valores exclusivamente de demostración
├── STRIDE.md                   # Modelado formal STRIDE (24 amenazas, 8 columnas, CWEs, sin diagramas)
├── api-gateway/                # Nginx (:8080) - CORS, Rate Limit, Security Headers, bloqueo /internal/*
├── user-service/               # NestJS (:3001) + PostgreSQL user_db (:5432) - Argon2id, JWT, RBAC, Seed
├── product-service/            # FastAPI (:8000) + PostgreSQL product_db (:5433->5432) - Catálogo y Seed
├── order-service/              # Spring Boot 3.4 (:8001) + MySQL 8.4 order_db (:3306)
│   ├── db/init/01-schema-and-privileges.sql  # PK, FK, NOT NULL, UNIQUE, CHECK y Mínimo Privilegio SQL
│   ├── seed/seed_orders.py     # Script manual e idempotente de seed de órdenes coherentes
│   └── src/
│       ├── main/java/com/secureshop/orderservice/  # Código fuente comentado con referencias [STRIDE]
│       └── test/java/com/secureshop/orderservice/  # Pruebas Shift-Left (seguridad, SQL constraints, rollback)
├── scripts/
│   └── verify_e2e.py           # Verificación automatizada E2E, STRIDE, restricciones MySQL y mínimo privilegio
├── docs/
│   ├── Evidencias_Pruebas.md   # Registro reproducible de resultados y evidencias de pruebas
│   ├── Guia_Pruebas_Postman.md # Guía paso a paso para Postman
│   ├── Guia_Pruebas_ThunderClient.md # Guía paso a paso de las 24 pruebas STRIDE
│   ├── postman-collection_SecureShop.json # 35 peticiones STRIDE en formato Postman 2.1.0 (importable en Thunder Client)
│   ├── SecureShop.postman_collection.json
│   └── thunder-collection_SecureShop.json
└── .github/workflows/
    └── shift-left-ci.yml       # Pipeline CI Shift-Left ejecutado antes de integrar cambios
```

---

## 3. Levantar el Entorno y Ejecutar los Seeds desde una Base Vacía

### 3.1 Arranque completo con siembra automática en orden (`ENABLE_SEED=true`)
Desde una instalación limpia o tras limpiar volúmenes previos:

```bash
# 1. (Opcional) Partir de una base de datos completamente vacía
docker compose down -v

# 2. (Opcional) Copiar plantilla de variables de demostración (.env está excluido por .gitignore)
cp .env.example .env

# 3. Construir imágenes (ejecuta pruebas JUnit Shift-Left durante el build) y levantar los 7 contenedores
docker compose up --build -d

# 4. Comprobar que los 7 contenedores estén en estado Up (healthy)
docker compose ps
```

### 3.2 Orden de ejecución de los Seeds y comandos manuales
Cuando `ENABLE_SEED=true` (valor por defecto en `compose.yaml`), Docker respeta estrictamente el orden mediante `depends_on: condition: service_healthy`. Si deseas iniciar con `ENABLE_SEED=false` y ejecutar cada *seed* manualmente desde una base vacía, el orden obligatorio es:

1. **Primero — `User Service` (`user_db`):** Crea los roles (`ADMIN`, `OPERADOR`, `CLIENTE`) y los 5 usuarios de demostración.
   ```bash
   docker exec secureshop-user-service node dist/database/seed.js
   ```
2. **Segundo — `Product Service` (`product_db`):** Crea las 5 categorías, los 5 productos (`PROD-001`..`PROD-005`) y sus relaciones.
   ```bash
   docker exec secureshop-product-service python -m app.db.seed
   ```
3. **Tercero — `Order Service` (`order_db`):** Autentica los usuarios sembrados, consulta los UUID reales de los productos en `Product Service` y registra **3 órdenes coherentes** (`PENDING`, `CONFIRMED` y `COMPLETED`) con sus ítems (*snapshots*) y eventos en `order_audit_logs`.
   ```bash
   python3 order-service/seed/seed_orders.py
   ```

### 3.3 Credenciales Exclusivamente de Demostración

| Usuario (`identifier`) | Contraseña de Demostración | Roles Asignados | Uso Recomendado en Pruebas |
|---|---|---|---|
| `jperez` | `ClaveSegura2026!` | `ADMIN` | Confirmar/completar órdenes, ver bitácora `/audit`, borrado lógico `DELETE`. |
| `amendoza` | `ClaveSegura2026!` | `OPERADOR` | Gestión operativa de catálogo, listado global de órdenes y auditoría. |
| `cvega` | `ClaveSegura2026!` | `CLIENTE`, `OPERADOR` | Pruebas de usuario con múltiples roles activos. |
| `mgomez` | `ClaveSegura2026!` | `CLIENTE` | Creación y consulta de órdenes propias. |
| `lcastro` | `ClaveSegura2026!` | `CLIENTE` | Creación y consulta de órdenes propias. |

---

## 4. Operaciones, Roles Autorizados y Reglas de Acceso de `Order Service`

Todas las operaciones se consumen a través del **API Gateway (`http://localhost:8080`)**:

| Método y Ruta | Roles Autorizados | Regla de Acceso a la Orden (Zero Trust / BOLA / BFLA) |
|---|---|---|
| `POST /api/v1/orders` | `ADMIN`, `OPERADOR`, `CLIENTE` | Un `CLIENTE` solo puede crear órdenes para su propio `userId` verificado en el JWT (`403` si intenta indicar otro `userId`). `ADMIN`/`OPERADOR` pueden especificar cualquier `userId` activo. |
| `GET /api/v1/orders?page=1&limit=20` | `ADMIN`, `OPERADOR`, `CLIENTE` | `CLIENTE` recibe exclusivamente sus propias órdenes (`403` si filtra por otro `userId`). `ADMIN`/`OPERADOR` listan todas las órdenes no eliminadas (`limit <= 100`). |
| `GET /api/v1/orders/{orderId}` | `ADMIN`, `OPERADOR`, `CLIENTE` | `CLIENTE` solo accede si `order.userId == currentUser.userId` (`403` en caso contrario). |
| `PATCH /api/v1/orders/{orderId}/status` | `ADMIN`, `OPERADOR`, `CLIENTE` | `CLIENTE` únicamente puede cancelar (`CANCELLED`) una orden propia en estado `PENDING`. `ADMIN`/`OPERADOR` gestionan `PENDING -> CONFIRMED -> COMPLETED` o `CANCELLED`. |
| `GET /api/v1/orders/{orderId}/audit` | `ADMIN`, `OPERADOR` | Acceso exclusivo a personal operativo/administrativo (`403` para `CLIENTE`). |
| `DELETE /api/v1/orders/{orderId}` | `ADMIN` | Eliminación lógica (`deleted_at = NOW()`) reservada exclusivamente a `ADMIN`. |

### Ejemplos de Solicitudes y Respuestas Esperadas

#### A) Iniciar sesión (`POST /api/v1/auth/login`)
```bash
curl -s -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"identifier":"mgomez","password":"ClaveSegura2026!"}'
```
**Respuesta esperada (`200 OK`):**
```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiIs...",
  "tokenType": "Bearer",
  "expiresIn": 900,
  "user": {
    "id": "46cb2770-a3ed-41ef-b045-77be1ec95907",
    "username": "mgomez",
    "email": "mgomez@example.com",
    "roles": ["CLIENTE"]
  }
}
```

#### B) Crear una orden válida (`POST /api/v1/orders`)
```bash
curl -s -X POST http://localhost:8080/api/v1/orders \
  -H "Authorization: Bearer <ACCESS_TOKEN>" \
  -H "Content-Type: application/json" \
  -d '{
    "observations": "Entregar en recepción principal",
    "items": [
      { "productId": "<UUID_PRODUCTO>", "quantity": 2 }
    ]
  }'
```
**Respuesta esperada (`201 Created`):**
```json
{
  "id": "37cf510c-20a8-4743-b202-bc9360a1dc52",
  "userId": "46cb2770-a3ed-41ef-b045-77be1ec95907",
  "status": "PENDING",
  "observations": "Entregar en recepción principal",
  "total": 2400.00,
  "version": 0,
  "createdAt": "2026-12-10T13:31:00",
  "updatedAt": "2026-12-10T13:31:00",
  "items": [
    {
      "id": "8e19a312-91ba-4f2c-a9f2-77c910a23d01",
      "productId": "<UUID_PRODUCTO>",
      "productName": "Laptop Lenovo ThinkPad",
      "productSku": "PROD-001",
      "unitPrice": 1200.00,
      "quantity": 2,
      "subtotal": 2400.00
    }
  ]
}
```

#### C) Rechazos de seguridad e integridad esperados
- **Sin JWT (`401 Unauthorized`):** `{"statusCode":401,"message":"Se requiere un token de acceso",...}`
- **Orden ajena BOLA o rol insuficiente BFLA (`403 Forbidden`):** `{"statusCode":403,"message":"No tiene permisos para consultar esta orden",...}`
- **Intento de enviar `unitPrice` adulterado o HTML en `observations` (`400 Bad Request`):** `{"statusCode":400,"message":"Propiedad no permitida en la solicitud: unitPrice",...}`
- **Stock insuficiente (`409 Conflict`):** `{"statusCode":409,"message":"Stock insuficiente para 'Laptop Lenovo ThinkPad' (PROD-001)...",...}`
- **Dependencia caída (`503 Service Unavailable` - Fail-Closed):** `{"statusCode":503,"message":"Product Service no está disponible",...}`

---

## 5. Modelado de Amenazas STRIDE y Controles de Seguridad

El análisis formal de amenazas, activos, límites de confianza, asociaciones CWE y controles de mitigación se encuentra documentado en **[STRIDE.md](./STRIDE.md)**.

El documento contiene:

- Arquitectura del sistema y puntos de entrada expuestos.
- Activos críticos de identidad, órdenes, productos y auditoría.
- **24 amenazas** organizadas por las categorías STRIDE: Suplantación (`S`), Manipulación (`T`), Repudio (`R`), Divulgación de información (`I`), Denegación de servicio (`D`) y Elevación de privilegios (`E`).
- Asociación con identificadores **MITRE CWE**.
- Controles implementados, evidencia de código y pruebas esperadas.
- Relación con **NIST SP 800-207** y **NIST SP 800-218 SSDF**.

### Uso del modelado para validar el proyecto

1. Seleccione una amenaza en la [matriz completa de STRIDE](./STRIDE.md#2-matriz-completa-de-amenazas-stride-y-asociación-cwe-24-amenazas).
2. Abra el Swagger correspondiente:
   - [User Service](http://localhost:3001/docs)
   - [Product Service](http://localhost:8000/docs)
   - [Order Service](http://localhost:8001/docs)
3. Inicie sesión en `/api/v1/auth/login`, copie el `accessToken` y úselo con **Authorize** en Swagger.
4. Ejecute la prueba descrita en la columna **Prueba y resultado esperado** del documento STRIDE.
5. Compare el código HTTP, el cuerpo de la respuesta y los encabezados HTTP con el control esperado.
6. Capture la petición y la respuesta de Swagger como evidencia.

Ejemplos representativos:

- **S-03** — Suplantación del propietario al crear una orden para otro usuario.
- **T-01** — Manipulación de precios enviados por el cliente.
- **E-01** — Acceso horizontal BOLA/IDOR a una orden ajena.
- **E-02** — Ejecución de operaciones administrativas por un usuario `CLIENTE`.
- **R-03** — Integridad y trazabilidad de la bitácora de auditoría.
- **D-02** — Limitación de paginación y consumo de recursos.

Para obtener resultados automáticos adicionales:

```bash
python3 scripts/verify_e2e.py
```

Los resultados de Swagger y las pruebas automatizadas deben documentarse en [docs/Evidencias_Pruebas.md](./docs/Evidencias_Pruebas.md).

---

## 6. Ejecución de Pruebas Automatizadas y Documentación Adicional

1. **Suite completa en vivo (E2E + 24 controles STRIDE + Seeds + Restricciones SQL `CHECK`/`UNIQUE`/`FK` + Rollback + Mínimo Privilegio `order_user`):**
   ```bash
   python3 scripts/verify_e2e.py
   ```
2. **Pruebas automatizadas Shift-Left JUnit 5 de `Order Service` (`OrderSecurityAndIntegrityIntegrationTest` y `OrderServiceTest`):**
   Se ejecutan automáticamente durante `docker compose build order-service` (`RUN mvn -B test package`), o de forma aislada con contenedor Maven:
   ```bash
   docker run --rm -v "$PWD/order-service":/app -w /app maven:3.9-eclipse-temurin-21-alpine mvn -B test
   ```
3. **Documentación y Evidencias Adjuntas:**
   - **Modelado STRIDE + CWE:** [STRIDE.md](./STRIDE.md)
   - **Evidencias reproducibles de pruebas:** `docs/Evidencias_Pruebas.md`
   - **Swagger UI interactivo:** User Service (`http://localhost:3001/docs`), Product Service (`http://localhost:8000/docs`), Order Service (`http://localhost:8001/docs`)
   - **Colecciones API:** `docs/postman-collection_SecureShop.json` (35 peticiones STRIDE en formato Postman 2.1.0, importable en Thunder Client y Postman; ver `docs/Guia_Pruebas_ThunderClient.md`), `docs/thunder-collection_SecureShop.json` (formato nativo de Thunder Client) y `docs/SecureShop.postman_collection.json` + `docs/Guia_Pruebas_Postman.md` (flujo funcional en Postman)
