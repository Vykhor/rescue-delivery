package com.redirect.service.impl;

import com.redirect.entity.ParcelEntity;
import com.redirect.entity.PickupPointEntity;
import com.redirect.service.PickupPointSelectionService;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;

@Service
public class PickupPointSelectionServiceImpl implements PickupPointSelectionService {

    private static final Comparator<PickupPointEntity> BEST_FIRST =
            Comparator.comparingInt(PickupPointEntity::meters).thenComparing(PickupPointEntity::id);

    @Override
    public boolean isSuitable(ParcelEntity parcel, PickupPointEntity point) {
        return point.country().equals(parcel.country()) && point.maxGrams() >= parcel.grams();
    }

    @Override
    public boolean isAvailable(PickupPointEntity point) {
        return point.slots() > 0;
    }

    @Override
    public List<PickupPointEntity> selectAvailable(ParcelEntity parcel, List<PickupPointEntity> points) {
        return points.stream()
                .filter(point -> isSuitable(parcel, point))
                .filter(this::isAvailable)
                .sorted(BEST_FIRST)
                .toList();
    }
}
