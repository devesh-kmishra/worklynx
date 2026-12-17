package com.worklynx.backend.billing;

import java.time.Instant;

import org.json.JSONObject;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.razorpay.RazorpayException;
import com.razorpay.Utils;
import com.worklynx.backend.billing.config.RazorpayProperties;
import com.worklynx.backend.billing.enums.PaymentProvider;
import com.worklynx.backend.common.exception.BadRequestException;

@Service
public class RazorpayWebhookService {

  private final RazorpayProperties razorpayProperties;
  private final WebhookEventRepository webhookEventRepository;
  private final ProPassActivationService activationService;

  public RazorpayWebhookService(
      RazorpayProperties razorpayProperties,
      WebhookEventRepository webhookEventRepository,
      ProPassActivationService activationService) {
    this.razorpayProperties = razorpayProperties;
    this.webhookEventRepository = webhookEventRepository;
    this.activationService = activationService;
  }

  private static final String PAYMENT_CAPTURED_EVENT = "payment.captured";

  @Transactional
  public void handleWebhook(
      String rawBody,
      String signature,
      String eventId) {

    verifySignature(rawBody, signature);

    if (!StringUtils.hasText(eventId)) {
      throw new BadRequestException("Missing Razorpay event ID.");
    }

    JSONObject event;

    try {
      event = new JSONObject(rawBody);
    } catch (RuntimeException e) {
      throw new BadRequestException("Invalid webhook JSON payload.");
    }

    Object eventValue = event.opt("event");

    if (!(eventValue instanceof String eventType)
        || !StringUtils.hasText(eventType)) {
      throw new BadRequestException("Missing or invalid webhook event type.");
    }

    // Atomically claim this event. A duplicate delivery is ignored.
    int inserted = webhookEventRepository.insertIfAbsent(
        PaymentProvider.RAZORPAY.name(),
        eventId);

    if (inserted == 0) {
      return;
    }

    if (PAYMENT_CAPTURED_EVENT.equals(eventType)) {
      handlePaymentCaptured(event);
    }

    // Other event types are acknowledged and marked processed.
    // In particular, payment.failed does not mark the order as
    // failed: a later payment attempt on the same order may succeed.

    WebhookEvent webhookEvent = webhookEventRepository
        .findByProviderAndProviderEventId(
            PaymentProvider.RAZORPAY,
            eventId)
        .orElseThrow(() -> new IllegalStateException("Webhook event could not be retrieved after insertion."));

    webhookEvent.setProcessed(true);
    webhookEvent.setProcessedAt(Instant.now());

    webhookEventRepository.save(webhookEvent);
  }

  private void verifySignature(String rawBody, String signature) {

    if (!StringUtils.hasText(razorpayProperties.webhookSecret())) {
      throw new IllegalStateException("Razorpay webhook secret is not configured.");
    }

    if (!StringUtils.hasText(signature)) {
      throw new BadRequestException("Missing Razorpay webhook signature.");
    }

    try {
      boolean valid = Utils.verifyWebhookSignature(
          rawBody,
          signature,
          razorpayProperties.webhookSecret());

      if (!valid) {
        throw new BadRequestException("Invalid Razorpay webhook signature.");
      }
    } catch (RazorpayException e) {
      throw new BadRequestException("Unable to verify Razorpay webhook signature.");
    }
  }

  private void handlePaymentCaptured(JSONObject event) {

    JSONObject payload = event.optJSONObject("payload");

    if (payload == null) {
      throw new BadRequestException("Missing webhook payload.");
    }

    JSONObject payment = payload.optJSONObject("payment");

    if (payment == null) {
      throw new BadRequestException("Missing payment object.");
    }

    JSONObject entity = payment.optJSONObject("entity");

    if (entity == null) {
      throw new BadRequestException("Missing payment entity.");
    }

    String paymentId = requireString(entity, "id");
    String orderId = requireString(entity, "order_id");
    String status = requireString(entity, "status");
    String currency = requireString(entity, "currency");

    Object capturedValue = entity.opt("captured");

    if (!Boolean.TRUE.equals(capturedValue)
        || !"captured".equalsIgnoreCase(status)) {
      throw new BadRequestException("Razorpay payment is not captured.");
    }

    Object amountValue = entity.opt("amount");

    if (!(amountValue instanceof Number amountNumber)) {
      throw new BadRequestException("Missing or invalid payment amount.");
    }

    long amount = amountNumber.longValue();

    if (amount <= 0 || amountNumber.doubleValue() != amount) {
      throw new BadRequestException("Payment amount must be a positive integer.");
    }

    if (currency.length() != 3) {
      throw new BadRequestException("Invalid payment currency.");
    }

    activationService.activateFromWebhook(
        orderId,
        paymentId,
        amount,
        currency);
  }

  private String requireString(JSONObject object, String key) {

    Object value = object.opt(key);

    if (!(value instanceof String stringValue)
        || !StringUtils.hasText(stringValue)) {
      throw new BadRequestException("Missing or invalid payment field: " + key);
    }

    return stringValue;
  }
}
