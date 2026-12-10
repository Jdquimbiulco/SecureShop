import {
  CanActivate,
  ExecutionContext,
  ForbiddenException,
  Injectable,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import type { Request } from 'express';
import { timingSafeEqual } from 'node:crypto';

/**
 * [STRIDE - S4 (Spoofing) y E4 (Elevation of Privilege)]
 * Módulo: user-service/src/common/guards/internal-api-key.guard.ts
 *
 * Mitiga la suplantación de microservicios internos validando la cabecera
 * 'X-Internal-Api-Key' en tiempo constante (timingSafeEqual) para impedir
 * que clientes externos o atacantes con un JWT común consuman directamente
 * endpoints internos (/api/v1/internal/*).
 */
@Injectable()
export class InternalApiKeyGuard implements CanActivate {
  constructor(private readonly configService: ConfigService) {}

  canActivate(context: ExecutionContext): boolean {
    const request = context.switchToHttp().getRequest<Request>();
    const receivedKey = request.header('x-internal-api-key');
    const expectedKey =
      this.configService.getOrThrow<string>('INTERNAL_API_KEY');

    if (!receivedKey) {
      throw new ForbiddenException(
        'Acceso restringido exclusivamente a comunicación interna entre microservicios',
      );
    }

    const receivedBuf = Buffer.from(receivedKey, 'utf8');
    const expectedBuf = Buffer.from(expectedKey, 'utf8');

    if (
      receivedBuf.length !== expectedBuf.length ||
      !timingSafeEqual(receivedBuf, expectedBuf)
    ) {
      throw new ForbiddenException(
        'Credencial interna de microservicio inválida',
      );
    }

    return true;
  }
}
