package com.worklynx.backend.billing;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.worklynx.backend.billing.enums.BillingProduct;
import com.worklynx.backend.billing.enums.PaymentProvider;
import com.worklynx.backend.billing.enums.PaymentStatus;

import jakarta.persistence.LockModeType;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

  Optional<Payment> findByProviderAndProviderPaymentId(
      PaymentProvider provider,
      String providerPaymentId);

  List<Payment> findByOrganizationIdOrderByCreatedAtDesc(
      Long organizationId);

  Optional<Payment> findByProviderAndProviderOrderId(
      PaymentProvider provider,
      String providerOrderId);

  boolean existsByOrganizationIdAndProductAndStatus(
      Long organizationId,
      BillingProduct product,
      PaymentStatus status);

  Optional<Payment> findFirstByOrganizationIdAndProductAndStatusOrderByCreatedAtDesc(
      Long organizationId,
      BillingProduct product,
      PaymentStatus status);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("""
      SELECT p FROM Payment p
      WHERE p.provider = :provider
      AND p.providerOrderId = :orderId
      """)
  Optional<Payment> findByProviderAndProviderOrderIdForUpdate(
      @Param("provider") PaymentProvider provider,
      @Param("orderId") String orderId);
}
