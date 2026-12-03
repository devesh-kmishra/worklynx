package com.worklynx.backend.billing;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.worklynx.backend.billing.dto.CreateProPassOrderResponse;
import com.worklynx.backend.billing.dto.VerifyProPassPaymentRequest;
import com.worklynx.backend.billing.dto.VerifyProPassPaymentResponse;
import com.worklynx.backend.security.UserPrincipal;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/organizations/{organizationId}/billing")
public class BillingController {

  private final ProPassPaymentService proPassPaymentService;

  public BillingController(
      ProPassPaymentService proPassPaymentService) {
    this.proPassPaymentService = proPassPaymentService;
  }

  @PostMapping("/pro-pass/order")
  public CreateProPassOrderResponse createProPassOrder(
      @PathVariable Long organizationId,
      @AuthenticationPrincipal UserPrincipal principal) {

    return proPassPaymentService.createOrder(
        organizationId, principal);
  }

  @PostMapping("/pro-pass/verify")
  public VerifyProPassPaymentResponse verifyProPassPayment(
      @PathVariable Long organizationId,
      @Valid @RequestBody VerifyProPassPaymentRequest request,
      @AuthenticationPrincipal UserPrincipal principal) {

    return proPassPaymentService.verifyPayment(
        organizationId,
        request,
        principal);
  }
}
