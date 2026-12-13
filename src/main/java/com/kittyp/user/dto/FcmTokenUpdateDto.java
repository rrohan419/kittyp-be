package com.kittyp.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record FcmTokenUpdateDto(
        @NotBlank @Size(max = 512) String token) {
}
