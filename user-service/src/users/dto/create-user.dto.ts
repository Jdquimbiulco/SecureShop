import { ApiProperty, ApiPropertyOptional } from '@nestjs/swagger';
import { Transform } from 'class-transformer';
import {
  IsBoolean,
  IsDateString,
  IsEmail,
  IsOptional,
  IsString,
  IsUUID,
  Matches,
  MaxLength,
  MinLength,
} from 'class-validator';

export class CreateUserDto {
  @ApiProperty({
    description: 'Cédula ecuatoriana de 10 dígitos numéricos (se usa como clave inicial hasheada con Argon2id)',
    example: '1712345678',
  })
  @IsString()
  @Matches(/^[0-9]{10}$/, {
    message: 'La cédula debe contener exactamente 10 dígitos',
  })
  cedula: string;

  @ApiProperty({ description: 'Nombres completos del usuario', example: 'Diego Alejandro' })
  @Transform(({ value }) => (typeof value === 'string' ? value.trim() : value))
  @IsString()
  @MinLength(2)
  @MaxLength(100)
  nombres: string;

  @ApiProperty({ description: 'Apellidos completos del usuario', example: 'Salazar Mora' })
  @Transform(({ value }) => (typeof value === 'string' ? value.trim() : value))
  @IsString()
  @MinLength(2)
  @MaxLength(100)
  apellidos!: string;

  @ApiProperty({ description: 'Fecha de nacimiento en formato ISO (YYYY-MM-DD)', example: '1996-04-18' })
  @IsDateString()
  fechaNacimiento!: string;

  @ApiProperty({ description: 'Correo electrónico único del usuario', example: 'dsalazar@example.com' })
  @Transform(({ value }) =>
    typeof value === 'string' ? value.trim().toLowerCase() : value,
  )
  @IsEmail()
  @MaxLength(150)
  email!: string;

  @ApiProperty({ description: 'Número telefónico de 10 dígitos', example: '0998765432' })
  @IsString()
  @Matches(/^[0-9]{10}$/, {
    message: 'El teléfono debe contener exactamente 10 dígitos',
  })
  telefono: string;

  @ApiPropertyOptional({ description: 'Estado inicial de la cuenta', default: true })
  @IsOptional()
  @IsBoolean()
  estado?: boolean;

  @ApiPropertyOptional({
    description: 'UUID v4 opcional del rol inicial a asignar al usuario',
    example: '550e8400-e29b-41d4-a716-446655440000',
  })
  @IsOptional()
  @IsUUID('4')
  roleId?: string;
}
