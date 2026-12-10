from collections.abc import Callable
import hmac

from fastapi import (
    Depends,
    Header,
    HTTPException,
    Request,
    Security,
    status,
)

from fastapi.security import (
    HTTPAuthorizationCredentials,
    HTTPBearer,
)

from app.clients.user_service import (
    validate_user_token,
)
from app.core.config import settings

from app.schemas.auth import (
    AuthenticatedUser,
)


# ============================================
# Bearer JWT
# ============================================

bearer_scheme = HTTPBearer(
    scheme_name="BearerAuth",
    bearerFormat="JWT",
    description=(
        "JWT generado por User Service"
    ),
    auto_error=False,
)


# ============================================
# [STRIDE - S1 (Spoofing / Introspección JWT)]
# Módulo: product-service/app/security/dependencies.py
# Valida el token Bearer delegando en User Service (/api/v1/auth/me)
# sin compartir JWT_SECRET y respetando logout inmediato.
# ============================================

async def get_current_user(
    request: Request,

    credentials:
        HTTPAuthorizationCredentials
        | None = Security(
            bearer_scheme
        ),
) -> AuthenticatedUser:

    if credentials is None:

        raise HTTPException(
            status_code=
                status.HTTP_401_UNAUTHORIZED,
            detail=(
                "Se requiere un token de acceso"
            ),
            headers={
                "WWW-Authenticate":
                    "Bearer",
            },
        )

    if (
        credentials.scheme.lower()
        != "bearer"
    ):

        raise HTTPException(
            status_code=
                status.HTTP_401_UNAUTHORIZED,
            detail=(
                "Esquema de autenticación "
                "inválido"
            ),
            headers={
                "WWW-Authenticate":
                    "Bearer",
            },
        )

    client = (
        request
        .app
        .state
        .user_service_client
    )

    request_id = (
        request.headers.get(
            "X-Request-Id"
        )
    )

    return await validate_user_token(
        client=client,
        token=credentials.credentials,
        request_id=request_id,
    )


# ============================================
# [STRIDE - E2 y E3 (Elevation of Privilege / RBAC)]
# Verifica roles activos devueltos en tiempo real por User Service.
# ============================================

def require_roles(
    *allowed_roles: str,
) -> Callable:

    normalized_allowed = {
        role.upper()
        for role in allowed_roles
    }

    async def role_dependency(
        current_user:
            AuthenticatedUser = Depends(
                get_current_user
            ),
    ) -> AuthenticatedUser:

        user_roles = {
            role.upper()
            for role
            in current_user.roles
        }

        authorized = bool(
            user_roles
            & normalized_allowed
        )

        if not authorized:

            raise HTTPException(
                status_code=
                    status.HTTP_403_FORBIDDEN,
                detail=(
                    "No posee los roles "
                    "requeridos para realizar "
                    "esta operación"
                ),
            )

        return current_user

    return role_dependency


# ============================================
# [STRIDE - S4 (Spoofing S2S) y E4 (Aislamiento Interno)]
# Módulo: product-service/app/security/dependencies.py
# Valida en tiempo constante (hmac.compare_digest) la cabecera
# X-Internal-Api-Key enviada únicamente por microservicios internos.
# ============================================

async def verify_internal_api_key(
    x_internal_api_key: str | None = Header(
        default=None,
        alias="X-Internal-Api-Key",
    ),
) -> None:

    if not x_internal_api_key:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Acceso restringido exclusivamente a comunicación interna entre microservicios",
        )

    is_valid = hmac.compare_digest(
        x_internal_api_key.encode("utf-8"),
        settings.INTERNAL_API_KEY.encode("utf-8"),
    )

    if not is_valid:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Credencial interna de microservicio inválida",
        )