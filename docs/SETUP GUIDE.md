# Job Executor Service — Setup Guide

This guide covers the full local setup we used, including **Postgres**, **Keycloak**, **OAuth2 JWT**, and how to run the API + UI.

---

## 1) Prerequisites

- Java 17+
- Maven (or use `./mvnw`)
- Docker Desktop (for Postgres + Keycloak)

---

## 2) Run Postgres (Docker)

```bash
docker run --name job-postgres \
  -e POSTGRES_USER=jobuser \
  -e POSTGRES_PASSWORD=jobpass \
  -e POSTGRES_DB=jobdb \
  -p 5432:5432 \
  -d postgres:16
```

If the container already exists:

```bash
docker start job-postgres
```

---

## 3) Run Keycloak (Docker)

```bash
docker run -p 8081:8080 \
  -e KEYCLOAK_ADMIN=admin \
  -e KEYCLOAK_ADMIN_PASSWORD=admin \
  quay.io/keycloak/keycloak:24.0.3 start-dev
```

Open: `http://localhost:8081`  
Login: `admin / admin`

---

## 4) Keycloak Setup (Realm, Client, User, Mapper)

### 4.1 Create Realm
- Realm name: `job-queue`

### 4.2 Create Client
- Client ID: `job-api`
- Client type: **Confidential** (recommended)
- **Direct Access Grants**: ON
- Save and copy the **client secret**

### 4.3 Create User
- Username: `testuser`
- Enabled: ON
- Set password (Temporary = OFF)

### 4.4 Add `tenant_id` claim to JWT

1) Add user attribute:
   - Users → `testuser` → **Details** → Attributes
   - `tenant_id = tenantA`

2) Add mapper to client:
   - Clients → `job-api` → **Mappers** → Create mapper  
   - Mapper Type: `User Attribute`  
   - Name: `tenant_id`  
   - User Attribute: `tenant_id`  
   - Token Claim Name: `tenant_id`  
   - Add to access token: ON  
   - Save

---

## 5) Configure Spring Boot (`application.yaml`)

Postgres + OAuth2 issuer are already configured:

```yaml
spring:
  datasource:
    url: 'jdbc:postgresql://localhost:5432/jobdb'
    username: 'jobuser'
    password: 'jobpass'

  security:
    oauth2:
      resourceserver:
        jwt:
          issuer-uri: http://localhost:8081/realms/job-queue
```

If you use a different realm, update `issuer-uri`.

---

## 6) Run the App

```bash
./mvnw spring-boot:run
```

---

## 7) Get Access Token (Postman / curl)

```bash
curl -X POST \
  http://localhost:8081/realms/job-queue/protocol/openid-connect/token \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "grant_type=password&client_id=job-api&client_secret=<SECRET>&username=testuser&password=<PASSWORD>"
```

Response contains `access_token`.

---

## 8) Call APIs

### POST /api/v1/jobs

Submit a job. If `Idempotency-Key` is provided, `(tenant_id, idempotency_key)` is used to return the existing job instead of creating a duplicate. If the header is not provided, each request is treated as a new job.

**Headers**
- `Authorization: Bearer <ACCESS_TOKEN>`
- `Content-Type: application/json`
- `Idempotency-Key: <optional>`

**Body example**
```json
{
  "type": "EMAIL",
  "payload": {
    "to": "a@b.com",
    "subject": "Hello",
    "body": "Test"
  }
}
```

```bash
curl -X POST http://localhost:8080/api/v1/jobs \
  -H "Authorization: Bearer <ACCESS_TOKEN>" \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: abc123" \
  -d '{ "type": "EMAIL", "payload": { "to": "a@b.com", "subject": "Hello", "body": "Test" } }'
```

Other endpoints:
- `GET /api/v1/jobs`
- `GET /api/v1/jobs?status=RUNNING`
- `GET /api/v1/jobs/dlq`

---

## 9) Dashboard UI

Open:
```
http://localhost:8080/UI/login.html
```

Paste **access token** and continue.  
The dashboard polls and shows Pending / Running / Done / Failed / DLQ.

---

## 10) Metrics

Actuator metrics:
- `GET /actuator/metrics`
- `GET /actuator/metrics/jobs_created_total`

---

## Notes

- Tenant is read from JWT claim `tenant_id`.
- If you switch realms, update `issuer-uri`.
- Postgres is required for high write concurrency.

---

## Logs (app.log)

The application writes job lifecycle logs to `logs/app.log`:

- `job_submitted`
- `job_leased`
- `job_started`
- `job_completed`
- `job_failed`
- `job_retried`
- `job_dlq`

Each log line includes `jobId` and `tenantId`.

---

## Metrics (Actuator)

Aggregated counters exposed via `/actuator/metrics`:

- `jobs_created_total`
- `jobs_leased_total`
- `jobs_started_total`
- `jobs_completed_total`
- `jobs_failed_total`
- `jobs_retried_total`
- `jobs_dlq_total`
- `rate_limited_total`
