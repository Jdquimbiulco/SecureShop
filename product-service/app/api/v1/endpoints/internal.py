from uuid import UUID

from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy.orm import Session

from app.api.deps import get_db
from app.crud.product import get_product
from app.schemas.auth import AuthenticatedUser
from app.schemas.product import ProductInternalRead
from app.security.dependencies import require_roles
from app.security.roles import READ_ROLES

router = APIRouter(
    prefix="/internal/products",
    tags=["Internal"],
)


@router.get(
    "/{product_id}",
    response_model=ProductInternalRead,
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
