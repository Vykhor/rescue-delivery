package com.redirect.service;

import com.redirect.entity.PickupPointEntity;
import com.redirect.entity.ReceiptEntity;

import java.util.List;

public interface ParcelRedirectionService {

    /** Returns the available pickup points for the caller's parcel, best first. */
    List<PickupPointEntity> findOptions(String callerId, String parcelId);

    /**
     * Redirects the parcel to the point. Repeating a successful request with the same key
     * returns the original receipt. A failed call changes nothing.
     */
    ReceiptEntity confirm(String callerId, String parcelId, String pointId, String requestKey);
}
