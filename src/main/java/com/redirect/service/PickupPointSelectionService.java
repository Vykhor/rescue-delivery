package com.redirect.service;

import com.redirect.entity.ParcelEntity;
import com.redirect.entity.PickupPointEntity;

import java.util.List;

/** The only place that defines suitability, availability and the order of pickup points. */
public interface PickupPointSelectionService {

    boolean isSuitable(ParcelEntity parcel, PickupPointEntity point);

    boolean isAvailable(PickupPointEntity point);

    /** Returns the points that are suitable for the parcel and available, best first. */
    List<PickupPointEntity> selectAvailable(ParcelEntity parcel, List<PickupPointEntity> points);
}
