package com.redirect.repository;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.redirect.entity.ParcelEntity;
import com.redirect.entity.PickupPointEntity;
import com.redirect.entity.ReceiptEntity;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Repository;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Holds all mutable state, guarded by one lock: this object's monitor.
 *
 * <p>Each method is atomic on its own. Operations that combine several calls, such as
 * confirming a redirection, must run inside {@link #executeAtomically(Supplier)}.
 */
@Repository
public class RedirectionRepository {

    private final Map<String, ParcelEntity> parcels;
    private final Map<String, PickupPointEntity> points;
    private final Map<RequestKey, ReceiptEntity> receipts = new HashMap<>();

    @Autowired
    public RedirectionRepository(ObjectMapper objectMapper,
                                 @Value("classpath:parcels.json") Resource resource) {
        this(load(objectMapper, resource));
    }

    public RedirectionRepository(InitialData initialData) {
        this.parcels = indexById(initialData.parcels(), ParcelEntity::id);
        this.points = indexById(initialData.points(), PickupPointEntity::id);
    }

    /**
     * Runs the action while holding the lock. The lock is reentrant, so the action can call
     * any method of this repository. Changes are not rolled back if the action throws:
     * complete all checks before the first save.
     */
    public synchronized <T> T executeAtomically(Supplier<T> action) {
        return action.get();
    }

    public synchronized Optional<ParcelEntity> findParcel(String parcelId) {
        return Optional.ofNullable(parcels.get(parcelId));
    }

    public synchronized Optional<PickupPointEntity> findPoint(String pointId) {
        return Optional.ofNullable(points.get(pointId));
    }

    /** Returns a snapshot of all points, in no particular order. */
    public synchronized List<PickupPointEntity> findAllPoints() {
        return List.copyOf(points.values());
    }

    /** Request keys are scoped to the caller. */
    public synchronized Optional<ReceiptEntity> findReceipt(String callerId, String requestKey) {
        return Optional.ofNullable(receipts.get(new RequestKey(callerId, requestKey)));
    }

    public synchronized void saveParcel(ParcelEntity parcel) {
        parcels.put(parcel.id(), parcel);
    }

    public synchronized void savePoint(PickupPointEntity point) {
        points.put(point.id(), point);
    }

    public synchronized void saveReceipt(String callerId, String requestKey, ReceiptEntity receipt) {
        receipts.put(new RequestKey(callerId, requestKey), receipt);
    }

    private static InitialData load(ObjectMapper objectMapper, Resource resource) {
        try (InputStream input = resource.getInputStream()) {
            return objectMapper.readValue(input, InitialData.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot load initial data from " + resource.getDescription(), e);
        }
    }

    /** Fails on duplicate IDs. */
    private static <T> Map<String, T> indexById(List<T> items, Function<T, String> id) {
        return new HashMap<>(items.stream().collect(Collectors.toMap(id, Function.identity())));
    }

    private record RequestKey(String callerId, String value) {
    }
}
