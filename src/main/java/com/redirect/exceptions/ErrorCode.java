package com.redirect.exceptions;

/** Stable codes of the HTTP API. The names are part of the contract: do not rename them. */
public enum ErrorCode {
    INVALID_REQUEST,
    PARCEL_NOT_FOUND,
    PARCEL_NOT_ELIGIBLE,
    IDEMPOTENCY_KEY_CONFLICT,
    POINT_FULL,
    POINT_NOT_FOUND,
    POINT_NOT_ELIGIBLE,
    INTERNAL_ERROR
}
