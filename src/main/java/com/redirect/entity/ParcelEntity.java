package com.redirect.entity;

public record ParcelEntity(String id, String owner, String country, int grams, ParcelStatus status) {
}
