# SuperChain

**Production-grade, event-driven supply chain platform** built as a portfolio project to demonstrate enterprise Java architecture. It covers the full spectrum from domain modelling through Kafka choreography, distributed observability, and Kubernetes deployment.

[![Java](https://img.shields.io/badge/Java-21-orange?logo=openjdk)](https://openjdk.org/projects/jdk/21/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.4.1-brightgreen?logo=spring)](https://spring.io/projects/spring-boot)
[![Spring Cloud](https://img.shields.io/badge/Spring%20Cloud-2024.0.0-brightgreen?logo=spring)](https://spring.io/projects/spring-cloud)
[![Kafka](https://img.shields.io/badge/Apache%20Kafka-7.7.0-black?logo=apachekafka)](https://kafka.apache.org/)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue)](LICENSE)

---

## Overview

SuperChain manages orders from placement to delivery across three loosely-coupled services that communicate exclusively through Kafka events. An API Gateway enforces RS256 JWT authentication and per-user rate limiting before any request reaches a downstream service.

```
Client
  │
  ▼
┌─────────────────────────────────────────────┐
│  API Gateway  :8080                         │
│  RS256 JWT · Redis rate limit · Request log │
└──────┬───────────────┬──────────────────────┘
       │               │                  │
       ▼               ▼                  ▼
 Order Service   Inventory Service   Notification Service
    :8081             :8082               :8083
  PostgreSQL     PostgreSQL + Redis    PostgreSQL
       │               │
       └───────┬───────┘
               ▼
          Apache Kafka  (KRaft, 5 topics + DLQs)
               │
    ┌──────────┤──────────┐
    ▼          ▼          ▼
Prometheus   Grafana    Zipkin
  :9090       :3001      :9411
```

### Kafka Topics

| Topic | Producer | Consumers |
|---|---|---|
| `superchain.orders.created` | order-service | inventory-service, notification-service |
| `superchain.orders.updated` | order-service | notification-service |
| `superchain.orders.cancelled` | order-service | inventory-service, notification-service |
| `superchain.inventory.reserved` | inventory-service | notification-service |
| `superchain.inventory.released` | inventory-service | notification-service |

Every topic has a `.dlq` dead-letter topic. Failed messages are retried 3× then moved to the DLQ with full diagnostic headers attached.

---

## Technology Stack

| Layer | Technology | Version |
|---|---|---|
| Language | Java (LTS) | 21 |
| Framework | Spring Boot | 3.4.1 |
| API Gateway | Spring Cloud Gateway (WebFlux) | 2024.0.0 |
| Message Broker | Apache Kafka (KRaft — no ZooKeeper) | 7.7.0 |
| Database | PostgreSQL | 16 |
| Cache | Redis | 7 |
| Schema Migrations | Flyway | 10.x |
| JWT | nimbus-jose-jwt | 9.47 |
| Metrics | Micrometer + Prometheus | 1.4.x |
| Tracing | Micrometer Tracing + Zipkin | 1.4.1 |
| API Docs | SpringDoc OpenAPI | 2.7.0 |
| Integration Tests | Testcontainers | 1.20.4 |
| E2E Tests | Playwright (TypeScript) | 1.44+ |
| Containers | Docker + Docker Compose | — |
| Orchestration | Kubernetes + Helm | 1.28+ / 3.14+ |
| CI/CD | GitHub Actions | — |

---

## Project Structure

```
superchain/
├── pom.xml                        # Parent POM — Java 21, Spring Boot 3.4.1
├── shared-lib/                    # Sealed DomainEvent interface + all event records
│                                  # JwtClaims record — shared across services
├── api-gateway/                   # Spring Cloud Gateway (WebFlux / reactive)
│   └── src/main/java/…gateway/
│       ├── security/              # JwtTokenValidator (RS256, no BouncyCastle)
│       ├── filter/                # JwtAuthFilter, RequestLoggingFilter
│       └── config/                # RouteConfig — routes + rate limiter beans
├── order-service/                 # Hexagonal: domain → application → infrastructure → api
├── inventory-service/             # Cache-aside (Redis), optimistic locking, Kafka consumer
├── notification-service/          # Virtual-thread @Async handlers, multi-topic listener
├── e2e-tests/                     # Playwright TypeScript — 18 tests, all green
├── k8s/                           # Raw Kubernetes manifests per service
├── helm/superchain/               # Helm chart — dev / prod value sets, HPA
├── monitoring/
│   ├── prometheus/                # Scrape config + alert rules
│   └── grafana/                   # Auto-provisioned datasource + 3 dashboards
├── docker-compose.infra.yml       # Infrastructure only (Kafka, PG×3, Redis, Zipkin, …)
├── docker-compose.yml             # Full stack — services + infra
├── scripts/
│   ├── generate-keys.sh / .bat    # Generate RSA-2048 dev keypair
│   └── set-jwt-env.bat            # Write public key into .env (Windows)
└── .github/
    ├── workflows/ci.yml           # Build → unit → integration → E2E → Docker push
    └── workflows/cd.yml           # Helm deploy to staging on CI success
```

---

## Quick Start

### Prerequisites

- Java 21 (`sdk install java 21-tem` via SDKMAN, or temurin download)
- Maven 3.9+
- Docker Desktop (Compose v2)
- Node.js 20+ (for E2E tests)
- `openssl` (for key generation — included with Git for Windows)

### 1 — Generate RSA dev keys

```bash
# Linux / macOS / Git Bash
bash scripts/generate-keys.sh

# Windows CMD / PowerShell
scripts\generate-keys.bat
```

Writes `keys/dev-private.pem` and `keys/dev-public.pem` (both git-ignored).

### 2 — Configure environment

```bash
cp .env.example .env
```

Then write the public key into `.env`:

```bash
# Linux / macOS / Git Bash
bash scripts/set-jwt-env.bat   # or paste manually from keys/dev-public.pem

# Windows
scripts\set-jwt-env.bat
```

### 3 — Build

```bash
mvn -ntp install -DskipTests
```

### 4 — Start the full stack

```bash
docker compose up --build -d
```

All four Java services wait for their dependencies (PostgreSQL, Kafka, Redis) to pass Docker health checks before starting.

### 5 — Verify

```bash
# Gateway (requires JWT — use curl with a test token or hit /actuator/health which is open)
curl http://localhost:8080/actuator/health

# Order service direct (bypasses gateway auth)
curl http://localhost:8081/actuator/health

# Swagger UI (order-service direct)
open http://localhost:8081/swagger-ui.html
```

| Service | URL |
|---|---|
| API Gateway | http://localhost:8080 |
| Order Service (direct) | http://localhost:8081 |
| Inventory Service (direct) | http://localhost:8082 |
| Notification Service (direct) | http://localhost:8083 |
| Grafana | http://localhost:3001 &nbsp;(admin / admin) |
| Prometheus | http://localhost:9090 |
| Zipkin | http://localhost:9411 |

### 6 — Run all tests

```bash
# Unit tests (no Docker required — fast)
mvn test -pl order-service,inventory-service,notification-service,api-gateway

# Integration tests (Testcontainers — requires Docker)
mvn verify -pl order-service,inventory-service,notification-service -P integration-tests

# E2E tests (requires the full Docker Compose stack)
cd e2e-tests
npm ci
npx playwright test
npx playwright show-report
```

---

## Services

### API Gateway

The single entry point for all client traffic. Handles cross-cutting concerns so downstream services stay simple.

- **RS256 JWT validation** — verifies signature, expiry, issuer (`superchain`), and audience (`superchain-api`). Uses standard Java `KeyFactory` + `X509EncodedKeySpec` — no BouncyCastle dependency.
- **Injects trust headers** — `X-User-Id`, `X-User-Roles`, `X-User-Email` are added to the downstream request after a successful token validation.
- **Per-user Redis rate limiting** — 20 req/s replenish, burst of 40. Key = JWT subject (from `X-User-Id` header), with remote IP fallback for unauthenticated paths. Uses a custom `KeyResolver` bean; `PrincipalNameKeyResolver` is intentionally avoided because SuperChain does not use Spring Security's `Authentication` context.
- **Request logging** — method, path, response status, and duration logged by a global `WebFilter`.
- **Auth bypass** — `/actuator/**` (health probes, Prometheus scrape) and `/api/v1/auth/**` require no token.

### Order Service

REST API for order lifecycle management, backed by PostgreSQL and publishing events to Kafka.

| Method | Path | Status | Description |
|---|---|---|---|
| `POST` | `/api/v1/orders` | 201 | Place an order |
| `GET` | `/api/v1/orders` | 200 | List all orders (paginated) |
| `GET` | `/api/v1/orders/{id}` | 200 / 404 | Get order by ID |
| `PUT` | `/api/v1/orders/{id}` | 200 / 409 | Update order status |
| `DELETE` | `/api/v1/orders/{id}` | 204 / 409 | Cancel order |
| `GET` | `/api/v1/orders/customer/{customerId}` | 200 | Orders for a customer |

**State machine:** `PENDING → CONFIRMED → SHIPPED → DELIVERED`, with `CANCELLED` reachable from `PENDING` or `CONFIRMED`. Invalid transitions return 409. The state machine is encoded directly in `OrderStatus.canTransitionTo()` using an exhaustive `switch` expression — the compiler enforces that every status is handled.

**Optimistic locking** via `@Version` on the `Order` entity prevents concurrent modification. `@Transactional` methods publish Kafka events after the database write, within the same transaction boundary.

### Inventory Service

Tracks per-SKU stock levels, manages reservations, and caches available quantities in Redis.

| Method | Path | Status | Description |
|---|---|---|---|
| `POST` | `/api/v1/inventory` | 201 | Create inventory item |
| `GET` | `/api/v1/inventory/{skuCode}` | 200 / 404 | Stock level (cache-first) |
| `GET` | `/api/v1/inventory` | 200 | List all items |
| `PUT` | `/api/v1/inventory/{skuCode}/adjust` | 204 | Adjust stock (admin) |
| `GET` | `/api/v1/inventory/{skuCode}/reservations` | 200 | Active reservations |

**Cache-aside pattern** — reads check Redis first; misses populate the cache (TTL 5 min). Writes evict (not update) the cache key to avoid stale-data race conditions.

**Idempotent Kafka consumer** — before reserving stock, checks for an existing `ACTIVE` reservation for `(orderId, skuCode)`. A partial unique index at the database level (`WHERE status = 'ACTIVE'`) provides a second layer of protection against duplicate event delivery.

**`@Retryable` on `reserveStock`** — retries up to 3× on `ObjectOptimisticLockingFailureException`, with 100 ms backoff, to handle burst concurrency gracefully.

**Custom Prometheus metric** — `inventory.cache.hit.ratio` gauge is computed from internal `AtomicLong` counters and visible in Grafana.

### Notification Service

Pure Kafka consumer — no REST mutations, no upstream dependencies. Dispatches notifications via log-based channel implementations (production-ready to swap with SendGrid / Twilio).

| Event | Action |
|---|---|
| `OrderCreatedEvent` | EMAIL — "Order Confirmation" |
| `OrderUpdatedEvent` | EMAIL — "Order Status Update" |
| `OrderCancelledEvent` | EMAIL + SMS — "Order Cancelled" |
| `InventoryReservedEvent` | Internal log only |
| `InventoryReleasedEvent` | Internal log only |

`@Async` dispatch using `Executors.newVirtualThreadPerTaskExecutor()` — each notification runs on its own Java 21 virtual thread without blocking a platform thread while waiting on I/O.

---

## Architecture Patterns

| Pattern | Where | Rationale |
|---|---|---|
| **Hexagonal (Ports & Adapters)** | All services | Domain is framework-free; swap PostgreSQL or Kafka without touching business logic |
| **Event-Driven Choreography** | Kafka | Services react independently — no single point of failure, easy to add new consumers |
| **Transactional Outbox (partial)** | Order / Inventory | Kafka publish inside `@Transactional` — roll back together. Upgrade path: Debezium CDC |
| **Optimistic Locking** | Order, Inventory | `@Version` column — zero overhead when no conflict, preferred over `SELECT FOR UPDATE` |
| **Idempotent Consumer** | Inventory | Duplicate event delivery is a no-op; partial unique DB index as safety net |
| **Cache-Aside** | Inventory | Evict-on-write avoids stale-data races; Redis TTL is the safety net |
| **Dead-Letter Queue** | All Kafka consumers | 3 attempts → `.dlq` topic with diagnostic headers |
| **RS256 JWT** | API Gateway | Asymmetric keys — compromised downstream services cannot forge tokens |
| **Virtual Threads (Loom)** | All services | `spring.threads.virtual.enabled=true` — high concurrency without reactive complexity |
| **ZGC** | All containers | Sub-millisecond GC pauses regardless of heap size |

---

## Testing

```
              ┌──────────────────────────────┐
              │   E2E (Playwright)           │  Full Docker Compose stack
              │   18 tests · all green       │  Real HTTP through the gateway
              ├──────────────────────────────┤
              │   Integration (JUnit 5 +     │  Testcontainers: real PostgreSQL
              │   Testcontainers)            │  + Kafka + Redis
              ├──────────────────────────────┤
              │   Unit (JUnit 5 + Mockito)   │  No I/O · < 30 s total
              └──────────────────────────────┘
```

### E2E test suite highlights

- **`global-setup.ts`** generates a valid RS256 JWT from `keys/dev-private.pem` and seeds shared inventory SKUs before any test runs — this keeps the Kafka consumer's message backlog clear so async polls resolve quickly.
- **`expect.poll`** is used for all Kafka-driven assertions (reservations, notifications) — no arbitrary `setTimeout` calls.
- **`rate-limit.spec.ts`** signs a dedicated JWT (`sub: rate-limit-test-user`) so its 50-request burst uses an isolated rate-limiter bucket and cannot affect other test workers.
- **`inventory-flow.spec.ts`** and **`notification-flow.spec.ts`** use `test.describe.configure({ mode: 'serial' })` to prevent concurrent event storms from overloading the Kafka consumer group.

---

## Observability

### Metrics

All services expose `/actuator/prometheus`. Prometheus scrapes every 15 seconds. Three Grafana dashboards are auto-provisioned:

| Dashboard | Key panels |
|---|---|
| **SuperChain Overview** | Service health (stat), HTTP request rate, 5xx error rate, Kafka consumer lag |
| **Order Service** | Orders/min, status distribution (pie), P95 / P50 latency, DB connections |
| **Inventory Service** | Cache hit ratio gauge, reservation rate, stock by SKU table |

### Distributed Tracing

Every HTTP request and Kafka message is instrumented with `micrometer-tracing-bridge-brave` + `zipkin-reporter-brave`. Log lines include `[traceId, spanId]` — the `traceId` is consistent from the gateway through every downstream service and Kafka hop.

### Alert Rules (Prometheus)

| Alert | Condition | Severity |
|---|---|---|
| `ServiceDown` | `up == 0` for 1 min | critical |
| `HighErrorRate` | 5xx rate > 5% for 2 min | warning |
| `KafkaConsumerLag` | Lag > 1 000 for 5 min | warning |
| `KafkaConsumerLagCritical` | Lag > 10 000 for 2 min | critical |
| `InventoryCacheHitRatioLow` | Hit ratio < 10% for 5 min | warning |
| `JvmMemoryPressure` | Heap > 85% for 5 min | warning |

---

## Kubernetes & Helm

```bash
# Install to a local cluster (dev profile — 1 replica, reduced resources)
helm install superchain ./helm/superchain \
  --namespace superchain --create-namespace \
  --values helm/superchain/values-dev.yaml

# Rolling upgrade with a new image tag (CI/CD pattern)
helm upgrade --install superchain ./helm/superchain \
  --namespace superchain \
  --values helm/superchain/values-prod.yaml \
  --set image.tag=$GITHUB_SHA \
  --wait --timeout 5m --atomic
```

`--atomic` rolls back automatically if any resource fails its health check within the timeout.

**Prod profile** (`values-prod.yaml`): 3 replicas, `HorizontalPodAutoscaler` scaling 2→10 at 70% CPU.

Raw manifests are in `k8s/` for environments where Helm is not available.

---

## CI/CD

### CI (`.github/workflows/ci.yml`)

Triggered on push to `main`/`develop` and PR to `main`:

1. Build `shared-lib` (install to local Maven repo)
2. Unit tests — all 4 modules
3. Integration tests — Testcontainers (PostgreSQL + Kafka + Redis)
4. Build Docker images
5. Start full stack + E2E tests (Playwright)
6. Upload Playwright HTML report as artifact
7. On `main` push — tag and push images to `ghcr.io`

### CD (`.github/workflows/cd.yml`)

Triggered when CI succeeds on `main`:

1. `helm upgrade --install` to staging (values-dev, `image.tag={CI SHA}`)
2. `--atomic` — auto-rollback on failure

---

## Security Notes

- **`.env` is git-ignored** — never commit it. Contains the JWT public key and database credentials.
- **`keys/*.pem` are git-ignored** — dev RSA keypair. Rotate before production.
- **No secrets in source** — `.env.example` contains only placeholder values.
- **RS256 asymmetric auth** — the private key never leaves the issuer; downstream services only hold the public key and cannot forge tokens.
- **Downstream services are network-isolated** — in the Docker Compose and Kubernetes setups, only the gateway is exposed externally. Services trust the `X-User-Id` header because traffic reaches them only through the gateway.

---

## Development Workflows

### IDE development (hot-reload)

Start only the infrastructure:

```bash
docker compose -f docker-compose.infra.yml up -d
```

Then run individual services from your IDE with the environment variables shown in the [Developer Guide](DEVELOPER_GUIDE.md#5-getting-started).

### Inspect Kafka topics

```bash
# List topics
docker exec superchain-kafka kafka-topics \
  --bootstrap-server localhost:9092 --list

# Tail a topic
docker exec superchain-kafka kafka-console-consumer \
  --bootstrap-server localhost:9092 \
  --topic superchain.orders.created --from-beginning

# Consumer group lag
docker exec superchain-kafka kafka-consumer-groups \
  --bootstrap-server localhost:9092 \
  --describe --group inventory-service-group
```

### Inspect Redis cache

```bash
docker exec -it superchain-redis redis-cli
KEYS inventory:stock:*
TTL  inventory:stock:SKU-WIDGET-001
```

---

## Documentation

[`DEVELOPER_GUIDE.md`](DEVELOPER_GUIDE.md) — comprehensive 19-section reference covering every service in depth, all architectural patterns with decision rationale, testing strategy, K8s/Helm deployment, observability setup, and a full troubleshooting guide.

---

## Author

**Chamikara Amila** — Associate Software Architect  
[GitHub](https://github.com/amilacjay) · [Email](mailto:chamikara.amila@gmail.com)
