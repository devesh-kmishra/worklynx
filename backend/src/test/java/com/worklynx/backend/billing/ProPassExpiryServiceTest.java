package com.worklynx.backend.billing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.worklynx.backend.billing.enums.PaymentProvider;
import com.worklynx.backend.organization.Organization;
import com.worklynx.backend.organization.OrganizationRepository;
import com.worklynx.backend.subscription.Subscription;
import com.worklynx.backend.subscription.SubscriptionRepository;
import com.worklynx.backend.user.User;

@ExtendWith(MockitoExtension.class)
class ProPassExpiryServiceTest {

  @Mock
  private ProPassPurchaseRepository purchaseRepository;

  @Mock
  private OrganizationRepository organizationRepository;

  @Mock
  private SubscriptionRepository subscriptionRepository;

  @InjectMocks
  private ProPassExpiryService expiryService;

  private ProPassPurchase purchase;
  private Organization organization;
  private Subscription subscription;

  private final Long purchaseId = 1L;
  private final Long organizationId = 10L;
  private final Long userId = 100L;

  private final Instant expiryTime = Instant.now()
      .minusSeconds(3600);

  @BeforeEach
  void setUp() {
    organization = new Organization();
    organization.setId(organizationId);

    purchase = new ProPassPurchase();
    purchase.setId(purchaseId);
    purchase.setUser(new User());
    purchase.getUser().setId(userId);
    purchase.setOrganization(organization);
    purchase.setPaid(true);
    purchase.setExpiresAt(expiryTime);
    purchase.setAmount(49900L);
    purchase.setCurrency("INR");

    subscription = Subscription.builder()
        .organization(organization)
        .plan(Subscription.Plan.PRO)
        .status(Subscription.Status.ACTIVE)
        .currentPeriodStart(expiryTime.minusSeconds(30L * 86400))
        .currentPeriodEnd(expiryTime)
        .build();
  }

  @Test
  void expirePass_shouldDowngradeSubscriptionToFree() {
    when(purchaseRepository.findById(purchaseId))
        .thenReturn(Optional.of(purchase));

    when(organizationRepository.findByIdForUpdate(organizationId))
        .thenReturn(Optional.of(organization));

    when(subscriptionRepository.findByOrganizationIdForUpdate(organizationId))
        .thenReturn(Optional.of(subscription));

    expiryService.expirePass(purchaseId);

    assertEquals(Subscription.Plan.FREE, subscription.getPlan());
    assertEquals(Subscription.Status.ACTIVE, subscription.getStatus());

    assertNull(subscription.getCurrentPeriodStart());
    assertNull(subscription.getCurrentPeriodEnd());
    assertNull(subscription.getProvider());
    assertNull(subscription.getBillingInterval());
    assertNull(subscription.getProviderCustomerId());
    assertNull(subscription.getProviderSubscriptionId());

    assertFalse(subscription.isCancelAtPeriodEnd());
    assertNull(subscription.getCancelledAt());

    assertNotNull(purchase.getAccessExpiredAt());

    verify(subscriptionRepository).save(subscription);
    verify(purchaseRepository).save(purchase);
  }

  @Test
  void expirePass_shouldDoNothingWhenPassHasNotExpired() {
    purchase.setExpiresAt(Instant.now().plusSeconds(3600));

    when(purchaseRepository.findById(purchaseId))
        .thenReturn(Optional.of(purchase));

    expiryService.expirePass(purchaseId);

    assertEquals(Subscription.Plan.PRO, subscription.getPlan());
    assertNull(purchase.getAccessExpiredAt());

    verifyNoInteractions(organizationRepository, subscriptionRepository);
    verify(purchaseRepository, never()).save(any());
  }

  @Test
  void expirePass_shouldDoNothingWhenAlreadyProcessed() {
    purchase.setAccessExpiredAt(Instant.now().minusSeconds(60));

    when(purchaseRepository.findById(purchaseId))
        .thenReturn(Optional.of(purchase));

    expiryService.expirePass(purchaseId);

    assertEquals(Subscription.Plan.PRO, subscription.getPlan());

    verifyNoInteractions(organizationRepository, subscriptionRepository);
    verify(purchaseRepository, never()).save(any());
  }

  @Test
  void expirePass_shouldNotDowngradeRecurringProSubscription() {
    subscription.setProvider(PaymentProvider.RAZORPAY);

    when(purchaseRepository.findById(purchaseId))
        .thenReturn(Optional.of(purchase));

    when(organizationRepository.findByIdForUpdate(organizationId))
        .thenReturn(Optional.of(organization));

    when(subscriptionRepository.findByOrganizationIdForUpdate(organizationId))
        .thenReturn(Optional.of(subscription));

    expiryService.expirePass(purchaseId);

    assertEquals(Subscription.Plan.PRO, subscription.getPlan());
    assertNotNull(purchase.getAccessExpiredAt());

    verify(subscriptionRepository, never()).save(subscription);
    verify(purchaseRepository).save(purchase);
  }

  @Test
  void expirePass_shouldIgnoreUnpaidPurchase() {
    purchase.setPaid(false);

    when(purchaseRepository.findById(purchaseId))
        .thenReturn(Optional.of(purchase));

    expiryService.expirePass(purchaseId);

    assertNull(purchase.getAccessExpiredAt());

    verifyNoInteractions(organizationRepository, subscriptionRepository);
    verify(purchaseRepository, never()).save(any());
  }
}
