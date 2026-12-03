package com.worklynx.backend.billing;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProPassPurchaseRepository extends JpaRepository<ProPassPurchase, Long> {

  Optional<ProPassPurchase> findByUserId(Long userId);

  boolean existsByUserId(Long userId);

  Optional<ProPassPurchase> findByOrganizationId(Long organizationId);

  Optional<ProPassPurchase> findByPaymentId(Long paymentId);

  @Query("""
        SELECT p.id FROM ProPassPurchase p
        WHERE p.paid = true
        AND p.accessExpiredAt IS NULL
        AND p.expiresAt <= :now
      """)
  List<Long> findExpiredPurchaseIds(@Param("now") Instant now);
}
