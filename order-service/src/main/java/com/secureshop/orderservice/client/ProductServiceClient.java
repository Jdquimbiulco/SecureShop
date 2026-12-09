package com.secureshop.orderservice.client;

import com.secureshop.orderservice.config.AppProperties;
import com.secureshop.orderservice.config.RequestIdFilter;
import com.secureshop.orderservice.dto.InternalProductDto;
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
public class ProductServiceClient {

    private final RestClient restClient;
    private final AppProperties.ProductServiceProperties properties;

    public ProductServiceClient(
            @Qualifier("productServiceRestClient") RestClient restClient,
            AppProperties appProperties
    ) {
        this.restClient = restClient;
        this.properties = appProperties.services().productService();
    }

    public InternalProductDto getProductForValidation(UUID productId, String bearerToken, String requestId) {
        String path = properties.internalProductsPath().endsWith("/")
                ? properties.internalProductsPath() + "{id}"
                : properties.internalProductsPath() + "/{id}";

        try {
            InternalProductDto product = restClient.get()
                    .uri(path, productId)
                    .headers(headers -> {
                        headers.set(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken);
                        if (requestId != null && !requestId.isBlank()) {
                            String safeId = requestId.length() > 64 ? requestId.substring(0, 64) : requestId;
                            headers.set(RequestIdFilter.REQUEST_ID_HEADER, safeId);
                        }
                    })
                    .retrieve()
                    .body(InternalProductDto.class);

            if (product == null || product.id() == null || product.precioVenta() == null) {
                throw new UpstreamGatewayException("Respuesta inválida de Product Service");
            }

            return product;
        } catch (RestClientResponseException ex) {
            int code = ex.getStatusCode().value();
            if (code == 404) {
                throw new ResourceNotFoundException("Producto no encontrado: " + productId);
            }
            if (code == 401) {
                throw new UnauthorizedException("Token inválido o sesión expirada");
            }
            if (code == 403) {
                throw new ForbiddenOperationException("Acceso denegado al consultar producto");
            }
            if (code == 429 || code >= 500) {
                throw new ExternalServiceUnavailableException("Product Service temporalmente no disponible");
            }
            throw new UpstreamGatewayException("Respuesta inesperada de Product Service");
        } catch (ResourceAccessException ex) {
            throw new ExternalServiceUnavailableException("Product Service no está disponible");
        } catch (RestClientException ex) {
            throw new UpstreamGatewayException("Respuesta inválida de Product Service");
        }
    }
}
