package com.redirect.exceptions;

public class PointNotFoundException extends RuntimeException {

    public PointNotFoundException(String pointId) {
        super("Pickup point " + pointId + " does not exist.");
    }
}
