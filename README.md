# Job Executor Service — README

This README includes conceptual stretch ideas requested for scaling, topics/partitions, and load balancing, aligned with the current DB‑backed design.

---

## Conceptual Add‑Ons

### 1) Auto‑scale Workers (Horizontal)
**Goal:** scale the number of worker instances when backlog grows.

**How it fits our design:**
- Keep the **shared DB** as the source of truth.
- Spin up more app instances (API + workers or worker‑only tier).
- Atomic leasing prevents double execution across instances.

**Scale‑out signal examples:**
- `pending_count` above a threshold
- `oldest_pending_age` exceeds a threshold

**Scale‑in signal examples:**
- `pending_count` low for N minutes
- `running_count` near zero

---

### 2) Load Balancer in front of API
**Goal:** distribute incoming HTTP requests and improve availability.

**How it fits our design:**
- Place an LB in front of multiple API instances.
- LB does not affect worker leasing or DB consistency.
- DB lease ensures safe distributed processing even with many API nodes.

---

### 3) Topics (Job Type Routing)
**Goal:** separate workloads by job type (EMAIL, REPORT, BILLING).

**How it fits our design:**
- Use a `type` field (already present) as a **topic**.
- Route submissions into topic‑specific queues (conceptually).
- Dedicated worker pools subscribe to specific topics.

**Benefits:**
- Isolated scaling per workload.
- Clearer operational ownership.

---

### 4) Partitions (Deterministic Sharding)
**Goal:** preserve ordering within a group and scale horizontally.

**How it fits our design:**
- Partition key = `hash(tenant_id)` or `hash(type)`
- Each partition has its own queue and worker group.
- Ordering is guaranteed **within** a partition.

**Benefits:**
- Predictable load distribution
- Scales safely with multiple worker groups

---

### 5) Replace DB Polling with a Broker
**Goal:** emulate real messaging queues with native topics/partitions.

**How it fits our design:**
- API becomes a **producer** (publishes jobs).
- Worker becomes a **consumer** (subscribes to topic/partition).
- Broker handles ordering, retry, and fan‑out.

**Candidates:**
- Kafka / SQS / RabbitMQ (conceptual, not implemented in prototype).

---

### Summary
These add‑ons can be layered without changing core job semantics:
- **DB leasing** still ensures correctness.
- **Worker scaling** becomes elastic.
- **Topics/partitions** improve throughput and isolation.

---

## Design Trade‑offs (Current Prototype)

- **DB as queue**: easy to implement and durable, but the DB is not a real queue. It lacks native fan‑out, consumer groups, and backpressure. Throughput is bound by DB write contention and polling cadence.
- **Polling scheduler**: simple to reason about, but introduces latency equal to the poll interval and creates continuous DB load even when idle.
- **SQLite parallel writes**: SQLite allows a single writer at a time. With multiple worker threads, we hit `SQLITE_BUSY` and saw jobs stuck in `RUNNING` because the final update could not commit. That’s why we moved to Postgres for higher write concurrency. I had to move away from SQL lite due to this issue. I moved to postgress to handle concurrent right, which is good fit for this project.

- **In‑memory rate limiting**: fast and easy, but **not shared across instances**. If you scale horizontally, each node enforces limits independently (global limits require Redis or a shared store).

- **JWT auth**: stateless and scalable, but requires correct realm/issuer configuration and claim mapping (`tenant_id`) to make tenant scoping work.

