# LedgerFlow — Transaction-Safe Financial Ledger Engine

[![Java](https://img.shields.io/badge/Java-17-orange.svg)](https://www.oracle.com/java/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.0-brightgreen.svg)](https://spring.io/projects/spring-boot)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-blue.svg)](https://www.postgresql.org/)

> A transaction-safe financial ledger **MVP** built with Java 17, Spring Boot 4.1 and PostgreSQL 16. It demonstrates atomic double-entry transfers, deterministic row locking, request idempotency, statements and reconciliation.

**Status:** Working backend prototype; not a production banking system.

**Start here:** [TransferService](src/main/java/com/ledgerflow/service/TransferService.java) · [IdempotencyService](src/main/java/com/ledgerflow/service/IdempotencyService.java) · [Integration tests](src/test/java/com/ledgerflow/integration).

The transfer and idempotency receipt completion are separate steps in the current implementation. Crash recovery across that boundary, stronger database-level immutability and production authentication/authorization remain future hardening work. The reset and stress-test endpoints are for local demonstration only.

---

## Table of Contents

- [Core Architectural Concepts](#core-architectural-concepts)
- [Database Schema & ER Model](#database-schema--er-model)
- [Technology Stack](#technology-stack)
- [API Reference](#api-reference)
  - [Fund Transfers (Atomic & Idempotent)](#1-fund-transfers)
  - [Account Management](#2-account-management)
  - [Customer Management](#3-customer-management)
  - [Historical Statements & Audit Trail](#4-historical-statements--audit-trail)
  - [Automated Reconciliation](#5-automated-reconciliation)
  - [System Admin & Concurrency Lab](#6-system-admin--concurrency-lab)
- [Getting Started](#getting-started)
  - [Prerequisites](#prerequisites)
  - [Running with Docker Compose](#running-with-docker-compose)
  - [Running Backend Locally](#running-backend-locally)
- [Running the Test Suite](#running-the-test-suite)
- [Performance Benchmarks (EXPLAIN ANALYZE)](#performance-benchmarks-explain-analyze)

---

## Core Architectural Concepts

### 1. Double-Entry Bookkeeping & ACID Atomicity
Every financial transaction strictly generates **two immutable ledger entries**:
* One `DEBIT` entry on the source account.
* One `CREDIT` entry on the destination account.

Enclosed within `@Transactional`, both balance updates and ledger entries commit as an atomic unit of work. If an account has insufficient balance or a database constraint fails, the entire transaction rolls back cleanly, leaving **zero orphan records**.

### 2. Deterministic Lock Ordering
When two threads execute simultaneous cross-transfers ($A \rightarrow B$ and $B \rightarrow A$), traditional systems deadlock because each holds one row lock and waits for the other.

LedgerFlow prevents deadlocks using a **Deterministic Lock Ordering Algorithm**:
$$\text{Lock 1} = \min(\text{accountA.id}, \text{accountB.id})$$
$$\text{Lock 2} = \max(\text{accountA.id}, \text{accountB.id})$$

Both accounts are acquired via pessimistic row locks (`SELECT ... FOR UPDATE`) in ascending UUID order, avoiding circular wait for transfers that acquire these account locks in the same order.

### 3. Idempotency & SHA-256 Request Fingerprinting
Network retries and accidental double-clicks are protected via client-supplied `Idempotency-Key` HTTP headers:
1. **New Request:** Key recorded in state `IN_PROGRESS` alongside a SHA-256 hash of the serialized transfer request. Transfer executes and returns `HTTP 201 Created` with header `X-Cache-Lookup: MISS`.
2. **Duplicate Replay:** Key found in state `COMPLETED` with matching payload hash. Returns cached receipt (`HTTP 200 OK`, `X-Cache-Lookup: HIT`) without debiting accounts again.
3. **Payload Tampering:** Key matches an existing record, but payload hash differs. Immediately rejected with `HTTP 409 Conflict`.

### 4. Append-Only Ledger Model
Normal transfer operations append debit and credit ledger entries. JPA column settings and foreign key constraints help protect ledger history, but this is not a database-enforced immutable audit log; the local demonstration reset deliberately removes records.

### 5. Automated Ledger Reconciliation
The reconciliation endpoint checks accounting parity using an aggregation query:
$$\sum \text{Credits} - \sum \text{Debits} = \text{Current Balance}$$
Zero mismatches indicates parity for the accounts and data checked by the query.

---

## Database Schema & ER Model

```
CUSTOMER (1) ──── (N) ACCOUNT (1) ──── (N) LEDGER_ENTRY
                        │                        ▲
                        │ (source/dest)          │ (1:2)
                        ▼                        │
                  TRANSACTION ───────────────────┘
                        ▲
                        │ (0..1 : 1)
               IDEMPOTENCY_KEY
```

### Table Summary & Constraints

| Table | Primary Key | Key Constraints | Description |
|---|---|---|---|
| `customers` | `customer_id (UUID)` | `UNIQUE(email)` | Customer demographic information |
| `accounts` | `account_id (UUID)` | `CHECK(balance >= 0.00)`, `CHECK(status IN ('ACTIVE','FROZEN','CLOSED'))`, `version (BIGINT)` | Live balance holder with optimistic lock counter |
| `idempotency_keys` | `key_id (UUID)` | `UNIQUE(idempotency_key)`, `CHECK(status IN ('IN_PROGRESS','COMPLETED','FAILED'))` | Network deduplication cache & SHA-256 fingerprint |
| `transactions` | `transaction_id (UUID)` | `UNIQUE(reference_id)`, `CHECK(amount > 0.00)`, `CHECK(source <> dest)` | Transfer transaction audit header |
| `ledger_entries` | `entry_id (UUID)` | `CHECK(entry_type IN ('DEBIT','CREDIT'))`, `CHECK(balance_after >= 0.00)` | Append-only double-entry audit records |

---

## Technology Stack

* **Language:** Java 17 (LTS)
* **Framework:** Spring Boot 4.1.0 (`spring-boot-starter-webmvc`, `spring-boot-starter-data-jpa`)
* **Database:** PostgreSQL 16 Alpine
* **ORM:** Hibernate / Spring Data JPA
* **Validation:** Jakarta Bean Validation (`spring-boot-starter-validation`)
* **Utilities:** Project Lombok
* **Testing:** JUnit 5, AssertJ, Mockito, Spring Test / MockMvc
* **Build Tool:** Apache Maven 3.9+ Wrapper (`mvnw`)
* **Containerization:** Docker & Docker Compose

---

## API Reference

Base URL: `http://localhost:8080/api/v1`

### 1. Fund Transfers
Execute an atomic, double-entry balance transfer between two accounts.

* **Endpoint:** `POST /api/v1/transfers`
* **Headers:** `Idempotency-Key: <UUID>` *(optional but recommended)*
* **Request Body:**
  ```json
  {
    "sourceAccountId": "11111111-1111-1111-1111-111111111111",
    "destinationAccountId": "22222222-2222-2222-2222-222222222222",
    "amount": 500.00,
    "description": "Invoice payment #1042"
  }
  ```
* **Response (`201 Created`, `X-Cache-Lookup: MISS`):**
  ```json
  {
    "id": "a9b5c1b1-3fa2-48aa-b47a-2da9b23ec009",
    "referenceId": "2dab5b6a-704d-4e57-a18f-6e9863d6bd03",
    "sourceAccountId": "11111111-1111-1111-1111-111111111111",
    "destinationAccountId": "22222222-2222-2222-2222-222222222222",
    "amount": 500.00,
    "status": "SUCCESS",
    "description": "Invoice payment #1042",
    "createdAt": "2026-10-25T22:56:34.178Z"
  }
  ```
* **Replayed Response (`200 OK`, `X-Cache-Lookup: HIT`):** Exact cached JSON returned without balance modification.
* **Tampered Response (`409 Conflict`):** Returned if the same key is reused with a different amount or account.

---

### 2. Account Management
* **List Accounts:** `GET /api/v1/accounts` (optional query: `?customerId=<UUID>`)
* **Get Account by ID:** `GET /api/v1/accounts/{id}`
* **Create Account:** `POST /api/v1/accounts`
  ```json
  {
    "customerId": "a1b2c3d4-e5f6-7890-abcd-ef1234567890",
    "accountNumber": "ACC-SAV-006",
    "initialBalance": 1000.00,
    "currency": "INR"
  }
  ```

---

### 3. Customer Management
* **List Customers:** `GET /api/v1/customers`
* **Get Customer by ID:** `GET /api/v1/customers/{id}`

---

### 4. Historical Statements & Audit Trail
Retrieve an account's append-only double-entry ledger statement with pagination and summary totals.

* **Endpoint:** `GET /api/v1/accounts/{id}/statement`
* **Query Parameters:**
  * `page` (default `0`), `size` (default `20`)
  * `from` / `to` (ISO-8601 timestamps, e.g. `2026-10-01T00:00:00Z`)
* **Response Sample:**
  ```json
  {
    "accountId": "11111111-1111-1111-1111-111111111111",
    "accountNumber": "ACC-SAV-001",
    "currency": "INR",
    "currentBalance": 49500.00,
    "status": "ACTIVE",
    "summary": {
      "totalCredits": 0.00,
      "totalDebits": 500.00,
      "netActivity": -500.00,
      "totalEntries": 1
    },
    "page": 0,
    "size": 20,
    "totalPages": 1,
    "totalElements": 1,
    "entries": [
      {
        "id": "e1111111-2222-3333-4444-555555555555",
        "entryType": "DEBIT",
        "amount": 500.00,
        "balanceAfter": 49500.00,
        "referenceId": "2dab5b6a-704d-4e57-a18f-6e9863d6bd03",
        "createdAt": "2026-10-25T22:56:34.178Z"
      }
    ]
  }
  ```

---

### 5. Automated Reconciliation
Perform a real-time mathematical parity audit comparing live account balances against `SUM(credits) - SUM(debits)`.

* **System-Wide Health Check:** `GET /api/v1/reconciliation`
  ```json
  {
    "status": "BALANCED",
    "timestamp": "2026-10-26T00:45:00Z",
    "totalAccountsAudited": 5,
    "driftedAccountsCount": 0,
    "isBalanced": true,
    "summary": "All 5 accounts match historical ledger entries with zero drift.",
    "driftedAccounts": []
  }
  ```
* **Single Account Audit:** `GET /api/v1/reconciliation/{accountId}`

---

### 6. System Admin & Concurrency Lab
Endpoints designed for presentation, live stress testing, and demonstration resets.

* **Execute Concurrency Stress Test:** `POST /api/v1/system/stress-test`
  ```json
  {
    "totalTransfers": 50,
    "concurrentThreads": 20,
    "amountPerTransfer": 10.00,
    "biDirectional": true
  }
  ```
* **Reset Database to Clean Seed:** `POST /api/v1/system/reset`
  Wipes transactions, entries, and idempotency records, resetting canonical customers and accounts.

---

## Getting Started

### Prerequisites
* **Java 17+** (JDK)
* **Docker & Docker Compose** (for PostgreSQL container)

### Running with Docker Compose
The fastest way to start the PostgreSQL database:
```bash
docker compose up -d postgres
```

### Running Backend Locally
Once PostgreSQL is running on port 5432:
```bash
# Windows
.\mvnw.cmd spring-boot:run

# Linux / macOS
./mvnw spring-boot:run
```

The server starts on port `8080`. Seed data (`schema.sql` and `data.sql`) will automatically execute on startup.

---

## Running the Test Suite

The project includes unit, WebMvc mock, and multi-threaded integration tests running against PostgreSQL:

```bash
# Run all tests
.\mvnw.cmd test

# Run concurrency tests only
.\mvnw.cmd test -Dtest=TransferConcurrencyTest

# Run rollback & integrity tests only
.\mvnw.cmd test -Dtest=TransferIntegrityTest
```

**Key Test Coverage:**
* `TransferConcurrencyTest`: 50 concurrent threads transferring against the same account pair with lost-update checks.
* `TransferConcurrencyTest` (bi-directional): Simultaneous $A \rightarrow B$ and $B \rightarrow A$ transfers verifying zero deadlocks.
* `TransferIntegrityTest`: ACID rollback verification (0 orphan entries on exception) and idempotency cache replays.
* `ReconciliationIntegrationTest`: Real SQL parity audit after multiple live transfers and intentional drift detection.

---

## Performance Benchmarks (EXPLAIN ANALYZE)

To examine statement-query performance on representative seeded data, use the following query. Compare the plans before and after indexing in your own local environment; elapsed time and buffer reads vary with dataset and hardware.

```sql
EXPLAIN (ANALYZE, BUFFERS)
SELECT * FROM ledger_entries 
WHERE account_id = '309edb29-7c12-4ec0-b4d1-94fc4275acf6' 
ORDER BY created_at DESC 
LIMIT 20;
```

Compare sequential scans and sorts with index traversal using the composite `(account_id, created_at DESC)` index. Record the dataset, query plan, execution time and buffer reads when repeating the experiment.
