# Guía Completa de Pruebas en Postman — SecureShop

Esta guía detalla paso a paso cómo verificar toda la arquitectura de microservicios de **SecureShop** (**API Gateway + User Service + Product Service + Order Service**) utilizando **Postman**, incluyendo tanto las pruebas funcionales como las pruebas de **Software Seguro** (JWT, RBAC, BOLA/IDOR, prevención de manipulación de precios y aislamiento de rutas internas).

---

## 1. Requisitos Previos

Asegúrate de que los 7 contenedores estén levantados y en estado `healthy`:

```bash
docker compose up -d
docker compose ps
```

> **Importante:** Todas las peticiones externas deben enviarse al **API Gateway** en `http://localhost:8080`, que es el punto único de entrada de la arquitectura.

---

## 2. Importación Rápida en Postman (Opcional pero Recomendado)

En este repositorio ya cuentas con la colección oficial lista para importar con variables automáticas:
- **Archivo:** `docs/SecureShop.postman_collection.json`

### Pasos para importarla:
1. Abre **Postman**.
2. Haz clic en el botón **Import** (esquina superior izquierda).
3. Arrastra o selecciona el archivo `docs/SecureShop.postman_collection.json`.
4. La colección incluye scripts automáticos (`Post-response`) que guardan los tokens (`{{token_cliente}}`, `{{token_admin}}`, `{{token_otro_cliente}}`), el `{{product_id}}` y el `{{order_id}}` automáticamente al ejecutar los pasos en orden.

Si prefieres crear y probar cada petición manualmente en Postman, sigue los pasos detallados a continuación.

---

## 3. Configuración Manual de Variables en Postman (Si pruebas desde cero)

1. En Postman ve a **Environments** -> **Create Environment** y nómbralo `SecureShop Local`.
2. Crea la variable:
   - `baseUrl` = `http://localhost:8080`
3. Selecciona el entorno `SecureShop Local` en el selector superior derecho.

> **Cómo enviar el Token JWT en Postman:**
> En cada petición protegida, abre la pestaña **Authorization**, en **Auth Type** selecciona **`Bearer Token`** y pega el `accessToken` en el campo **Token**.

---

## 4. Paso a Paso de las Pruebas en Postman

### FASE 1: Disponibilidad y Aislamiento en el API Gateway

#### 1.1 Verificar salud de todos los servicios
Ejecuta las siguientes 4 peticiones **`GET`** (sin autenticación):

| Servicio verificado | Método | URL | Respuesta esperada |
|---|---|---|---|
| API Gateway (Nginx) | `GET` | `http://localhost:8080/health` | `200 OK` -> `{"status":"ok","service":"api-gateway"}` |
| User Service (NestJS) | `GET` | `http://localhost:8080/health/users` | `200 OK` -> `{"status":"ok","service":"user-service",...}` |
| Product Service (FastAPI) | `GET` | `http://localhost:8080/health/products` | `200 OK` -> `{"status":"ok","service":"product-service"}` |
| Order Service (Spring Boot) | `GET` | `http://localhost:8080/health/orders` | `200 OK` -> `{"status":"ok","service":"order-service",...}` |

> En la pestaña **Headers** de la respuesta podrás verificar además las cabeceras de seguridad inyectadas: `X-Request-Id`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY` y `Content-Security-Policy`.

#### 1.2 [Prueba de Seguridad] Verificar bloqueo de endpoints internos
Los endpoints `/api/v1/internal/users/{id}` y `/api/v1/internal/products/{id}` existen exclusivamente para la orquestación interna de `Order Service` dentro de la red de Docker.
- **Método:** `GET`
- **URL:** `http://localhost:8080/api/v1/internal/users/00000000-0000-0000-0000-000000000000`
- **Resultado esperado:** **`403 Forbidden`**
  ```json
  {
    "statusCode": 403,
    "message": "Acceso externo denegado a rutas internas entre microservicios",
    "requestId": "..."
  }
  ```

---

### FASE 2: Autenticación y Gestión de Sesión (`User Service`)

Usuarios sembrados disponibles para pruebas (contraseña para todos: `ClaveSegura2026!`):
- `mgomez` -> Rol `CLIENTE`
- `lcastro` -> Rol `CLIENTE` (útil para probar aislamiento entre clientes)
- `amendoza` -> Rol `OPERADOR`
- `jperez` -> Rol `ADMIN`

#### 2.1 Iniciar sesión como `CLIENTE` (`mgomez`)
- **Método:** `POST`
- **URL:** `http://localhost:8080/api/v1/auth/login`
- **Pestaña Body:** selecciona **`raw`** y tipo **`JSON`**:
  ```json
  {
    "identifier": "mgomez",
    "password": "ClaveSegura2026!"
  }
  ```
- **Resultado esperado:** **`200 OK`**. Copia el valor de `"accessToken"` (lo llamaremos `TOKEN_CLIENTE`).

#### 2.2 Iniciar sesión como `ADMIN` (`jperez`)
- **Método:** `POST`
- **URL:** `http://localhost:8080/api/v1/auth/login`
- **Body (`raw` -> `JSON`):**
  ```json
  {
    "identifier": "jperez",
    "password": "ClaveSegura2026!"
  }
  ```
- **Resultado esperado:** **`200 OK`**. Copia el valor de `"accessToken"` (lo llamaremos `TOKEN_ADMIN`).

#### 2.3 Validar identidad y roles activos (`/api/v1/auth/me`)
- **Método:** `GET`
- **URL:** `http://localhost:8080/api/v1/auth/me`
- **Authorization:** `Bearer Token` -> `TOKEN_CLIENTE`
- **Resultado esperado:** **`200 OK`** con `userId`, `username`, `email` y `roles: ["CLIENTE"]` consultados en tiempo real desde PostgreSQL (`user_db`).

---

### FASE 3: Catálogo de Productos y Control RBAC (`Product Service`)

#### 3.1 Listar productos disponibles
- **Método:** `GET`
- **URL:** `http://localhost:8080/api/v1/products?page=1&limit=20`
- **Authorization:** `Bearer Token` -> `TOKEN_CLIENTE`
- **Resultado esperado:** **`200 OK`** con los productos sembrados (`PROD-001` Laptop Lenovo, `PROD-002` Mouse Logitech, `PROD-003` Teclado Mecánico, etc.).
- **Acción:** Copia el `"id"` (UUID) de uno de los productos (por ejemplo el de `PROD-001`, con `precio_venta: "1200.00"` y `stock: 10`).

#### 3.2 [Prueba de Seguridad RBAC] Intentar crear producto siendo `CLIENTE`
- **Método:** `POST`
- **URL:** `http://localhost:8080/api/v1/products`
- **Authorization:** `Bearer Token` -> `TOKEN_CLIENTE`
- **Body (`raw` -> `JSON`):**
  ```json
  {
    "sku": "PROD-NO-AUTH",
    "nombre": "Producto no autorizado",
    "precio_venta": 50.00,
    "stock": 5,
    "stock_minimo": 1,
    "estado": true
  }
  ```
- **Resultado esperado:** **`403 Forbidden`** (`"No posee los roles requeridos para realizar esta operación"`). Si cambias el token por `TOKEN_ADMIN` y un SKU nuevo (ej. `PROD-200`), responderá **`201 Created`**.

---

### FASE 4: Creación y Gestión de Pedidos (`Order Service` + MySQL)

#### 4.1 [Prueba de Seguridad] Petición sin Token JWT
- **Método:** `GET`
- **URL:** `http://localhost:8080/api/v1/orders`
- **Authorization:** `No Auth`
- **Resultado esperado:** **`401 Unauthorized`** (`"Se requiere un token de acceso"`).

#### 4.2 Crear un Pedido Válido (Orquestación Síncrona Completa)
Internamente `Order Service (:8001)` validará el JWT en `User Service (:3001)`, comprobará existencia/estado del usuario en `/api/v1/internal/users/{id}`, verificará existencia/estado/stock del producto en `Product Service (:8000)` `/api/v1/internal/products/{id}` y guardará el *snapshot* en MySQL (`order_db`).

- **Método:** `POST`
- **URL:** `http://localhost:8080/api/v1/orders`
- **Authorization:** `Bearer Token` -> `TOKEN_CLIENTE`
- **Body (`raw` -> `JSON`):**
  ```json
  {
    "observations": "Entregar en recepción en horario laboral",
    "items": [
      {
        "productId": "PEGA_AQUI_EL_UUID_DEL_PRODUCTO",
        "quantity": 2
      }
    ]
  }
  ```
- **Resultado esperado:** **`201 Created`**
  ```json
  {
    "id": "UUID_DE_LA_ORDEN",
    "userId": "UUID_DE_MGOMEZ",
    "status": "PENDING",
    "observations": "Entregar en recepción en horario laboral",
    "total": 2400.00,
    "version": 0,
    "createdAt": "...",
    "updatedAt": "...",
    "items": [
      {
        "id": "...",
        "productId": "...",
        "productName": "Laptop Lenovo ThinkPad",
        "productSku": "PROD-001",
        "unitPrice": 1200.00,
        "quantity": 2,
        "subtotal": 2400.00
      }
    ]
  }
  ```
- **Acción:** Copia el `"id"` de la orden creada (`UUID_DE_LA_ORDEN`).

#### 4.3 Listar y Consultar el Pedido Creado
1. **Listar pedidos paginados:**
   - `GET` `http://localhost:8080/api/v1/orders?page=1&limit=20`
   - **Authorization:** `Bearer Token` -> `TOKEN_CLIENTE`
   - **Resultado:** `200 OK` (devuelve únicamente las órdenes de `mgomez` junto con `meta: { page, limit, total, totalPages }`).
2. **Consultar detalle por UUID:**
   - `GET` `http://localhost:8080/api/v1/orders/UUID_DE_LA_ORDEN`
   - **Authorization:** `Bearer Token` -> `TOKEN_CLIENTE`
   - **Resultado:** `200 OK`.

---

### FASE 5: Pruebas Avanzadas de Seguridad y Reglas de Negocio en Órdenes

#### 5.1 [Seguridad BOLA / IDOR] Impedir que un cliente vea órdenes de otro cliente
1. Haz login (`POST /api/v1/auth/login`) con `"identifier": "lcastro"` y `"password": "ClaveSegura2026!"` y copia su token (`TOKEN_OTRO_CLIENTE`).
2. Intenta consultar la orden de `mgomez`:
   - **Método:** `GET`
   - **URL:** `http://localhost:8080/api/v1/orders/UUID_DE_LA_ORDEN`
   - **Authorization:** `Bearer Token` -> `TOKEN_OTRO_CLIENTE`
3. **Resultado esperado:** **`403 Forbidden`** (`"No tiene permisos para consultar esta orden"`).

#### 5.2 [Seguridad Integridad / Mass Assignment] Intentar enviar un precio adulterado
- **Método:** `POST`
- **URL:** `http://localhost:8080/api/v1/orders`
- **Authorization:** `Bearer Token` -> `TOKEN_CLIENTE`
- **Body (`raw` -> `JSON`):**
  ```json
  {
    "observations": "Intento de alterar precio desde el cliente",
    "items": [
      {
        "productId": "PEGA_AQUI_EL_UUID_DEL_PRODUCTO",
        "quantity": 1,
        "unitPrice": 0.01
      }
    ]
  }
  ```
- **Resultado esperado:** **`400 Bad Request`** (`"Propiedad no permitida en la solicitud: unitPrice"`). El servidor rechaza campos no declarados y toma el precio exclusivamente desde `Product Service`.

#### 5.3 [Regla de Negocio] Validar stock insuficiente
- **Método:** `POST`
- **URL:** `http://localhost:8080/api/v1/orders`
- **Authorization:** `Bearer Token` -> `TOKEN_CLIENTE`
- **Body (`raw` -> `JSON`):** envía `"quantity": 999`.
- **Resultado esperado:** **`409 Conflict`** indicando el stock disponible frente al solicitado.

#### 5.4 Transición de Estado y Control de Concurrencia (`version`) como `ADMIN`
- **Método:** `PATCH`
- **URL:** `http://localhost:8080/api/v1/orders/UUID_DE_LA_ORDEN/status`
- **Authorization:** `Bearer Token` -> `TOKEN_ADMIN`
- **Body (`raw` -> `JSON`):**
  ```json
  {
    "status": "CONFIRMED",
    "observations": "Pago verificado por administración"
  }
  ```
- **Resultado esperado:** **`200 OK`**. Observa que `"status"` pasa a `"CONFIRMED"` y `"version"` aumenta automáticamente de `0` a `1` (control de concurrencia optimista en MySQL).

#### 5.5 Revocación inmediata de sesión entre microservicios (`Logout`)
1. Ejecuta `POST` `http://localhost:8080/api/v1/auth/logout` con `Authorization: Bearer TOKEN_CLIENTE` -> devuelve **`204 No Content`** e incrementa `token_version` en PostgreSQL.
2. Vuelve a intentar `GET` `http://localhost:8080/api/v1/orders` o `GET` `http://localhost:8080/api/v1/products` con ese mismo `TOKEN_CLIENTE`.
3. **Resultado esperado:** **`401 Unauthorized`** de forma inmediata en todos los microservicios, aunque el tiempo de expiración del JWT aún no haya vencido.
