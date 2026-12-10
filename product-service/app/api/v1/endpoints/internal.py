from uuid import UUID

from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy.orm import Session

from app.api.deps import get_db
from app.crud.product import get_product
from app.schemas.auth import AuthenticatedUser
from app.schemas.product import ProductInternalRead
from app.security.dependencies import require_roles, verify_internal_api_key
from app.security.roles import READ_ROLES

router = APIRouter(
    prefix="/internal/products",
    tags=["Internal"],
)


# [STRIDE - S4, T1, E4]
# Módulo: product-service/app/api/v1/endpoints/internal.py
# - S4 / E4: Requiere X-Internal-Api-Key válida (verify_internal_api_key) + JWT activo.
# - T1: Entrega precio_venta, stock, sku y nombre autoritativos para el snapshot de Order Service.
@router.get(
    "/{product_id}",
    response_model=ProductInternalRead,
    dependencies=[Depends(verify_internal_api_key)],
    summary="[Interno S2S] Consultar producto para validación y snapshot de orden",
    description=(
        "Endpoint exclusivo para `Order Service` (bloqueado con 403 en el API Gateway). "
        "Exige cabecera `X-Internal-Api-Key` verificada en tiempo constante [STRIDE - S4/E4] + JWT activo, "
        "y devuelve SKU, nombre, precio de venta autoritativo, stock y estado [STRIDE - T1]."
    ),
    responses={
        401: {"description": "Token JWT inválido o sesión revocada."},
        403: {"description": "Falta cabecera X-Internal-Api-Key válida."},
        404: {"description": "Producto inexistente o eliminado lógicamente."},
    },
)
def get_product_for_internal_validation(
    product_id: UUID,
    _current_user: AuthenticatedUser = Depends(require_roles(*READ_ROLES)),
    db: Session = Depends(get_db),
):
    db_obj = get_product(db, product_id)
    if not db_obj:
        raise HTTPException(
            status_code=404,
            detail="Producto no encontrado",
        )
    return db_obj
