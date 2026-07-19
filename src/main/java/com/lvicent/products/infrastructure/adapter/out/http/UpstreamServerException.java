package com.lvicent.products.infrastructure.adapter.out.http;

/**
 * Raised when an existing API answers with a 5xx status. Marked as retryable in the
 * Resilience4j configuration, unlike not-found or timeout errors.
 */
public class UpstreamServerException extends RuntimeException {

    public UpstreamServerException(String message) {
        super(message);
    }
}
