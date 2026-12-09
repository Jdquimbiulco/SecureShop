# SecureShop - Plataforma de Microservicios Seguros

Plataforma de comercio electrónico orientada a microservicios (**Software Seguro**), integrada con **API Gateway**, bases de datos independientes por dominio (*Database-per-Service*) y validación síncrona de referencias externas sin acoplamiento físico entre motores relacionales.

---

## 1. Arquitectura de la Solución

```text
Clientes (Web / Móvil)
        │
        │  HTTP REST (:8080)
        ▼
┌───────────────────────────────────────────────────────────┐
│                    API Gateway (Nginx)                    │
│  Enrutamiento • CORS • Rate Limiting • Logging • Headers  │
│  Bloqueo externo de rutas internas (/api/v1/internal/*)   │
└───────────┬───────────────────────┬───────────────────────┘
            │                       │                       │
            ▼                       ▼                       ▼
┌───────────────────────┐ ┌───────────────────────┐ ┌───────────────────────┐
│     User Service      │ │    Product Service    │ │     Order Service     │
│    NestJS (:3001)     │ │    FastAPI (:8000)    │ │  Spring Boot (:8001)  │
└───────────┬───────────┘ └───────────┬───────────┘ └───────────┬───────────┘
            │                         │                         │
            ▼                         ▼                         ▼
┌───────────────────────┐ ┌───────────────────────┐ ┌───────────────────────┐
│  PostgreSQL Usuarios  │ │ PostgreSQL Productos  │ │     MySQL Órdenes     │
│   user_db (:5432)     │ │  product_db (:5433*)  │ │   order_db (:3306)    │
└───────────────────────┘ └───────────────────────┘ └───────────────────────┘
```
*\*Nota: En la red interna de Docker ambos PostgreSQL escuchan en `:5432`; hacia el host `product_db` se expone en `127.0.0.1:5433` para evitar colisión de puertos locales.*

### Flujo de Creación de una Orden (Orquestación en `Order Service`)
1. El cliente autenticado envía `POST /api/v1/orders` con `Authorization: Bearer <JWT>` al **API Gateway (`:8080`)**.
2. El Gateway aplica *rate limiting*, trazabilidad (`X-Request-Id`) y redirige a **Order Service (`:8001`)**.
3. **Order Service** introspecciona el token contra `User Service` (`GET /api/v1/auth/me`) y valida existencia y estado activo del usuario mediante `GET /api/v1/internal/users/{id}`.
4. **Order Service** valida cada producto contra `Product Service` (`GET /api/v1/internal/products/{id}`): existencia, estado activo, stock disponible (`stock >= quantity`) y toma un **snapshot inmutable** del nombre, SKU y precio de venta autoritativo.
5. Si todas las validaciones son exitosas, registra transaccionalmente la cabecera `orders` y el detalle `order_items` en **MySQL (`order_db`)**.

---

## 2. Estructura del Repositorio

```text
SecureShop/
├── api-gateway/        # Nginx (:8080) - Punto de entrada único, CORS, Rate Limit, JSON Logs
├── user-service/       # NestJS + TypeORM + Argon2id + JWT (:3001) -> PostgreSQL (user_db)
├── product-service/    # FastAPI + SQLAlchemy (:8000) -> PostgreSQL (product_db)
├── order-service/      # Spring Boot 3.4 / Java 21 + JPA (:8001) -> MySQL 8.4 (order_db)
├── docker-compose.yml  # Orquestación completa de los 7 contenedores con healthchecks
└── .env.example        # Plantilla de variables de entorno
```

---

## 3. Modelo de Datos de Order Service (MySQL `order_db`)

- **`orders`**:
  - `id` (`CHAR(36)`, PK UUID)
  - `user_id` (`CHAR(36)`, UUID lógico externo hacia `users.id`, sin FK física)
  - `status` (`VARCHAR(20)`: `PENDING`, `CONFIRMED`, `COMPLETED`, `CANCELLED`)
  - `observations` (`VARCHAR(500)`, `NULL`)
  - `total` (`DECIMAL(14,2)`)
  - `version` (`INT`, control de concurrencia optimista `@Version`)
  - `created_at`, `updated_at`, `deleted_at` (`DATETIME(6)`, eliminación lógica)
- **`order_items`**:
  - `id` (`CHAR(36)`, PK UUID)
  - `order_id` (`CHAR(36)`, FK real hacia `orders.id`)
  - `product_id` (`CHAR(36)`, UUID lógico externo hacia `products.id`, sin FK física)
  - `product_name` (`VARCHAR(150)`, snapshot)
  - `product_sku` (`VARCHAR(50)`, snapshot)
  - `unit_price` (`DECIMAL(14,2)`, snapshot)
  - `quantity` (`INT`)
  - `subtotal` (`DECIMAL(14,2)`, `unit_price * quantity`)
  - Restricción única: `UNIQUE(order_id, product_id)`

---

## 4. Puesta en Marcha con Docker Compose

```bash
# 1. (Opcional) Crear archivo .env a partir de la plantilla
cp .env.example .env

# 2. Construir y levantar toda la arquitectura (con siembra inicial automática)
docker compose up --build -d

# 3. Verificar estado de los servicios
docker compose ps
```

### Usuarios Sembrados Automáticamente (`ENABLE_SEED=true`)

| Usuario | Contraseña | Roles |
|---|---|---|
| `jperez` | `ClaveSegura2026!` | `ADMIN` |
| `amendoza` | `ClaveSegura2026!` | `OPERADOR` |
| `cvega` | `ClaveSegura2026!` | `CLIENTE`, `OPERADOR` |
| `mgomez` | `ClaveSegura2026!` | `CLIENTE` |
| `lcastro` | `ClaveSegura2026!` | `CLIENTE` |

---

## 5. Endpoints Principales (Vía API Gateway `:8080`)

### Salud y Documentación OpenAPI
- Gateway Health: `GET http://localhost:8080/health`
- Salud por servicio vía Gateway: `/health/users`, `/health/products`, `/health/orders`
- Swagger `User Service`: `http://localhost:3001/docs`
- Swagger `Product Service`: `http://localhost:8000/docs`
- Swagger `Order Service`: `http://localhost:8001/docs`

### Flujo de Prueba Rápido (cURL)

**1. Iniciar sesión (obtener JWT):**
```bash
curl -s -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"identifier":"mgomez","password":"ClaveSegura2026!"}'
```

**2. Listar productos disponibles:**
```bash
curl -s http://localhost:8080/api/v1/products \
  -H "Authorization: Bearer <ACCESS_TOKEN>"
```

**3. Crear una orden:**
```bash
curl -s -X POST http://localhost:8080/api/v1/orders \
  -H "Authorization: Bearer <ACCESS_TOKEN>" \
  -H "Content-Type: application/json" \
  -d '{
    "observations": "Entregar en horario de oficina",
    "items": [
      {
        "productId": "<UUID_DEL_PRODUCTO>",
        "quantity": 2
      }
    ]
  }'
```

**4. Listar y consultar órdenes:**
```bash
curl -s "http://localhost:8080/api/v1/orders?page=1&limit=20" \
  -H "Authorization: Bearer <ACCESS_TOKEN>"

curl -s "http://localhost:8080/api/v1/orders/<UUID_DE_LA_ORDEN>" \
  -H "Authorization: Bearer <ACCESS_TOKEN>"
```

---

## 6. Controles de Seguridad Implementados (Secure by Design)

- **Sin secreto JWT compartido**: únicamente `User Service` firma y verifica criptográficamente el JWT; `Product Service` y `Order Service` validan sesión y roles en tiempo real vía `/api/v1/auth/me` (*fail-closed* `503` ante indisponibilidad y revocación inmediata tras `logout` con `token_version`).
- **Prevención de BOLA / IDOR**: un `CLIENTE` solo puede crear, listar, consultar o cancelar sus propios pedidos; `ADMIN` y `OPERADOR` disponen de visibilidad operativa según RBAC.
- **Integridad de Precios**: el cliente solo envía `{ productId, quantity }`; el precio unitario, nombre y SKU se toman exclusivamente desde `Product Service`.
- **Aislamiento de Endpoints Internos**: `/api/v1/internal/users/{id}` y `/api/v1/internal/products/{id}` están bloqueados (`403`) en el API Gateway y exponen únicamente los campos mínimos requeridos sin filtrar PII.
- **Validación Estricta y Límites**: rechazo de propiedades JSON no declaradas, paginación acotada (`limit <= 100`), encabezados de seguridad HTTP, correlación `X-Request-Id` y contenedores sin privilegios `root`.
