package com.secureshop.orderservice.exception;

import org.springframework.http.HttpStatus;

public class UpstreamGatewayException extends ApiException {

    public UpstreamGatewayException(String message) {
        super(HttpStatus.BAD_GATEWAY, message);
    }
}
