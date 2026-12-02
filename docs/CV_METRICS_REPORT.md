# Bank Spring Boot: reproducible CV metrics

Measured on 2026-12-02 (Asia/Bangkok) from the current working tree. This tree already contained uncommitted changes to Flyway, configuration, tests and documentation before this audit. It has since gained transfer replay security changes; the historical figures below precede those changes. No result below is attributed to an older checkout or to production traffic.

## Audit and scope

- **REST and services:** 33 explicit HTTP method mappings in 9 controller classes under `src/main/java/com/example/bankspringboot/controller`. Controllers delegate to account, customer, authentication, reporting, scheduled-payment and transaction services. `TransactionFacade` coordinates transaction requests, `TransactionExecutor` performs money movement, and repositories persist JPA entities. The count excludes framework-provided endpoints.
- **Transactions and locking:** `TransactionExecutor` uses Spring `@Transactional` for deposit, withdrawal and transfer. Transfers lock two accounts with `PESSIMISTIC_WRITE` in ascending UUID order (`AccountRepository.findByIdWithPessimisticLock`), calculate a 1% fee rounded to cents, update both balances, and save outgoing/incoming transaction rows in one transaction.
- **Idempotency:** `IdempotencyService` claims a unique key via `IdempotencyKeyWriter` in a separate transaction; the action and success response are committed together by `IdempotentActionExecutor`. Same-key requests in progress return `REQUEST_IN_PROGRESS`; completed requests replay the stored response; a different payload hash is rejected. The database has a unique constraint on `idempotency_key.idempotency_key`.
- **Scheduled payments:** `ScheduledTransactionJob` polls every 30 seconds outside the test profile. `ScheduledExecutionClaimer` inserts a unique `(scheduled_tx_id, intended_run_at)` claim; `ScheduledTransactionExecutor` performs money movement and advances the schedule transactionally. A separate failure handler marks failed executions.
- **Caching:** `RedisCacheConfig` defines typed serializers for account, transaction-history and report caches. Production/development configuration uses Redis; tests use a simple in-memory cache. No Redis throughput or latency claim was measured.
- **Schema:** two Flyway migrations (`V1` schema, `V2` reference data), with 16 tables created in `V1`. The MySQL integration tests enable Flyway and Hibernate schema validation; the H2 test profile keeps Flyway disabled and uses Hibernate `create-drop`.
- **Tests present before this audit:** `BankSpringBootApplicationTests`, `FlywaySchemaIntegrationTest`, `IdempotencyConcurrencyIntegrationTest`, `ScheduledTransactionIntegrationTest`, `AccountRepositoryTest`, and `TransactionExecutorTest`. `TransactionExecutorTest` is a Mockito unit test; `BankSpringBootApplicationTests` and `AccountRepositoryTest` use H2, while the Flyway, idempotency, and scheduling classes use MySQL Testcontainers. A later `TransferReplaySecurityTest` attempt was replaced by two MySQL cases in `IdempotencyConcurrencyIntegrationTest`. Existing tests covered transfer lock order and fee arithmetic, same-key in-progress handling, scheduled execution/rollback, and a two-worker claim race. Opposing-direction concurrent transfers were the meaningful missing workload added here.

## Verification environment and totals

> Historical 24-test verification from the preceding audit. A later Stage 3 run is recorded below when available; do not combine counts from separate runs.

Command: `./mvnw verify -B` on Java 21.0.13.1, Spring Boot 3.3.4, Docker Desktop Engine 29.6.2 via WSL, Testcontainers MySQL 8.3. Docker and Ryuk connectivity were confirmed by the run. Surefire runs all tests; there is no separate Failsafe execution, so counts below classify test classes by behavior.

| Group | Passed | Failed | Errors | Skipped |
|---|---:|---:|---:|---:|
| Unit (`TransactionExecutorTest`) | 15 | 0 | 0 | 0 |
| H2 application and JPA tests (two classes) | 2 | 0 | 0 | 0 |
| Spring/MySQL integration (three classes) | 7 | 0 | 0 | 0 |
| **Total** | **24** | **0** | **0** | **0** |

Maven result: **BUILD SUCCESS**. The run emitted a Surefire warning that its fork JVM needed forced termination after `System.exit(0)`; Maven still completed verification successfully. The first attempted run failed in an existing integration test because its Testcontainers MySQL instance had stopped while Spring reused a cached context. `BaseIntegrationTest` now marks the context dirty after each class; the complete rerun passed. This was a test lifecycle repair, with no assertion or business-logic changes.

After strengthening the scheduled claim test, a focused `./mvnw -B -Dtest=ScheduledTransactionIntegrationTest test` run passed **3/3** tests with no failures, errors or skips. The full 24-test run preceded that final assertion; the focused rerun verifies the changed class. Later replay security tests are not part of those 24 tests.

## Verified scenarios

### Opposing concurrent transfers

- **Problem:** Opposite money flows can deadlock or leave balances and ledger rows inconsistent if accounts are locked in transfer direction.
- **Action and technology:** Ascending UUID lock order with JPA pessimistic write locks, Spring transactions and MySQL InnoDB.
- **Workload and result:** Eight worker threads issued 20 transfers of USD 10.00 (10 each direction) against Testcontainers MySQL. **20 succeeded, 0 failed, 0 observed deadlocks; 444 ms elapsed** for the measured batch in this run. Starting balances USD 1,000.00 / 100.00 became USD 999.00 / 99.00 after ten 10-cent fees per account. The test verified 20 outgoing and 20 incoming rows, 40 total. Source: `src/test/java/com/example/bankspringboot/IdempotencyConcurrencyIntegrationTest.java`, method `opposingTransfers_shouldPreserveBalancesAndLedgerUnderConcurrency`; implementation: `TransactionExecutor.executeTransfer`.
- **Limit:** One local run of a small workload; elapsed time includes local thread scheduling and database work. Zero observed deadlocks is not a proof that all workloads are deadlock-free. The ledger check validates row types/counts and balances for this fixed workload, not a general reconciliation engine.
- **CV wording:** “Implemented deterministic account lock ordering with Spring transactions and MySQL pessimistic locks; verified 20 opposing concurrent transfers with 20 successes, zero observed deadlocks, and fee-adjusted balances across 40 ledger records in a local integration test.”

### Same-key idempotency

- **Problem:** A duplicate transfer request can move money twice.
- **Action and technology:** A unique MySQL idempotency key, request hash, processing state and stored response coordinate the transaction.
- **Workload and result:** The existing integration test overlaps two requests using the same key and payload while the first action is held open. **One action executed, one request returned `REQUEST_IN_PROGRESS`, one transfer committed, two transfer-leg rows persisted, and the key ended in `SUCCESS`**. Source: `IdempotencyConcurrencyIntegrationTest.sameKeyWhileTransferIsProcessing_shouldExecuteTransferOnlyOnce` and `IdempotencyService`.
- **Limit:** This tests an in-progress duplicate at the service boundary, not an HTTP load test or a large multi-instance race. Success replay and different-payload rejection are visible in implementation but were not separately measured here.
- **CV wording:** “Added MySQL-backed idempotency handling for transfers; verified that two overlapping same-key requests executed one financial transfer while the duplicate received an in-progress response in an integration test.”

### Transaction rollback

- **Problem:** Failed scheduled money movement must not leave partial balances, ledger rows or schedule advancement.
- **Action and technology:** Spring transactional execution around transfer and schedule advancement, followed by a separate failed-execution status update.
- **Workload and result:** The existing MySQL test forces insufficient funds for one scheduled transfer. It verifies unchanged source and destination balances, unchanged next run time, **zero transaction rows**, and a `FAILED` execution after failure handling. Source: `ScheduledTransactionIntegrationTest.execute_whenInsufficientFunds_shouldRollbackMoneyAndScheduleThenMarkExecutionFailed`, `ScheduledTransactionExecutor`.
- **Limit:** This failure occurs before the account and ledger writes; it does not prove rollback after one ledger row has been flushed. Avoid claiming that particular fault-injection scenario.
- **CV wording:** “Used Spring transactions for scheduled transfers; verified in MySQL integration tests that an insufficient-funds failure left both balances and the ledger unchanged while recording the failed execution.”

### Scheduled duplicate prevention

- **Problem:** Multiple scheduler workers may select the same due payment.
- **Action and technology:** A unique MySQL constraint on `(scheduled_tx_id, intended_run_at)` and a separate transactional claim prevent duplicate claims.
- **Workload and result:** The existing two-worker claim race produced **one successful claim, one uniqueness failure, and one execution row**. This audit extended that test to execute the winning claim and verify exactly two financial rows and the expected fee-adjusted balances. A separate existing success test verifies advancement of a one-time schedule. Source: `ScheduledTransactionIntegrationTest.claim_whenTwoWorkersCompete_shouldAllowOnlyOne` and `execute_shouldCommitMoneyLedgerScheduleAndExecutionTogether`; migration `V1__initial_schema.sql`.
- **Limit:** The claim race does not concurrently call `ScheduledTransactionExecutor.execute` twice with the same execution ID. Therefore duplicate financial movement from direct concurrent execution attempts is **not verified** by the current tests. Claim only duplicate-claim prevention, not a general exactly-once execution guarantee.
- **CV wording:** “Added a MySQL unique claim per scheduled payment occurrence; verified that two competing claim workers produced one execution record and one financial transfer in an integration test.”

## Attribution

Git history records initial banking endpoints in December 2025, scheduled transfers in December 2025, later idempotency/scheduling fixes in November 2026, and an idempotency concurrency test in November 2026. This audit's opposing-transfer test and test-context fix are uncommitted. Git dates and commit messages do **not** establish internship dates, employer ownership, or which changes were personal follow-up work. Confirm that timeline independently before labeling any CV bullet as internship work. The Flyway migrations and related files were already uncommitted when this audit began, so they cannot be dated from committed history.

## Reproduce

Run `./mvnw verify -B` with Docker Desktop reachable from WSL. Read `target/surefire-reports/TEST-*.xml` for per-class counts and the `OPPOSING_TRANSFER_METRIC` line in Maven output for the measured batch. Docker startup and filesystem speed may change elapsed time; run the workload repeatedly before using timing as a performance claim.

## Stage 3 verification update (2026-12-02)

A later `./mvnw verify -B` run on the uncommitted working tree completed with **BUILD SUCCESS**, **26 tests, 0 failures, 0 errors, 0 skips**. Java 21.0.13.1, Docker Engine 29.6.2 and Testcontainers MySQL 8.3 were used. The 26 comprise 15 Mockito unit tests, 2 H2 tests, and 9 MySQL tests. The MySQL classes ran without skips; this was confirmed from the current Maven log and six current Surefire XML reports. JaCoCo reported 30.7% line, 17.5% branch, and 34.3% method coverage. A targeted `IdempotencyConcurrencyIntegrationTest` run also passed all 4 tests against MySQL. Two of its tests were added after the historical 24-test run to check authorization before transfer replay and same-key replay without a second debit.

The full run's opposing-transfer workload again completed 20 transfers with no observed deadlocks and verified balances and 40 transaction rows. Elapsed time is not a throughput claim. Surefire emitted a fork-shutdown warning after the tests, but Maven exited successfully.

Repository audit: 219 tracked files, no missing tracked paths or tracked build artifacts. A pattern scan across 33 commits found no high-confidence third-party API key or private-key pattern. Historical development JWT and admin defaults remain in Git history; they must not be used for deployed instances. This is a pattern-based check, not a comprehensive proof that history has no secrets. The Flyway migrations, migration notes, CV metrics report, local Compose override, and Flyway schema test are untracked in this working tree and must be included when sharing a revision.
