package com.redirect.dto;

import jakarta.validation.constraints.NotBlank;

public record RedirectionRequestDto(@NotBlank(message = "pointId must not be blank") String pointId) {
}
