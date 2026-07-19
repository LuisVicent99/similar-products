package com.lvicent.products.infrastructure.adapter.in.rest;

import com.lvicent.products.domain.exception.InvalidProductIdException;
import com.lvicent.products.domain.exception.ProductNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;

import java.time.Instant;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handle(Exception exception, ServerWebExchange exchange) {
        return switch (exception) {
            case ProductNotFoundException ex -> error(HttpStatus.NOT_FOUND, ex.getMessage(), exchange);
            case InvalidProductIdException ex -> error(HttpStatus.BAD_REQUEST, ex.getMessage(), exchange);
            case ResponseStatusException ex -> {
                HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
                if (status == null) {
                    status = HttpStatus.INTERNAL_SERVER_ERROR;
                }
                yield error(status, ex.getReason() != null ? ex.getReason() : status.getReasonPhrase(), exchange);
            }
            default -> {
                log.error("Unexpected error handling {}", exchange.getRequest().getPath().value(), exception);
                yield error(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error", exchange);
            }
        };
    }

    private static ResponseEntity<ErrorResponse> error(HttpStatus status, String message, ServerWebExchange exchange) {
        return ResponseEntity.status(status).body(new ErrorResponse(
                Instant.now(),
                status.value(),
                status.getReasonPhrase(),
                message,
                exchange.getRequest().getPath().value()));
    }
}
