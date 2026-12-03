package com.worklynx.backend.subscription;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

public interface SubscriptionRepository extends JpaRepository<Subscription, Long> {

  Optional<Subscription> findByOrganizationId(Long organizationId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("""
      SELECT s FROM Subscription s
      WHERE s.organization.id = :organizationId
      """)
  Optional<Subscription> findByOrganizationIdForUpdate(
      @Param("organizationId") Long organizationId);
}
