from uuid import UUID

from fastapi import (
    APIRouter,
    Depends,
    HTTPException,
    Query,
    status,
)

from sqlalchemy.exc import (
    IntegrityError,
)

from sqlalchemy.orm import Session

from app.api.deps import get_db

from app.crud.product import (
    create_product,
    delete_product,
    get_product,
    get_products,
    update_product,
)

from app.schemas.auth import (
    AuthenticatedUser,
)

from app.schemas.product import (
    ProductCreate,
    ProductRead,
    ProductUpdate,
)

from app.security.dependencies import (
    require_roles,
)

from app.security.roles import (
    ADMIN_ONLY,
    PRODUCT_WRITE_ROLES,
    READ_ROLES,
)

router = APIRouter(
    prefix="/products",
    tags=["Products"],
)


# ============================================================
# CREAR
# ADMIN / OPERADOR
# ============================================================


@router.post(
    "/",
    response_model=ProductRead,
    status_code=status.HTTP_201_CREATED,
    summary="Registrar un nuevo producto",
    description=(
        "Crea un producto en el catálogo con validación de precios y stock no negativos [STRIDE - T3]. "
        "**Roles permitidos:** `ADMIN`, `OPERADOR` [STRIDE - E2]."
    ),
    responses={
        401: {"description": "Token JWT ausente, inválido o revocado."},
        403: {"description": "Rol insuficiente (requiere ADMIN u OPERADOR)."},
        409: {"description": "Conflicto: ya existe un producto registrado con ese SKU."},
    },
)
def create_product_endpoint(
    payload: ProductCreate,
    _current_user: AuthenticatedUser = Depends(require_roles(*PRODUCT_WRITE_ROLES)),
    db: Session = Depends(get_db),
):

    try:

        return create_product(
            db,
            payload,
        )

    except IntegrityError:

        db.rollback()

        raise HTTPException(
            status_code=409,
            detail=("Ya existe un producto " "con ese SKU"),
        )


# ============================================================
# LISTAR
# ADMIN / OPERADOR / CLIENTE
# ============================================================


@router.get(
    "/",
    response_model=list[ProductRead],
    summary="Listar productos con paginación segura",
    description=(
        "Consulta los productos activos (no eliminados lógicamente) con límite máximo de 100 registros por página [STRIDE - D2]. "
        "**Roles permitidos:** `ADMIN`, `OPERADOR`, `CLIENTE`."
    ),
    responses={
        401: {"description": "Token JWT ausente, inválido o revocado."},
    },
)
def list_products_endpoint(
    page: int = Query(
        1,
        ge=1,
        description="Número de página (>= 1)",
    ),
    limit: int = Query(
        20,
        ge=1,
        le=100,
        description="Cantidad máxima de productos por página (1 a 100)",
    ),
    _current_user: AuthenticatedUser = Depends(require_roles(*READ_ROLES)),
    db: Session = Depends(get_db),
):

    skip = (page - 1) * limit

    return get_products(
        db,
        skip=skip,
        limit=limit,
    )


# ============================================================
# CONSULTAR
# ADMIN / OPERADOR / CLIENTE
# ============================================================


@router.get(
    "/{product_id}",
    response_model=ProductRead,
    summary="Consultar producto por UUID",
    description=(
        "Obtiene el detalle completo de un producto activo mediante su identificador UUID. "
        "**Roles permitidos:** `ADMIN`, `OPERADOR`, `CLIENTE`."
    ),
    responses={
        401: {"description": "Token JWT ausente, inválido o revocado."},
        404: {"description": "Producto no encontrado o eliminado lógicamente."},
    },
)
def get_product_endpoint(
    product_id: UUID,
    _current_user: AuthenticatedUser = Depends(require_roles(*READ_ROLES)),
    db: Session = Depends(get_db),
):

    db_obj = get_product(
        db,
        product_id,
    )

    if not db_obj:

        raise HTTPException(
            status_code=404,
            detail=("Producto no encontrado"),
        )

    return db_obj


# ============================================================
# ACTUALIZAR
# ADMIN / OPERADOR
# ============================================================


@router.patch(
    "/{product_id}",
    response_model=ProductRead,
    summary="Actualizar parcialmente un producto",
    description=(
        "Permite actualizar precio de venta, stock, estado o metadatos de un producto. "
        "Las órdenes históricas en `Order Service` conservan su snapshot original [STRIDE - R4]. "
        "**Roles permitidos:** `ADMIN`, `OPERADOR`."
    ),
    responses={
        401: {"description": "Token JWT ausente, inválido o revocado."},
        403: {"description": "Rol insuficiente (requiere ADMIN u OPERADOR)."},
        404: {"description": "Producto no encontrado."},
        409: {"description": "Conflicto de integridad (SKU duplicado)."},
    },
)
def update_product_endpoint(
    product_id: UUID,
    payload: ProductUpdate,
    _current_user: AuthenticatedUser = Depends(require_roles(*PRODUCT_WRITE_ROLES)),
    db: Session = Depends(get_db),
):

    db_obj = get_product(
        db,
        product_id,
    )

    if not db_obj:

        raise HTTPException(
            status_code=404,
            detail=("Producto no encontrado"),
        )

    try:

        return update_product(
            db,
            db_obj,
            payload,
        )

    except IntegrityError:

        db.rollback()

        raise HTTPException(
            status_code=409,
            detail=("Conflicto al actualizar " "el producto"),
        )


# ============================================================
# ELIMINAR
# SOLO ADMIN
# ============================================================


@router.delete(
    "/{product_id}",
    response_model=ProductRead,
    summary="Eliminación lógica de un producto",
    description=(
        "Desactiva el producto (`estado = false`) y registra `fecha_eliminacion` (*Soft Delete*) preservando auditoría [STRIDE - R2]. "
        "**Rol permitido:** exclusivamente `ADMIN`."
    ),
    responses={
        401: {"description": "Token JWT ausente, inválido o revocado."},
        403: {"description": "Rol insuficiente (requiere exclusivamente ADMIN)."},
        404: {"description": "Producto no encontrado."},
    },
)
def delete_product_endpoint(
    product_id: UUID,
    _current_user: AuthenticatedUser = Depends(require_roles(*ADMIN_ONLY)),
    db: Session = Depends(get_db),
):

    db_obj = get_product(
        db,
        product_id,
    )

    if not db_obj:

        raise HTTPException(
            status_code=404,
            detail=("Producto no encontrado"),
        )

    return delete_product(
        db,
        db_obj,
    )
