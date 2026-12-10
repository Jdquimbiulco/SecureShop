import {
  Body,
  Controller,
  Get,
  HttpCode,
  HttpStatus,
  Post,
} from '@nestjs/common';
import {
  ApiBearerAuth,
  ApiOperation,
  ApiResponse,
  ApiTags,
} from '@nestjs/swagger';
import { Throttle } from '@nestjs/throttler';
import { AuthService } from './auth.service.js';
import { Public } from './decorators/public/public.decorator.js';
import { LoginDto } from './dto/login.dto/login.dto.js';
import { CurrentUser } from './decorators/current-user/current-user.decorator.js';
import type { AuthenticatedUser } from './interfaces/authenticated-user/authenticated-user.interface.js';

@ApiTags('Autenticación (Auth)')
@Controller('auth')
export class AuthController {
  constructor(private readonly authService: AuthService) {}

  @Public()
  @Post('login')
  @HttpCode(HttpStatus.OK)
  @Throttle({
    default: {
      limit: 5,
      ttl: 60_000,
    },
  })
  @ApiOperation({
    summary: 'Iniciar sesión y emitir token JWT',
    description:
      'Autentica al usuario por `username` o `email` usando Argon2id y protección anti-enumeración [STRIDE - S2]. Retorna el `accessToken` Bearer y los roles activos desde PostgreSQL.',
  })
  @ApiResponse({ status: 200, description: 'Autenticación exitosa; devuelve accessToken y perfil básico.' })
  @ApiResponse({ status: 401, description: 'Credenciales inválidas (mensaje genérico anti-enumeración).' })
  @ApiResponse({ status: 429, description: 'Límite de intentos excedido (Rate Limiting activo).' })
  login(@Body() dto: LoginDto) {
    return this.authService.login(dto);
  }

  @Get('me')
  @ApiBearerAuth()
  @Throttle({
    default: {
      limit: 1000,
      ttl: 60_000,
    },
  })
  @ApiOperation({
    summary: 'Validar token JWT y obtener identidad + roles activos',
    description:
      'Contrato utilizado tanto por clientes como por `Product Service` y `Order Service` para introspección remota en tiempo real [STRIDE - S1 / E3]. Verifica `token_version` y consulta roles activos en PostgreSQL.',
  })
  @ApiResponse({ status: 200, description: 'Token válido; retorna userId, username, email y roles activos.' })
  @ApiResponse({ status: 401, description: 'Token ausente, inválido, expirado o revocado por logout.' })
  me(@CurrentUser() user: AuthenticatedUser) {
    return user;
  }

  @Post('logout')
  @ApiBearerAuth()
  @HttpCode(HttpStatus.NO_CONTENT)
  @ApiOperation({
    summary: 'Cerrar sesión y revocar tokens JWT vigentes',
    description:
      'Incrementa `users.token_version` en PostgreSQL [STRIDE - S1], invalidando de forma inmediata todos los JWT emitidos previamente en todos los microservicios.',
  })
  @ApiResponse({ status: 204, description: 'Sesión cerrada y tokens anteriores revocados.' })
  @ApiResponse({ status: 401, description: 'Token inválido o ya expirado.' })
  async logout(@CurrentUser() user: AuthenticatedUser): Promise<void> {
    await this.authService.logout(user.userId);
  }
}
