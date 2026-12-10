import {
  Body,
  Controller,
  Delete,
  Get,
  HttpCode,
  HttpStatus,
  Param,
  ParseUUIDPipe,
  Patch,
  Post,
  Query,
} from '@nestjs/common';
import {
  ApiBearerAuth,
  ApiOperation,
  ApiParam,
  ApiResponse,
  ApiTags,
} from '@nestjs/swagger';
import { Throttle } from '@nestjs/throttler';
import { CreateUserDto } from './dto/create-user.dto.js';
import { UpdateUserDto } from './dto/update-user.dto.js';
import { ResetPasswordDto } from './dto/reset-password.dto.js';
import { UpdateProfileDto } from './dto/update-profile.dto.js';
import { PreviewUsernameDto } from './dto/preview-username.dto.js';
import { CurrentUser } from '../auth/decorators/current-user/current-user.decorator.js';
import type { AuthenticatedUser } from '../auth/interfaces/authenticated-user/authenticated-user.interface.js';
import { UsersService } from './users.service.js';
import { CedulaPipe } from '../common/pipes/cedula/cedula.pipe.js';
import { PaginationQueryDto } from '../common/dto/pagination-query.dto/pagination-query.dto.js';
import { Roles } from '../auth/decorators/roles/roles.decorator.js';

@ApiTags('Usuarios (Users)')
@ApiBearerAuth()
@Controller('users')
export class UsersController {
  constructor(private readonly usersService: UsersService) {}

  @Post()
  @Roles('ADMIN')
  @Throttle({ default: { limit: 10, ttl: 60_000 } })
  @ApiOperation({
    summary: 'Registrar un nuevo usuario (Solo ADMIN)',
    description:
      'Genera automáticamente un `username` disponible, almacena el hash Argon2id sin exponer `passwordHash` [STRIDE - I1] y opcionalmente asigna un rol inicial en transacción.',
  })
  @ApiResponse({ status: 201, description: 'Usuario creado exitosamente.' })
  @ApiResponse({ status: 400, description: 'Datos inválidos o propiedades no permitidas [STRIDE - T1].' })
  @ApiResponse({ status: 403, description: 'Acceso denegado: requiere rol ADMIN [STRIDE - E2].' })
  @ApiResponse({ status: 409, description: 'Conflicto por cédula, correo o teléfono duplicado.' })
  create(@Body() dto: CreateUserDto) {
    return this.usersService.create(dto);
  }

  @Post('username-preview')
  @Roles('ADMIN')
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary: 'Previsualizar nombre de usuario sugerido (Solo ADMIN)',
    description: 'Calcula el `username` único que se asignaría a partir de los nombres y apellidos.',
  })
  @ApiResponse({ status: 200, description: 'Username disponible sugerido.' })
  previewUsername(@Body() { nombres, apellidos }: PreviewUsernameDto) {
    return this.usersService.previewUsername(nombres, apellidos);
  }

  @Get()
  @Roles('ADMIN', 'OPERADOR')
  @ApiOperation({
    summary: 'Listar usuarios con paginación segura (ADMIN / OPERADOR)',
    description:
      'Retorna usuarios paginados (`limit <= 100` [STRIDE - D2]) excluyendo estrictamente `passwordHash` [STRIDE - I1].',
  })
  @ApiResponse({ status: 200, description: 'Listado paginado de usuarios con metadatos.' })
  @ApiResponse({ status: 403, description: 'Requiere rol ADMIN u OPERADOR.' })
  findAll(@Query() pagination: PaginationQueryDto) {
    return this.usersService.findAll(pagination);
  }

  @Get('cedula/:cedula')
  @Roles('ADMIN', 'OPERADOR')
  @ApiOperation({
    summary: 'Buscar usuario por número de cédula (ADMIN / OPERADOR)',
    description: 'Valida formato estricto de 10 dígitos mediante `CedulaPipe` [STRIDE - T3].',
  })
  @ApiParam({ name: 'cedula', description: 'Cédula de 10 dígitos numéricos', example: '1712345675' })
  @ApiResponse({ status: 200, description: 'Usuario encontrado.' })
  @ApiResponse({ status: 404, description: 'Usuario no encontrado.' })
  findByCedula(@Param('cedula', CedulaPipe) cedula: string) {
    return this.usersService.findByCedula(cedula);
  }

  @Get('me')
  @ApiOperation({
    summary: 'Consultar perfil propio del usuario autenticado',
    description: 'Retorna los datos de perfil y roles vigentes del titular del token JWT.',
  })
  @ApiResponse({ status: 200, description: 'Perfil del usuario autenticado.' })
  async profile(@CurrentUser() user: AuthenticatedUser) {
    return { ...(await this.usersService.getProfile(user.userId)), roles: user.roles };
  }

  @Patch('me')
  @ApiOperation({
    summary: 'Actualizar perfil propio del usuario autenticado',
    description: 'Permite al usuario autenticado actualizar datos permitidos de su propio perfil.',
  })
  @ApiResponse({ status: 200, description: 'Perfil actualizado.' })
  updateProfile(@CurrentUser() user: AuthenticatedUser, @Body() dto: UpdateProfileDto) {
    return this.usersService.updateProfile(user.userId, dto);
  }

  @Get(':id')
  @Roles('ADMIN', 'OPERADOR')
  @ApiOperation({
    summary: 'Consultar usuario por UUID (ADMIN / OPERADOR)',
    description: 'Obtiene el detalle administrativo de un usuario y sus roles asignados.',
  })
  @ApiParam({ name: 'id', description: 'UUID v4 del usuario' })
  @ApiResponse({ status: 200, description: 'Detalle del usuario.' })
  @ApiResponse({ status: 404, description: 'Usuario no encontrado.' })
  findOne(@Param('id', new ParseUUIDPipe({ version: '4' })) id: string) {
    return this.usersService.findOne(id);
  }

  @Get(':id/avatar')
  @Roles('ADMIN', 'OPERADOR')
  @ApiOperation({
    summary: 'Obtener avatar de un usuario por UUID (ADMIN / OPERADOR)',
    description: 'Consulta el campo avatar bajo demanda para no sobrecargar los listados generales.',
  })
  avatar(@Param('id', new ParseUUIDPipe({ version: '4' })) id: string) {
    return this.usersService.getAvatar(id);
  }

  @Patch(':id')
  @Roles('ADMIN')
  @ApiOperation({
    summary: 'Actualizar datos de un usuario (Solo ADMIN)',
    description: 'Modifica parcialmente un usuario existente verificando unicidad y control de versión.',
  })
  @ApiResponse({ status: 200, description: 'Usuario actualizado.' })
  @ApiResponse({ status: 404, description: 'Usuario no encontrado.' })
  update(
    @Param('id', new ParseUUIDPipe({ version: '4' })) id: string,
    @Body() dto: UpdateUserDto,
  ) {
    return this.usersService.update(id, dto);
  }

  @Patch(':id/password')
  @Roles('ADMIN')
  @Throttle({ default: { limit: 10, ttl: 60_000 } })
  @HttpCode(HttpStatus.NO_CONTENT)
  @ApiOperation({
    summary: 'Restablecer contraseña e invalidar sesiones previas (Solo ADMIN)',
    description:
      'Actualiza el hash Argon2id e incrementa `token_version` [STRIDE - S1] para revocar inmediatamente sesiones anteriores.',
  })
  @ApiResponse({ status: 204, description: 'Contraseña actualizada y tokens previos revocados.' })
  resetPassword(
    @Param('id', new ParseUUIDPipe({ version: '4' })) id: string,
    @Body() dto: ResetPasswordDto,
  ) {
    return this.usersService.resetPassword(id, dto);
  }

  @Delete(':id')
  @Roles('ADMIN')
  @HttpCode(HttpStatus.NO_CONTENT)
  @ApiOperation({
    summary: 'Eliminación lógica de un usuario (Solo ADMIN)',
    description:
      'Marca `fecha_eliminacion` (*Soft Delete*) preservando trazabilidad histórica [STRIDE - R2].',
  })
  @ApiResponse({ status: 204, description: 'Usuario eliminado lógicamente.' })
  @ApiResponse({ status: 404, description: 'Usuario no encontrado.' })
  async remove(@Param('id', new ParseUUIDPipe({ version: '4' })) id: string): Promise<void> {
    await this.usersService.remove(id);
  }
}
