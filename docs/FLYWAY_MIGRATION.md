# Flyway schema ownership

## Schema source and scope

`V1__initial_schema.sql` reproduces the 37 MySQL DDL statements emitted by Hibernate in `test.log` on 2026-11-19: 16 tables (14 entities and two join tables), five unique constraints, two explicit transaction indexes, and 14 foreign keys. It includes joined inheritance (`users`/`admin`/`customers`), embedded address columns, UUID `binary(16)` keys, MySQL enum columns, decimal `(38,2)` values, auditing columns, and the `alert` identity key. The native report queries rely on the `transactions` table and `created_at`, `amount`, `fee`, and `type` columns.

`V2__reference_data.sql` installs the six permissions, two roles, eight role-permission links, and `INDIVIDUAL`/`BUSINESS` customer types. Existing descriptions and customer limits are left intact. Customer type defaults are 50,000,000 and 500,000,000. Changing these defaults later requires a new migration. The dev-only application runner creates only the admin account, using configured credentials.

## Findings and discrepancies

- Production previously validated a schema that no component created. The dev profile used Hibernate `update`, and MySQL integration tests used `create-drop`.
- Reference data was previously populated only by a dev runner. Production customer registration requires `CUSTOMER` and `INDIVIDUAL`, so it could fail even with a complete schema.
- `AccountStatusHistory.changedAt` maps to `modified_at`, and `Alert.Id` maps to `id`. These are retained exactly in V1.
- `@Size` and `@NotBlank` do not all translate to SQL length or check constraints. V1 matches Hibernate's emitted schema instead of introducing new restrictions.
- Existing databases can differ from the captured DDL because `ddl-auto: update` is incremental. Hibernate `validate` checks only part of the schema contract; indexes, foreign keys, and data need separate comparison before adoption.

## Operating model

On an empty MySQL 8 database, Flyway runs V1 and V2 before JPA validation. Subsequent starts validate checksums and make no changes. MySQL integration tests use the same path. H2 tests retain `create-drop` with Flyway disabled, since V1 contains MySQL-specific syntax.

Existing nonempty databases are **not** automatically baselined. Before enabling this version in an existing environment, back up the database, compare `SHOW CREATE TABLE` and data with V1/V2, resolve drift, and explicitly baseline at version 1 using an approved one-time Flyway operation. Then V2 can run. Do not enable `baseline-on-migrate` globally. This adoption work and its automated test remain stage 5.

## Verification

Run `./mvnw -q test -Dtest=AccountRepositoryTest,BankSpringBootApplicationTests` for H2 coverage. With Docker available, run `./mvnw -q test -Dtest=FlywaySchemaIntegrationTest,ScheduledTransactionIntegrationTest,IdempotencyConcurrencyIntegrationTest` and `./mvnw -q verify`. Testcontainers uses MySQL 8.3; Compose uses MySQL 8.4. Inspect `flyway_schema_history` for successful V1/V2 rows.
