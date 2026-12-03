# Bank API

A banking backend built with Spring Boot 3 and Java 21: customers, accounts, money movement, scheduled transfers and reporting.

The interesting part of this project is not the CRUD — it is what happens when two people move money at the same time. Transfers take account row locks in UUID order, transfer requests use database-backed idempotency, and fees are rounded to two decimal places.

[![Java](https://img.shields.io/badge/Java-21-orange)](https://openjdk.org/projects/jdk/21/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.3.4-brightgreen)](https://spring.io/projects/spring-boot)
[![License](https://img.shields.io/badge/License-MIT-blue)](LICENSE)

---

## 1. Project Overview

**What it does.** A REST API for a retail bank. Customers register, deposit, withdraw and transfer money, browse their transaction history, and schedule recurring transfers. Administrators provision accounts, manage customers and pull aggregated financial reports as PDF or Excel.

**Why I built it.** I wanted a project where correctness actually matters. In most CRUD portfolio apps a race condition is invisible; in a banking ledger it is money that disappears. That constraint forced me to learn things I would otherwise have skipped — transaction isolation, pessimistic locking, deadlock ordering, idempotency, and how easily `double` corrupts a balance.

**Main technologies.** Spring Boot 3.3, Spring Security with JWT, Spring Data JPA and Flyway over MySQL, Redis for caching, Docker Compose for local infrastructure, and JUnit 5 + Testcontainers for tests.

---

## 2. Features

### 🔐 Authentication & Authorization
- Stateless JWT authentication, with separate login endpoints for customers and administrators.
- Refresh-token rotation invalidates the old refresh token; logout invalidates the supplied refresh token. Existing access tokens remain valid until expiry.
- Two-level access control: coarse roles (`CUSTOMER`, `ADMIN`) and fine-grained permissions attached to roles.
- Ownership checks — a customer can only reach their own accounts, enforced in the security layer rather than scattered through services.

### 👤 Customer Management
- Self-service registration, profile read/update, and password change.
- Admin endpoints for listing, fetching, updating and deleting customers, and for changing a customer's type.
- Customer types (`INDIVIDUAL`, `BUSINESS`) carry different per-transaction limits seeded by Flyway reference-data migration.

### 🏦 Account Management
- Open, fetch, list and close accounts; generated account numbers.
- Account lifecycle status (`ACTIVE`, `FROZEN`, `CLOSED`) with status-history records.
- `GET /api/accounts/myAccounts` returns the caller's own accounts.

### 💸 Transactions
- Deposit, withdraw and transfer; a configurable percentage fee applies to withdrawals and transfers.
- Transfers lock both accounts in UUID order to avoid the opposite-direction lock-order cycle; a small MySQL concurrency test exercises this case.
- Transfer requests require an idempotency key. Authorized retries replay the saved response; reusing a key for a different customer, source account, or payload is rejected.
- Filterable, paginated transaction history (amount range, type, date range, sort).
- Scheduled transfers executed by a background job, each run recorded.
- Velocity-based fraud detection that raises an alert when an account reaches 5 transactions in 10 seconds.

### 📊 Reports
- Weekly, quarterly and yearly aggregates (min / max / average amount).
- Financial reports exported as **PDF** (OpenPDF) and **Excel** (Apache POI), with charts via JFreeChart.
- Statistics endpoints for account transactions by balance and customers by city.

### 🛡️ Security
BCrypt password hashing, method-level authorization, refresh-token invalidation on logout, and a global exception handler that returns consistent error codes without leaking stack traces. See [Security](#8-security).

### ✅ Validation
Bean Validation on incoming DTOs plus custom validators, with field-level errors returned in a predictable envelope.

### ⚡ Caching
Redis-backed caching for account lists, transaction history and report aggregates. History uses a **version-key** strategy rather than eviction — see [Architecture](#3-architecture).

### 🧪 Testing
Unit tests with Mockito, JPA slice tests, and a Testcontainers MySQL harness for integration testing. Coverage is measured with JaCoCo and is currently low — the honest numbers are in [Testing](#9-testing).

---

## 3. Architecture

A conventional layered design with collaborating services and security beans, and controllers return DTOs rather than JPA entities.

```mermaid
flowchart TD
    Client([Client])

    subgraph Web["Web layer"]
        Controller["Controllers<br/>HTTP, DTOs in/out"]
        Advice["GlobalExceptionHandler<br/>error envelope"]
    end

    subgraph Domain["Service layer"]
        Service["Services<br/>business rules, @Transactional"]
        Security["Security beans<br/>ownership checks"]
        Events["Domain events<br/>published in transaction"]
    end

    subgraph Data["Persistence layer"]
        Repo["Spring Data repositories"]
        Entity["JPA entities"]
    end

    MySQL[("MySQL")]
    Redis[("Redis")]
    Scheduler["@Scheduled job"]

    Client -->|JSON + Bearer token| Controller
    Controller -->|DTO| Service
    Controller -.->|throws| Advice
    Service --> Security
    Service --> Repo
    Service <-->|@Cacheable| Redis
    Repo --> Entity
    Entity --> MySQL
    Service --> Events
    Events -->|alerts, cache invalidation| Service
    Scheduler --> Service
```

### Layers

**Controller → Service → Repository.** Controllers do HTTP only: bind the request, validate it, delegate, return a DTO. All business rules live in services. Repositories are Spring Data interfaces, with JPA Specifications for the dynamic transaction-history filters and native queries for report aggregates.

`TransactionFacade` sits in front of the transaction services as a single entry point that applies authorization and caching, so controllers do not have to know which of several collaborators handles a given operation.

### DTOs

Controllers return DTOs rather than serializing JPA entities. Requests and responses use separate DTO types. This matters for more than tidiness: returning a JPA entity from a controller invites lazy-loading exceptions outside the transaction, and quietly exposes every field you later add to the table.

### Entity relationships

```mermaid
erDiagram
    CUSTOMER_TYPE ||--o{ CUSTOMER : "sets limits for"
    CUSTOMER  ||--o{ ACCOUNT : owns
    ACCOUNT   ||--o{ TRANSACTION : records
    ACCOUNT   ||--o{ ACCOUNT_STATUS_HISTORY : "audited by"
    ACCOUNT   ||--o{ SCHEDULED_TRANSACTION : schedules
    SCHEDULED_TRANSACTION ||--o{ SCHEDULED_TRANSACTION_EXECUTION : "run produces"
    TRANSACTION ||--o{ ALERT : "may raise"
    USER      }o--o{ ROLE : has
    ROLE      }o--o{ PERMISSION : grants
```

A transfer writes two transaction rows: `TRANSFER_OUT` for the source and `TRANSFER_IN` for the destination. These support per-account history; this is not a full double-entry accounting ledger.

Idempotency and scheduled-transaction entities inherit `createdAt` and `updatedAt` from an `Auditable` base class. Other entities declare their own auditing fields. The diagram is conceptual: alerts store a transaction UUID without a database foreign key.

### MapStruct

Entity ⇄ DTO mapping is generated at compile time by MapStruct rather than written by hand or done reflectively. The generated mapper code avoids runtime reflection; unmapped fields are not configured to fail the build.

### Spring Security

Configured as an OAuth2 **resource server** with a custom `JwtDecoder`, rather than a hand-rolled `OncePerRequestFilter`. Spring's filter chain then handles token parsing, error responses and the security context, and authorities are mapped straight from a claim. `@EnableMethodSecurity` turns on `@PreAuthorize` at the service layer.

### Exception handling

A single `@RestControllerAdvice` maps domain exceptions to HTTP status codes via an `ErrorCode` enum, so handled application errors use a consistent response shape and clients can branch on a stable code rather than parsing prose.

### Validation

Bean Validation runs at the controller boundary; rules that need database or contextual state (transaction limits, account status) are enforced in services, because a validator annotation cannot see the account it is validating against.

### Transaction management

Services are `@Transactional`, with `open-in-view` disabled so no lazy loading can leak into view rendering. Money movement and account closure/status changes use `PESSIMISTIC_WRITE` row locks. The idempotency claim uses `REQUIRES_NEW`; success state and the transfer commit together, while a failed attempt is marked separately.

### Caching

Redis, via `@Cacheable`. Two decisions worth explaining:

- **Version keys instead of eviction.** Transaction history is cached under a key containing a per-account version counter. Writing a transaction bumps the counter, changing the key used for subsequent reads. The current read-then-write counter update is not atomic under concurrent requests, including within one instance.
- **Account balances and reports.** Committed money movement evicts the affected customer's account-list cache. Report aggregates may remain stale until their ten-minute TTL expires. Redis failures and concurrent cache-fill races are not covered by the current tests.
- **Typed serializers per cache.** Each cache declares the exact type it stores. A single generic serializer has to embed Java class names in the stored JSON and still cannot round-trip the element type of a `List<T>`. Declaring the type keeps stored values plain, inspectable JSON.

### Scheduling

A `@Scheduled` job polls every 30 seconds for due scheduled transfers and executes them, recording each run. It is disabled under the `test` profile so it cannot interfere with tests.

> **Limit:** a unique database claim prevents two scheduler workers from claiming the same occurrence. A failed execution marks both the occurrence and its schedule `FAILED`, stopping subsequent runs; automatic retry/resume is not implemented. Recovery of a claim left in `PROCESSING` after a crash and direct concurrent execution of one claim have not been verified. Recurring calendar edge cases remain unverified.

---

## 4. Tech Stack

| Technology | Version | Why it's here |
|---|---|---|
| **Java** | 21 | Records for selected DTOs and virtual threads (enabled) to handle blocking JDBC calls without a large thread pool. |
| **Spring Boot** | 3.3.4 | Removes the configuration boilerplate and gives one consistent way to wire, configure and test the app. |
| **Spring Security** | 6.x | Authentication and authorization. Used as a resource server so token handling is framework code, not mine. |
| **Spring Data JPA** | 3.x | Derived queries and Specifications remove most DAO boilerplate; I drop to native SQL where aggregation is clearer. |
| **Hibernate** | 6.x | JPA provider. Also gives explicit lock modes, which the transfer logic depends on. |
| **Flyway** | Spring Boot managed | Versioned schema and reference-data migrations run before Hibernate validation. |
| **MySQL** | 8.4 | Transactional relational store. Money needs ACID and foreign keys; row-level locking is what makes safe transfers possible. |
| **Redis** | 7.4 | Cache for selected reads; shared storage does not by itself guarantee correct concurrent invalidation across instances. |
| **Docker / Compose** | — | One command brings up MySQL, Redis and the app, for a local MySQL, Redis and API stack. |
| **Testcontainers** | 1.21 | Runs integration tests against a real MySQL container. An in-memory database would not reproduce MySQL's locking behaviour, which is the thing most worth testing here. |
| **JWT (Nimbus JOSE)** | — | Stateless auth; no server-side session store. Signed with HS512. |
| **Maven** | 3.9 (wrapper) | Build and dependency management. The wrapper means no local Maven install is required; use `bash mvnw` on Unix. |
| **MapStruct** | 1.5.5 | Compile-time entity ⇄ DTO mapping; strict unmapped-field failure is not configured. |
| **JUnit 5** | 5.x | Test framework. |
| **Mockito** | 5.x | Isolating a service from its collaborators in unit tests, with strict stubs to catch dead setup. |
| **JaCoCo** | 0.8.13 | Coverage measurement, so the gaps are visible rather than assumed. |
| **springdoc / OpenAPI** | 2.6.0 | Generates the API description and Swagger UI from the actual controllers, to describe mapped endpoints and schemas; behavior and examples still need review. |
| **Apache POI / OpenPDF / JFreeChart** | — | Excel, PDF and chart generation for financial reports. |
| **Lombok** | 1.18.38 | Cuts constructor/accessor boilerplate. |
| **Spotless** | 2.43 | Formatting plugin available through an explicit Maven goal; it is not bound to `verify`. |

---

## 5. Project Structure

```
src/main/java/com/example/bankspringboot/
├── config/          Spring configuration: security, JWT decoding, Redis caching,
│                    OpenAPI, Jackson, startup seeding, typed @ConfigurationProperties
├── controller/      REST endpoints. HTTP concerns only
├── service/         Business rules and transaction boundaries
│   └── specifications/  JPA Specifications for dynamic queries
├── repository/      Spring Data repositories
├── domain/          JPA entities and enums, grouped by aggregate
│   ├── account/  customer/  transaction/  scheduledtransaction/
│   ├── alert/  idempotency/  admin/  common/
├── dto/             Request/response types, grouped by feature
├── mapper/          MapStruct mapper interfaces
├── security/        Ownership checks used from @PreAuthorize
├── events/          Domain events
├── listeners/       AFTER_COMMIT handlers: fraud alerts, cache invalidation
├── scheduler/       Scheduled transfer job
├── exporters/       PDF and Excel report writers
├── exceptions/      AppException, ErrorCode, GlobalExceptionHandler
├── validation/      Custom Bean Validation constraints
├── cache/           Cache version-key holder
└── common/          Shared enums and constants
```

**Why events.** Transaction code publishes domain events; fraud detection and cache invalidation handle them `AFTER_COMMIT`. A fraud alert should not be raised for a transfer that then rolls back, and a cache should never be invalidated for a write that never landed. Running the handlers after commit avoids work for rolled-back transfers, while keeping that logic out of the transfer path.

---

## 6. Running the Project

### Prerequisites

| | Required for |
|---|---|
| **JDK 21** | Building and running on the host; Docker builds include their own JDK |
| **Docker + Docker Compose** | MySQL, Redis, and the integration tests |
| **Maven** | Not needed — use the bundled `bash mvnw` wrapper |

### 1. Clone

```bash
git clone https://github.com/zzkhangg/bank-spring-boot.git
cd bank-spring-boot
```

### 2. Configure environment variables

```bash
cp .env.example .env
```

Edit `.env`: set distinct local MySQL and admin passwords (the admin login API accepts 8–30 characters), and replace `JWT_SECRET` with a generated key. The example uses a dedicated `bank_app` database user.

```bash
# HS512 requires a Base64-encoded key of at least 512 bits.
# A short passphrase can fail during token signing — generate a proper one:
openssl rand -base64 64
```

If you change `MYSQL_DATABASE`, update the database name in `DB_URL` too.

`.env` is git-ignored. `.env.example` documents every variable the app reads.

### 3. Run everything with Docker

```bash
docker compose up --build
```

This starts MySQL, Redis and the API from an empty database using Flyway. The app waits for both datastores to report healthy before booting. The default `prod` profile does not create a demo administrator. Account creation requires an administrator: for a local end-to-end demo, set `SPRING_PROFILES_ACTIVE=dev` in `.env` before starting Compose, then log in at `/api/auth/admin/login` with the configured admin credentials. The API is on `http://localhost:8080`.

**Docker smoke test (2026-12-02, Asia/Bangkok):** a fresh, isolated `dev` Compose stack built successfully with MySQL 8.4 and Redis 7.4. Both datastores became healthy, Flyway applied V1/V2, Swagger UI and OpenAPI returned 200, valid admin login returned 200 with an access token, and an invalid password returned 401. Verification used temporary credentials, separate volumes/container names and host port 18080. This is a local startup/authentication check, not a production deployment or a full banking workflow test.

### 4. Or run locally against Dockerised infrastructure

Start just the datastores, then run the app from your machine with the `dev` profile:

```bash
docker compose -f docker-compose.yaml -f docker-compose.local.yaml up -d mysql redis
set -a; . ./.env; set +a
export DB_URL="jdbc:mysql://localhost:${MYSQL_PORT:-3306}/${MYSQL_DATABASE}" REDIS_HOST=localhost SPRING_PROFILES_ACTIVE=dev
bash mvnw spring-boot:run
```

Flyway creates the MySQL schema and reference data before Hibernate validates it. The `dev` profile creates an admin user on first boot using `APP_ADMIN_USERNAME` and `APP_ADMIN_PASSWORD` from `.env`.

Changing MySQL initialization credentials in `.env` does not change users in an existing volume; use a fresh disposable volume or update that database user explicitly. Existing transfer idempotency records use the previous request fingerprint and will return a conflict if reused after this change.

The local override binds datastore ports to `127.0.0.1`. For a containerized demo with an admin account, set `SPRING_PROFILES_ACTIVE=dev` in `.env` before `docker compose up --build`. On Windows use `mvnw.cmd`. The example passwords must be changed before sharing a deployment. Existing databases require the one-time adoption process in [Flyway migration notes](docs/FLYWAY_MIGRATION.md).

### 5. Run the tests

```bash
bash mvnw verify                # all Surefire tests, including MySQL when Docker is available
bash mvnw test -Dtest=TransactionExecutorTest   # a single class
```

Container-based tests skip automatically when Docker is unavailable, so the suite stays green on machines without it.

Coverage report after Maven tests: `target/site/jacoco/index.html`.

---

## 7. API Documentation

With the app running, the interactive documentation is generated from the controllers themselves:

- **Swagger UI** — <http://localhost:8080/swagger-ui.html>
- **OpenAPI JSON** — <http://localhost:8080/v3/api-docs>

Both are public so the API can be explored without a token; the endpoints they describe still require one.

**To call a protected endpoint from the UI:** call `POST /api/auth/customer/login`, copy the `accessToken` from the response, click **Authorize**, and paste it. Every subsequent request from the UI carries the bearer token.

### Main endpoint groups

| Prefix | Purpose |
|---|---|
| `/api/auth` | Customer/admin login, refresh, logout |
| `/api/customers` | Registration and self-service profile |
| `/admin/customers` | Administrative customer management |
| `/api/accounts` | Account lifecycle and status history |
| `/api/accounts/{id}` | Deposit, withdraw, transfer, history, scheduled transfers |
| `/api/reports/financial` | PDF / Excel financial reports |
| `/api/transaction-report` | Weekly, quarterly, yearly aggregates |
| `/api/statistics` | Ad-hoc statistics |

---

## 8. Security

**JWT authentication.** Tokens are signed with HS512 and validated by a custom `JwtDecoder` registered with Spring's OAuth2 resource server. Authentication is stateless — there is no session store to replicate. Logout persists the supplied refresh token's ID until expiry, which is the trade-off stateless tokens force: you either accept that a token is valid until it expires, or you keep a small denylist. Refresh rotates and invalidates the previous refresh token. Existing access tokens remain usable until expiry.

**Role-based access control.** Two layers. Roles (`CUSTOMER`, `ADMIN`) answer "what kind of user is this", and permissions attached to roles answer "what may they do". Both are seeded by Flyway V2 and mapped into the security context from token claims.

**Method security.** `@PreAuthorize` guards service methods rather than URL patterns alone. URL rules are easy to bypass by adding a new controller path; a rule on the method travels with the code that actually does the work. Ownership checks live in dedicated beans (`@accountSecurity.isOwner(...)`) so the expressions stay readable and testable.

**Password hashing.** BCrypt, via Spring Security's `PasswordEncoder`. Adaptive and salted per password.

**Idempotency.** The transfer endpoint requires an idempotency key. Ownership is checked before replay. A hash covers the customer, source account and request body; a changed request conflicts. Claim creation uses `REQUIRES_NEW`, while success state commits with the transfer.

**Pessimistic locking.** Transfers take `PESSIMISTIC_WRITE` locks on both accounts. Crucially, the locks are acquired in **ascending account-ID order**, never in "source then destination" order. Two simultaneous opposite-direction transfers between the same accounts would otherwise each hold the lock the other needs — a textbook deadlock. Ordering avoids this particular cycle. Unit tests check both lock orders, and a small MySQL integration test checks opposing transfers.

**Validation.** Bean Validation at the boundary, business-rule checks in services.

**Global exception handling.** One `@RestControllerAdvice` produces a consistent error envelope with a stable `ErrorCode`, and does not return stack traces to clients.

### Known security gaps

Being straightforward about what is *not* done:

- **No rate limiting.** Login is brute-forceable.
- **Secrets in `.env` files.** Fine for local development, not for production — that belongs in a secrets manager.
- **Access tokens remain usable after logout** until their configured expiry (1,000 minutes by default).
- **The invalidated-token table is never pruned**, so it grows without bound.

---

## 9. Testing

Run `bash mvnw verify` with Docker available. Maven Surefire executes the unit, H2, and MySQL Testcontainers tests during the `test` phase; there is no separate Failsafe suite. Without Docker, container tests may skip, so check the Surefire XML rather than relying only on `BUILD SUCCESS`.

The Mockito suite checks fee arithmetic and lock order. H2 covers application startup and a JPA repository slice. MySQL Testcontainers covers Flyway startup, concurrent opposing transfers, overlapping idempotency claims, scheduled execution, and rollback. A MySQL integration test with Spring method security checks that unauthorized transfer replay is denied before idempotency lookup.

**Fresh verification on 2026-12-02 (Asia/Bangkok):** `bash mvnw -B clean verify` on Java 21.0.13.1 with Docker Engine 29.6.2 and Testcontainers MySQL 8.3 completed with `BUILD SUCCESS`: 31 tests, with 0 failures, 0 errors and 0 skips: 19 Mockito/unit tests, 2 H2 tests and 10 MySQL integration tests. JaCoCo from the clean run reported 34.5% line, 19.4% branch and 37.7% method coverage. A preceding focused run of `FlywaySchemaIntegrationTest`, `IdempotencyConcurrencyIntegrationTest` and `ScheduledTransactionIntegrationTest` also passed all 10 tests without skips. These are local working-tree results including the Stage 1/2 fixes, not CI or production results. The earlier 26-test figures in the metrics report are historical and do not describe this run.

Regression coverage includes a MySQL account-status change contending with a balance mutation, locked account closure, authentication exception mapping to 401, owner-specific account-cache eviction and failed schedules becoming `FAILED`. The cache regression uses an in-memory cache manager; Redis cache serialization/invalidation under concurrency is not yet verified. The Docker smoke test above separately exercised actual HTTP login.
The MySQL test sent 20 opposing transfers and observed 20 successes, 0 failures, and 0 deadlocks with the expected balances and 40 transfer records. This small local run does not prove deadlock freedom or provide a performance benchmark. The MySQL security regression tests verified that unauthorized replay was denied and an authorized retry did not debit twice.

Surefire reported that its fork JVM did not exit within 30 seconds after `System.exit(0)` and forcibly terminated it. All test reports passed; this shutdown issue remains unresolved.

Coverage is generated at `target/site/jacoco/index.html`. Controller, reporting, and admin behavior still have limited automated coverage.

---

## 10. Future Improvements

Roughly in the order I would tackle them.

- **Existing database adoption.** Compare and baseline existing Hibernate-managed MySQL schemas before enabling Flyway in those environments.
- **Raise test coverage**, starting with authorization tests over the controller layer — the place where an ownership-check mistake becomes a data breach.
- **Rate limiting** on authentication endpoints.
- **Scheduler recovery** for occurrences left in `PROCESSING` after a crash, an explicit retry/resume policy for failed schedules, recurring calendar edge-case tests, and a test for direct concurrent execution.
- **Audit logging** of security-relevant events: logins, permission changes, administrative actions.
- **Observability** — Micrometer metrics scraped by Prometheus and dashboarded in Grafana, plus structured logs with correlation IDs.
- **Email verification and password reset.**
- **CI/CD** — GitHub Actions running build, tests and coverage on every push.
- **Kubernetes deployment** with health probes and externalised configuration.

---

## 11. What I Learned

The lesson that stuck was that **concurrency bugs do not show up in a demo.** Every endpoint worked perfectly when I clicked through it by hand. It was only when I reasoned about two transfers running at the same instant that I found the deadlock, and only when I wrote a test for the fee that I found the balance and the ledger disagreeing by fractions of a cent. Neither would have surfaced from manual testing, and both would have been real money.

I also learned to be deliberate about **where a rule lives**. Early on, ownership checks were scattered through controllers and services, and every new endpoint was a chance to forget one. Moving them into dedicated security beans invoked from `@PreAuthorize` made them consistent and testable in one place.

Working with `BigDecimal` taught me that money arithmetic is not obvious: scale and rounding mode have to be decided explicitly at the point of calculation, because the database will silently round on write and the two values then drift apart.

Finally, migrating the cache from an in-process store to Redis was a useful lesson in the difference between an object and a *serialized* object. Code that worked fine caching by reference broke the moment values had to survive a round trip — one cached type was a Spring Data interface projection, which is a runtime proxy that cannot be rebuilt from JSON at all. Making things serializable forces you to be precise about what your types actually are.

---

The repository also includes an early [React frontend](frontend/README.md); the backend API is the main project documented here. Banking operations are simulated and do not connect to a payment network. Currency is accepted on requests but cross-account currency consistency is not enforced.

## 12. License

Released under the [MIT License](LICENSE).
