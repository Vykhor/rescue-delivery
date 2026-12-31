package com.redirect.service;

import com.redirect.dto.PickupPointDto;
import com.redirect.dto.ReceiptDto;

import java.util.List;

public interface ParcelRedirectionService {

    /** Returns the available pickup points for the caller's parcel, best first. */
    List<PickupPointDto> findOptions(String callerId, String parcelId);

    /**
     * Redirects the parcel to the point. Repeating a successful request with the same key
     * returns the original receipt. A failed call changes nothing.
     */
    ReceiptDto confirm(String callerId, String parcelId, String pointId, String requestKey);
}
