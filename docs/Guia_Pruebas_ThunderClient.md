# Guía de Pruebas Funcionales y Verificación STRIDE en Thunder Client

Esta guía explica cómo usar **Thunder Client** (junto con la colección lista para importar `docs/thunder-collection_SecureShop.json`) para comprobar tanto el funcionamiento completo de **SecureShop** como las **24 mitigaciones STRIDE** definidas en `STRIDE.md`.

---

## 1. Importar la Colección en Thunder Client

1. Asegúrate de tener los 7 contenedores arriba (`docker compose ps` -> todos `healthy`).
2. En tu editor abre la pestaña de **Thunder Client** (icono del rayo en la barra lateral izquierda).
3. Ve a **Collections** -> menú **`≡`** (arriba a la derecha del panel) -> **Import**.
4. Selecciona el archivo `docs/thunder-collection_SecureShop.json`.

> **Tip para Thunder Client:** En las peticiones protegidas, abre la pestaña **Auth** -> **Bearer** y pega únicamente el `accessToken` (sin escribir la palabra `Bearer`).

---

## 2. Parte A: Verificación Funcional Paso a Paso

### Paso 1 — Salud del Ecosistema (Carpeta `1. Healthchecks`)
Ejecuta las 4 peticiones `GET`:
- `http://localhost:8080/health` (`API Gateway`)
- `http://localhost:8080/health/users` (`User Service`)
- `http://localhost:8080/health/products` (`Product Service`)
- `http://localhost:8080/health/orders` (`Order Service`)
- **Esperado:** Todas devuelven **`200 OK`**.

### Paso 2 — Obtener Tokens JWT (Carpeta `2. Autenticación y Sesión`)
Ejecuta los 3 logins (todos usan contraseña `ClaveSegura2026!`) y guarda sus `accessToken`:
1. `Login CLIENTE (mgomez)` -> guarda su token (`TOKEN_MGOMEZ`).
2. `Login ADMIN (jperez)` -> guarda su token (`TOKEN_ADMIN`).
3. `Login CLIENTE 2 (lcastro)` -> guarda su token (`TOKEN_LCASTRO`).

### Paso 3 — Consultar Productos y Crear una Orden (Carpetas `4` y `5`)
1. Ejecuta `Listar Productos (Catálogo)` con `TOKEN_MGOMEZ` -> **`200 OK`**. Copia el `"id"` (UUID) del primer producto (`PROD-001`).
2. Abre `1. Crear Orden (Orquestación S2S + Snapshot R-04)`, pega ese UUID en `"productId"` y envía con `TOKEN_MGOMEZ`.
   - **Esperado:** **`201 Created`** con `status: "PENDING"`, `version: 0`, `total` calculado en servidor (`2400.00`) y el *snapshot* del producto (`productName`, `productSku`, `unitPrice`). Copia el `"id"` de la orden creada (`UUID_ORDEN_MGOMEZ`).
3. Ejecuta `2. Listar Órdenes (Paginado)` y `3. Consultar Orden por UUID` con `TOKEN_MGOMEZ` -> **`200 OK`**.
4. Ejecuta `4. Actualizar Estado (ADMIN)` con `TOKEN_ADMIN` -> **`200 OK`**, `status: "CONFIRMED"`, `version: 1`.
5. Ejecuta `5. [R-03] Consultar Bitácora Inmutable de Auditoría` con `TOKEN_ADMIN` -> **`200 OK`** mostrando `ORDER_CREATED` y `ORDER_STATUS_UPDATED`.
6. *(Opcional)* Ejecuta `6. [R-02] Eliminación Lógica` con `TOKEN_ADMIN` -> **`204 No Content`** (marca `deleted_at` sin borrar físicamente).

---

## 3. Parte B: Relación Completa de las 24 Amenazas STRIDE con Pruebas en Thunder Client

Esta tabla relaciona **cada una de las 24 amenazas de `STRIDE.md`** con la petición exacta en la colección **`docs/thunder-collection_SecureShop.json`** para demostrarle el control al profesor en vivo:

| ID STRIDE | Amenaza / Control a Demostrar | Petición en Thunder Client | Qué Verificar en la Respuesta |
|---|---|---|---|
| **S-01** | Reutilización de JWT tras `logout` (*Token Replay*) | 1) `[S-01] Logout` (`POST /api/v1/auth/logout` con `TOKEN_LCASTRO`)<br>2) `[S-01] Spoofing - Órdenes sin JWT o Token Revocado` enviando ese mismo `TOKEN_LCASTRO` | `204 No Content` en logout y **`401 Unauthorized`** inmediato al reutilizar el token en `/api/v1/orders`. |
| **S-02** | Fuerza bruta y enumeración por tiempos/mensajes | `[S-02] Spoofing - Anti-Enumeración Login` (`POST /api/v1/auth/login` con usuario inexistente y luego >6 envíos rápidos) | **`401 Unauthorized`** con mensaje genérico `"Credenciales inválidas"` y **`429 Too Many Requests`** al superar el límite. |
| **S-03** | Suplantación de `userId` en creación de orden | `[S-03] Spoofing - Cliente suplanta userId ajeno en orden` (`TOKEN_MGOMEZ` + `userId` ajeno) | **`403 Forbidden`** (`"Un cliente únicamente puede registrar órdenes para su propio usuario"`). |
| **S-04** | Suplantación de microservicio interno S2S | 1) `[S-04 / E-04] Bloqueo Ruta Interna en API Gateway :8080`<br>2) `[S-04 / I-02] Directo :3001/internal sin X-Internal-Api-Key` | **`403 Forbidden`** en el Gateway y **`403 Forbidden`** directo en `:3001` por ausencia de `X-Internal-Api-Key`. |
| **T-01** | *Mass Assignment* / Adulteración de `unitPrice` | `[T-01] Tampering - Manipulación de unitPrice en JSON` (`"unitPrice": 0.01`) | **`400 Bad Request`** (`"Propiedad no permitida en la solicitud: unitPrice"`). |
| **T-02** | Transición ilegal de estado y `@Version` | `[T-02] Tampering - Transición de estado ilegal a PENDING` (sobre una orden `CONFIRMED`) | **`409 Conflict`** (`"Transición de estado inválida de CONFIRMED a PENDING"`). En cambios válidos, `version` sube en `+1`. |
| **T-03** | Inyección HTML/XSS o cantidades inválidas | `[T-03] Tampering - Inyección HTML/XSS en observations` (`"<script>alert('xss')</script>"`) | **`400 Bad Request`** rechazado por `@Pattern`; igual ocurre con `quantity: 0` o `items: []`. |
| **T-04** | *Log Forging* / CRLF en `X-Request-Id` | `[T-04 / R-01] Sanitización X-Request-Id malicioso` (envía `inyeccion<>invalida!!log_forging`) | En la pestaña **Headers** de la respuesta, `X-Request-Id` fue reemplazado por un UUID limpio generado en servidor. |
| **R-01** | Trazabilidad distribuida con `X-Request-Id` | `[T-04 / R-01]` o crear una orden con `X-Request-Id: demo-defensa-01` y luego consultar `/audit` | El `requestId` aparece en los encabezados HTTP, en errores y en la columna `requestId` de `/audit`. |
| **R-02** | Preservación histórica (*Soft Delete*) | `6. [R-02] Eliminación Lógica deleted_at` (`DELETE /api/v1/orders/{id}`) y luego `3. Consultar Orden` | El `DELETE` retorna **`204`**, la orden deja de verse (`404`), pero su registro y su `/audit` permanecen en MySQL (`deleted_at`). |
| **R-03** | Bitácora inmutable de actores (`order_audit_logs`) | `5. [R-03] Consultar Bitácora Inmutable de Auditoría` (`GET /api/v1/orders/{id}/audit` con `TOKEN_ADMIN`) | **`200 OK`** con historial cronológico (`ORDER_CREATED`, `ORDER_STATUS_UPDATED`) indicando `actorUsername` y `requestId`. |
| **R-04** | Integridad histórica ante cambio de precio (*Snapshot*) | 1) Crear orden (`1. Crear Orden`)<br>2) `[R-04] Actualizar Precio Producto` (`PATCH /api/v1/products/{id}` a `1350.00`)<br>3) `3. Consultar Orden por UUID` | **`200 OK`** en la orden previa manteniendo su `unitPrice` y `total` originales intactos. |
| **I-01** | Filtración de `passwordHash` en usuarios | `[I-01] Listar Usuarios` (`GET /api/v1/users?page=1&limit=20` con `TOKEN_ADMIN`) | **`200 OK`** sin incluir `password` ni `passwordHash` en ningún objeto usuario. |
| **I-02** | Exposición de PII entre microservicios | `[S-04 / I-02]` agregando header `X-Internal-Api-Key: SecureShop_Internal_S2S_Key_2026_Min32Chars` | **`200 OK`** retornando únicamente `{ id, username, estado }`, sin cédula, correo ni teléfono. |
| **I-03** | Fuga de *stack traces* o versiones en errores | `[I-03 / I-04] Error sin Stacktrace + Headers Seguros` (`GET /api/v1/orders/no-es-un-uuid`) | **`400 Bad Request`** JSON uniforme sin trazas Java/SQL y cabecera `Server: nginx` sin número de versión. |
| **I-04** | Caché de navegador y cabeceras HTTP defensivas | Pestaña **Headers** de `[I-03 / I-04]` o de cualquier petición en Thunder Client | Presencia de `Cache-Control: no-store`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY` y `Content-Security-Policy`. |
| **D-01** | Inundación HTTP (*Rate Limiting* en Gateway) | Enviar >10 peticiones seguidas en `< 1 min` a `Login CLIENTE (mgomez)` | El API Gateway corta con **`429 Too Many Requests`** en formato JSON antes de saturar `User Service`. |
| **D-02** | Agotamiento por paginación masiva (`limit=5000`) | `[D-02] DoS - Paginación excesiva limit=5000` (`GET /api/v1/orders?page=1&limit=5000`) | **`400 Bad Request`** (`"limit no puede superar 100"`). |
| **D-03** | Cuerpos gigantes (`> 2 MB`) | Enviar un JSON superior a `2 MB` a `POST /api/v1/orders` | Nginx corta en el borde con **`413 Content Too Large`**. |
| **D-04** | Fallo en cascada ante caída de dependencia | Detener `product-service` (`docker compose stop product-service`) y ejecutar `1. Crear Orden` *(luego `start`)* | **`503 Service Unavailable`** inmediato (*Fail-Closed*) sin colgar el servicio ni guardar órdenes parciales. |
| **E-01** | Acceso horizontal a orden ajena (**BOLA / IDOR**) | `[E-01] Elevation (BOLA) - lcastro consulta orden de mgomez` (`TOKEN_LCASTRO` + `UUID_ORDEN_MGOMEZ`) | **`403 Forbidden`** (`"No tiene permisos para consultar esta orden"`). |
| **E-02** | Escalada vertical de funciones (**BFLA / RBAC**) | `[E-02] Elevation (BFLA) - CLIENTE intenta confirmar orden` (`TOKEN_MGOMEZ` -> `status: CONFIRMED`) | **`403 Forbidden`** (`"Un cliente únicamente puede cancelar sus órdenes pendientes"`). |
| **E-03** | Uso de roles obsoletos embebidos en JWT | `[E-03] Auth Me` (`GET /api/v1/auth/me`) y decodificar el `accessToken` en jwt.io | El JWT no contiene el claim `roles`; los roles activos provienen en vivo desde PostgreSQL en cada petición. |
| **E-04** | Rutas internas expuestas / privilegios de BD y contenedor | 1) `[S-04 / E-04]` en Thunder Client (`403`)<br>2) En terminal: `docker exec secureshop-order-mysql mysql -u order_user -pOrder_DB_2026.Change.This.Password order_db -e "DELETE FROM orders;"` | **`403 Forbidden`** en HTTP y **`ERROR 1142: DELETE command denied`** en MySQL (`order_user` sin `DELETE`/`DROP`). |
