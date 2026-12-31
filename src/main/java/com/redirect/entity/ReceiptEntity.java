package com.redirect.entity;

import java.util.UUID;

public record ReceiptEntity(UUID confirmationId, String parcelId, String pointId) {
}
