import {
  Controller,
  ForbiddenException,
  Get,
  Param,
  ParseUUIDPipe,
  UseGuards,
} from '@nestjs/common';
import {
  ApiBearerAuth,
  ApiOperation,
  ApiParam,
  ApiResponse,
  ApiSecurity,
  ApiTags,
} from '@nestjs/swagger';
import { Throttle } from '@nestjs/throttler';
import { CurrentUser } from '../auth/decorators/current-user/current-user.decorator.js';
import type { AuthenticatedUser } from '../auth/interfaces/authenticated-user/authenticated-user.interface.js';
import { InternalApiKeyGuard } from '../common/guards/internal-api-key.guard.js';
import { UsersService } from './users.service.js';

/**
 * [STRIDE - S4, I2, E1, E4]
 * Módulo: user-service/src/users/internal-users.controller.ts
 *
 * Endpoint interno exclusivo para que Order Service valide referencias lógicas UUID:
 * - S4 / E4: Exige tanto JWT válido como cabecera S2S 'X-Internal-Api-Key' (InternalApiKeyGuard).
 * - E1 (BOLA): Un CLIENTE solo puede validar su propio userId.
 * - I2 (Minimización PII): Solo retorna { id, username, estado } sin cédula, correo ni teléfono.
 */
@ApiTags('Internal - Validación entre microservicios')
@ApiBearerAuth()
@ApiSecurity('InternalApiKey')
@UseGuards(InternalApiKeyGuard)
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
  @ApiOperation({
    summary: '[Interno S2S] Validar existencia y estado activo de un usuario',
    description:
      'Endpoint exclusivo para `Order Service` (bloqueado en el API Gateway). Requiere `X-Internal-Api-Key` [STRIDE - S4/E4] + JWT válido y retorna solo `{ id, username, estado }` sin filtrar PII [STRIDE - I2].',
  })
  @ApiParam({ name: 'id', description: 'UUID del usuario a validar' })
  @ApiResponse({ status: 200, description: 'Referencia de usuario válida.' })
  @ApiResponse({ status: 403, description: 'Falta X-Internal-Api-Key válida o violación BOLA.' })
  @ApiResponse({ status: 404, description: 'Usuario inexistente o eliminado lógicamente.' })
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
