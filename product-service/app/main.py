from contextlib import (
    asynccontextmanager,
)
import re
from uuid import uuid4

import httpx

from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse

from app.api.v1.api import (
    api_router,
)

from app.core.config import (
    settings,
)

from app.db.init_db import (
    init_db,
)

from app.db.seed import (
    seed_database,
)


@asynccontextmanager
async def lifespan(
    app: FastAPI,
):

    print("🚀 Iniciando Product Service...")

    # ========================================
    # Base de datos
    # ========================================

    init_db()

    if settings.ENABLE_SEED:

        seed_database()

    # ========================================
    # [STRIDE - D4 (Denial of Service / Fallo en cascada)]
    # Cliente HTTP compartido con connection pooling y timeouts cortos
    # (2s connect, 3s total) para fallar cerrado sin agotar recursos.
    # ========================================

    timeout = httpx.Timeout(
        settings.USER_SERVICE_TIMEOUT_SECONDS,
        connect=2.0,
    )

    app.state.user_service_client = httpx.AsyncClient(
        base_url=(settings.USER_SERVICE_URL.rstrip("/")),
        timeout=timeout,
        follow_redirects=False,
    )

    print("✅ Product Service inicializado")

    try:

        yield

    finally:

        await app.state.user_service_client.aclose()

        print("🛑 Product Service detenido")


OPENAPI_TAGS = [
    {
        "name": "Health",
        "description": "Verificación pública de disponibilidad del microservicio.",
    },
    {
        "name": "Products",
        "description": "Gestión de catálogo de productos, precios autoritativos y stock con control RBAC.",
    },
    {
        "name": "Categories",
        "description": "Administración de categorías de productos (lectura general, escritura exclusiva ADMIN).",
    },
    {
        "name": "Product Categories",
        "description": "Asignación y consulta de relaciones muchos-a-muchos entre productos y categorías.",
    },
    {
        "name": "Internal",
        "description": "Endpoints internos servicio-a-servicio protegidos con X-Internal-Api-Key + JWT para validación síncrona desde Order Service.",
    },
]

app = FastAPI(
    title="Product Service — SecureShop API",
    version=settings.APP_VERSION,
    description=(
        "Microservicio de gestión de **Catálogo, Inventario y Precios Autoritativos** de **SecureShop**.\n\n"
        "### Controles de Seguridad (STRIDE)\n"
        "- **Introspección JWT en tiempo real (`S1` / `E3`):** Valida cada token contra `User Service (/api/v1/auth/me)` sin compartir `JWT_SECRET` y aplicando diseño *Fail-Closed* (`503`).\n"
        "- **Política RBAC (`E2`):** Lectura permitida a `ADMIN`, `OPERADOR` y `CLIENTE`; creación/edición de productos a `ADMIN` y `OPERADOR`; eliminación lógica (`R2`) exclusiva para `ADMIN`.\n"
        "- **Fuente autoritativa de precios (`T1` / `R4`):** Entrega precio de venta, SKU, nombre y stock validados a `Order Service` mediante `/api/v1/internal/products/{id}` protegido con `X-Internal-Api-Key` (`S4` / `E4`)."
    ),
    openapi_tags=OPENAPI_TAGS,
    servers=[
        {"url": "http://localhost:8000", "description": "Acceso directo a Product Service"},
        {"url": "http://localhost:8080", "description": "Acceso a través del API Gateway"},
    ],
    lifespan=lifespan,
)

SAFE_REQUEST_ID_RE = re.compile(r"^[A-Za-z0-9._-]{1,64}$")


# ============================================
# [STRIDE - T4 (Header Injection), R1 (Trazabilidad) e I4 (Security Headers)]
# Módulo: product-service/app/main.py
# Valida X-Request-Id contra CRLF/Log Forging e inyecta cabeceras seguras.
# ============================================
@app.middleware("http")
async def security_and_request_id_middleware(request: Request, call_next):
    incoming_id = request.headers.get("X-Request-Id")
    request_id = (
        incoming_id
        if incoming_id and SAFE_REQUEST_ID_RE.match(incoming_id)
        else str(uuid4())
    )
    request.state.request_id = request_id

    response = await call_next(request)
    response.headers["X-Request-Id"] = request_id
    response.headers["X-Content-Type-Options"] = "nosniff"
    response.headers["X-Frame-Options"] = "DENY"
    response.headers["Referrer-Policy"] = "no-referrer"
    response.headers["Cache-Control"] = "no-store"
    return response


# ============================================
# [STRIDE - I3 (Information Disclosure)]
# Captura errores inesperados sin filtrar stack traces al cliente.
# ============================================
@app.exception_handler(Exception)
async def global_unexpected_exception_handler(request: Request, _exc: Exception):
    req_id = getattr(request.state, "request_id", str(uuid4()))
    return JSONResponse(
        status_code=500,
        content={
            "statusCode": 500,
            "message": "Internal server error",
            "path": request.url.path,
            "requestId": req_id,
        },
        headers={"X-Request-Id": req_id},
    )


# ============================================
# Health público
# ============================================


@app.get(
    "/health",
    tags=["Health"],
    summary="Verificar estado operativo de Product Service",
    description="Endpoint público sin autenticación para healthchecks de Docker y del API Gateway (/health/products).",
)
def health():

    return {
        "status": "ok",
        "service": settings.APP_NAME,
    }


# ============================================
# API
# ============================================

app.include_router(
    api_router,
    prefix=settings.API_V1_STR,
)
