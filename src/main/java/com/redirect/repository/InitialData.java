package com.redirect.repository;

import com.redirect.entity.ParcelEntity;
import com.redirect.entity.PickupPointEntity;

import java.util.List;

/** Content of {@code parcels.json}. */
public record InitialData(List<ParcelEntity> parcels, List<PickupPointEntity> points) {
}
