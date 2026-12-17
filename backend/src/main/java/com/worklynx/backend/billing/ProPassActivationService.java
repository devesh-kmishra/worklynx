package com.worklynx.backend.billing;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.worklynx.backend.billing.dto.VerifyProPassPaymentResponse;
import com.worklynx.backend.billing.enums.BillingProduct;
import com.worklynx.backend.billing.enums.PaymentProvider;
import com.worklynx.backend.billing.enums.PaymentStatus;
import com.worklynx.backend.common.exception.BadRequestException;
import com.worklynx.backend.common.exception.ForbiddenException;
import com.worklynx.backend.common.exception.ResourceNotFoundException;
import com.worklynx.backend.organization.Organization;
import com.worklynx.backend.organization.OrganizationRepository;
import com.worklynx.backend.subscription.Subscription;
import com.worklynx.backend.subscription.SubscriptionRepository;
import com.worklynx.backend.user.UserRepository;

@Service
public class ProPassActivationService {

  private final OrganizationRepository organizationRepository;
  private final PaymentRepository paymentRepository;
  private final ProPassPurchaseRepository purchaseRepository;
  private final SubscriptionRepository subscriptionRepository;
  private final UserRepository userRepository;

  public ProPassActivationService(
      OrganizationRepository organizationRepository,
      PaymentRepository paymentRepository,
      ProPassPurchaseRepository purchaseRepository,
      SubscriptionRepository subscriptionRepository,
      UserRepository userRepository) {
    this.organizationRepository = organizationRepository;
    this.paymentRepository = paymentRepository;
    this.purchaseRepository = purchaseRepository;
    this.subscriptionRepository = subscriptionRepository;
    this.userRepository = userRepository;
  }

  @Transactional
  public VerifyProPassPaymentResponse activate(
      Long organizationId,
      Long userId,
      String orderId,
      String paymentId,
      long verifiedAmount,
      String verifiedCurrency) {

    // Lock the organization to prevent concurrent modifications
    Organization organization = organizationRepository
        .findByIdForUpdate(organizationId)
        .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));

    if (!organization.getOwner().getId().equals(userId)) {
      throw new ForbiddenException("Only the organization owner can purchase a plan.");
    }

    Payment payment = paymentRepository
        .findByProviderAndProviderOrderIdForUpdate(
            PaymentProvider.RAZORPAY,
            orderId)
        .orElseThrow(() -> new ResourceNotFoundException("Payment order not found"));

    if (!payment.getOrganization().getId().equals(organizationId)
        || payment.getProduct() != BillingProduct.PRO_ONE_TIME) {

      throw new BadRequestException("Invalid payment orderr.");
    }

    if (payment.getAmount() != verifiedAmount
        || !payment.getCurrency().equalsIgnoreCase(verifiedCurrency)) {
      throw new BadRequestException("Payment amount or currency does not match the order.");
    }

    // Idempotency
    if (payment.getStatus() == PaymentStatus.CAPTURED) {

      if (!paymentId.equals(payment.getProviderPaymentId())) {
        throw new BadRequestException("This order has already been paid using another payment.");
      }

      ProPassPurchase existing = purchaseRepository
          .findByPaymentId(payment.getId())
          .orElseThrow(() -> new IllegalStateException("Captured payment has no associated Pro pass."));

      return toResponse(existing);
    }

    if (payment.getStatus() != PaymentStatus.CREATED) {
      throw new BadRequestException("This payment order cannot be verified.");
    }

    if (purchaseRepository.existsByUserId(userId)) {
      throw new ForbiddenException("You have already purchased your one-time Pro pass.");
    }

    Subscription subscription = subscriptionRepository
        .findByOrganizationId(organizationId)
        .orElseThrow(() -> new ResourceNotFoundException("Subscription not found"));

    if (subscription.getPlan() != Subscription.Plan.FREE) {
      throw new ForbiddenException("The one-time Pro pass is only available to Free organizations.");
    }

    Instant now = Instant.now();
    Instant expiresAt = now.plus(30, ChronoUnit.DAYS);

    // Mark the payment as captured.
    payment.setStatus(PaymentStatus.CAPTURED);
    payment.setProviderPaymentId(paymentId);
    payment.setPaidAt(now);

    paymentRepository.save(payment);

    var user = userRepository.findById(userId)
        .orElseThrow(() -> new ResourceNotFoundException("User not found"));

    ProPassPurchase purchase = ProPassPurchase.builder()
        .user(user)
        .organization(organization)
        .payment(payment)
        .startsAt(now)
        .expiresAt(expiresAt)
        .amount(payment.getAmount())
        .currency(payment.getCurrency())
        .paid(true)
        .build();

    purchaseRepository.save(purchase);

    // Update the organization's current entitlement.
    subscription.setPlan(Subscription.Plan.PRO);
    subscription.setStatus(Subscription.Status.ACTIVE);
    subscription.setCurrentPeriodStart(now);
    subscription.setCurrentPeriodEnd(expiresAt);

    // A one-time purchase is not a recurring subscription.
    subscription.setProvider(null);
    subscription.setBillingInterval(null);
    subscription.setProviderCustomerId(null);
    subscription.setProviderSubscriptionId(null);
    subscription.setCancelAtPeriodEnd(false);
    subscription.setCancelledAt(null);

    subscriptionRepository.save(subscription);

    return toResponse(purchase);
  }

  @Transactional
  public boolean activateFromWebhook(
      String orderId,
      String paymentId,
      long amount,
      String currency) {

    Optional<Payment> paymentOptional = paymentRepository
        .findByProviderAndProviderOrderId(
            PaymentProvider.RAZORPAY,
            orderId);

    // This may be a payment belonging to another product or integration.
    if (paymentOptional.isEmpty()) {
      return false;
    }

    Payment payment = paymentOptional.get();

    if (payment.getProduct() != BillingProduct.PRO_ONE_TIME) {
      return false;
    }

    Long organizationId = payment.getOrganization().getId();
    Long userId = payment.getOrganization().getOwner().getId();

    activate(
        organizationId,
        userId,
        orderId,
        paymentId,
        amount,
        currency);

    return true;
  }

  private VerifyProPassPaymentResponse toResponse(
      ProPassPurchase purchase) {

    return new VerifyProPassPaymentResponse(
        true,
        purchase.getStartsAt(),
        purchase.getExpiresAt());
  }
}
