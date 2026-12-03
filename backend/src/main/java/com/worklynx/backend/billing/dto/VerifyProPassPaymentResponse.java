package com.worklynx.backend.billing.dto;

import java.time.Instant;

public record VerifyProPassPaymentResponse(
    boolean activated,
    Instant startsAt,
    Instant expiresAt) {
}
