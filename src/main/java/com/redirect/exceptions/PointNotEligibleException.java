package com.redirect.exceptions;

public class PointNotEligibleException extends RuntimeException {

    public PointNotEligibleException(String pointId, String parcelId) {
        super("Pickup point " + pointId + " cannot accept parcel " + parcelId
                + " because of its country or weight limit.");
    }
}
