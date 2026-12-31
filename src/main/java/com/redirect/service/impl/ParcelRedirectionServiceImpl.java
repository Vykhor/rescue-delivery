package com.redirect.service.impl;

import com.redirect.dto.PickupPointDto;
import com.redirect.dto.ReceiptDto;
import com.redirect.entity.ParcelEntity;
import com.redirect.entity.ParcelStatus;
import com.redirect.entity.PickupPointEntity;
import com.redirect.entity.ReceiptEntity;
import com.redirect.exceptions.IdempotencyKeyConflictException;
import com.redirect.exceptions.ParcelNotEligibleException;
import com.redirect.exceptions.ParcelNotFoundException;
import com.redirect.exceptions.PointFullException;
import com.redirect.exceptions.PointNotEligibleException;
import com.redirect.exceptions.PointNotFoundException;
import com.redirect.mapper.RedirectionMapper;
import com.redirect.repository.RedirectionRepository;
import com.redirect.service.ParcelRedirectionService;
import com.redirect.service.PickupPointSelectionService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class ParcelRedirectionServiceImpl implements ParcelRedirectionService {

    private final RedirectionRepository repository;
    private final PickupPointSelectionService selectionService;
    private final RedirectionMapper mapper;

    public ParcelRedirectionServiceImpl(RedirectionRepository repository,
                                        PickupPointSelectionService selectionService,
                                        RedirectionMapper mapper) {
        this.repository = repository;
        this.selectionService = selectionService;
        this.mapper = mapper;
    }

    @Override
    public List<PickupPointDto> findOptions(String callerId, String parcelId) {
        return repository.executeAtomically(() -> {
            ParcelEntity parcel = getOwnedParcel(callerId, parcelId);
            requireInTransit(parcel);
            return mapper.toPickupPointDtos(selectionService.selectAvailable(parcel, repository.findAllPoints()));
        });
    }

    @Override
    public ReceiptDto confirm(String callerId, String parcelId, String pointId, String requestKey) {
        return repository.executeAtomically(
                () -> mapper.toReceiptDto(confirmUnderLock(callerId, parcelId, pointId, requestKey)));
    }

    /** The order of the checks is defined in SPEC.md, section 3.3. All of them precede the first save. */
    private ReceiptEntity confirmUnderLock(String callerId, String parcelId, String pointId, String requestKey) {
        ParcelEntity parcel = getOwnedParcel(callerId, parcelId);

        // Precedes the status check: a successful request changes the status, but its retry must succeed.
        Optional<ReceiptEntity> existingReceipt = repository.findReceipt(callerId, requestKey);
        if (existingReceipt.isPresent()) {
            return requireSameInput(existingReceipt.get(), parcelId, pointId);
        }

        requireInTransit(parcel);
        PickupPointEntity point = getSuitablePoint(parcel, pointId);
        requireAvailable(parcel, point);

        ReceiptEntity receipt = new ReceiptEntity(UUID.randomUUID(), parcelId, pointId);
        repository.savePoint(new PickupPointEntity(
                point.id(), point.country(), point.maxGrams(), point.slots() - 1, point.meters()));
        repository.saveParcel(new ParcelEntity(
                parcel.id(), parcel.owner(), parcel.country(), parcel.grams(), ParcelStatus.REDIRECTED));
        repository.saveReceipt(callerId, requestKey, receipt);
        return receipt;
    }

    private ParcelEntity getOwnedParcel(String callerId, String parcelId) {
        return repository.findParcel(parcelId)
                .filter(parcel -> parcel.owner().equals(callerId))
                .orElseThrow(ParcelNotFoundException::new);
    }

    private ReceiptEntity requireSameInput(ReceiptEntity receipt, String parcelId, String pointId) {
        if (!receipt.parcelId().equals(parcelId) || !receipt.pointId().equals(pointId)) {
            throw new IdempotencyKeyConflictException();
        }
        return receipt;
    }

    private void requireInTransit(ParcelEntity parcel) {
        if (parcel.status() != ParcelStatus.IN_TRANSIT) {
            throw new ParcelNotEligibleException(parcel.id(), parcel.status());
        }
    }

    private PickupPointEntity getSuitablePoint(ParcelEntity parcel, String pointId) {
        PickupPointEntity point = repository.findPoint(pointId)
                .orElseThrow(() -> new PointNotFoundException(pointId));
        if (!selectionService.isSuitable(parcel, point)) {
            throw new PointNotEligibleException(pointId, parcel.id());
        }
        return point;
    }

    private void requireAvailable(ParcelEntity parcel, PickupPointEntity point) {
        if (!selectionService.isAvailable(point)) {
            PickupPointDto suggestion = selectionService.selectAvailable(parcel, repository.findAllPoints())
                    .stream()
                    .findFirst()
                    .map(mapper::toPickupPointDto)
                    .orElse(null);
            throw new PointFullException(point.id(), suggestion);
        }
    }
}
