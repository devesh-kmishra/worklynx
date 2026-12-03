package com.worklynx.backend.billing;

import java.util.UUID;

import org.json.JSONObject;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.razorpay.Order;
import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;
import com.razorpay.Utils;
import com.worklynx.backend.billing.config.RazorpayProperties;
import com.worklynx.backend.billing.dto.CreateProPassOrderResponse;
import com.worklynx.backend.billing.dto.VerifyProPassPaymentRequest;
import com.worklynx.backend.billing.dto.VerifyProPassPaymentResponse;
import com.worklynx.backend.billing.enums.BillingProduct;
import com.worklynx.backend.billing.enums.PaymentProvider;
import com.worklynx.backend.billing.enums.PaymentStatus;
import com.worklynx.backend.common.exception.BadRequestException;
import com.worklynx.backend.common.exception.ForbiddenException;
import com.worklynx.backend.common.exception.ResourceNotFoundException;
import com.worklynx.backend.organization.Organization;
import com.worklynx.backend.organization.OrganizationRepository;
import com.worklynx.backend.security.UserPrincipal;
import com.worklynx.backend.subscription.Subscription;
import com.worklynx.backend.subscription.SubscriptionService;

@Service
public class ProPassPaymentService {

  private final RazorpayClient razorpayClient;
  private final RazorpayProperties razorpayProperties;
  private final BillingAuthorizationService authorizationService;
  private final BillingPricingService pricingService;
  private final OrganizationRepository organizationRepository;
  private final PaymentRepository paymentRepository;
  private final ProPassPurchaseRepository proPassPurchaseRepository;
  private final SubscriptionService subscriptionService;
  private final ProPassActivationService activationService;

  public ProPassPaymentService(
      RazorpayClient razorpayClient,
      RazorpayProperties razorpayProperties,
      BillingAuthorizationService authorizationService,
      BillingPricingService pricingService,
      OrganizationRepository organizationRepository,
      PaymentRepository paymentRepository,
      ProPassPurchaseRepository proPassPurchaseRepository,
      SubscriptionService subscriptionService,
      ProPassActivationService activationService) {
    this.razorpayClient = razorpayClient;
    this.razorpayProperties = razorpayProperties;
    this.authorizationService = authorizationService;
    this.pricingService = pricingService;
    this.organizationRepository = organizationRepository;
    this.paymentRepository = paymentRepository;
    this.proPassPurchaseRepository = proPassPurchaseRepository;
    this.subscriptionService = subscriptionService;
    this.activationService = activationService;
  }

  @Transactional
  public CreateProPassOrderResponse createOrder(
      Long organizationId,
      UserPrincipal principal) {

    Long userId = principal.getUserId();

    authorizationService.validateOwnership(organizationId, userId);

    // Lock the organization to serialize simulataneous purchase requests.
    Organization organization = organizationRepository
        .findByIdForUpdate(organizationId)
        .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));

    if (proPassPurchaseRepository.existsByUserId(userId)) {
      throw new ForbiddenException("You have already purchased your one-time Pro pass.");
    }

    Subscription subscription = subscriptionService.getByOrg(organizationId);

    if (subscription.getPlan() != Subscription.Plan.FREE) {
      throw new ForbiddenException("The one-time Pro pass is only available to Free organizations.");
    }

    BillingPrice price = pricingService.getPrice(BillingProduct.PRO_ONE_TIME);

    // Reuse an existing pending order if it exists.
    var pendingPayment = paymentRepository
        .findFirstByOrganizationIdAndProductAndStatusOrderByCreatedAtDesc(
            organizationId,
            BillingProduct.PRO_ONE_TIME,
            PaymentStatus.CREATED);

    if (pendingPayment.isPresent()) {
      Payment existing = pendingPayment.get();

      if (existing.getProviderOrderId() != null) {
        return toResponse(existing);
      }
    }

    String receipt = "propass_" +
        UUID.randomUUID().toString().replace("-", "");

    try {
      JSONObject orderRequest = new JSONObject();

      orderRequest.put("amount", price.getAmount());
      orderRequest.put("currency", price.getCurrencyCode());
      orderRequest.put("receipt", receipt);

      JSONObject notes = new JSONObject();
      notes.put("organization_id", organizationId.toString());
      notes.put("product", BillingProduct.PRO_ONE_TIME.name());

      orderRequest.put("notes", notes);

      Order order = razorpayClient.orders.create(orderRequest);

      Payment payment = Payment.builder()
          .organization(organization)
          .provider(PaymentProvider.RAZORPAY)
          .product(BillingProduct.PRO_ONE_TIME)
          .status(PaymentStatus.CREATED)
          .amount(price.getAmount())
          .currency(price.getCurrencyCode())
          .providerOrderId(order.get("id"))
          .build();

      paymentRepository.save(payment);

      return toResponse(payment);
    } catch (RazorpayException e) {
      throw new IllegalStateException("Unable to create Razorpay order.", e);
    }
  }

  public VerifyProPassPaymentResponse verifyPayment(
      Long organizationId,
      VerifyProPassPaymentRequest request,
      UserPrincipal principal) {

    Long userId = principal.getUserId();

    authorizationService.validateOwnership(organizationId, userId);

    Payment payment = paymentRepository
        .findByProviderAndProviderOrderId(
            PaymentProvider.RAZORPAY,
            request.razorpayOrderId())
        .orElseThrow(() -> new ResourceNotFoundException("Payment order not found"));

    if (!payment.getOrganization().getId().equals(organizationId)) {
      throw new BadRequestException("Invalid payment order.");
    }

    if (payment.getProduct() != BillingProduct.PRO_ONE_TIME) {
      throw new BadRequestException("Invalid payment product");
    }

    // Verify the Checkout signature.
    try {
      JSONObject attributes = new JSONObject();

      attributes.put("razorpay_order_id", request.razorpayOrderId());
      attributes.put("razorpay_payment_id", request.razorpayPaymentId());
      attributes.put("razorpay_signature", request.razorpaySignature());

      boolean signatureValid = Utils.verifyPaymentSignature(
          attributes,
          razorpayProperties.keySecret());

      if (!signatureValid) {
        throw new BadRequestException("Invalid Razorpay payment signature.");
      }
    } catch (RazorpayException e) {
      throw new BadRequestException("Unable to verify Razorpay payment signature.");
    }

    // Independently fetch payment details from Razorpay.
    try {
      var razorpayPayment = razorpayClient.payments.fetch(
          request.razorpayPaymentId());

      String fetchedPaymentId = String.valueOf(
          razorpayPayment.get("id"));

      String fetchedOrderId = String.valueOf(
          razorpayPayment.get("order_id"));

      String status = String.valueOf(
          razorpayPayment.get("status"));

      long amount = Long.parseLong(
          String.valueOf(razorpayPayment.get("amount")));

      String currency = String.valueOf(
          razorpayPayment.get("currency"));

      boolean captured = Boolean.TRUE.equals(
          razorpayPayment.get("captured"));

      if (!request.razorpayPaymentId().equals(fetchedPaymentId)
          || !request.razorpayOrderId().equals(fetchedOrderId)
          || !"captured".equalsIgnoreCase(status)
          || !captured) {

        throw new BadRequestException("Razorpay payment has not been captured.");
      }

      if (amount != payment.getAmount()
          || !currency.equalsIgnoreCase(payment.getCurrency())) {

        throw new BadRequestException("Payment amount or currency does not match.");
      }

      return activationService.activate(
          organizationId,
          userId,
          request.razorpayOrderId(),
          request.razorpayPaymentId(),
          amount,
          currency);
    } catch (RazorpayException e) {
      throw new IllegalStateException("Unable to fetch payment details from Razorpay.", e);
    }
  }

  private CreateProPassOrderResponse toResponse(Payment payment) {

    return new CreateProPassOrderResponse(
        payment.getProviderOrderId(),
        razorpayProperties.keyId(),
        payment.getAmount(),
        payment.getCurrency(),
        "Worklynx Pro - One Month Pass");
  }
}
