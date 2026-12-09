package com.secureshop.orderservice.exception;

import org.springframework.http.HttpStatus;

public class BusinessConflictException extends ApiException {

    public BusinessConflictException(String message) {
        super(HttpStatus.CONFLICT, message);
    }
}
