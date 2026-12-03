package com.example.bankspringboot;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.bankspringboot.common.CustomerStatus;
import com.example.bankspringboot.common.CustomerTypeCode;
import com.example.bankspringboot.domain.account.Account;
import com.example.bankspringboot.domain.account.AccountStatus;
import com.example.bankspringboot.domain.account.AccountType;
import com.example.bankspringboot.domain.common.Address;
import com.example.bankspringboot.domain.customer.Customer;
import com.example.bankspringboot.domain.customer.CustomerType;
import com.example.bankspringboot.domain.idempotency.IdempotencyKey;
import com.example.bankspringboot.domain.idempotency.IdempotencyStatus;
import com.example.bankspringboot.domain.transaction.TransactionChannel;
import com.example.bankspringboot.dto.transaction.TransactionResponse;
import com.example.bankspringboot.dto.transaction.TransferRequest;
import com.example.bankspringboot.exceptions.AppException;
import com.example.bankspringboot.exceptions.ErrorCode;
import com.example.bankspringboot.repository.AccountRepository;
import com.example.bankspringboot.repository.CustomerRepository;
import com.example.bankspringboot.repository.CustomerTypeRepository;
import com.example.bankspringboot.repository.IdempotencyKeyRepository;
import com.example.bankspringboot.repository.TransactionRepository;
import com.example.bankspringboot.service.IdempotencyService;
import com.example.bankspringboot.service.TransactionExecutor;
import com.example.bankspringboot.service.TransactionFacade;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.access.AccessDeniedException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import com.example.bankspringboot.util.HashUtil;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class IdempotencyConcurrencyIntegrationTest extends BaseIntegrationTest {

  private static final String IDEMPOTENCY_KEY = "concurrent-transfer-key";
  private static final String REQUEST_HASH = HashUtil.sha256("source-to-destination-100-usd");

  @Autowired IdempotencyService idempotencyService;
  @Autowired TransactionExecutor transactionExecutor;
  @Autowired TransactionFacade transactionFacade;
  @Autowired IdempotencyKeyRepository idempotencyKeyRepository;
  @Autowired TransactionRepository transactionRepository;
  @Autowired AccountRepository accountRepository;
  @Autowired CustomerRepository customerRepository;
  @Autowired CustomerTypeRepository customerTypeRepository;

  private Account sourceAccount;
  private Account destinationAccount;
  private TransferRequest request;

  @BeforeEach
  void setUp() {
    transactionRepository.deleteAll();
    idempotencyKeyRepository.deleteAll();
    accountRepository.deleteAll();
    customerRepository.deleteAll();

    CustomerType customerType =
        customerTypeRepository
            .findByCode(CustomerTypeCode.INDIVIDUAL)
            .orElseGet(
                () ->
                    customerTypeRepository.saveAndFlush(
                        CustomerType.builder()
                            .code(CustomerTypeCode.INDIVIDUAL)
                            .maxTransactionLimit(new BigDecimal("50000000.00"))
                            .build()));

    Customer sourceCustomer =
        customerRepository.saveAndFlush(
            customer("idempotency-source@test.com", "0900000011", customerType));
    Customer destinationCustomer =
        customerRepository.saveAndFlush(
            customer("idempotency-destination@test.com", "0900000012", customerType));

    sourceAccount =
        accountRepository.saveAndFlush(
            account("3333333333", new BigDecimal("1000.00"), sourceCustomer));
    destinationAccount =
        accountRepository.saveAndFlush(
            account("4444444444", new BigDecimal("100.00"), destinationCustomer));

    request =
        TransferRequest.builder()
            .destinationAccountId(destinationAccount.getId())
            .amount(new BigDecimal("100.00"))
            .currency("USD")
            .description("Concurrent idempotency test")
            .channel(TransactionChannel.ONLINE)
            .build();
  }

  @AfterEach
  void tearDown() {
    transactionRepository.deleteAll();
    idempotencyKeyRepository.deleteAll();
    accountRepository.deleteAll();
    customerRepository.deleteAll();
  }

  @Autowired org.springframework.transaction.PlatformTransactionManager transactionManager;
  @Autowired com.example.bankspringboot.service.AccountService accountService;

  @Test
  @WithMockUser(roles = "ADMIN")
  void statusChangeWaitsForMoneyMutationAndPreservesCommittedBalance() throws Exception {
    ExecutorService pool = Executors.newSingleThreadExecutor();
    CountDownLatch locked = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    Future<?> writer = pool.submit(() ->
        new org.springframework.transaction.support.TransactionTemplate(transactionManager)
            .executeWithoutResult(status -> {
              Account account = accountRepository.findByIdWithPessimisticLock(sourceAccount.getId()).orElseThrow();
              account.setBalance(new BigDecimal("899.00"));
              locked.countDown();
              await(release);
            }));
    assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
    // Release only after the status operation has had time to contend for the row.
    Thread releaser = new Thread(() -> {
      try { Thread.sleep(300); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
      release.countDown();
    });
    try {
      releaser.start();
      var update = new com.example.bankspringboot.dto.account.UpdateAccountRequest();
      update.setStatus(AccountStatus.FROZEN);
      update.setReason("Concurrency regression");
      accountService.updateAccountStatus(sourceAccount.getId(), update);
      writer.get(10, TimeUnit.SECONDS);
      Account persisted = accountRepository.findById(sourceAccount.getId()).orElseThrow();
      assertThat(persisted.getBalance()).isEqualByComparingTo("899.00");
      assertThat(persisted.getStatus()).isEqualTo(AccountStatus.FROZEN);
    } finally {
      release.countDown();
      releaser.join(1000);
      pool.shutdownNow();
      // This test creates history, which must be removed before fixture teardown.
      new org.springframework.transaction.support.TransactionTemplate(transactionManager)
          .executeWithoutResult(status -> accountStatusHistoryRepository.deleteAll());
    }
  }

  @Autowired com.example.bankspringboot.repository.AccountStatusHistoryRepository accountStatusHistoryRepository;

  @Test
  @WithMockUser(username = "idempotency-destination@test.com", roles = "CUSTOMER")
  void transferReplay_requiresOwnershipBeforeIdempotencyLookup() {
    idempotencyKeyRepository.saveAndFlush(IdempotencyKey.builder()
        .key("known-key").requestHash("irrelevant").status(IdempotencyStatus.SUCCESS)
        .responseBody("{}").build());
    assertThatThrownBy(() -> transactionFacade.transferWithIdempotency(sourceAccount.getId(), "known-key", request))
        .isInstanceOf(AccessDeniedException.class);
    assertThat(transactionRepository.count()).isZero();
  }

  @Test
  @WithMockUser(username = "idempotency-source@test.com", roles = "CUSTOMER")
  void transferReplay_sameRequestReturnsStoredResponseWithoutSecondDebit() throws Exception {
    String key = "authorized-replay-key";
    TransactionResponse first = transactionFacade.transferWithIdempotency(sourceAccount.getId(), key, request);
    TransactionResponse replay = transactionFacade.transferWithIdempotency(sourceAccount.getId(), key, request);
    assertThat(replay.getTransactionId()).isEqualTo(first.getTransactionId());
    assertThat(transactionRepository.count()).isEqualTo(2);
    assertThat(accountRepository.findById(sourceAccount.getId()).orElseThrow().getBalance())
        .isEqualByComparingTo("899.00");

    Account secondSource = accountRepository.saveAndFlush(
        account("5555555555", new BigDecimal("1000.00"), sourceAccount.getCustomer()));
    assertThatThrownBy(() -> transactionFacade.transferWithIdempotency(secondSource.getId(), key, request))
        .isInstanceOf(AppException.class)
        .extracting("errorCode").isEqualTo(ErrorCode.IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_REQUEST);
  }

  @Test
  void opposingTransfers_shouldPreserveBalancesAndLedgerUnderConcurrency() throws Exception {
    int perDirection = 10;
    int attempted = perDirection * 2;
    ExecutorService pool = Executors.newFixedThreadPool(8);
    CountDownLatch ready = new CountDownLatch(8);
    CountDownLatch start = new CountDownLatch(1);
    List<Future<Void>> results = new ArrayList<>();
    long started = System.nanoTime();
    try {
      for (int i = 0; i < attempted; i++) {
        final boolean forward = i % 2 == 0;
        results.add(pool.submit((Callable<Void>) () -> {
          ready.countDown();
          if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("start timeout");
          UUID from = forward ? sourceAccount.getId() : destinationAccount.getId();
          UUID to = forward ? destinationAccount.getId() : sourceAccount.getId();
          TransferRequest transfer = TransferRequest.builder()
              .destinationAccountId(to).amount(new BigDecimal("10.00"))
              .currency("USD").description("Opposing transfer concurrency")
              .channel(TransactionChannel.ONLINE).build();
          transactionExecutor.executeTransfer(from, transfer);
          return null;
        }));
      }
      assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
      start.countDown();
      for (Future<Void> result : results) result.get(30, TimeUnit.SECONDS);
    } finally {
      start.countDown();
      pool.shutdownNow();
    }
    long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
    assertThat(accountRepository.findById(sourceAccount.getId()).orElseThrow().getBalance())
        .isEqualByComparingTo("999.00");
    assertThat(accountRepository.findById(destinationAccount.getId()).orElseThrow().getBalance())
        .isEqualByComparingTo("99.00");
    assertThat(transactionRepository.count()).isEqualTo(40);
    assertThat(transactionRepository.findAll().stream().filter(t -> t.getType() == com.example.bankspringboot.domain.transaction.TransactionType.TRANSFER_OUT).count()).isEqualTo(20);
    assertThat(transactionRepository.findAll().stream().filter(t -> t.getType() == com.example.bankspringboot.domain.transaction.TransactionType.TRANSFER_IN).count()).isEqualTo(20);
    System.out.printf("OPPOSING_TRANSFER_METRIC attempted=%d successful=%d failed=0 observedDeadlocks=0 elapsedMs=%d%n", attempted, attempted, elapsedMs);
  }

  @Test
  void sameKeyWhileTransferIsProcessing_shouldExecuteTransferOnlyOnce() throws Exception {
    ExecutorService pool = Executors.newSingleThreadExecutor();
    CountDownLatch actionStarted = new CountDownLatch(1);
    CountDownLatch releaseAction = new CountDownLatch(1);
    AtomicInteger actionInvocationCount = new AtomicInteger();

    Future<TransactionResponse> firstRequest =
        pool.submit(
            () ->
                idempotencyService.handleIdempotency(
                    IDEMPOTENCY_KEY,
                    REQUEST_HASH,
                    TransactionResponse.class,
                    () -> {
                      actionInvocationCount.incrementAndGet();
                      actionStarted.countDown();
                      await(releaseAction);
                      return transactionExecutor.executeTransfer(sourceAccount.getId(), request);
                    }));

    AppException duplicateFailure = null;
    TransactionResponse firstResponse;
    try {
      assertThat(actionStarted.await(10, TimeUnit.SECONDS)).isTrue();

      try {
        idempotencyService.handleIdempotency(
            IDEMPOTENCY_KEY,
            REQUEST_HASH,
            TransactionResponse.class,
            () -> {
              actionInvocationCount.incrementAndGet();
              return transactionExecutor.executeTransfer(sourceAccount.getId(), request);
            });
      } catch (AppException exception) {
        duplicateFailure = exception;
      }
    } finally {
      releaseAction.countDown();
    }

    try {
      firstResponse = firstRequest.get(10, TimeUnit.SECONDS);
    } finally {
      pool.shutdownNow();
    }

    Account persistedSource = accountRepository.findById(sourceAccount.getId()).orElseThrow();
    Account persistedDestination =
        accountRepository.findById(destinationAccount.getId()).orElseThrow();
    IdempotencyKey persistedKey =
        idempotencyKeyRepository.findByKey(IDEMPOTENCY_KEY).orElseThrow();

    assertThat(duplicateFailure).isNotNull();
    assertThat(duplicateFailure.getErrorCode()).isEqualTo(ErrorCode.REQUEST_IN_PROGRESS);
    assertThat(actionInvocationCount).hasValue(1);
    assertThat(firstResponse).isNotNull();
    assertThat(persistedSource.getBalance()).isEqualByComparingTo("899.00");
    assertThat(persistedDestination.getBalance()).isEqualByComparingTo("200.00");
    assertThat(transactionRepository.count()).isEqualTo(2);
    assertThat(idempotencyKeyRepository.count()).isEqualTo(1);
    assertThat(persistedKey.getStatus()).isEqualTo(IdempotencyStatus.SUCCESS);
    assertThat(persistedKey.getResponseBody()).isNotBlank();
  }

  private Customer customer(String email, String phoneNumber, CustomerType customerType) {
    return Customer.builder()
        .email(email)
        .password("encoded-password")
        .firstName("Idempotency")
        .lastName("Customer")
        .phoneNumber(phoneNumber)
        .birthDate(LocalDate.of(1995, 1, 1))
        .status(CustomerStatus.ACTIVE)
        .customerType(customerType)
        .address(
            Address.builder()
                .street("1 Integration Street")
                .city("Ho Chi Minh City")
                .postalCode("700000")
                .country("Vietnam")
                .build())
        .build();
  }

  private Account account(String accountNumber, BigDecimal balance, Customer customer) {
    return Account.builder()
        .accountNumber(accountNumber)
        .balance(balance)
        .transactionLimit(new BigDecimal("10000.00"))
        .customer(customer)
        .status(AccountStatus.ACTIVE)
        .accountType(AccountType.SAVINGS)
        .build();
  }

  private void await(CountDownLatch latch) {
    try {
      if (!latch.await(10, TimeUnit.SECONDS)) {
        throw new IllegalStateException("Timed out waiting to release transfer action");
      }
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Interrupted while waiting to release transfer action", exception);
    }
  }
}
