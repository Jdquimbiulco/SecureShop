from datetime import datetime
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field


class CategoryBase(BaseModel):
    codigo: str = Field(
        min_length=2,
        max_length=50,
        description="Código corto único de la categoría",
        examples=["MON"],
    )
    nombre: str = Field(
        min_length=2,
        max_length=150,
        description="Nombre descriptivo de la categoría",
        examples=["Monitores"],
    )
    descripcion: str | None = Field(
        default=None,
        max_length=1000,
        description="Descripción opcional de la categoría",
        examples=["Monitores y pantallas de alta definición"],
    )
    estado: bool = Field(default=True, description="Indica si la categoría está activa")


class CategoryCreate(CategoryBase):
    pass


class CategoryUpdate(BaseModel):
    codigo: str | None = Field(default=None, min_length=2, max_length=50, description="Nuevo código único")
    nombre: str | None = Field(default=None, min_length=2, max_length=150, description="Nuevo nombre")
    descripcion: str | None = Field(default=None, max_length=1000, description="Nueva descripción")
    estado: bool | None = Field(default=None, description="Estado activo/inactivo")


class CategoryRead(CategoryBase):
    id: UUID = Field(description="UUID de la categoría")
    fecha_creacion: datetime = Field(description="Fecha de creación")
    fecha_actualizacion: datetime = Field(description="Fecha de última actualización")
    fecha_eliminacion: datetime | None = Field(default=None, description="Fecha de eliminación lógica")

    model_config = ConfigDict(from_attributes=True)
