package com.example.bankspringboot.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.example.bankspringboot.domain.account.*;
import com.example.bankspringboot.domain.customer.Customer;
import com.example.bankspringboot.domain.transaction.Transaction;
import com.example.bankspringboot.dto.account.UpdateAccountRequest;
import com.example.bankspringboot.events.TransactionCreatedEvent;
import com.example.bankspringboot.exceptions.GlobalExceptionHandler;
import com.example.bankspringboot.listeners.TransactionCreatedEventListener;
import com.example.bankspringboot.repository.*;
import com.example.bankspringboot.cache.TransactionHistoryVersion;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.context.ApplicationEventPublisher;

class MutationRegressionTest {
  @Test
  void failedScheduledOccurrenceStopsActiveSchedule() {
    var repository = mock(ScheduledTransactionExecutionRepository.class);
    var schedule = new com.example.bankspringboot.domain.scheduledtransaction.ScheduledTransaction();
    schedule.setStatus(com.example.bankspringboot.common.ScheduledStatus.ACTIVE);
    var execution = com.example.bankspringboot.domain.scheduledtransaction.ScheduledTransactionExecution.builder().build();
    execution.setScheduledTransaction(schedule);
    UUID id = UUID.randomUUID();
    when(repository.findById(id)).thenReturn(Optional.of(execution));
    new ScheduledExecutionFailureHandler(repository).markFailed(id);
    assertThat(execution.getStatus()).isEqualTo(com.example.bankspringboot.domain.idempotency.IdempotencyStatus.FAILED);
    assertThat(schedule.getStatus()).isEqualTo(com.example.bankspringboot.common.ScheduledStatus.FAILED);
  }

  @Test
  void badCredentialsAreUnauthorized() {
    assertThat(new GlobalExceptionHandler().handleBadCredentials(
        new BadCredentialsException("bad credentials")).getStatusCode())
        .isEqualTo(HttpStatus.UNAUTHORIZED);
  }

  @Test
  void closingAccountUsesLockedCurrentBalance() {
    AccountRepository repository = mock(AccountRepository.class);
    UUID id = UUID.randomUUID();
    Customer customer = Customer.builder().build();
    customer.setId(UUID.randomUUID());
    Account account = Account.builder().id(id).customer(customer)
        .balance(new BigDecimal("899.00")).status(AccountStatus.ACTIVE).build();
    when(repository.findByIdWithPessimisticLock(id)).thenReturn(Optional.of(account));
    AccountService service = new AccountService(repository, null, null, null, null,
        null, null, mock(ApplicationEventPublisher.class), null);
    service.deleteAccount(id);
    assertThat(account.getBalance()).isEqualByComparingTo("899.00");
    assertThat(account.getStatus()).isEqualTo(AccountStatus.CLOSED);
    verify(repository, never()).findById(any());
  }

  @Test
  void committedTransactionEvictsOnlyOwnersAccountSummary() {
    var caches = new ConcurrentMapCacheManager("accountsByUser", "transactionHistoryVersion");
    UUID owner = UUID.randomUUID(), other = UUID.randomUUID(), accountId = UUID.randomUUID();
    caches.getCache("accountsByUser").put(owner, "old balance");
    caches.getCache("accountsByUser").put(other, "other balance");
    Customer customer = Customer.builder().build(); customer.setId(owner);
    Transaction transaction = new Transaction();
    transaction.setCustomer(customer);
    transaction.setAccount(Account.builder().id(accountId).build());
    TransactionRepository repository = mock(TransactionRepository.class);
    UUID transactionId = UUID.randomUUID();
    when(repository.findById(transactionId)).thenReturn(Optional.of(transaction));
    var versions = new TransactionHistoryVersion(caches);
    new TransactionCreatedEventListener(versions, repository, mock(FraudDetectionService.class),
        mock(AlertService.class), caches).onTransactionCreated(new TransactionCreatedEvent(transactionId));
    assertThat(caches.getCache("accountsByUser").get(owner)).isNull();
    assertThat(caches.getCache("accountsByUser").get(other)).isNotNull();
    assertThat(versions.get(accountId)).isEqualTo(1L);
  }
}
