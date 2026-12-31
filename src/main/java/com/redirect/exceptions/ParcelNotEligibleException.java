package com.redirect.exceptions;

import com.redirect.entity.ParcelStatus;

public class ParcelNotEligibleException extends RuntimeException {

    public ParcelNotEligibleException(String parcelId, ParcelStatus status) {
        super("Parcel " + parcelId + " cannot be redirected because its status is " + status + ".");
    }
}
