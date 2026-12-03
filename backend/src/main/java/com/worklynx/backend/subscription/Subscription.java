package com.worklynx.backend.subscription;

import java.time.Instant;

import com.worklynx.backend.billing.enums.BillingInterval;
import com.worklynx.backend.billing.enums.PaymentProvider;
import com.worklynx.backend.common.BaseEntity;
import com.worklynx.backend.organization.Organization;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "subscriptions", indexes = {
    @Index(name = "idx_subscription_org", columnList = "organization_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Subscription extends BaseEntity {

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "organization_id", nullable = false, unique = true)
  private Organization organization;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private Plan plan;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private Status status;

  @Enumerated(EnumType.STRING)
  private PaymentProvider provider;

  @Enumerated(EnumType.STRING)
  private BillingInterval billingInterval;

  private Instant currentPeriodStart;

  private Instant currentPeriodEnd;

  private String providerCustomerId;

  private String providerSubscriptionId;

  @Column(nullable = false)
  @Builder.Default
  private boolean cancelAtPeriodEnd = false;

  private Instant cancelledAt;

  public enum Plan {
    FREE, PRO, ENTERPRISE
  }

  public enum Status {
    ACTIVE, TRIALING, INCOMPLETE, PAST_DUE, CANCELLED, EXPIRED
  }
}
