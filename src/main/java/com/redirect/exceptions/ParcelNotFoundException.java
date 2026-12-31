package com.redirect.exceptions;

/** The text is the same for an unknown parcel and another person's parcel, so it reveals nothing. */
public class ParcelNotFoundException extends RuntimeException {

    public ParcelNotFoundException() {
        super("Parcel not found.");
    }
}
