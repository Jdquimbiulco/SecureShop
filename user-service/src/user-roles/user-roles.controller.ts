import {
  Body,
  Controller,
  Delete,
  Get,
  HttpCode,
  HttpStatus,
  Param,
  ParseUUIDPipe,
  Post,
} from '@nestjs/common';

import { ApiBearerAuth, ApiOperation, ApiResponse, ApiTags } from '@nestjs/swagger';
import { Throttle } from '@nestjs/throttler';
import { CreateUserRoleDto } from './dto/create-user-role.dto.js';
import { UserRolesService } from './user-roles.service.js';
import { Roles } from '../auth/decorators/roles/roles.decorator.js';

@ApiTags('Asignación Usuario-Rol')
@ApiBearerAuth()
@Controller('user-roles')
export class UserRolesController {
  constructor(private readonly userRolesService: UserRolesService) {}

  @Post()
  @Roles('ADMIN')
  @Throttle({
    default: {
      limit: 20,
      ttl: 60_000,
    },
  })
  @ApiOperation({
    summary: 'Asignar un rol a un usuario (Solo ADMIN)',
    description: 'El cambio surte efecto en la siguiente petición sin necesidad de reemitir el JWT [STRIDE - E3].',
  })
  @ApiResponse({ status: 201, description: 'Rol asignado.' })
  create(
    @Body()
    dto: CreateUserRoleDto,
  ) {
    return this.userRolesService.create(dto);
  }

  @Get('user/:userId')
  @Roles('ADMIN', 'OPERADOR')
  @ApiOperation({ summary: 'Consultar roles asignados a un usuario (ADMIN / OPERADOR)' })
  findByUser(
    @Param(
      'userId',
      new ParseUUIDPipe({
        version: '4',
      }),
    )
    userId: string,
  ) {
    return this.userRolesService.findByUser(userId);
  }

  @Delete(':userId/:roleId')
  @Roles('ADMIN')
  @HttpCode(HttpStatus.NO_CONTENT)
  @ApiOperation({
    summary: 'Revocar un rol a un usuario (Solo ADMIN)',
    description: 'Revoca el permiso inmediatamente en todos los microservicios [STRIDE - E3].',
  })
  async remove(
    @Param(
      'userId',
      new ParseUUIDPipe({
        version: '4',
      }),
    )
    userId: string,

    @Param(
      'roleId',
      new ParseUUIDPipe({
        version: '4',
      }),
    )
    roleId: string,
  ): Promise<void> {
    await this.userRolesService.remove(userId, roleId);
  }
}
