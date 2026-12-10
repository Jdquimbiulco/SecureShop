from datetime import datetime
from decimal import Decimal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field


class ProductBase(BaseModel):
    sku: str = Field(
        min_length=2,
        max_length=50,
        description="Código único de inventario (SKU) del producto",
        examples=["PROD-100"],
    )
    nombre: str = Field(
        min_length=2,
        max_length=150,
        description="Nombre comercial del producto",
        examples=["Monitor LG UltraGear 27 pulgadas"],
    )
    descripcion: str | None = Field(
        default=None,
        max_length=1000,
        description="Descripción detallada del producto",
        examples=["Monitor IPS Full HD 144Hz con tecnología FreeSync"],
    )
    marca: str | None = Field(
        default=None,
        max_length=100,
        description="Marca o fabricante",
        examples=["LG"],
    )
    precio_venta: Decimal = Field(
        gt=0,
        description="Precio unitario autoritativo de venta (USD)",
        examples=["249.99"],
    )
    stock: int = Field(
        ge=0,
        description="Cantidad de unidades disponibles en inventario",
        examples=[15],
    )
    stock_minimo: int = Field(
        ge=0,
        description="Umbral mínimo de alerta de reposición",
        examples=[3],
    )
    estado: bool = Field(
        default=True,
        description="Indica si el producto está activo y habilitado para la venta",
    )


class ProductCreate(ProductBase):
    pass


class ProductUpdate(BaseModel):
    sku: str | None = Field(default=None, min_length=2, max_length=50, description="Nuevo código SKU único")
    nombre: str | None = Field(default=None, min_length=2, max_length=150, description="Nuevo nombre comercial")
    descripcion: str | None = Field(default=None, max_length=1000, description="Nueva descripción")
    marca: str | None = Field(default=None, max_length=100, description="Nueva marca")
    precio_venta: Decimal | None = Field(default=None, gt=0, description="Nuevo precio unitario de venta (> 0)")
    stock: int | None = Field(default=None, ge=0, description="Nuevo stock disponible (>= 0)")
    stock_minimo: int | None = Field(default=None, ge=0, description="Nuevo stock mínimo (>= 0)")
    estado: bool | None = Field(default=None, description="Estado activo/inactivo del producto")


class ProductRead(ProductBase):
    id: UUID = Field(description="Identificador único UUID del producto")
    fecha_creacion: datetime = Field(description="Fecha y hora de registro")
    fecha_actualizacion: datetime = Field(description="Fecha y hora de última modificación")
    fecha_eliminacion: datetime | None = Field(default=None, description="Fecha de eliminación lógica (NULL si está activo)")

    model_config = ConfigDict(from_attributes=True)


class ProductInternalRead(BaseModel):
    id: UUID = Field(description="UUID del producto validado")
    sku: str = Field(description="SKU para snapshot en Order Service")
    nombre: str = Field(description="Nombre del producto para snapshot en Order Service")
    precio_venta: Decimal = Field(description="Precio unitario autoritativo para cálculo de subtotal")
    stock: int = Field(description="Unidades disponibles para validar cantidad solicitada")
    stock_minimo: int = Field(description="Stock mínimo configurado")
    estado: bool = Field(description="Indica si el producto se encuentra activo para venta")

    model_config = ConfigDict(from_attributes=True)
