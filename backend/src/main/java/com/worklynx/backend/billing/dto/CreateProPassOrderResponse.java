package com.worklynx.backend.billing.dto;

public record CreateProPassOrderResponse(
    String orderId,
    String keyId,
    Long amount,
    String currency,
    String productName) {
}
