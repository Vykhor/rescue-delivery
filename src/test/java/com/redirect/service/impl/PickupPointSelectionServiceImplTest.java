package com.redirect.service.impl;

import com.redirect.entity.ParcelEntity;
import com.redirect.entity.ParcelStatus;
import com.redirect.entity.PickupPointEntity;
import com.redirect.service.PickupPointSelectionService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PickupPointSelectionServiceImplTest {

    private static final ParcelEntity PARCEL = new ParcelEntity("P", "U", "PL", 5000, ParcelStatus.IN_TRANSIT);

    private final PickupPointSelectionService service = new PickupPointSelectionServiceImpl();

    @Test
    void acceptsWeightAtTheLimitButNotOneGramOver() {
        assertThat(service.isSuitable(PARCEL, point("X", "PL", 5000, 1, 100))).isTrue();
        assertThat(service.isSuitable(PARCEL, point("X", "PL", 4999, 1, 100))).isFalse();
    }

    @Test
    void excludesForeignAndFullPoints() {
        PickupPointEntity valid = point("OK", "PL", 5000, 1, 300);

        assertThat(service.selectAvailable(PARCEL, List.of(
                point("FOREIGN", "DE", 5000, 1, 100),
                point("FULL", "PL", 5000, 0, 200),
                valid))).containsExactly(valid);
    }

    @Test
    void sortsByDistanceThenByIdInStringOrder() {
        assertThat(service.selectAvailable(PARCEL, List.of(
                point("B", "PL", 5000, 1, 800),
                point("A2", "PL", 5000, 1, 800),
                point("A10", "PL", 5000, 1, 800),
                point("Z", "PL", 5000, 1, 100))))
                .extracting(PickupPointEntity::id)
                .containsExactly("Z", "A10", "A2", "B");
    }

    @Test
    void returnsEmptyListWhenNothingMatches() {
        assertThat(service.selectAvailable(PARCEL, List.of(point("D", "DE", 9000, 1, 100)))).isEmpty();
    }

    private static PickupPointEntity point(String id, String country, int maxGrams, int slots, int meters) {
        return new PickupPointEntity(id, country, maxGrams, slots, meters);
    }
}
