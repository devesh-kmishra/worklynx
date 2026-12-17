package com.worklynx.backend.billing;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Optional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.worklynx.backend.billing.config.RazorpayProperties;
import com.worklynx.backend.billing.enums.PaymentProvider;
import com.worklynx.backend.common.exception.BadRequestException;

@ExtendWith(MockitoExtension.class)
class RazorpayWebhookServiceTest {

  private static final String WEBHOOK_SECRET = "test_webhook_secret_123";

  private static final String EVENT_ID = "event_test_123";

  @Mock
  private WebhookEventRepository webhookEventRepository;

  @Mock
  private ProPassActivationService activationService;

  private RazorpayWebhookService webhookService;

  @BeforeEach
  void setUp() {
    RazorpayProperties properties = new RazorpayProperties(
        "test_key_id",
        "test_api_secret",
        WEBHOOK_SECRET);

    webhookService = new RazorpayWebhookService(
        properties,
        webhookEventRepository,
        activationService);
  }

  @Test
  void handleWebhook_shouldActivateProPassForCapturedPayment() {

    String rawBody = capturedPaymentEvent();

    String signature = generateSignature(rawBody);

    WebhookEvent webhookEvent = new WebhookEvent();
    webhookEvent.setProvider(PaymentProvider.RAZORPAY);
    webhookEvent.setProviderEventId(EVENT_ID);

    when(webhookEventRepository.insertIfAbsent(
        PaymentProvider.RAZORPAY.name(),
        EVENT_ID))
        .thenReturn(1);

    when(webhookEventRepository.findByProviderAndProviderEventId(
        PaymentProvider.RAZORPAY,
        EVENT_ID))
        .thenReturn(Optional.of(webhookEvent));

    webhookService.handleWebhook(rawBody, signature, EVENT_ID);

    verify(activationService).activateFromWebhook(
        "order_test_123",
        "pay_test_123",
        49900L,
        "INR");

    assertTrue(webhookEvent.isProcessed());
    assertNotNull(webhookEvent.getProcessedAt());

    verify(webhookEventRepository).save(webhookEvent);
  }

  @Test
  void handleWebhook_shouldRejectInvalidSignature() {

    String rawBody = capturedPaymentEvent();

    assertThrows(
        BadRequestException.class,
        () -> webhookService.handleWebhook(
            rawBody,
            "invalid_signature",
            EVENT_ID));

    verifyNoInteractions(
        webhookEventRepository, activationService);
  }

  @Test
  void handleWebhook_shouldRejectMissingEventId() {

    String rawBody = capturedPaymentEvent();

    String signature = generateSignature(rawBody);

    assertThrows(
        BadRequestException.class,
        () -> webhookService.handleWebhook(
            rawBody,
            signature,
            null));

    verifyNoInteractions(
        webhookEventRepository, activationService);
  }

  @Test
  void handleWebhook_shouldIgnoreDuplicateEvents() {

    String rawBody = capturedPaymentEvent();

    String signature = generateSignature(rawBody);

    when(webhookEventRepository.insertIfAbsent(
        PaymentProvider.RAZORPAY.name(),
        EVENT_ID))
        .thenReturn(0);

    webhookService.handleWebhook(rawBody, signature, EVENT_ID);

    verify(webhookEventRepository).insertIfAbsent(
        PaymentProvider.RAZORPAY.name(),
        EVENT_ID);

    verify(webhookEventRepository, never())
        .findByProviderAndProviderEventId(any(), any());

    verifyNoInteractions(activationService);
  }

  @Test
  void handleWebhook_shouldNotActivateFailedPayment() {

    String rawBody = """
          {
            "event": "payment.failed"
          }
        """;

    String signature = generateSignature(rawBody);

    WebhookEvent webhookEvent = new WebhookEvent();

    when(webhookEventRepository.insertIfAbsent(
        PaymentProvider.RAZORPAY.name(),
        EVENT_ID))
        .thenReturn(1);

    when(webhookEventRepository.findByProviderAndProviderEventId(
        PaymentProvider.RAZORPAY,
        EVENT_ID))
        .thenReturn(Optional.of(webhookEvent));

    webhookService.handleWebhook(rawBody, signature, EVENT_ID);

    verifyNoInteractions(activationService);

    assertTrue(webhookEvent.isProcessed());
    assertNotNull(webhookEvent.getProcessedAt());

    verify(webhookEventRepository).save(webhookEvent);
  }

  @Test
  void handleWebhook_shouldMarkUnknownEventAsProcessed() {

    String rawBody = """
          {
            "event": "some.unknown.event"
          }
        """;

    String signature = generateSignature(rawBody);

    WebhookEvent webhookEvent = new WebhookEvent();

    when(webhookEventRepository.insertIfAbsent(
        PaymentProvider.RAZORPAY.name(),
        EVENT_ID))
        .thenReturn(1);

    when(webhookEventRepository.findByProviderAndProviderEventId(
        PaymentProvider.RAZORPAY,
        EVENT_ID))
        .thenReturn(Optional.of(webhookEvent));

    webhookService.handleWebhook(rawBody, signature, EVENT_ID);

    verifyNoInteractions(activationService);

    assertTrue(webhookEvent.isProcessed());
    verify(webhookEventRepository).save(webhookEvent);
  }

  @Test
  void handleWebhook_shouldNotMarkEventProcessedWhenActivationFails() {

    String rawBody = capturedPaymentEvent();

    String signature = generateSignature(rawBody);

    when(webhookEventRepository.insertIfAbsent(
        PaymentProvider.RAZORPAY.name(),
        EVENT_ID))
        .thenReturn(1);

    doThrow(new RuntimeException("Simulated activation failure"))
        .when(activationService)
        .activateFromWebhook(
            "order_test_123",
            "pay_test_123",
            49900L,
            "INR");

    assertThrows(
        RuntimeException.class,
        () -> webhookService.handleWebhook(
            rawBody,
            signature,
            EVENT_ID));

    verify(activationService).activateFromWebhook(
        "order_test_123",
        "pay_test_123",
        49900L,
        "INR");

    verify(webhookEventRepository, never()).save(any(WebhookEvent.class));

    verify(webhookEventRepository, never())
        .findByProviderAndProviderEventId(any(), any());
  }

  @Test
  void handleWebhook_shouldRejectCapturedEventWithMissingPayload() {

    String rawBody = """
        {
          "event": "payment.captured"
        }
        """;

    String signature = generateSignature(rawBody);

    when(webhookEventRepository.insertIfAbsent(
        PaymentProvider.RAZORPAY.name(),
        EVENT_ID))
        .thenReturn(1);

    assertThrows(
        BadRequestException.class,
        () -> webhookService.handleWebhook(
            rawBody,
            signature,
            EVENT_ID));

    verify(activationService, never())
        .activateFromWebhook(anyString(), anyString(), anyLong(), anyString());

    verify(webhookEventRepository, never())
        .save(any(WebhookEvent.class));
  }

  @Test
  void handleWebhook_shouldRejectCapturedEventWithMissingOrderId() {

    String rawBody = """
        {
          "event": "payment.captured",
          "payload": {
            "payment": {
              "entity": {
                "id": "pay_test_123",
                "status": "captured",
                "captured": true,
                "amount": 49900,
                "currency": "INR"
              }
            }
          }
        }
        """;

    String signature = generateSignature(rawBody);

    when(webhookEventRepository.insertIfAbsent(
        PaymentProvider.RAZORPAY.name(),
        EVENT_ID))
        .thenReturn(1);

    assertThrows(
        BadRequestException.class,
        () -> webhookService.handleWebhook(
            rawBody,
            signature,
            EVENT_ID));

    verifyNoInteractions(activationService);
    verify(webhookEventRepository, never()).save(any(WebhookEvent.class));
  }

  @Test
  void handleWebhook_shouldRejectInvalidPaymentAmount() {

    String rawBody = """
        {
          "event": "payment.captured",
          "payload": {
            "payment": {
              "entity": {
                "id": "pay_test_123",
                "order_id": "order_test_123",
                "status": "captured",
                "captured": true,
                "amount": -49900,
                "currency": "INR"
              }
            }
          }
        }
        """;

    String signature = generateSignature(rawBody);

    when(webhookEventRepository.insertIfAbsent(
        PaymentProvider.RAZORPAY.name(),
        EVENT_ID))
        .thenReturn(1);

    assertThrows(
        BadRequestException.class,
        () -> webhookService.handleWebhook(
            rawBody,
            signature,
            EVENT_ID));

    verifyNoInteractions(activationService);
    verify(webhookEventRepository, never()).save(any(WebhookEvent.class));
  }

  @Test
  void handleWebhook_shouldRejectInvalidCapturedStatus() {

    String rawBody = """
        {
          "event": "payment.captured",
          "payload": {
            "payment": {
              "entity": {
                "id": "pay_test_123",
                "order_id": "order_test_123",
                "status": "authorized",
                "captured": false,
                "amount": 49900,
                "currency": "INR"
              }
            }
          }
        }
        """;

    String signature = generateSignature(rawBody);

    when(webhookEventRepository.insertIfAbsent(
        PaymentProvider.RAZORPAY.name(),
        EVENT_ID))
        .thenReturn(1);

    assertThrows(
        BadRequestException.class,
        () -> webhookService.handleWebhook(
            rawBody,
            signature,
            EVENT_ID));

    verifyNoInteractions(activationService);
    verify(webhookEventRepository, never()).save(any(WebhookEvent.class));
  }

  private String capturedPaymentEvent() {

    return """
          {
             "event": "payment.captured",
             "payload": {
               "payment": {
                 "entity": {
                   "id": "pay_test_123",
                   "order_id": "order_test_123",
                   "status": "captured",
                   "captured": true,
                   "amount": 49900,
                   "currency": "INR"
                 }
               }
             }
        }
        """;
  }

  private String generateSignature(String rawBody) {

    try {
      Mac mac = Mac.getInstance("HmacSHA256");

      SecretKeySpec secretKey = new SecretKeySpec(
          WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8),
          "HmacSHA256");

      mac.init(secretKey);

      byte[] hash = mac.doFinal(rawBody.getBytes(StandardCharsets.UTF_8));

      return HexFormat.of().formatHex(hash);

    } catch (Exception e) {
      throw new IllegalStateException("Unable to generate test webhook signature", e);
    }
  }
}
