package com.secureshop.orderservice.client;

import com.secureshop.orderservice.config.AppProperties;
import com.secureshop.orderservice.config.RequestIdFilter;
import com.secureshop.orderservice.dto.AuthenticatedUser;
import com.secureshop.orderservice.dto.InternalUserDto;
import com.secureshop.orderservice.exception.ExternalServiceUnavailableException;
import com.secureshop.orderservice.exception.ForbiddenOperationException;
import com.secureshop.orderservice.exception.ResourceNotFoundException;
import com.secureshop.orderservice.exception.UnauthorizedException;
import com.secureshop.orderservice.exception.UpstreamGatewayException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.UUID;

@Component
public class UserServiceClient {

    private final RestClient restClient;
    private final AppProperties.UserServiceProperties properties;

    public UserServiceClient(
            @Qualifier("userServiceRestClient") RestClient restClient,
            AppProperties appProperties
    ) {
        this.restClient = restClient;
        this.properties = appProperties.services().userService();
    }

    public AuthenticatedUser validateToken(String bearerToken, String requestId) {
        try {
            AuthenticatedUser user = restClient.get()
                    .uri(properties.authMePath())
                    .headers(headers -> applyAuthHeaders(headers, bearerToken, requestId))
                    .retrieve()
                    .body(AuthenticatedUser.class);

            if (user == null || user.userId() == null) {
                throw new UpstreamGatewayException("Respuesta inválida del servicio de autenticación");
            }

            return user.withRawToken(bearerToken);
        } catch (RestClientResponseException ex) {
            int code = ex.getStatusCode().value();
            if (code == 401) {
                throw new UnauthorizedException("Token inválido o sesión expirada");
            }
            if (code == 403) {
                throw new ForbiddenOperationException("Acceso denegado");
            }
            if (code == 429 || code >= 500) {
                throw new ExternalServiceUnavailableException("Servicio de autenticación temporalmente no disponible");
            }
            throw new UpstreamGatewayException("Respuesta inesperada del servicio de autenticación");
        } catch (ResourceAccessException ex) {
            throw new ExternalServiceUnavailableException("El servicio de autenticación no está disponible");
        } catch (RestClientException ex) {
            throw new UpstreamGatewayException("Respuesta inválida del servicio de autenticación");
        }
    }

    public InternalUserDto getUserForValidation(UUID userId, String bearerToken, String requestId) {
        String path = properties.internalUsersPath().endsWith("/")
                ? properties.internalUsersPath() + "{id}"
                : properties.internalUsersPath() + "/{id}";

        try {
            InternalUserDto user = restClient.get()
                    .uri(path, userId)
                    .headers(headers -> applyAuthHeaders(headers, bearerToken, requestId))
                    .retrieve()
                    .body(InternalUserDto.class);

            if (user == null || user.id() == null) {
                throw new UpstreamGatewayException("Respuesta inválida al validar el usuario en User Service");
            }

            return user;
        } catch (RestClientResponseException ex) {
            int code = ex.getStatusCode().value();
            if (code == 404) {
                throw new ResourceNotFoundException("Usuario no encontrado: " + userId);
            }
            if (code == 401) {
                throw new UnauthorizedException("Token inválido o sesión expirada");
            }
            if (code == 403) {
                throw new ForbiddenOperationException("No autorizado para validar el usuario solicitado");
            }
            if (code == 429 || code >= 500) {
                throw new ExternalServiceUnavailableException("User Service temporalmente no disponible");
            }
            throw new UpstreamGatewayException("Respuesta inesperada de User Service al validar usuario");
        } catch (ResourceAccessException ex) {
            throw new ExternalServiceUnavailableException("User Service no está disponible");
        } catch (RestClientException ex) {
            throw new UpstreamGatewayException("Respuesta inválida de User Service");
        }
    }

    private void applyAuthHeaders(HttpHeaders headers, String bearerToken, String requestId) {
        headers.set(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken);
        if (requestId != null && !requestId.isBlank()) {
            String safeId = requestId.length() > 64 ? requestId.substring(0, 64) : requestId;
            headers.set(RequestIdFilter.REQUEST_ID_HEADER, safeId);
        }
    }
}
