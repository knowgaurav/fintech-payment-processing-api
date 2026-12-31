# Fintech Payment Processing API

A production-oriented, fault-tolerant RESTful Payment & Double-Entry Ledger Backend built with **Java 25 LTS**, **Spring Boot 4.2**, **MySQL 8.4 (InnoDB)**, and **Apache Kafka**.

Designed for financial correctness under retries and concurrency — combining a **3NF normalized MySQL relational schema**, **multi-table SQL joins & aggregations**, **deadlock-free ACID double-entry ledger transactions**, database-backed idempotency with SHA-256 payload conflict detection, a strict payment lifecycle state machine, a MySQL **Transactional Outbox** relay with lease tokens, and an **Idempotent Kafka Consumer** with exponential backoff and **Dead Letter Topic (DLT)** routing.

## Key Engineering Highlights

- **3NF Normalized MySQL 8.4 Schema & Multi-Table Joins:**
  - Normalized relational tables (`customers`, `accounts`, `payments`, `payment_attempts`, `ledger_transactions`, `ledger_entries`, `outbox_events`, `consumed_payment_events`) connected via foreign keys, composite indexes, and `CHECK` constraints (`balance >= 0`, `amount > 0`).
  - **5-table `INNER JOIN` + `LEFT JOIN` paginated account statement** projection (`ledger_entries` ⋈ `ledger_transactions` ⋈ `accounts` ⟕ counterparty `accounts` ⟕ `payments`) in a single query with zero N+1 reads.
  - **Multi-table `LEFT JOIN` + `GROUP BY` / `SUM` / `COUNT` financial summary** aggregating multi-currency balances and settled payment volume per customer.
  - **`LEFT JOIN FETCH` detailed views** for payment details (payment + customer + linked accounts + attempts + settlement/refund transactions) and double-entry transaction details.
- **ACID Double-Entry Ledger Transactions & Deadlock-Free Concurrency:**
  - Every transfer, settlement, and refund writes balanced double-entry rows (`DEBIT` + `CREDIT` with `balance_after`) inside a single `READ_COMMITTED` MySQL transaction so `SUM(CREDIT) - SUM(DEBIT) == accounts.balance` is always preserved.
  - **Deadlock-free deterministic locking:** Two-account transfers, settlements, and reversals acquire InnoDB `SELECT ... FOR UPDATE` (`PESSIMISTIC_WRITE`) row locks strictly in **ascending primary-key ID order**, eliminating circular lock waits — verified by a **20-thread simultaneous bidirectional transfer stress test (`A → B` and `B → A`)** against real MySQL 8.4.
  - **Atomic Rollback + `REQUIRES_NEW` Failure Audit:** Failed settlements/transfers (e.g., `INSUFFICIENT_FUNDS`) roll back account balances, payment status, ledger entries, and outbox writes atomically, then record a `FAILED` audit row in a fresh `REQUIRES_NEW` transaction after InnoDB row locks are released.
- **Idempotent Creation & Transfers (`Idempotency-Key`):**
  - Enforces DB-level uniqueness (`UNIQUE (idempotency_key)`) with a canonical **SHA-256 request hash**: identical retries replay cleanly (`200 OK` + `Idempotency-Replayed: true`), while reusing a key with a different payload is rejected (`409 Conflict` / `IDEMPOTENCY_KEY_CONFLICT`) — verified under **8-thread concurrency**.
- **Strict Payment Lifecycle & Attempt Tracking:**
  - Enforces state transitions inside the `Payment` aggregate with `PESSIMISTIC_WRITE` row locks and `@Version` optimistic locking, tracking every attempt in `payment_attempts`.
- **Transactional Outbox Pattern (Lease-Based Relay):**
  - Payment mutations and immutable `outbox_events` rows commit in the same MySQL transaction (`Propagation.MANDATORY`).
  - A scheduled relay reclaims expired leases, claims batches via MySQL 8 `FOR UPDATE OF e SKIP LOCKED` gated on per-aggregate sequence order, publishes to Kafka outside DB locks, confirms publication using `lease_token` fencing, and backs off exponentially on broker errors.
- **Idempotent Kafka Consumer, Retry & Dead Letter Topic:**
  - Consumes versioned `PaymentEventEnvelope` messages from `payment-events` and stores them atomically in `consumed_payment_events` via `INSERT IGNORE` + `UNIQUE (event_id)`.
  - Transient errors retry with exponential backoff; malformed/poison payloads or exhausted retries route to `payment-events-dlt` with diagnostic headers.
- **Observability & API Contract:**
  - RFC 9457 `application/problem+json` centralized error handling with stable `errorCode` values, `X-Request-Id` MDC correlation, Java 25 Virtual Threads, Actuator liveness/readiness probes, custom Micrometer Prometheus metrics, OpenAPI 3 / Swagger UI, and structured Logstash JSON logging (`prod` profile).

---

## System Architecture

```mermaid
flowchart LR
    Client["Client / Checkout Service"] --> Corr["X-Request-Id MDC Filter"]
    Corr --> Ctrl["REST Controllers\n/payments · /customers · /accounts\n/transactions · /payment-events"]
    Ctrl --> Svc["Payment & ACID Ledger Services\n(Idempotency + Ascending-ID FOR UPDATE)"]
    Svc -->|"Single ACID Tx"| MySQL[("MySQL 8.4 InnoDB (3NF)\ncustomers · accounts · payments\npayment_attempts · ledger_transactions\nledger_entries · outbox_events")]
    Outbox["Scheduled Outbox Processor\n(SKIP LOCKED + Lease Token)"] -->|"Poll & Claim"| MySQL
    Outbox -->|"Acked Publish"| Kafka[["Apache Kafka (KRaft)\npayment-events"]]
    Kafka --> Consumer["Idempotent Consumer\n(INSERT IGNORE + Backoff)"]
    Consumer -->|"Audit Trail"| Audit[("MySQL 8.4\nconsumed_payment_events")]
    Consumer -->|"Poison / Exhausted"| DLT[["Dead Letter Topic\npayment-events-dlt"]]
    Svc --> Prom["Actuator Probes &\nPrometheus Metrics"]
```

---

## Relational Database Schema (3NF — Flyway Managed)

Managed via [V1__init_schema.sql](src/main/resources/db/migration/V1__init_schema.sql) and [V2__normalized_accounts_and_ledger.sql](src/main/resources/db/migration/V2__normalized_accounts_and_ledger.sql) with `spring.jpa.hibernate.ddl-auto=validate`:

```mermaid
erDiagram
    CUSTOMERS ||--o{ ACCOUNTS : owns
    CUSTOMERS ||--o{ PAYMENTS : initiates
    ACCOUNTS ||--o{ LEDGER_ENTRIES : records
    PAYMENTS ||--o{ PAYMENT_ATTEMPTS : tracks
    PAYMENTS ||--o{ LEDGER_TRANSACTIONS : settles
    LEDGER_TRANSACTIONS ||--|{ LEDGER_ENTRIES : contains
    ACCOUNTS ||--o{ LEDGER_TRANSACTIONS : source_or_dest
```

| Table | Purpose | Key Constraints & Indexes |
|---|---|---|
| `customers` | Normalized customer master entity | `UNIQUE (customer_code)`, `UNIQUE (email)` |
| `accounts` | Multi-currency customer & merchant accounts | `FK (customer_id)`, `UNIQUE (account_number)`, `CHECK (balance >= 0)`, `@Version` |
| `payments` | Payment aggregate & lifecycle state | `UNIQUE (payment_reference)`, `UNIQUE (idempotency_key)`, FKs to `customers` & `accounts`, `CHECK (amount > 0)`, `@Version` |
| `payment_attempts` | Chronological processing & retry attempts | `FK (payment_id)`, `UNIQUE (payment_id, attempt_number)` |
| `ledger_transactions` | ACID financial transaction headers | `UNIQUE (transaction_reference)`, `UNIQUE (idempotency_key)`, FKs to `payments` & `accounts`, `CHECK (amount > 0)` |
| `ledger_entries` | Immutable double-entry `DEBIT` / `CREDIT` lines | `FK (transaction_id)`, `FK (account_id)`, `CHECK (balance_after >= 0)`, indexed `(account_id, created_at, id)` |
| `outbox_events` | Durable transactional outbox with lease tracking | `UNIQUE (event_id)`, `UNIQUE (aggregate_id, aggregate_sequence)` |
| `consumed_payment_events` | Idempotent Kafka consumer audit log | `UNIQUE (event_id)`, indexed `(payment_reference, consumed_at)` |

---

## Payment Lifecycle

```mermaid
stateDiagram-v2
    [*] --> CREATED
    CREATED --> PROCESSING
    CREATED --> CANCELLED
    PROCESSING --> SUCCESS
    PROCESSING --> FAILED
    FAILED --> PROCESSING : POST /retry (new attempt)
    SUCCESS --> [*]
    CANCELLED --> [*]
```

- A `FAILED` payment can only be retried via `POST /api/v1/payments/reference/{paymentReference}/retry` (up to `app.payment.max-attempts`, default `5`).
- `SUCCESS`, `FAILED`, and `CANCELLED` payments reject ordinary `PATCH .../status` transitions (`409 Conflict`).

---

## Tech Stack

| Layer | Technology |
|---|---|
| Language & Runtime | Java 25 LTS (Virtual Threads enabled) |
| Framework | Spring Boot 4.2.1, Spring WebMVC, Jakarta Validation |
| Persistence | Spring Data JPA, Hibernate 7, MySQL 8.4 (InnoDB), Flyway |
| Messaging | Spring Kafka, Apache Kafka (KRaft), Dead Letter Topic |
| Observability | Spring Boot Actuator (liveness/readiness), Micrometer Prometheus, MDC, Logstash JSON (`prod`) |
| Frontend Simulator | React 19, TypeScript, Vite 6 (`frontend/`), Node + jsdom UI regression suite |
| API Docs | OpenAPI 3 / Swagger UI (`springdoc-openapi` `3.3.1`) |
| Testing | JUnit 5, Mockito, `MockMvc`, `RestTestClient`, Testcontainers 2 (MySQL 8.4, Kafka) |
| CI & Containers | GitHub Actions, Layered Multi-Stage Dockerfile (`jarmode=tools`), Docker Compose |

---

## REST API Endpoints

Base URL: `http://localhost:8080` · Swagger UI: `http://localhost:8080/swagger-ui.html`

### Payment APIs
| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/v1/payments` | Create payment (supports `Idempotency-Key` header) → `201` / `200` (replay) |
| `GET` | `/api/v1/payments/{id}` | Get payment by ID |
| `GET` | `/api/v1/payments/reference/{paymentReference}` | Get payment by payment reference |
| `GET` | `/api/v1/payments/reference/{paymentReference}/details` | Joined payment details (payment + customer + accounts + attempts + ledger transactions) |
| `GET` | `/api/v1/payments/order/{orderReference}` | Get payments by order reference |
| `PATCH` | `/api/v1/payments/reference/{paymentReference}/status` | Transition payment status (`PROCESSING`, `SUCCESS`, `FAILED`, `CANCELLED`) |
| `GET` | `/api/v1/payments/reference/{paymentReference}/attempts` | Get attempt history |
| `POST` | `/api/v1/payments/reference/{paymentReference}/retry` | Retry a `FAILED` payment (creates next attempt & moves to `PROCESSING`) |

### Customer & Account APIs (Normalized Schema & Joins)
| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/v1/customers` | Create normalized customer → `201` |
| `GET` | `/api/v1/customers/{customerCode}` | Get customer joined with accounts |
| `GET` | `/api/v1/customers/{customerCode}/summary` | Multi-table `JOIN` + `GROUP BY` balances per currency & settled payment summary |
| `POST` | `/api/v1/accounts` | Open multi-currency account for a customer → `201` |
| `GET` | `/api/v1/accounts/{accountNumber}` | Get account joined with customer (`JOIN FETCH`) |
| `GET` | `/api/v1/accounts/{accountNumber}/statement` | Paginated 5-table `INNER`/`LEFT JOIN` account statement (`?page=0&size=20`) |
| `PATCH` | `/api/v1/accounts/{accountNumber}/status` | Update account status (`ACTIVE`, `FROZEN`, `CLOSED`) |

### ACID Ledger Transaction APIs
| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/v1/transactions/deposit` | Atomic credit deposit (idempotent via `Idempotency-Key`) → `201` / `200` |
| `POST` | `/api/v1/transactions/withdraw` | Atomic debit withdrawal (idempotent via `Idempotency-Key`) → `201` / `200` |
| `POST` | `/api/v1/transactions/transfer` | Deadlock-free ACID double-entry transfer between two accounts → `201` / `200` |
| `POST` | `/api/v1/transactions/settle-payment/{paymentReference}` | Atomic payment settlement (transfers funds + marks payment `SUCCESS` + writes outbox) |
| `POST` | `/api/v1/transactions/{transactionReference}/reverse` | Atomic compensating reversal / refund transaction |
| `GET` | `/api/v1/transactions/{transactionReference}` | Joined transaction details with balanced double-entry ledger lines |

### Payment Event Audit & Health APIs
| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/v1/payment-events` | Get all consumed Kafka events (paginated `?page=0&size=20`) |
| `GET` | `/api/v1/payment-events/{eventId}` | Get consumed event by event ID |
| `GET` | `/api/v1/payment-events/payment/{paymentReference}` | Get all consumed events for a payment |
| `GET` | `/actuator/health` | Application health status (+ `/liveness`, `/readiness`, `/prometheus`) |

All error responses adhere to **RFC 9457 `application/problem+json`** with stable `errorCode` values (`PAYMENT_NOT_FOUND`, `CUSTOMER_NOT_FOUND`, `ACCOUNT_NOT_FOUND`, `TRANSACTION_NOT_FOUND`, `INSUFFICIENT_FUNDS`, `ACCOUNT_NOT_ACTIVE`, `CURRENCY_MISMATCH`, `IDEMPOTENCY_KEY_CONFLICT`, `INVALID_PAYMENT_STATE_TRANSITION`, `VALIDATION_FAILED`, etc.).

---

## Getting Started

### 1. Run Full Stack via Docker Compose (Fastest)

```bash
cp .env.example .env
docker compose up --build
```

Services started:
- **React Flow Simulator UI:** `http://localhost:3000`
- **Backend API & Swagger UI:** `http://localhost:8080` (`http://localhost:8080/swagger-ui.html`)
- **MySQL 8.4:** `localhost:3306` (`fintech_payment_db`)
- **Apache Kafka (KRaft):** `localhost:9092` (`payment-events`, `payment-events-dlt`)

### 2. Run Locally with Dev Seed Data & React Dev Server

```bash
docker compose up -d mysql kafka

export DB_URL="jdbc:mysql://localhost:3306/fintech_payment_db?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
export DB_USERNAME="payment_user"
export DB_PASSWORD="payment_pass"

SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run
```

In a second terminal, launch the React Transaction Flow Simulator (`http://localhost:5173`, proxying `/api` and `/actuator` to `localhost:8080`, or override via `VITE_BACKEND_URL`):

```bash
cd frontend
npm ci
npm run dev
```

---

## Frontend Simulator (`ClearLedger` — React + TypeScript)

Located in [`frontend/`](frontend/README.md), the ClearLedger UI lets you run and inspect the entire payment and ledger architecture live in the browser:

- **Guided Scenarios (Preview & Run):** Select any of 5 end-to-end backend scenarios to preview its steps without mutating data, then click **Run scenario** to execute against Spring Boot + MySQL + Kafka:
  1. **Payment settlement** — creates a payment, settles funds atomically across USD demo wallets (`CUST-SIM-01` → `MERCH-SIM-01`), and confirms Kafka audit delivery.
  2. **Failure and retry** — transitions through `FAILED`, proves direct `PATCH` is rejected (`409`), retries into attempt #2, and completes.
  3. **Duplicate request** — replays an identical `Idempotency-Key` (`201` → `200 Replayed`) and proves a mutated payload is blocked (`409 IDEMPOTENCY_KEY_CONFLICT`).
  4. **Insufficient funds** — overdraws the buyer wallet, proves outer ACID rollback leaves balances and payment untouched, and confirms the `REQUIRES_NEW` `FAILED` audit row.
  5. **Concurrent transfers** — dispatches 6 simultaneous bidirectional transfers (`A → B` and `B → A`) to verify deadlock-free row locking and exact conservation of funds.
- **Manual Payment Workbench:** Create payments with custom/regenerable `Idempotency-Key` headers, step through allowed lifecycle transitions (`PROCESSING`, `SUCCESS`, `FAILED`, `CANCELLED`, `Retry`), execute atomic account settlements, and reverse completed settlements from the joined **Payment record**.
- **Technical Inspector Mode (`src/technical/`):** Switch into **Technical** view to inspect a live **Flow map**, **Sequence trace**, **MySQL database table changes & wallet balance deltas**, **Kafka event trail**, and read-only lookup for any previously saved `PAY-...` reference.
- **Accounts & Ledger Explorer (`src/ledger/`):** Register customers, open multi-currency accounts, run deposits/withdrawals/transfers, inspect the **5-table JOIN paginated statement**, and query the **multi-table `GROUP BY` customer financial summary**.
- **Event Audit & On-Demand HTTP Trace Drawer:** Filter `consumed_payment_events` by payment reference and open **HTTP trace** anytime to inspect the last 60 captured requests, response statuses, `X-Request-Id` headers, `Idempotency-Replayed` flags, and RFC 9457 error bodies.

---

### 3. Quick cURL Walkthrough (Normalized Accounts + ACID Settlement + Joins)

```bash
# 1. Create normalized customers & accounts
curl -s -X POST http://localhost:8080/api/v1/customers \
  -H "Content-Type: application/json" \
  -d '{"customerCode":"CUST-10","fullName":"Alice Sharma","email":"alice10@example.com","kycStatus":"VERIFIED"}'

curl -s -X POST http://localhost:8080/api/v1/customers \
  -H "Content-Type: application/json" \
  -d '{"customerCode":"MERCH-10","fullName":"Acme Store","email":"merch10@example.com","kycStatus":"VERIFIED"}'

SRC=$(curl -s -X POST http://localhost:8080/api/v1/accounts \
  -H "Content-Type: application/json" \
  -d '{"customerCode":"CUST-10","accountType":"CUSTOMER_WALLET","currency":"INR","initialBalance":5000.00}' | jq -r .accountNumber)

DST=$(curl -s -X POST http://localhost:8080/api/v1/accounts \
  -H "Content-Type: application/json" \
  -d '{"customerCode":"MERCH-10","accountType":"MERCHANT_SETTLEMENT","currency":"INR","initialBalance":0.00}' | jq -r .accountNumber)

# 2. Create payment and settle it atomically in one ACID MySQL transaction
REF=$(curl -s -X POST http://localhost:8080/api/v1/payments \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: order-1001" \
  -d '{"orderReference":"ORD-1001","customerId":"CUST-10","amount":1499.00,"currency":"INR","paymentMethod":"UPI"}' | jq -r .paymentReference)

curl -s -X POST "http://localhost:8080/api/v1/transactions/settle-payment/${REF}" \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: settle-1001" \
  -d "{\"sourceAccountNumber\":\"${SRC}\",\"destinationAccountNumber\":\"${DST}\",\"description\":\"Order ORD-1001\"}" | jq

# 3. Inspect multi-table joined views: statement, customer summary, and payment details
curl -s "http://localhost:8080/api/v1/accounts/${SRC}/statement" | jq
curl -s "http://localhost:8080/api/v1/customers/CUST-10/summary" | jq
curl -s "http://localhost:8080/api/v1/payments/reference/${REF}/details" | jq
```

---

## Automated Testing

### Backend Test Suite (50 tests)

Run the full backend suite (requires Docker running for Testcontainers MySQL 8.4 and Kafka):

```bash
./mvnw clean verify
```

The backend suite spans the full testing pyramid:
- **Unit tests:** `PaymentLifecycleTest`, `AccountDomainTest`, `RequestHashServiceTest`, `PaymentServiceTest`, `OutboxEventProcessorTest`, `PaymentEventConsumerTest`
- **WebMVC slice tests:** `PaymentControllerTest`, `PaymentEventAuditControllerTest`, `GlobalExceptionHandlerTest`
- **JPA persistence tests (MySQL 8.4):** `PaymentPersistenceTest` (Flyway `V1` + `V2` validation, unique constraints, MySQL `FOR UPDATE OF e SKIP LOCKED`, per-aggregate sequence ordering, lease-token fencing & reclaim)
- **Normalized Joins, ACID Rollback & Deadlock-Free Concurrency tests (MySQL 8.4 + Kafka):** `LedgerTransactionsAndJoinsIntegrationTest`:
  - 5-table JOIN account statement, multi-table JOIN + `GROUP BY` customer summary, joined payment details, compensating reversal, and double-entry balance reconciliation (`SUM(CREDIT) - SUM(DEBIT) == balance`)
  - Insufficient-funds settlement rollback verification + `REQUIRES_NEW` durable failure audit verification
  - **20-thread simultaneous bidirectional transfer stress test (`A → B` and `B → A`)** proving deadlock freedom and exact conservation of funds
- **Payment Lifecycle, Concurrent Idempotency & Kafka DLT tests:** `PaymentProcessingIntegrationTest` (8-thread concurrent `Idempotency-Key` race, full retry lifecycle, outbox-to-audit flow, Actuator probes) and `PaymentKafkaAndDltIntegrationTest` (duplicate `eventId` deduplication, poison payload routing to `payment-events-dlt`)

### Frontend Test Suite (20 tests)

Run the React UI regression tests (uses Node's built-in test runner, `jsdom`, and an in-memory API fixture — no database or Kafka required) and TypeScript production build:

```bash
cd frontend
npm test
npm run build
```

Covers all 5 guided scenarios (preview + execution), false-positive guards (server error rollback, conflicting payload replay, delayed/missing Kafka events), manual lifecycle persistence, Technical inspector flow/diff views, ledger validation, audit filtering, and HTTP wire trace controls.

---

## Project Status

Core payment processing, normalized MySQL 3NF schema, multi-table joins, ACID double-entry ledger transactions, deadlock-free row locking, transactional outbox relay, Kafka consumer deduplication, dead-letter handling, audit APIs, and the ClearLedger React simulator UI (including Technical mode) are implemented and verified.

