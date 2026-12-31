package com.redirect.dto;

import java.util.UUID;

public record ReceiptDto(UUID confirmationId, String parcelId, String pointId) {
}
