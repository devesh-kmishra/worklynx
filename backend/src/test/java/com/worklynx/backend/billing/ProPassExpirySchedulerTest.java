package com.worklynx.backend.billing;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ProPassExpirySchedulerTest {

  @Mock
  private ProPassPurchaseRepository purchaseRepository;

  @Mock
  private ProPassExpiryService expiryService;

  @InjectMocks
  private ProPassExpiryScheduler expiryScheduler;

  @Test
  void processExpiredPasses_shouldDoNothingWhenNoExpiredPurchasesExist() {
    when(purchaseRepository.findExpiredPurchaseIds(any()))
        .thenReturn(List.of());

    expiryScheduler.processExpiredPasses();

    verify(purchaseRepository).findExpiredPurchaseIds(any());
    verifyNoInteractions(expiryService);
  }

  @Test
  void processExpiredPasses_shouldProcessAllExpiredPurchases() {
    List<Long> expiredPurchaseIds = List.of(1L, 2L, 3L);

    when(purchaseRepository.findExpiredPurchaseIds(any()))
        .thenReturn(expiredPurchaseIds);

    expiryScheduler.processExpiredPasses();

    verify(expiryService).expirePass(1L);
    verify(expiryService).expirePass(2L);
    verify(expiryService).expirePass(3L);
    verify(expiryService, times(3)).expirePass(anyLong());
  }

  @Test
  void processExpiredPasses_shouldContinueWhenPurchaseFails() {
    List<Long> expiredPurchaseIds = List.of(1L, 2L, 3L);

    when(purchaseRepository.findExpiredPurchaseIds(any()))
        .thenReturn(expiredPurchaseIds);

    doThrow(new RuntimeException("Simulated expiry failure"))
        .when(expiryService).expirePass(2L);

    expiryScheduler.processExpiredPasses();

    verify(expiryService).expirePass(1L);
    verify(expiryService).expirePass(2L);
    verify(expiryService).expirePass(3L);
    verify(expiryService, times(3)).expirePass(anyLong());
  }
}
