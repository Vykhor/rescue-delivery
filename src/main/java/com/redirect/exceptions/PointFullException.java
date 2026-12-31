package com.redirect.exceptions;

import com.redirect.entity.PickupPointEntity;

import java.util.Optional;

public class PointFullException extends RuntimeException {

    private final transient PickupPointEntity suggestion;

    /** @param suggestion the best available point, or {@code null} when none remain */
    public PointFullException(String pointId, PickupPointEntity suggestion) {
        super("Pickup point " + pointId + " is full. " + (suggestion == null
                ? "No other options remain."
                : "The best remaining option is " + suggestion.id() + "."));
        this.suggestion = suggestion;
    }

    public Optional<PickupPointEntity> getSuggestion() {
        return Optional.ofNullable(suggestion);
    }
}
