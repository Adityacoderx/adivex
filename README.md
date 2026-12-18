# ADIVEX

**One Failure. Multiple Futures. One Verified Fix.**

What happens when a payment succeeds but the customer never gets a confirmation? ADIVEX replays the same failure under three retry strategies, compares the outcomes and records incidents in PostgreSQL.

**Java 21** · **Spring Boot 3.5.7** · **PostgreSQL 17** · **Flyway** · **JUnit 5**

[Experiment](#the-100-order-experiment) · [Run locally](#run-locally-on-windows) · [API](#api-reference) · [Tests](#verification)

## The 100-order experiment

Every fifth order loses its first response **after** the charge commits. Each strategy starts with a fresh in-memory ledger. No real payments are made.

| Strategy | Acknowledged | Charges | Extra charges | Missing payments |
|---|---:|---:|---:|---:|
| `BASELINE` | 80 | 100 | 0 | 0 |
| `RETRY_ONCE` | 100 | 120 | 20 | 0 |
| **`IDEMPOTENT_RETRY`** | **100** | **100** | **0** | **0** |

For order 5, the first charge succeeds and the response disappears. A blind retry charges the order again. An idempotent retry checks the same order ID, sees the previous charge and returns confirmation without charging twice.

The tournament skips the baseline and recommends the first candidate with 100 orders, 100 acknowledgements, 100 charges, zero duplicates and zero missing payments. If no candidate passes, it returns `NONE`. The result applies to this simulated workload.

### Try the simulator in one command

From the repository root with JDK 21 installed, run the simulation offline.

```powershell
java .\payment-demo\src\main\java\dev\adivex\Replay.java
```

## How it works

| Module | Local port | Responsibility |
|---|---:|---|
| `payment-demo` | 8081 | Replays 100 orders and returns aggregate payment metrics. |
| `core` | 8080 | Compares strategies, detects failures and manages incidents and status history. |

- **Detection** checks duplicates, missing payments and unacknowledged orders independently. One observation can trigger multiple incidents. The simulation treats missing acknowledgements as a timeout signal.
- **Incident lifecycle** follows `OPEN → INVESTIGATING → RESOLVED → CLOSED`. Creating an incident and updating its status both record history in the same transaction as the change.
- **Concurrency** uses a PostgreSQL partial unique index to allow one active incident per service and failure type. Active means `OPEN` or `INVESTIGATING`. Detection reuses active incidents and retries once on a conflict with `uq_active_incident`. Status updates use a pessimistic write lock.
- **Scope** is a local, request-driven prototype. Order IDs live for a single replay. PostgreSQL persists incidents and their history. Automatic production repair, continuous monitoring and AI diagnosis are outside the current implementation.

## Run locally on Windows

Use PowerShell, a full JDK 21 and a running PostgreSQL server. The Maven wrapper downloads dependencies on the first build. Run project commands from the directory containing `mvnw.cmd`.

### 1. Build both modules

```powershell
.\mvnw.cmd clean verify
```

The automated suite uses an embedded H2 database for the JPA tests. PostgreSQL is required for the live Core application.

### 2. Prepare PostgreSQL once

If `adivex_user` already owns `adivex_db`, skip this step. For a fresh local setup, open psql with a PostgreSQL administrator account. Adjust the executable path to your installation.

```powershell
& "E:\PostgreSQL\17\bin\psql.exe" -h localhost -p 5432 -U postgres -d postgres -W
```

Enter the following commands at the psql prompt. The password command prompts privately.

```sql
CREATE ROLE adivex_user WITH LOGIN;
\password adivex_user
CREATE DATABASE adivex_db OWNER adivex_user;
\q
```

On an empty database, Flyway applies [V1](core/src/main/resources/db/migration/V1__initial_incident_schema.sql) at startup. Hibernate then validates the mapped schema. Leave automatic baselining disabled.

For an existing database created before Flyway, back it up and compare its tables, constraints and partial index with V1 before marking it as baselined. A baseline records an existing schema version and skips V1. Keep future schema changes in new versioned migrations. The historical manual SQL file is unnecessary for a fresh installation.

### 3. Start Payment Demo in terminal 1

```powershell
.\mvnw.cmd -pl payment-demo spring-boot:run
```

### 4. Start Core in terminal 2

Set the application user's password in the same PowerShell session that launches Core. Keep credentials out of source control.

```powershell
$env:ADIVEX_DB_PASSWORD = [System.Net.NetworkCredential]::new("", (Read-Host "Database password for adivex_user" -AsSecureString)).Password
.\mvnw.cmd -pl core spring-boot:run
```

### 5. Run the demo in terminal 3

```powershell
$base = "http://127.0.0.1:8080"
$report = Invoke-RestMethod "$base/tournament"
$report.runs | Format-Table
$report.recommendation
```

Expect `IDEMPOTENT_RETRY`. Next, trigger duplicate detection twice and inspect the returned incident ID.

```powershell
$endpoint = "$base/api/detection/payments/replay/RETRY_ONCE"
$first = Invoke-RestMethod -Method Post -Uri $endpoint
$second = Invoke-RestMethod -Method Post -Uri $endpoint
$first[0].id
$second[0].id
$id = $first[0].id
Invoke-RestMethod "$base/api/incidents/$id/history" | ConvertTo-Json -Depth 5
```

Both requests should return the same active incident ID. A newly created incident starts with one history entry from `null` to `OPEN`. Stop each application with Ctrl+C when finished.

## API reference

All routes except `/replay/{strategy}` below use Core on port 8080. Send JSON bodies with `Content-Type: application/json`.

| Method | Route | Behaviour |
|---|---|---|
| GET | `/replay/{strategy}` | Payment Demo on port 8081 returns one simulation result. |
| GET | `/tournament` | Compares all three strategies without creating incidents. |
| POST | `/api/detection/payments/replay/{strategy}` | Fetches one replay and creates or reuses incidents. |
| POST | `/api/detection/payments` | Evaluates submitted metrics and returns matching incidents. |
| POST | `/api/incidents` | Creates an incident. A duplicate active key returns HTTP 409. |
| GET | `/api/incidents` | Lists incidents. |
| GET | `/api/incidents/{id}` | Reads an incident by ID. |
| PATCH | `/api/incidents/{id}/status` | Advances the lifecycle, for example `{"status":"INVESTIGATING"}`. |
| GET | `/api/incidents/{id}/history` | Lists status changes in chronological order. |

**Manual detection example** for `POST /api/detection/payments`

```json
{
  "strategy": "MULTIPLE_FAILURES",
  "orders": 100,
  "acknowledged": 80,
  "charges": 115,
  "duplicates": 20,
  "missing": 5
}
```

Here, 95 orders have a charge and 20 charges are extra. The detector also sees 20 missing acknowledgements. These counts may overlap. All five counts must be explicit integers. A missing acknowledgement count and an explicit zero have different meanings.

## Verification

The current Maven suite contains **24 tests** across five test classes. Run `.\mvnw.cmd clean verify` after changes.

| Test class | Tests | Coverage |
|---|---:|---|
| `ReplayTest` | 3 | Replay outcomes and independent runs |
| `CoreTest` | 3 | Tournament acceptance criteria |
| `PaymentFailureDetectorTest` | 6 | Healthy, single-failure, mixed and inconsistent inputs |
| `PaymentMetricsJsonTest` | 3 | Missing, null, fractional and invalid counts |
| `IncidentServiceTest` | 9 | H2 persistence, lifecycle rules and audit history |

**PostgreSQL checks** are separate from the H2 suite. Test V1 on an empty database and verify the partial unique index. To check recovery, stop Payment Demo while Core stays up, call `GET /tournament` and expect HTTP 503. Restart Payment Demo and repeat the call. A successful response should return HTTP 200 with the original recommendation.

## Next milestone

Link incident evidence to each replay, including observed counts, expected results and the detection reason. This will make it possible to inspect why an incident was raised even after its status changes.

---

Built by **Aditya Nadhediya** · ADIVEX
