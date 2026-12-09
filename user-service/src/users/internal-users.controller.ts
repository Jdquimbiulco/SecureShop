import {
  Controller,
  ForbiddenException,
  Get,
  Param,
  ParseUUIDPipe,
} from '@nestjs/common';
import { ApiBearerAuth, ApiTags } from '@nestjs/swagger';
import { Throttle } from '@nestjs/throttler';
import { CurrentUser } from '../auth/decorators/current-user/current-user.decorator.js';
import type { AuthenticatedUser } from '../auth/interfaces/authenticated-user/authenticated-user.interface.js';
import { UsersService } from './users.service.js';

@ApiTags('Internal - Validación entre microservicios')
@ApiBearerAuth()
@Controller('internal/users')
export class InternalUsersController {
  constructor(private readonly usersService: UsersService) {}

  @Get(':id')
  @Throttle({
    default: {
      limit: 1000,
      ttl: 60_000,
    },
  })
  findForValidation(
    @Param('id', new ParseUUIDPipe()) id: string,
    @CurrentUser() currentUser: AuthenticatedUser,
  ) {
    const isPrivileged = currentUser.roles.some(
      (role) => role === 'ADMIN' || role === 'OPERADOR',
    );

    if (!isPrivileged && currentUser.userId !== id) {
      throw new ForbiddenException(
        'No posee permisos para validar referencias de otro usuario',
      );
    }

    return this.usersService.findForInternalValidation(id);
  }
}
