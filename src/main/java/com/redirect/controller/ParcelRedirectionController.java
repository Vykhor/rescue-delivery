package com.redirect.controller;

import com.redirect.dto.PickupPointDto;
import com.redirect.dto.ReceiptDto;
import com.redirect.dto.RedirectionRequestDto;
import com.redirect.mapper.RedirectionMapper;
import com.redirect.service.ParcelRedirectionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/parcels/{parcelId}")
public class ParcelRedirectionController {

    private static final String CALLER_ID_HEADER = "X-Caller-Id";
    private static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";
    private static final String NOT_BLANK = " header must not be blank";

    private final ParcelRedirectionService service;
    private final RedirectionMapper mapper;

    public ParcelRedirectionController(ParcelRedirectionService service, RedirectionMapper mapper) {
        this.service = service;
        this.mapper = mapper;
    }

    @GetMapping("/pickup-points")
    public List<PickupPointDto> findPickupPoints(
            @RequestHeader(CALLER_ID_HEADER) @NotBlank(message = CALLER_ID_HEADER + NOT_BLANK) String callerId,
            @PathVariable String parcelId) {
        return mapper.toPickupPointDtos(service.findOptions(callerId, parcelId));
    }

    @PostMapping("/redirections")
    @ResponseStatus(HttpStatus.CREATED)
    public ReceiptDto confirmRedirection(
            @RequestHeader(CALLER_ID_HEADER) @NotBlank(message = CALLER_ID_HEADER + NOT_BLANK) String callerId,
            @RequestHeader(IDEMPOTENCY_KEY_HEADER)
            @NotBlank(message = IDEMPOTENCY_KEY_HEADER + NOT_BLANK) String requestKey,
            @PathVariable String parcelId,
            @Valid @RequestBody RedirectionRequestDto request) {
        return mapper.toReceiptDto(service.confirm(callerId, parcelId, request.pointId(), requestKey));
    }
}
