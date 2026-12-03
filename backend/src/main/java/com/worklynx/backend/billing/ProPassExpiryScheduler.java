package com.worklynx.backend.billing;

import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ProPassExpiryScheduler {

  private static final Logger log = LoggerFactory.getLogger(ProPassExpiryScheduler.class);

  private final ProPassPurchaseRepository purchaseRepository;
  private final ProPassExpiryService expiryService;

  public ProPassExpiryScheduler(
      ProPassPurchaseRepository purchaseRepository,
      ProPassExpiryService expiryService) {
    this.purchaseRepository = purchaseRepository;
    this.expiryService = expiryService;
  }

  @Scheduled(fixedDelayString = "${billing.expiry-check-delay:60000}")
  public void processExpiredPasses() {

    List<Long> expiredPurchaseIds = purchaseRepository
        .findExpiredPurchaseIds(Instant.now());

    for (Long purchaseId : expiredPurchaseIds) {
      try {
        expiryService.expirePass(purchaseId);
      } catch (Exception exception) {
        log.error(
            "Failed to process expiry for Pro pass purchase {}",
            purchaseId,
            exception);
      }
    }
  }
}
