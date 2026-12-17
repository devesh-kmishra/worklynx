package com.worklynx.backend.billing;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/webhooks/razorpay")
public class RazorpayWebhookController {

  private final RazorpayWebhookService webhookService;

  public RazorpayWebhookController(
      RazorpayWebhookService webhookService) {
    this.webhookService = webhookService;
  }

  @PostMapping
  public ResponseEntity<Void> handleWebhook(
      @RequestBody String rawBody,
      @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature,
      @RequestHeader(value = "x-razorpay-event-id", required = false) String eventId) {

    webhookService.handleWebhook(rawBody, signature, eventId);

    return ResponseEntity.ok().build();
  }
}
