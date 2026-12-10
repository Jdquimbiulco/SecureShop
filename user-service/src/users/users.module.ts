import { Module } from '@nestjs/common';
import { TypeOrmModule } from '@nestjs/typeorm';
import { InternalApiKeyGuard } from '../common/guards/internal-api-key.guard.js';
import { User } from './entities/user.entity.js';
import { InternalUsersController } from './internal-users.controller.js';
import { UsersController } from './users.controller.js';
import { UsersService } from './users.service.js';

@Module({
  imports: [TypeOrmModule.forFeature([User])],
  controllers: [UsersController, InternalUsersController],
  providers: [UsersService, InternalApiKeyGuard],
  exports: [UsersService],
})
export class UsersModule {}
