package com.secureshop.orderservice.exception;

import org.springframework.http.HttpStatus;

public class ExternalServiceUnavailableException extends ApiException {

    public ExternalServiceUnavailableException(String message) {
        super(HttpStatus.SERVICE_UNAVAILABLE, message);
    }
}
