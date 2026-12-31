package com.redirect.exceptions;

public class IdempotencyKeyConflictException extends RuntimeException {

    public IdempotencyKeyConflictException() {
        super("The request key was already used with a different parcel or pickup point.");
    }
}
