package com.worklynx.backend.billing.dto;

import jakarta.validation.constraints.NotBlank;

public record VerifyProPassPaymentRequest(

    @NotBlank String razorpayOrderId,

    @NotBlank String razorpayPaymentId,

    @NotBlank String razorpaySignature) {
}
