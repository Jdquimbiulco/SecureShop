import { Controller, Get } from '@nestjs/common';
import { ApiOperation, ApiResponse, ApiTags } from '@nestjs/swagger';
import { Public } from './auth/decorators/public/public.decorator.js';

@ApiTags('Health')
@Controller()
export class AppController {
  @Public()
  @Get('health')
  @ApiOperation({
    summary: 'Verificar estado operativo de User Service',
    description:
      'Endpoint público utilizado por Docker healthchecks y el API Gateway (/health/users) para comprobar disponibilidad.',
  })
  @ApiResponse({ status: 200, description: 'Microservicio operativo.' })
  health() {
    return {
      status: 'ok',
      service: 'user-service',
      timestamp: new Date().toISOString(),
    };
  }
}
