package com.secureshop.orderservice.security;

import com.secureshop.orderservice.client.UserServiceClient;
import com.secureshop.orderservice.config.RequestIdFilter;
import com.secureshop.orderservice.dto.AuthenticatedUser;
import com.secureshop.orderservice.exception.ForbiddenOperationException;
import com.secureshop.orderservice.exception.UnauthorizedException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * [STRIDE - S1 (Introspección JWT), E2 (BFLA / RBAC) y E3 (Roles Dinámicos)]
 * Módulo: order-service/.../security/RemoteJwtAuthInterceptor.java
 *
 * Intercepta toda ruta anotada con @RequireRoles, valida el token contra User Service
 * y verifica que el usuario posea al menos uno de los roles requeridos en tiempo real.
 */
@Component
public class RemoteJwtAuthInterceptor implements HandlerInterceptor {

    public static final String AUTHENTICATED_USER_ATTR = "authenticatedUser";
    private static final String BEARER_PREFIX = "Bearer ";

    private final UserServiceClient userServiceClient;

    public RemoteJwtAuthInterceptor(UserServiceClient userServiceClient) {
        this.userServiceClient = userServiceClient;
    }

    @Override
    public boolean preHandle(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler
    ) {
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            return true;
        }

        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }

        RequireRoles requireRoles = AnnotatedElementUtils.findMergedAnnotation(
                handlerMethod.getMethod(),
                RequireRoles.class
        );
        if (requireRoles == null) {
            requireRoles = AnnotatedElementUtils.findMergedAnnotation(
                    handlerMethod.getBeanType(),
                    RequireRoles.class
            );
        }

        if (requireRoles == null) {
            return true;
        }

        String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authHeader == null || authHeader.isBlank()) {
            throw new UnauthorizedException("Se requiere un token de acceso");
        }

        if (!authHeader.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            throw new UnauthorizedException("Esquema de autenticación inválido");
        }

        String token = authHeader.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) {
            throw new UnauthorizedException("Se requiere un token de acceso");
        }

        Object reqIdAttr = request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE);
        String requestId = reqIdAttr != null ? reqIdAttr.toString() : null;

        AuthenticatedUser currentUser = userServiceClient.validateToken(token, requestId);

        String[] allowedRoles = requireRoles.value();
        if (allowedRoles.length > 0 && !currentUser.hasAnyRole(allowedRoles)) {
            throw new ForbiddenOperationException(
                    "No posee los roles requeridos para realizar esta operación"
            );
        }

        request.setAttribute(AUTHENTICATED_USER_ATTR, currentUser);
        return true;
    }
}
