package com.worklynx.backend.billing;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.worklynx.backend.billing.enums.PaymentProvider;

public interface WebhookEventRepository extends JpaRepository<WebhookEvent, Long> {

  Optional<WebhookEvent> findByProviderAndProviderEventId(
      PaymentProvider provider,
      String providerEventId);

  boolean existsByProviderAndProviderEventId(
      PaymentProvider provider,
      String providerEventId);

  @Modifying
  @Query(value = """
        INSERT INTO webhook_events (
          provider,
          provider_event_id,
          processed,
          created_at,
          deleted
        )
        VALUES (
          :provider,
          :eventId,
          false,
          CURRENT_TIMESTAMP,
          false
        )
        ON CONFLICT (provider, provider_event_id) DO NOTHING
      """, nativeQuery = true)
  int insertIfAbsent(
      @Param("provider") String provider,
      @Param("eventId") String eventId);
}
