import {
  ClassSerializerInterceptor,
  ValidationPipe,
  VersioningType,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { Reflector } from '@nestjs/core';
import { NestFactory } from '@nestjs/core';
import { NestExpressApplication } from '@nestjs/platform-express';
import { DocumentBuilder, SwaggerModule } from '@nestjs/swagger';
import { AppModule } from './app.module.js';
import { AllExceptionsFilter } from './common/filters/all-exceptions/all-exceptions.filter.js';

async function bootstrap() {
  const app = await NestFactory.create<NestExpressApplication>(AppModule);
  const config = app.get(ConfigService);
  const nodeEnv = config.get<string>('NODE_ENV');

  /*
   * [STRIDE - I4 (Information Disclosure)]
   * Encabezados HTTP de seguridad (X-Content-Type-Options, X-Frame-Options, etc.).
   */
  app.useSecurityHeaders();

  /*
   * Solamente confiar en un proxy
   * expresamente configurado.
   */
  const trustProxy = config.get<string>('TRUST_PROXY');

  if (trustProxy) {
    app.set('trust proxy', trustProxy);
  }

  /*
   * CORS restrictivo.
   */
  const origins = config
    .getOrThrow<string>('CORS_ORIGINS')
    .split(',')
    .map((origin) => origin.trim());

  app.enableCors({
    origin: origins,
    methods: ['GET', 'POST', 'PATCH', 'DELETE'],
    allowedHeaders: ['Content-Type', 'Accept', 'Authorization', 'X-Request-Id'],
    credentials: false,
    maxAge: 86400,
  });

  /*
   * [STRIDE - T1 (Tampering / Mass Assignment) y T3 (Validación de entrada)]
   * Rechaza cualquier propiedad JSON no declarada en el DTO con 400 Bad Request.
   */
  app.useGlobalPipes(
    new ValidationPipe({
      whitelist: true,
      forbidNonWhitelisted: true,
      forbidUnknownValues: true,
      transform: true,
      validationError: {
        target: false,
        value: false,
      },
      disableErrorMessages: nodeEnv === 'production',
    }),
  );

  /*
   * [STRIDE - I1 (Ocultación de passwordHash @Exclude) e I3 (Errores sin stacktrace)]
   */
  app.useGlobalInterceptors(new ClassSerializerInterceptor(app.get(Reflector)));
  app.useGlobalFilters(new AllExceptionsFilter());

  /*
   * /api/v1/...
   */
  app.setGlobalPrefix('api');

  app.enableVersioning({
    type: VersioningType.URI,

    defaultVersion: '1',
  });

  /*
   * Swagger solo en desarrollo.
   */
  if (nodeEnv !== 'production') {
    const swaggerConfig = new DocumentBuilder()
      .setTitle('User Service — SecureShop API')
      .setDescription(
        [
          'Microservicio central de **Autenticación, Usuarios, Roles y Permisos (RBAC)** de **SecureShop**.',
          '',
          '### Modelo de Seguridad (STRIDE)',
          '- **Autenticación:** Credenciales protegidas con **Argon2id** + protección anti-*timing* (`dummyHash`) y *Rate Limiting*.',
          '- **Autorización en tiempo real:** El JWT **no** almacena roles; en cada petición se consultan las asignaciones activas (`users -> user_roles -> roles`) en PostgreSQL (`user_db`).',
          '- **Revocación inmediata:** `POST /api/v1/auth/logout` incrementa `token_version`, invalidando de inmediato los JWT anteriores en todos los microservicios.',
          '- **Comunicación interna:** `/api/v1/internal/*` exige cabecera `X-Internal-Api-Key` en tiempo constante y minimiza exposición de PII.',
          '',
          '### Usuarios de prueba (Contraseña: `ClaveSegura2026!`)',
          '- `jperez` (**ADMIN**) | `amendoza` (**OPERADOR**) | `mgomez` y `lcastro` (**CLIENTE**)',
        ].join('\n'),
      )
      .setVersion('1.0.0')
      .addServer('http://localhost:3001', 'Acceso directo a User Service')
      .addServer('http://localhost:8080', 'Acceso a través del API Gateway')
      .addBearerAuth({
        type: 'http',
        scheme: 'bearer',
        bearerFormat: 'JWT',
        description: 'Ingrese el accessToken obtenido en POST /api/v1/auth/login',
      })
      .addApiKey(
        {
          type: 'apiKey',
          in: 'header',
          name: 'X-Internal-Api-Key',
          description: 'Clave secreta exclusiva para llamadas internas servicio-a-servicio (STRIDE S4/E4)',
        },
        'InternalApiKey',
      )
      .build();

    const document = SwaggerModule.createDocument(app, swaggerConfig);
    SwaggerModule.setup('docs', app, document, {
      customSiteTitle: 'SecureShop - User Service Docs',
      swaggerOptions: {
        persistAuthorization: true,
        docExpansion: 'list',
      },
    });
  }

  app.enableShutdownHooks();
  const port = config.get<number>('PORT') ?? 3001;
  await app.listen(port, '0.0.0.0');
  console.log(`User Service: http://localhost:${port}/api/v1`);
  if (nodeEnv !== 'production') {
    console.log(`Swagger: http://localhost:${port}/docs`);
    console.log(`Login: http://localhost:${port}/api/v1/auth/login`);
    console.log(`Health: http://localhost:${port}/api/v1/health`);
  }
}

await bootstrap();
