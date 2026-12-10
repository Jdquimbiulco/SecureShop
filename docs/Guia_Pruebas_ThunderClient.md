# Guía de Pruebas STRIDE con Thunder Client — SecureShop

Esta guía explica, **paso a paso**, cómo verificar y controlar las **24 amenazas STRIDE** de `STRIDE.md` usando **Thunder Client** y la colección importable `docs/postman-collection_SecureShop.json` (formato Postman 2.1.0). También se incluye la versión nativa `docs/thunder-collection_SecureShop.json`; ambas contienen las mismas 35 peticiones.

Cada prueba indica:

- **Amenaza STRIDE** y su **CWE** (la misma asociación de `STRIDE.md`).
- **Activo u operación** que se protege.
- **Control** que se está verificando.
- **Método HTTP y URL exacta** que debes usar en Thunder Client.
- **Auth, headers y body** que debes configurar.
- **Resultado esperado** y **cómo interpretar** si el control pasó o falló.
- **Evidencia** que debes capturar.

> **Estado de verificación:** todas las pruebas fueron ejecutadas contra el ecosistema levantado con `docker compose` el **2026-12-10**. Los resultados reales observados se resumen en la sección 8.

---

## 0. Cómo interpretar un resultado en Thunder Client

### 0.1 Códigos HTTP usados en las pruebas

| Código | Significado en SecureShop | Cómo interpretarlo |
|---|---|---|
| `200 OK` | Operación exitosa | La petición se procesó y devuelve datos. |
| `201 Created` | Recurso creado | La orden se guardó en MySQL. |
| `204 No Content` | Operación exitosa sin cuerpo | Logout o eliminación lógica aplicada. |
| `400 Bad Request` | Datos inválidos o campo no permitido | La validación de entrada bloqueó la petición **antes** de tocar la base de datos. |
| `401 Unauthorized` | Falta token, token inválido, expirado o revocado | El usuario no está autenticado. |
| `403 Forbidden` | Autenticado pero sin permiso | El control de autorización (RBAC/BOLA o ruta interna) funcionó. |
| `404 Not Found` | Recurso inexistente o eliminado lógicamente | La orden no existe o quedó con `deleted_at`. |
| `409 Conflict` | Regla de negocio o concurrencia | Transición de estado ilegal, stock insuficiente o conflicto `@Version`. |
| `413 Content Too Large` | Cuerpo mayor a 2 MB | Nginx cortó la petición en el borde. |
| `429 Too Many Requests` | Rate limit excedido | El gateway o el User Service bloquearon la ráfaga. |
| `503 Service Unavailable` | Dependencia caída | `Order Service` aplicó **fail-closed** sin guardar datos parciales. |

### 0.2 Los tres lugares que siempre debes revisar

1. **Status** (esquina de la respuesta en Thunder Client): confirma si el control actuó.
2. **Body (JSON)**: confirma el motivo exacto. Un `403` con el mensaje correcto es una prueba; un `403` genérico puede ser otro control.
3. **Headers**: confirma trazabilidad y endurecimiento HTTP (`X-Request-Id`, `Cache-Control`, `X-Frame-Options`, `Server`, etc.).

### 0.3 Criterio PASS / FAIL

Una prueba **PASA** cuando se cumplen las tres condiciones:

- El código HTTP es el esperado.
- El `message` (o el campo indicado) coincide con el esperado.
- No aparece información sensible (stack traces, `passwordHash`, versión de servidor, PII).

Si el código es menor al esperado (por ejemplo `200` donde se espera `403`), el control **no se aplicó**. Si es `500`, hubo un error no controlado: revisa los logs con `docker compose logs <servicio>`.

---

## 1. Requisitos y URLs

```bash
docker compose up -d
docker compose ps      # los 7 contenedores deben estar "healthy"
```

| Punto de entrada | URL | Uso |
|---|---|---|
| API Gateway (Nginx) | `http://localhost:8080` | **Todas** las pruebas externas. |
| User Service directo | `http://localhost:3001` | Solo pruebas S2S/S-04/I-02. |
| Product Service directo | `http://localhost:8000` | Solo pruebas S2S puntuales. |
| Order Service directo | `http://localhost:8001` | No se usa en la guía. |

Usuarios sembrados (contraseña para todos: `ClaveSegura2026!`):

| Usuario | Rol | Uso |
|---|---|---|
| `mgomez` | `CLIENTE` | Dueño de las órdenes de prueba. |
| `lcastro` | `CLIENTE` | Prueba BOLA (orden ajena) y revocación de token. |
| `jperez` | `ADMIN` | Cambios de estado, auditoría y eliminación lógica. |

---

## 2. Importar la colección y preparar tokens/IDs

Hay dos archivos equivalentes; contienen **las mismas 35 peticiones**:

| Archivo | Formato | Cuándo usarlo |
|---|---|---|
| `docs/postman-collection_SecureShop.json` | **Postman 2.1.0** | **Recomendado.** Funciona en todas las versiones de Thunder Client (VS Code, JetBrains y CLI). |
| `docs/thunder-collection_SecureShop.json` | Thunder Client nativo | Solo si tu versión lo admite y prefieres el formato original. |

1. Abre **Thunder Client** → **Collections** → menú `≡` → **Import**.
2. Selecciona `docs/postman-collection_SecureShop.json`.
3. En las peticiones protegidas, abre **Auth** → **Bearer** y pega **solo el `accessToken`** (sin la palabra `Bearer`). Reemplaza el texto `PEGAR_AQUI_...` o `REEMPLAZAR_...`.

**Comprobación de la importación:** debes ver **6 carpetas y 35 peticiones**. La carpeta `6. Verificación STRIDE (S-01 a E-04)` contiene las 17 peticiones específicas de seguridad.

> **Si aparece `No matching import provider found`:** tu versión de Thunder Client no reconoce el formato nativo (el mensaje solo lista Postman 2.1.0, Insomnia v4/v5 y OpenAPI v3). Importa el archivo **Postman 2.1.0**; tiene el mismo contenido y sí se importa.

> **Importante:** la colección no usa variables automáticas; los tokens y UUID se copian manualmente. Guarda cada valor en un bloc de notas con los nombres de la tabla siguiente.

### 2.1 Valores que debes guardar

| Petición | Qué guardar |
|---|---|
| `Health - API Gateway` y los 3 health de servicios | Nada; solo verifica `200`. |
| `Login CLIENTE (mgomez)` | `accessToken` → **TOKEN_MGOMEZ** y `user.id` → **UUID_MGOMEZ**. |
| `Login ADMIN (jperez)` | `accessToken` → **TOKEN_ADMIN**. |
| `Login CLIENTE 2 para prueba BOLA (lcastro)` | `accessToken` → **TOKEN_LCASTRO**. |
| `Listar Productos (Catálogo)` con TOKEN_MGOMEZ | `id` del producto `PROD-001` → **UUID_PRODUCTO**. |
| `1. Crear Orden` (primera orden) | `id` → **UUID_ORDEN**. |
| `1. Crear Orden` (segunda orden) | `id` → **UUID_ORDEN_SEC**. |

### 2.2 Advertencias de orden (muy importantes)

- **No hagas logout de `lcastro` antes de la prueba E-01.** Si lo haces, E-01 devolverá `401` en lugar de `403`. Si ya lo hiciste, vuelve a hacer login y usa el token nuevo.
- **Deja S-02 y D-01 para el final.** El login permite pocos intentos por minuto por IP; los 3 logins de preparación consumen parte de ese límite. Si los ejecutas de inmediato, el `429` puede aparecer antes de lo esperado. Espera 60 segundos o ejecútalos al final.
- **R-04 cambia el precio del producto.** Al terminar, vuelve a dejarlo en `1200.00` para que los ejemplos de esta guía sigan cuadrando.
- **D-04 detiene `product-service`.** Reinícialo al terminar y espera a que esté `healthy`.
- **E-02 necesita una orden `PENDING`.** Usa la orden principal **antes** de confirmarla como ADMIN.
- **R-02 usa la orden secundaria.** Así no pierdes la orden principal de las demás pruebas.

---

## 3. Preparación de datos (hazlo una sola vez)

### P1. Verificar que el entorno está arriba

Ejecuta las 4 peticiones de la carpeta `1. Healthchecks`:

| Método | URL | Auth | Esperado |
|---|---|---|---|
| `GET` | `http://localhost:8080/health` | Ninguna | `200` |
| `GET` | `http://localhost:8080/health/users` | Ninguna | `200` |
| `GET` | `http://localhost:8080/health/products` | Ninguna | `200` |
| `GET` | `http://localhost:8080/health/orders` | Ninguna | `200` |

### P2. Login de `mgomez` (CLIENTE dueño de la orden)

- **Método:** `POST`
- **URL:** `http://localhost:8080/api/v1/auth/login`
- **Header:** `Content-Type: application/json`
- **Body:**

```json
{
  "identifier": "mgomez",
  "password": "ClaveSegura2026!"
}
```

- **Esperado:** `200` con `accessToken` y `user.id`.
- **Guardar:** `accessToken` → **TOKEN_MGOMEZ**; `user.id` → **UUID_MGOMEZ**.

### P3. Login de `jperez` (ADMIN)

Misma petición, cambiando el body:

```json
{
  "identifier": "jperez",
  "password": "ClaveSegura2026!"
}
```

- **Esperado:** `200`.
- **Guardar:** `accessToken` → **TOKEN_ADMIN**.

### P4. Login de `lcastro` (CLIENTE 2 para BOLA)

Misma petición, cambiando el body:

```json
{
  "identifier": "lcastro",
  "password": "ClaveSegura2026!"
}
```

- **Esperado:** `200`.
- **Guardar:** `accessToken` → **TOKEN_LCASTRO**.
- **No hagas logout todavía:** lo necesitas para E-01.

### P5. Obtener el UUID del producto

- **Método:** `GET`
- **URL:** `http://localhost:8080/api/v1/products?page=1&limit=20`
- **Auth:** Bearer **TOKEN_MGOMEZ**
- **Esperado:** `200` con el catálogo.
- **Guardar:** el `id` del producto con SKU `PROD-001` → **UUID_PRODUCTO**.

### P6. Crear la orden principal

- **Método:** `POST`
- **URL:** `http://localhost:8080/api/v1/orders`
- **Auth:** Bearer **TOKEN_MGOMEZ**
- **Headers:**
  - `Content-Type: application/json`
  - `X-Request-Id: demo-defensa-01`
- **Body** (reemplaza `REEMPLAZAR_UUID_PRODUCTO` por **UUID_PRODUCTO**):

```json
{
  "observations": "Pedido creado desde Thunder Client",
  "items": [
    {
      "productId": "REEMPLAZAR_UUID_PRODUCTO",
      "quantity": 2
    }
  ]
}
```

- **Esperado:** `201 Created` con:

```json
{
  "status": "PENDING",
  "version": 0,
  "total": 2400.0,
  "items": [
    {
      "productSku": "PROD-001",
      "unitPrice": 1200.0,
      "quantity": 2,
      "subtotal": 2400.0
    }
  ]
}
```

- **Guardar:** `id` → **UUID_ORDEN**.
- **Interpretación:** el `total` y el `unitPrice` los calculó el servidor; el cliente nunca los envió. El `X-Request-Id` servirá para R-01.

> Nota: JSON muestra `2400.0`; el valor decimal exacto en base de datos es `2400.00`. Es el mismo número.
>
> Si el precio de `PROD-001` no es `1200.00` (por una ejecución anterior de R-04), restáuralo antes de continuar para que los totales de esta guía cuadren.

### P7. Crear la orden secundaria (para R-02)

Repite la petición P6 con `quantity: 1` y otro texto en `observations`:

```json
{
  "observations": "Orden secundaria para prueba de soft delete",
  "items": [
    {
      "productId": "REEMPLAZAR_UUID_PRODUCTO",
      "quantity": 1
    }
  ]
}
```

- **Esperado:** `201`, `status: "PENDING"`, `total: 1200.0`.
- **Guardar:** `id` → **UUID_ORDEN_SEC**.

---

## 4. Las 24 pruebas paso a paso (STRIDE + CWE)

> La carpeta `6. Verificación STRIDE (S-01 a E-04)` contiene las peticiones específicas de seguridad. Algunas pruebas reutilizan peticiones de las carpetas `2` (auth), `3` (usuarios), `4` (productos) y `5` (órdenes/auditoría). Cada bloque indica exactamente qué método, URL, auth, headers y body usar.

### 4.0 Mapa rápido de las 24 pruebas

| ID | CWE | Método y URL principal | Resultado esperado |
|---|---|---|---|
| S-01 | CWE-613 | `GET /api/v1/orders` sin JWT; `POST /api/v1/auth/logout` + `GET /api/v1/orders` con el token revocado | `401`; luego `204` y `401` |
| S-02 | CWE-204, CWE-307 | `POST /api/v1/auth/login` con usuario inexistente y con clave errónea | `401` con el mismo mensaje |
| S-03 | CWE-284, CWE-639 | `POST /api/v1/orders` con `userId` ajeno | `403` |
| S-04 | CWE-306, CWE-290 | `GET :8080/api/v1/internal/users/{id}` y `GET :3001/api/v1/internal/users/{id}` sin clave | `403` y `403` |
| T-01 | CWE-915, CWE-472 | `POST /api/v1/orders` con `unitPrice` | `400` |
| T-02 | CWE-362, CWE-372 | `PATCH /api/v1/orders/{id}/status` con `PENDING` sobre una orden `CONFIRMED` | `409` |
| T-03 | CWE-20, CWE-79, CWE-89 | `POST /api/v1/orders` con `<script>` en `observations` | `400` |
| T-04 | CWE-117, CWE-93 | `GET /health/orders` con `X-Request-Id` malicioso | `200` y header hex de 32 |
| R-01 | CWE-778 | `GET /api/v1/orders/{id}/audit` | `200` con `requestId` correlacionado |
| R-02 | CWE-223 | `DELETE /api/v1/orders/{id}` + `GET` + `/audit` | `204`, `404` y auditoría intacta |
| R-03 | CWE-779, CWE-778 | `GET /api/v1/orders/{id}/audit` + MySQL | `200` con historial; MySQL `1142` |
| R-04 | CWE-345 | `PATCH /api/v1/products/{id}` + `GET /api/v1/orders/{id}` | Snapshot `1200.0` intacto |
| I-01 | CWE-200, CWE-522 | `GET /api/v1/users` | `200` sin `passwordHash` |
| I-02 | CWE-213, CWE-359 | `GET :3001/api/v1/internal/users/{id}` con y sin clave | `403` y `200` mínimo |
| I-03 | CWE-209 | `GET /api/v1/orders/no-es-un-uuid` | `400` uniforme, sin trazas |
| I-04 | CWE-525, CWE-693 | Headers de la respuesta anterior | Cabeceras defensivas presentes |
| D-01 | CWE-770 | `POST /api/v1/auth/login` repetido 6+ veces | `429` |
| D-02 | CWE-400 | `GET /api/v1/orders?page=1&limit=5000` | `400` |
| D-03 | CWE-789 | `POST /api/v1/orders` con cuerpo de 2.3 MB | `413` |
| D-04 | CWE-1088, CWE-636 | `POST /api/v1/orders` con `product-service` caído | `503` |
| E-01 | CWE-639 | `GET /api/v1/orders/{id}` de `mgomez` con token de `lcastro` | `403` |
| E-02 | CWE-285 | `PATCH /api/v1/orders/{id}/status` con token de `CLIENTE` | `403` |
| E-03 | CWE-269, CWE-613 | `GET /api/v1/auth/me` + decodificar el JWT | Sin claim `roles` |
| E-04 | CWE-250 | Gateway + MySQL + `id -un` | `403` + `ERROR 1142` + no-root |

---

### 4.1 Spoofing (S)

#### S-01 · Reutilización de JWT después del logout

- **Amenaza:** S-01 (Spoofing) — un atacante reutiliza un JWT capturado después de que el usuario cerró sesión.
- **CWE:** **CWE-613** · Insufficient Session Expiration.
- **Activo/operación:** ACT-04 / `GET /api/v1/orders`.
- **Control a verificar:** el logout incrementa `token_version`; el token revocado deja de ser aceptado de inmediato.
- **Preparación:** `lcastro` con sesión iniciada y **TOKEN_LCASTRO** guardado. La **Petición 1** (sin JWT) puedes hacerla en cualquier momento; las **Peticiones 2 y 3** (logout y reutilización) deben ejecutarse **después de E-01**, porque E-01 necesita el token de `lcastro` vivo.

**Petición 1 — Sin JWT (comprobación básica)**

- **Método:** `GET`
- **URL:** `http://localhost:8080/api/v1/orders`
- **Auth:** ninguna
- **Body:** ninguno
- **Esperado:** `401 Unauthorized`.

**Petición 2 — Logout**

- **Método:** `POST`
- **URL:** `http://localhost:8080/api/v1/auth/logout`
- **Auth:** Bearer **TOKEN_LCASTRO**
- **Body:** ninguno
- **Esperado:** `204 No Content`

**Petición 3 — Reutilizar el mismo token**

- **Método:** `GET`
- **URL:** `http://localhost:8080/api/v1/orders`
- **Auth:** Bearer **TOKEN_LCASTRO** (el mismo token, ya revocado)
- **Body:** ninguno
- **Esperado:** `401 Unauthorized` con `"Token inválido o sesión expirada"`.

**Interpretación:**

- ✅ **PASS:** `401` sin JWT, `204` en el logout y `401` al reutilizar el token.
- ❌ **FAIL:** el segundo `GET` devuelve `200` (el token revocado sigue activo) o devuelve `403` (revisa que estés usando el token correcto).

**Evidencia:** captura del `204` y del `401` con el mensaje.

---

#### S-02 · Anti-enumeración y fuerza bruta en login

- **Amenaza:** S-02 (Spoofing) — un adversario enumera cuentas midiendo diferencias de mensaje/tiempo y prueba contraseñas masivamente.
- **CWE:** **CWE-204** · Observable Response Discrepancy; **CWE-307** · Improper Restriction of Excessive Authentication Attempts.
- **Activo/operación:** ACT-04 / `POST /api/v1/auth/login`.
- **Control a verificar:** mensaje uniforme `"Credenciales inválidas"` para usuario inexistente y contraseña errónea, más rate limiting.

**Petición A — Usuario inexistente**

- **Método:** `POST`
- **URL:** `http://localhost:8080/api/v1/auth/login`
- **Header:** `Content-Type: application/json`
- **Body:**

```json
{
  "identifier": "usuario_inexistente",
  "password": "ClaveIncorrecta123!"
}
```

- **Esperado:** `401` con `"Credenciales inválidas"`.

**Petición B — Usuario existente con contraseña errónea**

Repite la petición cambiando solo el `identifier`:

```json
{
  "identifier": "mgomez",
  "password": "ClaveIncorrecta123!"
}
```

- **Esperado:** `401` con el **mismo** mensaje `"Credenciales inválidas"`.

**Interpretación:**

- ✅ **PASS:** ambos casos devuelven `401` y el mismo mensaje. No se puede distinguir si el usuario existe.
- ❌ **FAIL:** un caso dice “usuario no existe” y el otro “contraseña incorrecta”, o los tiempos difieren visiblemente.
- ⚠️ Si aparece `429`, ya agotaste el límite: espera 60 segundos. La prueba de ráfaga es **D-01**.

**Evidencia:** captura de ambas respuestas `401`.

---

#### S-03 · Suplantación de `userId` al crear una orden

- **Amenaza:** S-03 (Spoofing) — un cliente envía el `userId` de otra persona para crear órdenes a su nombre.
- **CWE:** **CWE-284** · Improper Access Control; **CWE-639** · Authorization Bypass Through User-Controlled Key.
- **Activo/operación:** ACT-01 / `POST /api/v1/orders`.
- **Control a verificar:** la identidad se toma del JWT, no del `userId` del body. Un `CLIENTE` solo puede crear órdenes para sí mismo.
- **Preparación:** **TOKEN_MGOMEZ** y **UUID_PRODUCTO**.

- **Método:** `POST`
- **URL:** `http://localhost:8080/api/v1/orders`
- **Auth:** Bearer **TOKEN_MGOMEZ**
- **Header:** `Content-Type: application/json`
- **Body:**

```json
{
  "userId": "00000000-0000-4000-8000-000000000099",
  "observations": "Intento de suplantar otro userId",
  "items": [
    {
      "productId": "REEMPLAZAR_UUID_PRODUCTO",
      "quantity": 1
    }
  ]
}
```

- **Esperado:** `403 Forbidden` con `"Un cliente únicamente puede registrar órdenes para su propio usuario"`.

**Interpretación:**

- ✅ **PASS:** `403` y no se crea la orden.
- ❌ **FAIL:** `201` con la orden creada para el `userId` ajeno.
- **Comprobación opcional:** `GET /api/v1/orders` con TOKEN_MGOMEZ no debe mostrar ninguna orden nueva con ese `userId`.

**Evidencia:** status `403` y mensaje.

---

#### S-04 · Suplantación de microservicio interno (S2S)

- **Amenaza:** S-04 (Spoofing) — un atacante con un JWT ordinario intenta invocar rutas internas haciendo pasar por `Order Service`.
- **CWE:** **CWE-306** · Missing Authentication for Critical Function; **CWE-290** · Authentication Bypass by Spoofing.
- **Activo/operación:** ACT-04/ACT-05 / rutas `/api/v1/internal/*`.
- **Control a verificar:** doble defensa: el Gateway bloquea las rutas internas y el microservicio exige `X-Internal-Api-Key`.
- **Preparación:** **TOKEN_ADMIN** y **UUID_MGOMEZ**.

**Petición 1 — Ruta interna a través del Gateway**

- **Método:** `GET`
- **URL:** `http://localhost:8080/api/v1/internal/users/00000000-0000-0000-0000-000000000000`
- **Auth:** ninguna
- **Body:** ninguno
- **Esperado:** `403 Forbidden` con `"Acceso externo denegado a rutas internas entre microservicios"`.

**Petición 2 — Ruta interna directa al User Service, sin clave**

- **Método:** `GET`
- **URL:** `http://localhost:3001/api/v1/internal/users/REEMPLAZAR_UUID_USUARIO` (reemplaza por **UUID_MGOMEZ**)
- **Auth:** Bearer **TOKEN_ADMIN**
- **Header:** **no** envíes `X-Internal-Api-Key`
- **Esperado:** `403 Forbidden` con `"Acceso restringido exclusivamente a comunicación interna entre microservicios"`.

**Interpretación:**

- ✅ **PASS:** `403` en el Gateway y `403` directo sin clave.
- ❌ **FAIL:** la petición directa devuelve `200` (ruta interna expuesta) o el Gateway la enruta.

**Evidencia:** captura de ambos `403` y sus mensajes.

---

### 4.2 Tampering (T)

#### T-01 · Manipulación de `unitPrice` (Mass Assignment)

- **Amenaza:** T-01 (Tampering) — un comprador inyecta `unitPrice`, `subtotal`, `total` o `status` en el JSON para alterar el precio.
- **CWE:** **CWE-915** · Improperly Controlled Modification of Dynamically-Determined Object Attributes (Mass Assignment); **CWE-472** · External Control of Assumed-Immutable Web Parameter.
- **Activo/operación:** ACT-01/ACT-02 / `POST /api/v1/orders`.
- **Control a verificar:** Jackson rechaza propiedades no declaradas (`fail-on-unknown-properties: true`); el precio se obtiene de `Product Service`.
- **Preparación:** **TOKEN_MGOMEZ** y **UUID_PRODUCTO**.

- **Método:** `POST`
- **URL:** `http://localhost:8080/api/v1/orders`
- **Auth:** Bearer **TOKEN_MGOMEZ**
- **Header:** `Content-Type: application/json`
- **Body:**

```json
{
  "observations": "Intento de alterar precio",
  "items": [
    {
      "productId": "REEMPLAZAR_UUID_PRODUCTO",
      "quantity": 1,
      "unitPrice": 0.01
    }
  ]
}
```

- **Esperado:** `400 Bad Request` con `"Propiedad no permitida en la solicitud: unitPrice"`.

**Interpretación:**

- ✅ **PASS:** `400` y no se crea la orden.
- ❌ **FAIL:** `201` con `unitPrice: 0.01` o un `total` calculado con el precio del cliente.

**Evidencia:** status `400` y mensaje.

---

#### T-02 · Transición ilegal de estado y control de versión

- **Amenaza:** T-02 (Tampering) — se intenta revertir una orden `CONFIRMED` a `PENDING` o modificar el ciclo de vida sin respetar la máquina de estados.
- **CWE:** **CWE-362** · Concurrent Execution using Shared Resource with Improper Synchronization (Race Condition); **CWE-372** · Incomplete Internal State Distinction.
- **Activo/operación:** ACT-01/ACT-02 / `PATCH /api/v1/orders/{id}/status`.
- **Control a verificar:** máquina de estados `OrderStatus.canTransitionTo()` y bloqueo optimista `@Version`.
- **Preparación:** **UUID_ORDEN** confirmada como ADMIN. Si aún está `PENDING`, primero ejecuta el paso “Confirmar orden principal” de R-03.

- **Método:** `PATCH`
- **URL:** `http://localhost:8080/api/v1/orders/REEMPLAZAR_UUID_ORDEN_CONFIRMADA/status` (reemplaza por **UUID_ORDEN**)
- **Auth:** Bearer **TOKEN_ADMIN**
- **Header:** `Content-Type: application/json`
- **Body:**

```json
{
  "status": "PENDING",
  "observations": "Intento de revertir estado"
}
```

- **Esperado:** `409 Conflict` con `"Transición de estado inválida de CONFIRMED a PENDING"`.

**Interpretación:**

- ✅ **PASS:** `409` y la orden sigue `CONFIRMED` con `version: 1`.
- ❌ **FAIL:** `200` y la orden vuelve a `PENDING`.
- **Comprobación adicional:** en un cambio válido (`PENDING` → `CONFIRMED`), `version` debe subir exactamente de `0` a `1`.

**Evidencia:** status `409`, mensaje y `version` de la orden.

---

#### T-03 · Inyección HTML/XSS y validación de cantidades

- **Amenaza:** T-03 (Tampering) — se envían scripts HTML, cantidades cero/negativas o listas vacías para corromper datos o almacenar XSS.
- **CWE:** **CWE-20** · Improper Input Validation; **CWE-79** · Cross-site Scripting (XSS); **CWE-89** · SQL Injection.
- **Activo/operación:** ACT-01/ACT-02 / `POST /api/v1/orders`.
- **Control a verificar:** Bean Validation (`@NotEmpty`, `@Min(1)`, `@Max(1000)`, `@Pattern` anti-HTML) y consultas parametrizadas JPA.
- **Preparación:** **TOKEN_MGOMEZ** y **UUID_PRODUCTO**.

- **Método:** `POST`
- **URL:** `http://localhost:8080/api/v1/orders`
- **Auth:** Bearer **TOKEN_MGOMEZ**
- **Header:** `Content-Type: application/json`
- **Body:**

```json
{
  "observations": "<script>alert('xss')</script>",
  "items": [
    {
      "productId": "REEMPLAZAR_UUID_PRODUCTO",
      "quantity": 1
    }
  ]
}
```

- **Esperado:** `400 Bad Request` con un mensaje que contenga `"observations contiene etiquetas HTML o caracteres de control no permitidos"`.

**Casos adicionales (opcionales, misma petición):**

| Cambio en el body | Esperado |
|---|---|
| `quantity: 0` | `400` (cantidad fuera de rango). |
| `items: []` | `400` (la orden debe tener al menos un ítem). |

**Interpretación:**

- ✅ **PASS:** `400` y no se guarda el `<script>` ni la cantidad inválida.
- ❌ **FAIL:** `201` con el script almacenado o con `quantity: 0`.

**Evidencia:** status `400` y mensaje de validación.

---

#### T-04 · Log Forging mediante `X-Request-Id`

- **Amenaza:** T-04 (Tampering) — se inyectan saltos de línea o caracteres especiales en `X-Request-Id` para falsificar entradas en los logs.
- **CWE:** **CWE-117** · Improper Output Neutralization for Logs; **CWE-93** · Improper Neutralization of CRLF Sequences.
- **Activo/operación:** ACT-03 / cualquier endpoint, por ejemplo `GET /health/orders`.
- **Control a verificar:** lista blanca `^[A-Za-z0-9._-]{1,64}$`; si el valor no cumple, el servidor lo reemplaza por un identificador limpio.

- **Método:** `GET`
- **URL:** `http://localhost:8080/health/orders`
- **Header:** `X-Request-Id: inyeccion<>invalida!!log_forging`
- **Auth:** ninguna
- **Body:** ninguno
- **Esperado:** `200 OK` y en **Headers** de la respuesta un `X-Request-Id` **hexadecimal de 32 caracteres** (por ejemplo `a3f9f9b0c843b4ed8bd1283a9f3c504d`), no el texto malicioso.

**Interpretación:**

- ✅ **PASS:** el header de respuesta es un hash hexadecimal limpio; el texto `inyeccion<>...` no se refleja.
- ❌ **FAIL:** la respuesta devuelve el texto malicioso o un valor con `<>`/`!!`.

**Evidencia:** cabecera `X-Request-Id` de la respuesta y `Server: nginx`.

---

### 4.3 Repudiation (R)

#### R-01 · Trazabilidad distribuida con `X-Request-Id`

- **Amenaza:** R-01 (Repudiation) — un usuario niega haber originado una solicitud y no hay forma de correlacionarla entre gateway, microservicios y auditoría.
- **CWE:** **CWE-778** · Insufficient Logging.
- **Activo/operación:** ACT-03 / creación de orden y `GET /api/v1/orders/{id}/audit`.
- **Control a verificar:** propagación del `X-Request-Id` en logs, respuestas y bitácora SQL.
- **Preparación:** **UUID_ORDEN** creada en P6 con `X-Request-Id: demo-defensa-01` y **TOKEN_ADMIN**.

- **Método:** `GET`
- **URL:** `http://localhost:8080/api/v1/orders/REEMPLAZAR_UUID_ORDEN/audit` (reemplaza por **UUID_ORDEN**)
- **Auth:** Bearer **TOKEN_ADMIN**
- **Body:** ninguno
- **Esperado:** `200 OK` con una entrada `ORDER_CREATED` cuyo `requestId` sea `"demo-defensa-01"`.

**Interpretación:**

- ✅ **PASS:** el `requestId` de la orden coincide con el header enviado al crearla. La traza es correlacionable.
- ❌ **FAIL:** `requestId` es `null`, vacío o diferente; no se puede reconstruir la transacción.

**Evidencia:** entrada de auditoría con `action`, `actorUsername` y `requestId`.

---

#### R-02 · Eliminación lógica (*Soft Delete*)

- **Amenaza:** R-02 (Repudiation) — un privilegiado elimina registros para borrar evidencia de órdenes.
- **CWE:** **CWE-223** · Omission of Security-relevant Information.
- **Activo/operación:** ACT-01 / `DELETE /api/v1/orders/{id}`.
- **Control a verificar:** la orden no se borra físicamente; se marca `deleted_at` y la auditoría se conserva.
- **Preparación:** **UUID_ORDEN_SEC** (orden secundaria) y **TOKEN_ADMIN**.

**Petición 1 — Eliminar lógicamente**

- **Método:** `DELETE`
- **URL:** `http://localhost:8080/api/v1/orders/REEMPLAZAR_UUID_ORDEN` (reemplaza por **UUID_ORDEN_SEC**)
- **Auth:** Bearer **TOKEN_ADMIN**
- **Body:** ninguno
- **Esperado:** `204 No Content`.

**Petición 2 — Consultar la orden eliminada**

- **Método:** `GET`
- **URL:** `http://localhost:8080/api/v1/orders/REEMPLAZAR_UUID_ORDEN` (usa **UUID_ORDEN_SEC**)
- **Auth:** Bearer **TOKEN_ADMIN**
- **Esperado:** `404 Not Found` con `"Orden no encontrada"`.

**Petición 3 — Verificar que la auditoría sigue existiendo**

- **Método:** `GET`
- **URL:** `http://localhost:8080/api/v1/orders/REEMPLAZAR_UUID_ORDEN/audit` (usa **UUID_ORDEN_SEC**)
- **Auth:** Bearer **TOKEN_ADMIN**
- **Esperado:** `200 OK` con `ORDER_CREATED` y `ORDER_SOFT_DELETED`.

**Interpretación:**

- ✅ **PASS:** `204`, luego `404`, pero la auditoría sigue accesible con ambos eventos.
- ❌ **FAIL:** el `GET` posterior devuelve `200` (no se aplicó el soft delete) o la auditoría desaparece (se perdió evidencia).

**Evidencia:** captura de `204`, `404` y de la auditoría con `ORDER_SOFT_DELETED`.

---

#### R-03 · Bitácora inmutable de actores

- **Amenaza:** R-03 (Repudiation) — un cliente u operador niega haber creado una orden o cambiado su estado.
- **CWE:** **CWE-779** · Logging of Excessive Data / Improper Audit Trail Protection; **CWE-778** · Insufficient Logging.
- **Activo/operación:** ACT-03 / creación, cambio de estado y `GET /api/v1/orders/{id}/audit`.
- **Control a verificar:** tabla *append-only* `order_audit_logs` con actor, estado anterior/nuevo y `requestId`; la cuenta `order_user` solo tiene `SELECT` e `INSERT`.
- **Preparación:** **UUID_ORDEN** creada y **TOKEN_ADMIN**.

**Paso previo — Confirmar la orden principal (si aún está `PENDING`)**

- **Método:** `PATCH`
- **URL:** `http://localhost:8080/api/v1/orders/REEMPLAZAR_UUID_ORDEN/status`
- **Auth:** Bearer **TOKEN_ADMIN**
- **Header:** `Content-Type: application/json`
- **Body:**

```json
{
  "status": "CONFIRMED",
  "observations": "Confirmada por ADMIN"
}
```

- **Esperado:** `200 OK`, `status: "CONFIRMED"` y `version: 1`.

**Petición — Consultar la bitácora**

- **Método:** `GET`
- **URL:** `http://localhost:8080/api/v1/orders/REEMPLAZAR_UUID_ORDEN/audit`
- **Auth:** Bearer **TOKEN_ADMIN**
- **Body:** ninguno
- **Esperado:** `200 OK` con al menos:

```json
[
  {
    "action": "ORDER_CREATED",
    "previousStatus": null,
    "newStatus": "PENDING",
    "actorUsername": "mgomez",
    "requestId": "demo-defensa-01"
  },
  {
    "action": "ORDER_STATUS_UPDATED",
    "previousStatus": "PENDING",
    "newStatus": "CONFIRMED",
    "actorUsername": "jperez",
    "requestId": "<generado por Nginx>"
  }
]
```

**Comprobación adicional en MySQL (la bitácora no se puede editar ni borrar):**

```bash
docker exec secureshop-order-mysql mysql \
  -u order_user -p'Order_DB_2026.Change.This.Password' order_db \
  -e "UPDATE order_audit_logs SET action='HACK' WHERE id=1;"

docker exec secureshop-order-mysql mysql \
  -u order_user -p'Order_DB_2026.Change.This.Password' order_db \
  -e "DELETE FROM order_audit_logs;"
```

**Esperado en MySQL:**

```text
ERROR 1142 (42000) at line 1: UPDATE command denied to user 'order_user'@'localhost' for table 'order_audit_logs'
ERROR 1142 (42000) at line 1: DELETE command denied to user 'order_user'@'localhost' for table 'order_audit_logs'
```

**Interpretación:**

- ✅ **PASS:** la API muestra la secuencia completa con actor, estados y `requestId`; MySQL deniega `UPDATE`/`DELETE`.
- ❌ **FAIL:** `/audit` solo muestra el estado actual, no registra al actor o MySQL permite modificar la bitácora.

**Evidencia:** JSON de `/audit` y salida de MySQL con `ERROR 1142`.

---

#### R-04 · Snapshot inmutable del precio

- **Amenaza:** R-04 (Repudiation) — después de crear la orden se cambia el precio del producto y se alega que el importe original era otro.
- **CWE:** **CWE-345** · Insufficient Verification of Data Authenticity.
- **Activo/operación:** ACT-02 / `PATCH /api/v1/products/{id}` y `GET /api/v1/orders/{id}`.
- **Control a verificar:** `order_items` congela `product_name`, `product_sku`, `unit_price` y `subtotal` al momento de la compra.
- **Preparación:** **UUID_ORDEN** con `unitPrice: 1200.0` y **UUID_PRODUCTO**; **TOKEN_ADMIN** y **TOKEN_MGOMEZ**.

**Petición 1 — Cambiar el precio del producto a 1350.00**

- **Método:** `PATCH`
- **URL:** `http://localhost:8080/api/v1/products/REEMPLAZAR_UUID_PRODUCTO` (reemplaza por **UUID_PRODUCTO**)
- **Auth:** Bearer **TOKEN_ADMIN**
- **Header:** `Content-Type: application/json`
- **Body:**

```json
{
  "precio_venta": 1350.00
}
```

- **Esperado:** `200 OK`.

**Petición 2 — Reconsultar la orden histórica**

- **Método:** `GET`
- **URL:** `http://localhost:8080/api/v1/orders/REEMPLAZAR_UUID_ORDEN` (usa **UUID_ORDEN**)
- **Auth:** Bearer **TOKEN_MGOMEZ**
- **Body:** ninguno
- **Esperado:** `200 OK` y la orden conserva:

```json
{
  "total": 2400.0,
  "items": [
    {
      "productSku": "PROD-001",
      "unitPrice": 1200.0,
      "quantity": 2,
      "subtotal": 2400.0
    }
  ]
}
```

**Petición 3 — Restaurar el precio original**

Repite la Petición 1 con:

```json
{
  "precio_venta": 1200.00
}
```

- **Esperado:** `200 OK`.

**Interpretación:**

- ✅ **PASS:** la orden mantiene `unitPrice: 1200.0` y `total: 2400.0` aunque el producto ahora valga `1350.00`.
- ❌ **FAIL:** la orden cambia a `1350.0` (no hay snapshot) o el `total` se recalcula.

**Evidencia:** respuesta de la orden antes/después y precio restaurado.

---

### 4.4 Information Disclosure (I)

#### I-01 · Fuga de `passwordHash` en usuarios

- **Amenaza:** I-01 (Information Disclosure) — la serialización de usuarios expone hashes de contraseña.
- **CWE:** **CWE-200** · Exposure of Sensitive Information to an Unauthorized Actor; **CWE-522** · Insufficiently Protected Credentials.
- **Activo/operación:** ACT-05 / `GET /api/v1/users`.
- **Control a verificar:** `select: false` en TypeORM y `@Exclude()` con `ClassSerializerInterceptor`.
- **Preparación:** **TOKEN_ADMIN**.

- **Método:** `GET`
- **URL:** `http://localhost:8080/api/v1/users?page=1&limit=20`
- **Auth:** Bearer **TOKEN_ADMIN**
- **Body:** ninguno
- **Esperado:** `200 OK` y **ningún** objeto con `password` ni `passwordHash`.

**Interpretación:**

- ✅ **PASS:** el JSON solo contiene datos públicos del usuario; busca `password` en la respuesta y no debe aparecer.
- ❌ **FAIL:** aparece `passwordHash` o `password` en cualquier usuario.

**Evidencia:** respuesta completa o búsqueda de `passwordHash` sin resultados.

---

#### I-02 · Exposición de PII entre microservicios

- **Amenaza:** I-02 (Information Disclosure) — `User Service` devuelve cédula, teléfono, email o fecha de nacimiento al validar un usuario interno.
- **CWE:** **CWE-213** · Exposure of Sensitive Information Due to Incompatible Policies; **CWE-359** · Exposure of Private Personal Information to an Unauthorized Actor.
- **Activo/operación:** ACT-05 / `GET /api/v1/internal/users/{id}`.
- **Control a verificar:** proyección mínima `{ id, username, estado }` y exigencia de `X-Internal-Api-Key`.
- **Preparación:** **TOKEN_ADMIN** y **UUID_MGOMEZ** (el UUID del usuario, no el de una orden).

**Petición 1 — Sin clave interna**

- **Método:** `GET`
- **URL:** `http://localhost:3001/api/v1/internal/users/REEMPLAZAR_UUID_USUARIO_MGOMEZ`
- **Auth:** Bearer **TOKEN_ADMIN**
- **Header:** **no** envíes `X-Internal-Api-Key`
- **Esperado:** `403 Forbidden` con `"Acceso restringido exclusivamente a comunicación interna entre microservicios"`.

**Petición 2 — Con clave interna**

- **Método:** `GET`
- **URL:** `http://localhost:3001/api/v1/internal/users/REEMPLAZAR_UUID_USUARIO_MGOMEZ`
- **Auth:** Bearer **TOKEN_ADMIN**
- **Header:** `X-Internal-Api-Key: SecureShop_Internal_S2S_Key_2026_Min32Chars`
- **Esperado:** `200 OK` con exactamente:

```json
{
  "id": "<UUID_MGOMEZ>",
  "username": "mgomez",
  "estado": true
}
```

**Interpretación:**

- ✅ **PASS:** sin clave `403`; con clave solo `id`, `username` y `estado`.
- ❌ **FAIL:** sin clave devuelve datos, o con clave aparecen `email`, `cedula`, `telefono` o `fechaNacimiento`.

**Evidencia:** ambos status y el JSON mínimo.

---

#### I-03 · Fuga de stack traces o versiones en errores

- **Amenaza:** I-03 (Information Disclosure) — errores internos revelan clases Java, SQL, rutas o versiones de servidor.
- **CWE:** **CWE-209** · Generation of Error Message Containing Sensitive Information.
- **Activo/operación:** ACT-06 / manejo global de excepciones.
- **Control a verificar:** `GlobalExceptionHandler`, `include-stacktrace: never` y `server_tokens off`.
- **Preparación:** **TOKEN_MGOMEZ**.

- **Método:** `GET`
- **URL:** `http://localhost:8080/api/v1/orders/no-es-un-uuid`
- **Auth:** Bearer **TOKEN_MGOMEZ**
- **Body:** ninguno
- **Esperado:** `400 Bad Request` con JSON uniforme:

```json
{
  "statusCode": 400,
  "message": "Parámetro de solicitud con formato inválido",
  "timestamp": "...",
  "path": "/api/v1/orders/no-es-un-uuid",
  "requestId": "..."
}
```

- **No debe aparecer:** `trace`, `exception`, `at com...`, `java.`, `org.springframework`, `SQLState` ni la versión de Tomcat.
- **Header esperado:** `Server: nginx` (sin número de versión).

**Interpretación:**

- ✅ **PASS:** JSON uniforme, sin trazas ni versiones.
- ❌ **FAIL:** aparece un stack trace, una consulta SQL o `Tomcat/9.x`.

**Evidencia:** body y header `Server`.

---

#### I-04 · Cabeceras defensivas y caché

- **Amenaza:** I-04 (Information Disclosure) — respuestas con datos privados se cachean o se embeben en navegadores.
- **CWE:** **CWE-525** · Use of Web Browser Cache Containing Sensitive Information; **CWE-693** · Protection Mechanism Failure.
- **Activo/operación:** ACT-01/ACT-04 / todas las respuestas HTTP.
- **Control a verificar:** cabeceras de seguridad inyectadas por Gateway y microservicios.

**Petición:** reutiliza la respuesta de I-03 (`GET http://localhost:8080/api/v1/orders/no-es-un-uuid`) o cualquier `GET` autenticado.

- **Método:** `GET`
- **URL:** `http://localhost:8080/api/v1/orders/no-es-un-uuid`
- **Auth:** Bearer **TOKEN_MGOMEZ**
- **Revisar en Thunder Client:** pestaña **Headers**.

**Esperado:**

| Header | Valor esperado |
|---|---|
| `Cache-Control` | `no-store` |
| `X-Content-Type-Options` | `nosniff` |
| `X-Frame-Options` | `DENY` |
| `Content-Security-Policy` | `default-src 'none'; frame-ancestors 'none'` |
| `Referrer-Policy` | `no-referrer` |
| `Server` | `nginx` (sin versión) |

**Interpretación:**

- ✅ **PASS:** todas las cabeceras están presentes. Pueden aparecer duplicadas (Nginx + microservicio); es normal.
- ❌ **FAIL:** falta `Cache-Control: no-store`, `X-Frame-Options` o se expone la versión del servidor.

**Evidencia:** captura de la pestaña Headers.

---

### 4.5 Denial of Service (D)

#### D-01 · Rate limiting en login

- **Amenaza:** D-01 (DoS) — inundación de solicitudes al login para agotar recursos o probar credenciales.
- **CWE:** **CWE-770** · Allocation of Resources Without Limits or Throttling.
- **Activo/operación:** ACT-06 / `POST /api/v1/auth/login`.
- **Control a verificar:** `limit_req_zone` en Nginx y `ThrottlerGuard` en NestJS.
- **Preparación:** ninguna sesión válida; **ejecuta esta prueba al final** porque bloquea logins durante ~60 segundos.

- **Método:** `POST`
- **URL:** `http://localhost:8080/api/v1/auth/login`
- **Header:** `Content-Type: application/json`
- **Body:**

```json
{
  "identifier": "usuario_inexistente",
  "password": "ClaveIncorrecta123!"
}
```

- **Acción:** pulsa **Enviar** 6 o más veces seguidas, sin esperar.
- **Esperado:**
  - Intentos 1 a 5: `401` con `"Credenciales inválidas"`.
  - A partir del **6.º intento en menos de 60 s:** `429 Too Many Requests`.
  - El body puede ser `ThrottlerException: Too Many Requests` (User Service) o `"Demasiadas solicitudes..."` (Gateway). Ambos son válidos.
- ⚠️ **Si acabas de ejecutar S-02, espera 60 s antes de D-01.** Si el primer intento ya devuelve `429`, el límite está activo: espera 60 s y repite la ráfaga.

**Interpretación:**

- ✅ **PASS:** la ráfaga termina en `429`; el servicio no se degrada.
- ❌ **FAIL:** todos los intentos devuelven `401`, sin límite.
- ⚠️ Si el `429` aparece antes del 6.º intento, ya habías consumido intentos con los logins de preparación. Espera 60 s.

**Evidencia:** captura del `429` y, si es posible, de los `401` previos.

---

#### D-02 · Paginación excesiva

- **Amenaza:** D-02 (DoS) — `?limit=1000000` obliga al ORM a materializar millones de registros.
- **CWE:** **CWE-400** · Uncontrolled Resource Consumption.
- **Activo/operación:** ACT-01/ACT-06 / `GET /api/v1/orders`.
- **Control a verificar:** `@Min(1) @Max(100)` en el parámetro `limit`.
- **Preparación:** **TOKEN_MGOMEZ**.

- **Método:** `GET`
- **URL:** `http://localhost:8080/api/v1/orders?page=1&limit=5000`
- **Auth:** Bearer **TOKEN_MGOMEZ**
- **Body:** ninguno
- **Esperado:** `400 Bad Request` con `"limit no puede superar 100"`.

**Interpretación:**

- ✅ **PASS:** `400` antes de consultar MySQL.
- ❌ **FAIL:** `200` con miles de registros o un `500` por `OutOfMemoryError`.

**Evidencia:** status `400` y mensaje.

---

#### D-03 · Cuerpo mayor a 2 MB

- **Amenaza:** D-03 (DoS) — cuerpos gigantes agotan buffers y memoria del parser.
- **CWE:** **CWE-789** · Memory Allocation with Excessive Size Value.
- **Activo/operación:** ACT-06 / `POST /api/v1/orders`.
- **Control a verificar:** `client_max_body_size 2m` en Nginx y límites de Tomcat.
- **Nota:** Thunder Client no adjunta fácilmente un cuerpo de 2 MB; esta prueba se ejecuta por terminal. El control es de Nginx y se demuestra igual.

```bash
# 1) Exporta el token de mgomez
export TOKEN_MGOMEZ="PEGA_AQUI_TU_TOKEN"

# 2) Genera un JSON de ~2.3 MB (supera el límite de 2 MB = 2.097.152 bytes)
python3 - <<'PY'
import json
json.dump({"observations": "A" * 2_300_000, "items": []}, open("/tmp/big.json", "w"))
PY

# 3) Envía la petición
curl -i -X POST http://localhost:8080/api/v1/orders \
  -H "Authorization: Bearer $TOKEN_MGOMEZ" \
  -H "Content-Type: application/json" \
  --data-binary @/tmp/big.json
```

- **Esperado:** `HTTP/1.1 413 Request Entity Too Large` con cuerpo HTML de Nginx.
- **Interpretación:**
  - ✅ **PASS:** `413` en el borde; `Order Service` no procesa el JSON.
  - ❌ **FAIL:** `400` JSON de la aplicación (el cuerpo llegó al backend) o `201`.

**Evidencia:** captura de la respuesta `413` y del tamaño del archivo generado.

---

#### D-04 · Fail-closed ante caída de `Product Service`

- **Amenaza:** D-04 (DoS) — una dependencia caída bloquea todos los hilos de `Order Service` y provoca un fallo en cascada.
- **CWE:** **CWE-1088** · Synchronous Access of Remote Resource without Timeout; **CWE-636** · Not Failing Securely ('Failing Open').
- **Activo/operación:** ACT-06 / orquestación `POST /api/v1/orders` → `Product Service`.
- **Control a verificar:** timeouts de 2 s/3 s y respuesta `503` sin guardar datos parciales.
- **Preparación:** **TOKEN_MGOMEZ** y **UUID_PRODUCTO**.

**Paso 1 — Detener la dependencia**

```bash
docker compose stop product-service
docker compose ps        # product-service debe aparecer detenido
```

**Paso 2 — Intentar crear la orden en Thunder Client**

- **Método:** `POST`
- **URL:** `http://localhost:8080/api/v1/orders`
- **Auth:** Bearer **TOKEN_MGOMEZ**
- **Header:** `Content-Type: application/json`
- **Body:**

```json
{
  "observations": "Prueba de caída de Product Service",
  "items": [
    {
      "productId": "REEMPLAZAR_UUID_PRODUCTO",
      "quantity": 1
    }
  ]
}
```

- **Esperado:** `503 Service Unavailable` con `"Product Service no está disponible"` en aproximadamente 2 segundos.

**Paso 3 — Restaurar el servicio**

```bash
docker compose start product-service
docker compose ps        # espera hasta ver "healthy"
```

**Interpretación:**

- ✅ **PASS:** `503` rápido y **sin** orden parcial en la base de datos.
- ❌ **FAIL:** la petición se cuelga, devuelve `201` o deja una orden incompleta.
- **Comprobación opcional:** `SELECT COUNT(*) FROM orders WHERE observations = 'Prueba de caída de Product Service';` debe devolver `0`.

**Evidencia:** status `503`, tiempo aproximado y `docker compose ps` con el servicio restaurado.

---

### 4.6 Elevation of Privilege (E)

#### E-01 · Acceso horizontal a una orden ajena (BOLA/IDOR)

- **Amenaza:** E-01 (Elevation of Privilege) — `lcastro` intenta leer una orden de `mgomez`.
- **CWE:** **CWE-639** · Authorization Bypass Through User-Controlled Key.
- **Activo/operación:** ACT-01/ACT-02 / `GET /api/v1/orders/{id}`.
- **Control a verificar:** validación de propiedad del recurso en `OrderService.getOrderById()`.
- **Preparación:** **TOKEN_LCASTRO** (sin logout) y **UUID_ORDEN** (de `mgomez`).

- **Método:** `GET`
- **URL:** `http://localhost:8080/api/v1/orders/REEMPLAZAR_UUID_ORDEN_DE_MGOMEZ` (reemplaza por **UUID_ORDEN**)
- **Auth:** Bearer **TOKEN_LCASTRO**
- **Body:** ninguno
- **Esperado:** `403 Forbidden` con `"No tiene permisos para consultar esta orden"`.

**Interpretación:**

- ✅ **PASS:** `403`; el cliente no puede leer órdenes ajenas.
- ❌ **FAIL:** `200` con los datos de la orden de `mgomez`.
- **Nota:** si devuelve `404`, el acceso también queda bloqueado, pero el comportamiento documentado es `403`.

**Evidencia:** status `403` y mensaje. **No hagas logout de `lcastro` todavía.**

---

#### E-02 · Escalada vertical de funciones (BFLA/RBAC)

- **Amenaza:** E-02 (Elevation of Privilege) — un `CLIENTE` intenta confirmar una orden, una función reservada a `ADMIN`/`OPERADOR`.
- **CWE:** **CWE-285** · Improper Authorization.
- **Activo/operación:** ACT-01/ACT-03 / `PATCH /api/v1/orders/{id}/status`, `GET /audit`, `DELETE`.
- **Control a verificar:** `@RequireRoles` y restricción de que un `CLIENTE` solo puede cancelar sus órdenes `PENDING`.
- **Preparación:** **TOKEN_MGOMEZ** y **UUID_ORDEN** en estado `PENDING` (antes de confirmarla como ADMIN).

- **Método:** `PATCH`
- **URL:** `http://localhost:8080/api/v1/orders/REEMPLAZAR_UUID_ORDEN/status` (usa **UUID_ORDEN**)
- **Auth:** Bearer **TOKEN_MGOMEZ**
- **Header:** `Content-Type: application/json`
- **Body:**

```json
{
  "status": "CONFIRMED"
}
```

- **Esperado:** `403 Forbidden` con `"Un cliente únicamente puede cancelar sus órdenes pendientes"`.

**Interpretación:**

- ✅ **PASS:** `403` y la orden sigue `PENDING`.
- ❌ **FAIL:** `200` y la orden pasa a `CONFIRMED` (auto-aprobación).
- **Casos opcionales del mismo control:** con TOKEN_MGOMEZ, `GET /api/v1/orders/{id}/audit` y `DELETE /api/v1/orders/{id}` también deben devolver `403`.

**Evidencia:** status `403` y mensaje.

---

#### E-03 · Roles obsoletos embebidos en el JWT

- **Amenaza:** E-03 (Elevation of Privilege) — un usuario conserva privilegios revocados porque el JWT contiene roles estáticos.
- **CWE:** **CWE-269** · Improper Privilege Management; **CWE-613** · Insufficient Session Expiration.
- **Activo/operación:** ACT-04 / `GET /api/v1/auth/me` y payload del JWT.
- **Control a verificar:** el JWT **no** incluye `roles`; los permisos se consultan en vivo en PostgreSQL.
- **Preparación:** **TOKEN_MGOMEZ**.

**Petición 1 — Consultar el usuario autenticado**

- **Método:** `GET`
- **URL:** `http://localhost:8080/api/v1/auth/me`
- **Auth:** Bearer **TOKEN_MGOMEZ**
- **Body:** ninguno
- **Esperado:** `200 OK` con los roles actuales del usuario (por ejemplo `["CLIENTE"]`).

**Petición 2 — Decodificar el JWT**

Copia el `accessToken` y decodifícalo en <https://jwt.io> o con:

```bash
python3 - <<'PY'
import base64, json
token = "PEGA_AQUI_EL_ACCESS_TOKEN"
payload = token.split(".")[1]
payload += "=" * (-len(payload) % 4)
print(json.dumps(json.loads(base64.urlsafe_b64decode(payload)), indent=2))
PY
```

- **Esperado:** el payload contiene `sub`, `username`, `tokenVersion`, `typ`, `iat`, `exp`, `aud`, `iss`, pero **no** contiene `roles`.

**Interpretación:**

- ✅ **PASS:** el JWT no trae `roles` y `/auth/me` devuelve los roles vigentes.
- ❌ **FAIL:** el JWT incluye `roles`; un cambio de permisos no surtiría efecto hasta que expire el token.

**Evidencia:** payload decodificado sin `roles` y respuesta de `/auth/me`.

---

#### E-04 · Rutas internas expuestas y privilegios mínimos

- **Amenaza:** E-04 (Elevation of Privilege) — un atacante con acceso a la app intenta `DROP TABLE`, `DELETE` o ejecutar procesos como `root`.
- **CWE:** **CWE-250** · Execution with Unnecessary Privileges.
- **Activo/operación:** ACT-01/ACT-03/ACT-06 / Gateway, MySQL y contenedores.
- **Control a verificar:** bloqueo de `/internal/*` en el Gateway, permisos mínimos de `order_user` y procesos no-root.

**Parte 1 — Ruta interna bloqueada en el Gateway (Thunder Client)**

- **Método:** `GET`
- **URL:** `http://localhost:8080/api/v1/internal/users/00000000-0000-0000-0000-000000000000`
- **Auth:** ninguna
- **Esperado:** `403 Forbidden` con `"Acceso externo denegado a rutas internas entre microservicios"`.

**Parte 2 — MySQL: `DELETE` y `DROP` denegados**

```bash
# DELETE debe ser denegado
docker exec secureshop-order-mysql mysql \
  -u order_user -p'Order_DB_2026.Change.This.Password' order_db \
  -e "DELETE FROM orders;"

# DROP también debe ser denegado
docker exec secureshop-order-mysql mysql \
  -u order_user -p'Order_DB_2026.Change.This.Password' order_db \
  -e "DROP TABLE orders;"

# SELECT sí debe funcionar
docker exec secureshop-order-mysql mysql \
  -u order_user -p'Order_DB_2026.Change.This.Password' order_db \
  -e "SELECT COUNT(*) AS n FROM orders;"
```

**Esperado:**

```text
ERROR 1142 (42000) at line 1: DELETE command denied to user 'order_user'@'localhost' for table 'orders'
ERROR 1142 (42000) at line 1: DROP command denied to user 'order_user'@'localhost' for table 'orders'
```

**Parte 3 — Procesos no-root (opcional)**

```bash
docker exec secureshop-order-service id -un    # appuser
docker exec secureshop-user-service id -un     # node
docker exec secureshop-product-service id -un  # appuser
```

**Interpretación:**

- ✅ **PASS:** `403` en el Gateway, `ERROR 1142` en MySQL y procesos no-root.
- ❌ **FAIL:** el `DELETE`/`DROP` funciona o el proceso corre como `root`.

**Evidencia:** captura del `403` y salida de MySQL con `ERROR 1142`.

---

## 5. Checklist de ejecución recomendado

Sigue este orden para evitar dependencias y bloqueos de rate limit:

- [ ] **1.** Preparación P1–P5: healthchecks, logins de `mgomez`, `jperez`, `lcastro` y UUID del producto.
- [ ] **2.** P6: crear la orden principal con `X-Request-Id: demo-defensa-01` → guardar **UUID_ORDEN**.
- [ ] **3.** P7: crear la orden secundaria → guardar **UUID_ORDEN_SEC**.
- [ ] **4.** S-01a: `GET /api/v1/orders` **sin JWT** → `401`.
- [ ] **5.** S-03: `POST /api/v1/orders` con `userId` ajeno → `403`.
- [ ] **6.** S-04: ruta interna por Gateway y directa sin clave → `403` y `403`.
- [ ] **7.** T-01: `unitPrice` en el body → `400`.
- [ ] **8.** T-03: `<script>` en `observations` → `400`.
- [ ] **9.** T-04: `X-Request-Id` malicioso → `200` y header hex de 32.
- [ ] **10.** D-02: `limit=5000` → `400`.
- [ ] **11.** I-01: listar usuarios → `200` sin `passwordHash`.
- [ ] **12.** I-02: directo sin clave → `403`; con clave → `200` mínimo.
- [ ] **13.** I-03/I-04: UUID inválido → `400` uniforme y headers seguros.
- [ ] **14.** E-03: `/auth/me` y JWT sin `roles`.
- [ ] **15.** E-02: `CLIENTE` intenta confirmar su orden `PENDING` → `403`.
- [ ] **16.** E-01: `lcastro` lee la orden de `mgomez` → `403`.
- [ ] **17.** R-01: `/audit` de la orden principal → `requestId: demo-defensa-01`.
- [ ] **18.** R-03: ADMIN confirma la orden principal → `200`, `version: 1`.
- [ ] **19.** T-02: intentar volver a `PENDING` → `409`.
- [ ] **20.** R-03: `/audit` de nuevo → `ORDER_CREATED` y `ORDER_STATUS_UPDATED`.
- [ ] **21.** R-04: precio a `1350.00`, reconsultar orden → snapshot intacto; restaurar a `1200.00`.
- [ ] **22.** R-02: eliminar lógicamente la orden secundaria → `204`, luego `404`, auditoría intacta.
- [ ] **23.** D-03: cuerpo de 2.3 MB por terminal → `413`.
- [ ] **24.** D-04: detener `product-service`, crear orden → `503`; reiniciar y esperar `healthy`.
- [ ] **25.** E-04: Gateway `403` + MySQL `ERROR 1142` + procesos no-root.
- [ ] **26.** S-01b: logout de `lcastro` → `204`; reutilizar el token → `401`.
- [ ] **27.** S-02: login inválido (una o dos veces) → `401` uniforme.
- [ ] **28.** D-01: ráfaga de login → `429`. **Último paso:** bloquea logins ~60 s.

---

## 6. Registro de evidencias

Copia esta tabla en tu informe y complétala con capturas de Thunder Client:

| ID | CWE | Petición (método y URL) | Status observado | Evidencia (mensaje/header) | ¿PASS? |
|---|---|---|---|---|---|
| S-01 | CWE-613 | `POST /auth/logout` + `GET /orders` | | | |
| S-02 | CWE-204, CWE-307 | `POST /auth/login` (inexistente y clave errónea) | | | |
| S-03 | CWE-284, CWE-639 | `POST /orders` con `userId` ajeno | | | |
| S-04 | CWE-306, CWE-290 | `GET /internal/users/{id}` (Gateway y directo) | | | |
| T-01 | CWE-915, CWE-472 | `POST /orders` con `unitPrice` | | | |
| T-02 | CWE-362, CWE-372 | `PATCH /orders/{id}/status` (`PENDING`) | | | |
| T-03 | CWE-20, CWE-79, CWE-89 | `POST /orders` con `<script>` | | | |
| T-04 | CWE-117, CWE-93 | `GET /health/orders` con `X-Request-Id` malicioso | | | |
| R-01 | CWE-778 | `GET /orders/{id}/audit` | | | |
| R-02 | CWE-223 | `DELETE /orders/{id}` + `GET` + `/audit` | | | |
| R-03 | CWE-779, CWE-778 | `GET /orders/{id}/audit` + MySQL | | | |
| R-04 | CWE-345 | `PATCH /products/{id}` + `GET /orders/{id}` | | | |
| I-01 | CWE-200, CWE-522 | `GET /users` | | | |
| I-02 | CWE-213, CWE-359 | `GET /internal/users/{id}` con y sin clave | | | |
| I-03 | CWE-209 | `GET /orders/no-es-un-uuid` | | | |
| I-04 | CWE-525, CWE-693 | Headers de la respuesta anterior | | | |
| D-01 | CWE-770 | `POST /auth/login` repetido | | | |
| D-02 | CWE-400 | `GET /orders?limit=5000` | | | |
| D-03 | CWE-789 | `POST /orders` con cuerpo de 2.3 MB | | | |
| D-04 | CWE-1088, CWE-636 | `POST /orders` con `product-service` caído | | | |
| E-01 | CWE-639 | `GET /orders/{id}` con `lcastro` | | | |
| E-02 | CWE-285 | `PATCH /orders/{id}/status` con `CLIENTE` | | | |
| E-03 | CWE-269, CWE-613 | `GET /auth/me` + JWT decodificado | | | |
| E-04 | CWE-250 | Gateway + MySQL + `id -un` | | | |

---

## 7. Problemas frecuentes

| Síntoma | Causa probable | Solución |
|---|---|---|
| `No matching import provider found` al importar | Tu versión de Thunder Client no reconoce el formato nativo `thunder-collection` | Importa `docs/postman-collection_SecureShop.json` (formato Postman 2.1.0). |
| `401` donde esperabas `403` | Token ausente, vencido, de otro usuario o revocado por un logout previo | Vuelve a hacer login y pega el token correcto. Recuerda que S-01 revoca el token de `lcastro`. |
| `403` genérico inesperado | El token no tiene el rol requerido | Verifica el usuario: `jperez` es ADMIN, `mgomez`/`lcastro` son CLIENTE. |
| `429` antes de la prueba D-01 | Ya se agotaron los intentos/min por los logins de preparación | Espera 60 s. |
| `404 Orden no encontrada` | La orden fue eliminada lógicamente o el UUID es incorrecto | Crea otra orden o usa el UUID correcto. |
| `503` de forma inesperada | `product-service` o `user-service` no está disponible | `docker compose ps` y `docker compose start <servicio>`. |
| `400` con “Propiedad no permitida” | Enviaste un campo no declarado (correcto para T-01) | Es el resultado esperado; revisa que sea la prueba T-01. |
| `Server: nginx` sin número de versión | Correcto (`server_tokens off`) | No es un error; demuestra I-03. |
| Headers de seguridad duplicados | Nginx y el microservicio los inyectan ambos | No afecta la prueba; ambos valores son iguales. |
| El body muestra `2400.0` | Representación numérica de JSON | El valor exacto en MySQL es `2400.00`. |

---

## 8. Resultados reales verificados (2026-12-10)

Corrida ejecutada contra `docker compose` local, con los 7 contenedores `healthy`.

| ID | CWE | Resultado observado |
|---|---|---|
| S-01 | CWE-613 | `204` en logout y `401 Token inválido o sesión expirada` al reutilizar el token. |
| S-02 | CWE-204, CWE-307 | `401 Credenciales inválidas`; 6.º intento: `429 ThrottlerException: Too Many Requests`; siguientes: `429` JSON del gateway. |
| S-03 | CWE-284, CWE-639 | `403 Un cliente únicamente puede registrar órdenes para su propio usuario`. |
| S-04 | CWE-306, CWE-290 | Gateway `403 Acceso externo denegado a rutas internas entre microservicios`; directo sin clave `403 Acceso restringido exclusivamente a comunicación interna entre microservicios`. |
| T-01 | CWE-915, CWE-472 | `400 Propiedad no permitida en la solicitud: unitPrice`. |
| T-02 | CWE-362, CWE-372 | `409 Transición de estado inválida de CONFIRMED a PENDING`; `version` de `0` a `1` en el cambio válido. |
| T-03 | CWE-20, CWE-79, CWE-89 | `400 ["observations: observations contiene etiquetas HTML o caracteres de control no permitidos"]`. |
| T-04 | CWE-117, CWE-93 | `X-Request-Id` malicioso reemplazado por `a3f9f9b0c843b4ed8bd1283a9f3c504d`; `Server: nginx`. |
| R-01 | CWE-778 | La auditoría conserva `requestId: demo-defensa-01` en `ORDER_CREATED`. |
| R-02 | CWE-223 | `204`, luego `404 Orden no encontrada`; auditoría conserva `ORDER_CREATED` y `ORDER_SOFT_DELETED`. |
| R-03 | CWE-779, CWE-778 | `200` con `ORDER_CREATED`/`ORDER_STATUS_UPDATED`, actor y `requestId`; MySQL deniega `UPDATE`/`DELETE` con `ERROR 1142`. |
| R-04 | CWE-345 | Tras cambiar el precio a `1350.00`, la orden conservó `unitPrice: 1200.0` y `total: 2400.0`. |
| I-01 | CWE-200, CWE-522 | `200` sin `password` ni `passwordHash`. |
| I-02 | CWE-213, CWE-359 | Sin clave `403`; con clave `200 {"id":"...","username":"mgomez","estado":true}`. |
| I-03 | CWE-209 | `400 {"statusCode":400,"message":"Parámetro de solicitud con formato inválido",...}` sin stack trace; `Server: nginx`. |
| I-04 | CWE-525, CWE-693 | `Cache-Control: no-store`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Content-Security-Policy`, `Referrer-Policy: no-referrer`. |
| D-01 | CWE-770 | `429` a partir del 6.º intento en menos de 60 s. |
| D-02 | CWE-400 | `400 ["limit no puede superar 100"]`. |
| D-03 | CWE-789 | `413 Request Entity Too Large` (HTML de Nginx) con cuerpo de 2.3 MB. |
| D-04 | CWE-1088, CWE-636 | `503 Product Service no está disponible` en ~2.05 s; servicio reiniciado y `healthy`. |
| E-01 | CWE-639 | `403 No tiene permisos para consultar esta orden`. |
| E-02 | CWE-285 | `403 Un cliente únicamente puede cancelar sus órdenes pendientes`. |
| E-03 | CWE-269, CWE-613 | JWT con `sub`, `username`, `tokenVersion`, `typ`, `iat`, `exp`, `aud`, `iss`; **sin** `roles`. |
| E-04 | CWE-250 | `ERROR 1142 (42000): DELETE command denied` y `DROP command denied`; `SELECT` funciona; procesos `appuser`/`node`. |

Con esto queda demostrado que los **24 controles STRIDE** están implementados y son verificables de forma reproducible desde Thunder Client (y terminal para D-03, D-04 y E-04).
