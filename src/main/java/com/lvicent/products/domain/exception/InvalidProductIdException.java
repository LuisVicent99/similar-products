package com.lvicent.products.domain.exception;

public class InvalidProductIdException extends RuntimeException {

    public InvalidProductIdException() {
        super("Product id must not be blank");
    }
}
