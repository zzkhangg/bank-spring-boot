# Bank Spring Boot: reproducible CV metrics

Updated on 2026-12-03 (Asia/Bangkok) using the saved results of the 2026-12-02 Stage 3 verification. The tested backend changes and README are now committed in `967eb7e` (following `a5ae7e8`). No tests were rerun for this documentation update. Results describe local verification, not CI or production traffic.

## Audit and scope

- **REST and services:** 33 explicit HTTP method mappings in 9 controller classes under `src/main/java/com/example/bankspringboot/controller`. Controllers delegate to account, customer, authentication, reporting, scheduled-payment and transaction services. `TransactionFacade` coordinates transaction requests, `TransactionExecutor` performs money movement, and repositories persist JPA entities. The count excludes framework-provided endpoints.
- **Transactions and locking:** `TransactionExecutor` uses Spring `@Transactional` for deposit, withdrawal and transfer. Transfers lock two accounts with `PESSIMISTIC_WRITE` in ascending UUID order (`AccountRepository.findByIdWithPessimisticLock`), calculate a 1% fee rounded to cents, update both balances, and save outgoing/incoming transaction rows in one transaction. Account closure and status updates now acquire the same account row lock to avoid overwriting a concurrent balance update.
- **Idempotency:** `IdempotencyService` claims a unique key via `IdempotencyKeyWriter` in a separate transaction; the action and success response are committed together by `IdempotentActionExecutor`. Same-key requests in progress return `REQUEST_IN_PROGRESS`; completed requests replay the stored response; a different payload hash is rejected. The database has a unique constraint on `idempotency_key.idempotency_key`.
- **Scheduled payments:** `ScheduledTransactionJob` polls every 30 seconds outside the test profile. `ScheduledExecutionClaimer` inserts a unique `(scheduled_tx_id, intended_run_at)` claim; `ScheduledTransactionExecutor` performs money movement and advances the schedule transactionally. A separate failure handler marks both the execution and schedule `FAILED`, stopping further polling of that schedule. Automatic retry/resume is not implemented.
- **Caching:** `RedisCacheConfig` defines typed serializers for account, transaction-history and report caches. Production/development configuration uses Redis; tests use a simple in-memory cache. Committed transactions evict the affected customer account-summary cache. The eviction regression uses an in-memory cache manager; Redis serialization, concurrent invalidation and throughput/latency remain unverified.
- **Schema:** two Flyway migrations (`V1` schema, `V2` reference data), with 16 tables created in `V1`. The MySQL integration tests enable Flyway and Hibernate schema validation; the H2 test profile keeps Flyway disabled and uses Hibernate `create-drop`.
- **Current tests:** seven test classes: `TransactionExecutorTest` (15 unit tests), `MutationRegressionTest` (4 unit tests), `BankSpringBootApplicationTests` and `AccountRepositoryTest` (one H2 test each), `FlywaySchemaIntegrationTest` (2 MySQL tests), `IdempotencyConcurrencyIntegrationTest` (5 MySQL tests), and `ScheduledTransactionIntegrationTest` (3 MySQL tests).

## Verification environment and totals

Latest full command: `bash mvnw -B clean verify`, run on 2026-12-02 with Java 21.0.13.1, Spring Boot 3.3.4, Docker Engine 29.6.2 via WSL, and Testcontainers MySQL 8.3. Surefire runs all tests; there is no separate Failsafe suite. Counts were rechecked against seven saved Surefire XML reports on 2026-12-03.

| Group | Passed | Failed | Errors | Skipped |
|---|---:|---:|---:|---:|
| Unit (two classes) | 19 | 0 | 0 | 0 |
| H2 application and JPA tests (two classes) | 2 | 0 | 0 | 0 |
| Spring/MySQL integration (three classes) | 10 | 0 | 0 | 0 |
| **Total** | **31** | **0** | **0** | **0** |

Maven result: **BUILD SUCCESS**. A preceding focused run of the three MySQL classes also passed **10/10** tests without skips.

| JaCoCo metric | Covered / total | Coverage |
|---|---:|---:|
| Lines | 531 / 1,540 | 34.5% |
| Branches | 60 / 309 | 19.4% |
| Methods | 132 / 350 | 37.7% |

Coverage comes from the clean full run, not accumulated results from previous runs. Surefire still reported that its fork JVM did not exit within 30 seconds after `System.exit(0)` and forcibly terminated it. Test reports passed and Maven exited successfully; the shutdown issue remains unresolved.

Earlier 24-test and 26-test runs are historical, superseded by this 31-test run. Their counts and coverage must not be combined with the latest results.

## Verified scenarios

### Opposing concurrent transfers

- **Problem:** Opposite money flows can deadlock or leave balances and ledger rows inconsistent if accounts are locked in transfer direction.
- **Action and technology:** Ascending UUID lock order with JPA pessimistic write locks, Spring transactions and MySQL InnoDB.
- **Workload and result:** Eight worker threads issued 20 transfers of USD 10.00 (10 each direction) against Testcontainers MySQL. **20 succeeded, 0 failed, 0 observed deadlocks; 396 ms elapsed** for the measured batch in this run. Starting balances USD 1,000.00 / 100.00 became USD 999.00 / 99.00 after ten 10-cent fees per account. The test verified 20 outgoing and 20 incoming rows, 40 total. Source: `src/test/java/com/example/bankspringboot/IdempotencyConcurrencyIntegrationTest.java`, method `opposingTransfers_shouldPreserveBalancesAndLedgerUnderConcurrency`; implementation: `TransactionExecutor.executeTransfer`.
- **Limit:** One local run of a small workload; elapsed time includes local thread scheduling and database work. Zero observed deadlocks is not a proof that all workloads are deadlock-free. The ledger check validates row types/counts and balances for this fixed workload, not a general reconciliation engine.
- **CV wording:** “Implemented deterministic account lock ordering with Spring transactions and MySQL pessimistic locks; verified 20 opposing concurrent transfers with 20 successes, zero observed deadlocks, and fee-adjusted balances across 40 ledger records in a local integration test.”

### Same-key idempotency

- **Problem:** A duplicate transfer request can move money twice.
- **Action and technology:** A unique MySQL idempotency key, request hash, processing state and stored response coordinate the transaction.
- **Workload and result:** The existing integration test overlaps two requests using the same key and payload while the first action is held open. **One action executed, one request returned `REQUEST_IN_PROGRESS`, one transfer committed, two transfer-leg rows persisted, and the key ended in `SUCCESS`**. Source: `IdempotencyConcurrencyIntegrationTest.sameKeyWhileTransferIsProcessing_shouldExecuteTransferOnlyOnce` and `IdempotencyService`.
- **Limit:** This tests an in-progress duplicate at the service boundary, not an HTTP load test or a large multi-instance race. Separate MySQL regressions verify authorized response replay without a second debit, rejection of key reuse from a different source account, and denial of unauthorized replay before lookup. Arbitrary changed-payload and large multi-instance races are not comprehensively tested.
- **CV wording:** “Added MySQL-backed idempotency handling for transfers; verified that two overlapping same-key requests executed one financial transfer while the duplicate received an in-progress response in an integration test.”

### Transaction rollback

- **Problem:** Failed scheduled money movement must not leave partial balances, ledger rows or schedule advancement.
- **Action and technology:** Spring transactional execution around transfer and schedule advancement, followed by a separate failed-execution status update.
- **Workload and result:** The existing MySQL test forces insufficient funds for one scheduled transfer. It verifies unchanged source and destination balances, unchanged next run time, **zero transaction rows**, and both a `FAILED` execution and `FAILED` schedule after failure handling. This stops future polling; no automatic retry/resume is provided. Source: `ScheduledTransactionIntegrationTest.execute_whenInsufficientFunds_shouldRollbackMoneyAndScheduleThenMarkExecutionFailed`, `ScheduledTransactionExecutor`.
- **Limit:** This failure occurs before the account and ledger writes; it does not prove rollback after one ledger row has been flushed. Avoid claiming that particular fault-injection scenario.
- **CV wording:** “Used Spring transactions for scheduled transfers; verified in MySQL integration tests that an insufficient-funds failure left both balances and the ledger unchanged while recording the failed execution.”

### Scheduled duplicate prevention

- **Problem:** Multiple scheduler workers may select the same due payment.
- **Action and technology:** A unique MySQL constraint on `(scheduled_tx_id, intended_run_at)` and a separate transactional claim prevent duplicate claims.
- **Workload and result:** The existing two-worker claim race produced **one successful claim, one uniqueness failure, and one execution row**. This audit extended that test to execute the winning claim and verify exactly two financial rows and the expected fee-adjusted balances. A separate existing success test verifies advancement of a one-time schedule. Source: `ScheduledTransactionIntegrationTest.claim_whenTwoWorkersCompete_shouldAllowOnlyOne` and `execute_shouldCommitMoneyLedgerScheduleAndExecutionTogether`; migration `V1__initial_schema.sql`.
- **Limit:** The claim race does not concurrently call `ScheduledTransactionExecutor.execute` twice with the same execution ID. Therefore duplicate financial movement from direct concurrent execution attempts is **not verified** by the current tests. Claim only duplicate-claim prevention, not a general exactly-once execution guarantee.
- **CV wording:** “Added a MySQL unique claim per scheduled payment occurrence; verified that two competing claim workers produced one execution record and one financial transfer in an integration test.”

### Account mutation, authentication and cache regressions

- A MySQL regression holds the account row lock during a balance mutation while an admin changes status, then checks the committed balance and `FROZEN` status. A unit test checks locked account closure. The concurrency test uses a short timed release; it is not an exhaustive concurrency proof.
- Unit tests verify Spring authentication exceptions map to HTTP 401, owner-specific account-summary eviction with history-version advancement, and failed executions stopping their schedules.
- These four unit cases are in `MutationRegressionTest`; the MySQL account-status case is in `IdempotencyConcurrencyIntegrationTest`.

## Docker startup verification

On 2026-12-02, a fresh isolated Compose `dev` stack built and started with MySQL 8.4 and Redis 7.4. Both datastores became healthy; database history confirmed successful Flyway V1/V2. Swagger UI and OpenAPI returned HTTP 200. Valid admin login returned HTTP 200 with an access token; an incorrect password returned HTTP 401. The admin password must meet the login DTO's 8–30 character limit.

Verification used temporary credentials, separate container names and volumes, and host port 18080. Containers, volumes, network and the temporary credential file were removed afterward. This verifies local startup and authentication, not the full banking workflow or production deployment. MySQL Testcontainers remains on 8.3, whereas Compose uses 8.4.

## Attribution and revision availability

Flyway migrations, migration notes, the local Compose override, the schema test and the earlier replay-security work are committed in `a5ae7e8`. Account mutation locking, authentication exception handling, account-cache eviction, failed-schedule behavior, regression tests and the updated README are committed in `967eb7e`. Earlier descriptions of these files as untracked/uncommitted are obsolete. This report update itself is a separate documentation change; commit existence does not establish remote availability.

Git dates and commit messages do not establish internship dates, employer ownership or personal authorship. Confirm those independently before labeling CV bullets as internship work. Historical development credential defaults remain in Git history and must not be reused. No new comprehensive secret scan was performed for this update.

## Reproduce and remaining limits

Run `bash mvnw -B clean verify` with Docker reachable. Inspect `target/surefire-reports/TEST-*.xml` for counts/skips and `target/site/jacoco/index.html` for coverage. Read `OPPOSING_TRANSFER_METRIC` in Maven output for the measured batch. The latest run recorded 396 ms, a local observation rather than a throughput benchmark or performance guarantee.

Remaining verification gaps include Redis serialization/concurrent cache invalidation, recurring calendar edge cases, recovery of `PROCESSING` claims after a crash, direct concurrent execution of one scheduled claim, and rollback after financial writes have been flushed. Failed schedules currently stop without automatic retry/resume. The Surefire shutdown issue is unresolved.
