# Architecture Overview

## High-Level Diagram

```
Client / UI / Postman
        |
        |  (JWT Bearer)
        v
Spring Boot API  -------------------+
  - Auth / Tenant                  |
  - Submit / Query                 |
        |                          |
        v                          |
 Jobs Database (Postgres)          |
        ^                          |
        |                          |
Scheduler + Lease  ---> Executor Pool ---> Worker Threads
```

## Scheduler + Executor + Worker (DB-backed queue)
We use the database as the durable queue. The scheduler polls for eligible jobs and hands them to the executor pool. The worker executes the job and updates its status.

- **Scheduler**: polls `PENDING` jobs whose `nextRunAt <= now`.
- **Lease**: updates status `PENDING → RUNNING` with an atomic DB update.
- **Executor pool**: runs jobs in parallel worker threads.
- **Worker**: performs the work and sets `DONE` / `FAILED` / `DEAD_LETTER`.

This architecture is simple, reliable for a prototype, and distributed‑safe because the DB is the single source of truth.

## Data Model (Job State Machine)

```
PENDING → RUNNING → DONE
              ↓
           FAILED → PENDING (retry)
              ↓
         DEAD_LETTER
```

- Jobs are created as **PENDING**
- Scheduler leases them to **RUNNING**
- Worker sets **DONE** on success
- On error, worker marks **FAILED** and schedules retry
- After max retries, job moves to **DEAD_LETTER**

## Why this architecture
- **Durability**: jobs are persisted in the DB, survive restarts.
- **Correctness**: explicit state machine is easy to debug.
- **Distributed ready**: multiple app instances can run safely against the same DB.

## How the Scheduler Works

1. Polls the DB for eligible jobs:
   - `status = PENDING`
   - `nextRunAt <= now`
2. For each job, attempts a **lease** using atomic update.
3. If lease succeeds, submits job to the executor pool.
4. If lease fails, skips the job (another node got it).

This allows multiple app instances to safely compete for work.

## Atomic leasing (no double execution)
Leasing uses a conditional update:

- If `status = PENDING`, update to `RUNNING`.
- If another worker already leased it, the update affects 0 rows.

This guarantees only one worker instance executes a job.

## Worker Execution and Retry

Worker thread lifecycle:

1. Confirm job is `RUNNING`.
2. Execute job logic.
3. On success → `DONE`.
4. On failure → `FAILED`, wait `failedDelayMs`, then retry:
   - `retryCount++`
   - `nextRunAt = now + backoff`
5. If `retryCount >= maxRetries` → `DEAD_LETTER`.

Backoff strategy:

```
delay = retryBaseDelayMs * 2^(retryCount - 1)
```

## Startup recovery
On app startup, any `RUNNING` jobs are reset to `PENDING`.
This prevents stuck jobs after crashes and lets the scheduler pick them up again.

## Concurrency Control (Per Tenant)

Before leasing:
- Count `RUNNING` jobs for the tenant
- If limit reached, skip leasing

This enforces fairness and prevents one tenant from consuming all workers.

## Rate limiting
Each tenant has an in‑memory token bucket:
- A fixed number of tokens per minute.
- Each submission consumes one token.
- When tokens run out, requests return `429`.

This throttles bursts while keeping the system responsive for other tenants.

