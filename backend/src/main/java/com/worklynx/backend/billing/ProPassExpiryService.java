package com.worklynx.backend.billing;

import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.worklynx.backend.common.exception.ResourceNotFoundException;
import com.worklynx.backend.organization.OrganizationRepository;
import com.worklynx.backend.subscription.Subscription;
import com.worklynx.backend.subscription.SubscriptionRepository;

@Service
public class ProPassExpiryService {

  private final ProPassPurchaseRepository purchaseRepository;
  private final OrganizationRepository organizationRepository;
  private final SubscriptionRepository subscriptionRepository;

  public ProPassExpiryService(
      ProPassPurchaseRepository purchaseRepository,
      OrganizationRepository organizationRepository,
      SubscriptionRepository subscriptionRepository) {
    this.purchaseRepository = purchaseRepository;
    this.organizationRepository = organizationRepository;
    this.subscriptionRepository = subscriptionRepository;
  }

  @Transactional
  public void expirePass(Long purchaseId) {

    ProPassPurchase purchase = purchaseRepository
        .findById(purchaseId)
        .orElseThrow(() -> new ResourceNotFoundException("Pro pass purchase not found"));

    Instant now = Instant.now();

    if (!purchase.isPaid()
        || purchase.getAccessExpiredAt() != null
        || purchase.getExpiresAt().isAfter(now)) {
      return;
    }

    Long organizationId = purchase.getOrganization().getId();

    // Lock the organization for update.
    organizationRepository.findByIdForUpdate(organizationId)
        .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));

    Subscription subscription = subscriptionRepository
        .findByOrganizationIdForUpdate(organizationId)
        .orElseThrow(() -> new ResourceNotFoundException("Subscription not found"));

    // Only downgrade if this subscription still represents the one-time Pro pass.
    boolean isOneTimeProSubscription = subscription.getPlan() == Subscription.Plan.PRO
        && subscription.getProvider() == null
        && subscription.getCurrentPeriodEnd() != null
        && !subscription.getCurrentPeriodEnd().isAfter(now)
        && subscription.getCurrentPeriodEnd().equals(purchase.getExpiresAt());

    if (isOneTimeProSubscription) {

      subscription.setPlan(Subscription.Plan.FREE);
      subscription.setStatus(Subscription.Status.ACTIVE);

      subscription.setCurrentPeriodStart(null);
      subscription.setCurrentPeriodEnd(null);

      subscription.setProvider(null);
      subscription.setBillingInterval(null);
      subscription.setProviderCustomerId(null);
      subscription.setProviderSubscriptionId(null);

      subscription.setCancelAtPeriodEnd(false);
      subscription.setCancelledAt(null);

      subscriptionRepository.save(subscription);
    }

    // Mark the pass as processed even if another subscription has
    // replaced the original one-time Pro entitlement.
    purchase.setAccessExpiredAt(now);
    purchaseRepository.save(purchase);
  }
}
