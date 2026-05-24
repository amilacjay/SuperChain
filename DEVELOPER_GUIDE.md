# SuperChain — Developer Guide & Solution Document

> **What this is:** A complete reference for every developer (or interviewer) who wants to understand how SuperChain is designed, why each decision was made, and how to work with it day-to-day. It covers architecture, every service, all testing layers, deployment, and observability end-to-end.

---

## Table of Contents

1. [Project Purpose](#1-project-purpose)
2. [Technology Stack](#2-technology-stack)
3. [High-Level Architecture](#3-high-level-architecture)
4. [Project Structure](#4-project-structure)
5. [Getting Started](#5-getting-started)
6. [Shared Library (`shared-lib`)](#6-shared-library)
7. [Order Service](#7-order-service)
8. [Inventory Service](#8-inventory-service)
9. [Notification Service](#9-notification-service)
10. [API Gateway](#10-api-gateway)
11. [Event-Driven Choreography](#11-event-driven-choreography)
12. [Testing Strategy](#12-testing-strategy)
13. [Docker & Local Infrastructure](#13-docker--local-infrastructure)
14. [Kubernetes & Helm](#14-kubernetes--helm)
15. [Observability](#15-observability)
16. [CI/CD Pipeline](#16-cicd-pipeline)
17. [Key Architectural Patterns Explained](#17-key-architectural-patterns-explained)
18. [Common Development Workflows](#18-common-development-workflows)
19. [Troubleshooting](#19-troubleshooting)

---

## 1. Project Purpose

SuperChain is a production-grade, event-driven microservices platform that manages an end-to-end supply chain lifecycle — from order placement through inventory reservation to customer notification. It is designed to demonstrate the depth of knowledge expected from a Senior/Lead Java Engineer or Associate Software Architect through:

- **Hexagonal (ports and adapters) architecture** in every service
- **Event-driven choreography** via Apache Kafka with dead-letter queues
- **Java 21 features**: virtual threads, sealed interfaces, records, exhaustive switch
- **Distributed observability**: traces (Zipkin), metrics (Prometheus/Grafana), structured logs
- **Production deployment patterns**: Docker, Kubernetes, Helm, HPA, rolling updates
- **Full test pyramid**: unit → integration (Testcontainers) → E2E (Playwright)

---

## 2. Technology Stack

| Layer | Technology | Version |
|---|---|---|
| Language | Java | 21 (LTS) |
| Framework | Spring Boot | 3.4.1 |
| API Gateway | Spring Cloud Gateway (WebFlux) | 2024.0.0 |
| Database | PostgreSQL | 16 |
| Cache | Redis | 7 (Alpine) |
| Message Broker | Apache Kafka | 7.7.0 (KRaft mode) |
| Schema Migrations | Flyway | 10.x |
| Auth | RS256 JWT via nimbus-jose-jwt | 9.47 |
| Metrics | Micrometer + Prometheus | 1.4.x |
| Tracing | Micrometer Tracing + Zipkin Brave | 1.4.1 |
| API Docs | SpringDoc OpenAPI (Swagger UI) | 2.7.0 |
| Container Runtime | Docker + Docker Compose | — |
| Orchestration | Kubernetes + Helm | 1.28+ / 3.14+ |
| E2E Tests | Playwright (TypeScript) | 1.44+ |
| Integration Tests | Testcontainers | 1.20.4 |
| CI/CD | GitHub Actions | — |

---

## 3. High-Level Architecture

```
                          ┌──────────────────────────────────────┐
  Browser / API Client ──▶│  API Gateway  :8080                  │
                          │  - RS256 JWT validation               │
                          │  - Redis rate limiting (20 rps burst=40)│
                          │  - Request logging (method/path/ms)   │
                          │  - Injects X-User-Id / X-User-Roles   │
                          └────────────┬─────────────────────────┘
                                       │ Routes by path prefix
                   ┌───────────────────┼──────────────────────┐
                   ▼                   ▼                      ▼
      ┌────────────────────┐  ┌────────────────────┐  ┌───────────────────┐
      │  Order Service     │  │  Inventory Service  │  │ Notification Svc  │
      │  :8081             │  │  :8082              │  │  :8083            │
      │  - Place orders    │  │  - Stock control    │  │  - Email/SMS logs │
      │  - State machine   │  │  - Redis cache-aside│  │  - Async handlers │
      │  - Kafka producer  │  │  - Kafka consumer   │  │  - Kafka consumer │
      └────────┬───────────┘  └────────┬────────────┘  └──────────────────┘
               │                       │
               ▼                       ▼
         PostgreSQL              PostgreSQL + Redis
          (orderdb)              (inventorydb)
                   │                       │
                   └───────────┬───────────┘
                               ▼
                         Apache Kafka
                    ┌─────────────────────┐
                    │ Topics:             │
                    │ orders.created      │──▶ inventory + notification
                    │ orders.updated      │──▶ notification
                    │ orders.cancelled    │──▶ inventory + notification
                    │ inventory.reserved  │──▶ notification
                    │ inventory.released  │──▶ notification
                    │ (each topic has .dlq│
                    │  dead-letter queue) │
                    └─────────────────────┘

Observability:
  Prometheus :9090  ─── scrapes /actuator/prometheus from all 4 services
  Grafana    :3001  ─── dashboards (auto-provisioned from JSON files)
  Zipkin     :9411  ─── receives distributed trace spans
```

### Service Responsibilities

| Service | Port | Database | Produces to Kafka | Consumes from Kafka |
|---|---|---|---|---|
| api-gateway | 8080 | — (stateless) | — | — |
| order-service | 8081 | orderdb (PG) | `orders.created/updated/cancelled` | — |
| inventory-service | 8082 | inventorydb (PG) + Redis | `inventory.reserved/released` | `orders.created`, `orders.cancelled` |
| notification-service | 8083 | notificationdb (PG) | — | All 5 topics |

---

## 4. Project Structure

```
superchain/                          ← Maven multi-module root
├── pom.xml                          ← Parent POM: Java 21, Spring Boot 3.4.1
│                                      BOMs: Spring Cloud, Testcontainers, Micrometer
├── shared-lib/                      ← Published artifact — imported by all services
│   └── src/main/java/com/superchain/shared/
│       ├── events/
│       │   ├── DomainEvent.java     ← sealed interface (5 permits)
│       │   ├── OrderCreatedEvent.java
│       │   ├── OrderUpdatedEvent.java
│       │   ├── OrderCancelledEvent.java
│       │   ├── InventoryReservedEvent.java
│       │   ├── InventoryReleasedEvent.java
│       │   └── OrderLineItem.java   ← nested record (skuCode, quantity, unitPrice)
│       └── security/
│           └── JwtClaims.java       ← record (subject, email, roles, ...)
│
├── api-gateway/                     ← Spring Cloud Gateway (WebFlux — reactive)
│   └── src/main/java/com/superchain/gateway/
│       ├── security/JwtTokenValidator.java
│       ├── filter/JwtAuthFilter.java
│       ├── filter/RequestLoggingFilter.java
│       └── config/RouteConfig.java  ← routes + rate limiter beans
│
├── order-service/                   ← Hexagonal layers
│   └── src/main/java/com/superchain/order/
│       ├── domain/model/            ← Order, OrderItem, OrderStatus (pure domain)
│       ├── application/             ← OrderService + port interfaces
│       │   └── port/                ← OrderRepository, OrderEventPublisher
│       ├── infrastructure/          ← JPA repos, KafkaOrderEventPublisher
│       └── api/                     ← OrderController, DTOs, GlobalExceptionHandler
│
├── inventory-service/               ← Same hexagonal structure
│   └── src/main/java/com/superchain/inventory/
│       ├── domain/model/            ← InventoryItem, StockReservation, ReservationStatus
│       ├── application/             ← InventoryService + 3 port interfaces
│       │   └── port/                ← InventoryRepository, InventoryCachePort, InventoryEventPublisher
│       ├── infrastructure/          ← JPA repos, RedisInventoryCache, Kafka consumer/producer
│       └── api/                     ← InventoryController, DTOs
│
├── notification-service/            ← Same structure, no cache
│   └── src/main/java/com/superchain/notification/
│       ├── domain/model/            ← Notification entity, NotificationChannel
│       ├── application/             ← NotificationService + event handlers
│       │   └── handler/             ← OrderCreatedHandler, OrderCancelledHandler, ...
│       └── infrastructure/          ← NotificationEventConsumer, channel implementations
│
├── e2e-tests/                       ← Playwright TypeScript
│   ├── global-setup.ts              ← RS256 JWT generation
│   ├── playwright.config.ts
│   └── tests/
│       ├── order-flow.spec.ts
│       ├── inventory-flow.spec.ts
│       ├── notification-flow.spec.ts
│       ├── auth.spec.ts
│       └── rate-limit.spec.ts
│
├── k8s/                             ← Raw Kubernetes manifests
│   ├── namespace.yaml
│   └── {service}/deployment.yaml, service.yaml, configmap.yaml, secret.yaml
│
├── helm/superchain/                 ← Helm chart
│   ├── Chart.yaml, values.yaml, values-dev.yaml, values-prod.yaml
│   └── templates/{service}/         ← Parameterized manifests
│
├── monitoring/
│   ├── prometheus/prometheus.yml    ← Scrape configs for all 4 services
│   ├── prometheus/alerts.yml        ← Alert rules
│   └── grafana/                     ← Provisioning + 3 dashboard JSON files
│
├── docker-compose.infra.yml         ← Kafka, 3×PG, Redis, Zipkin, Prometheus, Grafana
├── docker-compose.yml               ← Full stack (extends infra + adds 4 Java services)
├── .env.example                     ← All required env var templates
├── scripts/generate-keys.sh         ← Generates RSA keypair for dev JWT signing
└── .github/
    ├── workflows/ci.yml             ← Build → Unit → Integration → E2E → Docker push
    ├── workflows/cd.yml             ← Helm deploy to staging on CI success
    ├── dependabot.yml               ← Auto-updates Maven, npm, Docker, Actions
    └── CODEOWNERS
```

---

## 5. Getting Started

### Prerequisites

- Java 21 (temurin recommended: `sdk use java 21-tem`)
- Maven 3.9+
- Docker Desktop (or Docker Engine + Compose v2)
- Node.js 20+ (for E2E tests)
- `openssl` (for key generation — comes with Git for Windows)

### Step 1 — Generate RSA Dev Keys

The API Gateway validates JWTs using an RSA public key. Downstream services (and E2E tests) sign tokens using the matching private key.

**Linux / macOS / Git Bash:**
```bash
bash scripts/generate-keys.sh
```

**Windows (PowerShell / CMD):**
```bat
scripts\generate-keys.bat
```

Both write `keys/dev-private.pem` and `keys/dev-public.pem`. These files are git-ignored. After generation, write the public key into `.env`:

```bat
# Windows
scripts\set-jwt-env.bat

# Linux/macOS — or paste the key manually into .env
```

### Step 2 — Build the Entire Project

```bash
# Build shared-lib first (other modules depend on it)
mvn -ntp install -pl shared-lib -am -DskipTests

# Build everything
mvn -ntp install -DskipTests
```

The `-DskipTests` flag skips all tests on first build. Integration tests require Docker.

### Step 3 — Start Infrastructure (IDE Development Mode)

For active development where you run services directly from your IDE:

```bash
docker compose -f docker-compose.infra.yml up -d
```

This starts: Kafka (KRaft, :9092), 3×PostgreSQL (:5432/:5433/:5434), Redis (:6379), Zipkin (:9411), Prometheus (:9090), Grafana (:3001 on host → :3000 in container).

Then set these env vars in your IDE run config for each service:

| Service | Key env vars |
|---|---|
| order-service | `SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/orderdb`, `SPRING_DATASOURCE_USERNAME=order_user`, `SPRING_DATASOURCE_PASSWORD=order_pass`, `SPRING_KAFKA_BOOTSTRAP_SERVERS=localhost:9092` |
| inventory-service | Same pattern, port 5433, inventorydb/inventory_user/inventory_pass, plus `REDIS_HOST=localhost` |
| notification-service | Port 5434, notificationdb/notification_user/notification_pass, Kafka same |
| api-gateway | `JWT_PUBLIC_KEY=$(cat keys/dev-public.pem)`, `REDIS_HOST=localhost` |

### Step 4 — Start Full Stack (Docker)

```bash
cp .env.example .env
# Edit .env to set JWT_PUBLIC_KEY (paste the contents of keys/dev-public.pem)

docker compose up --build -d
```

All 4 services start with `depends_on: condition: service_healthy` — they wait for all infra containers to pass their health checks before starting.

### Step 5 — Verify

```bash
# Gateway health
curl http://localhost:8080/actuator/health

# Order service health (direct — bypasses gateway JWT)
curl http://localhost:8081/actuator/health

# Swagger UI for order-service (direct)
open http://localhost:8081/swagger-ui.html

# Grafana dashboards  (note: host port 3001 to avoid local conflicts)
open http://localhost:3001  # admin / admin

# Zipkin traces
open http://localhost:9411

# Prometheus
open http://localhost:9090
```

### Step 6 — Run All Tests

```bash
# Unit tests only (fast, no Docker required)
mvn test -pl order-service,inventory-service,notification-service,api-gateway

# Integration tests (requires Docker — Testcontainers will spin up containers)
mvn verify -pl order-service,inventory-service,notification-service -P integration-tests

# E2E tests (requires full Docker Compose stack running)
cd e2e-tests
npm ci
npx playwright test
npx playwright show-report   # Open HTML report in browser
```

---

## 6. Shared Library

**Location:** [`shared-lib/src/main/java/com/superchain/shared/`](shared-lib/src/main/java/com/superchain/shared/)

The shared library is a regular Maven module (`packaging=jar`) that gets installed to the local Maven repository. All four services declare it as a `<dependency>` and it is the only internal cross-service dependency — all other code is service-private.

### `DomainEvent` — Sealed Interface

```java
public sealed interface DomainEvent
        permits OrderCreatedEvent, OrderUpdatedEvent, OrderCancelledEvent,
                InventoryReservedEvent, InventoryReleasedEvent {
    String eventId();       // UUID — unique per event instance
    String correlationId(); // Equals the orderId — traces the business transaction
    Instant occurredAt();
}
```

**Why sealed?** A sealed interface makes the set of permitted subtypes closed and known at compile time. Any `switch` expression that covers all 5 permitted types is **exhaustively checked by the compiler** — there is no risk of a missing `default` case silently swallowing a new event type added later.

**Why records?** All 5 event types are Java records. Records are immutable value types — no setters, no accidental mutation, structural equality. They serialize cleanly to/from JSON via Jackson.

### Event Records

| Record | Fields beyond base | Purpose |
|---|---|---|
| `OrderCreatedEvent` | `orderId`, `customerId`, `items: List<OrderLineItem>`, `totalAmount` | Trigger inventory reservation |
| `OrderUpdatedEvent` | `orderId`, `previousStatus`, `newStatus` | Notify customer of status change |
| `OrderCancelledEvent` | `orderId`, `customerId`, `reason` | Release inventory + notify |
| `InventoryReservedEvent` | `orderId`, `skuCode`, `reservedQuantity` | Notify reservation success |
| `InventoryReleasedEvent` | `orderId`, `skuCode`, `releasedQuantity` | Notify release |

### `JwtClaims` Record

```java
public record JwtClaims(
    String subject,      // JWT sub — maps to userId
    String email,
    List<String> roles,  // e.g. ["ROLE_USER", "ROLE_ADMIN"]
    String issuer,
    Instant issuedAt,
    Instant expiresAt
) {}
```

Used by the API Gateway after token validation. The gateway extracts these values and injects them as HTTP headers (`X-User-Id`, `X-User-Roles`, `X-User-Email`) into downstream requests.

---

## 7. Order Service

**Base package:** `com.superchain.order`  
**Port:** 8081 (external), 8080 (inside Docker network)  
**Database:** `orderdb` on PostgreSQL

### 7.1 Domain Model

#### `OrderStatus` — State Machine

The lifecycle of an order is encoded directly in the enum:

```
PENDING ──▶ CONFIRMED ──▶ SHIPPED ──▶ DELIVERED
   │              │
   └──────────────┴──▶ CANCELLED (terminal)
```

Invalid transitions are detected at compile time (exhaustive switch) and rejected at runtime with a 409:

```java
public boolean canTransitionTo(OrderStatus next) {
    return switch (this) {
        case PENDING   -> next == CONFIRMED || next == CANCELLED;
        case CONFIRMED -> next == SHIPPED   || next == CANCELLED;
        case SHIPPED   -> next == DELIVERED;
        case DELIVERED, CANCELLED -> false;   // terminal — no outbound transitions
    };
}
```

Calling `order.transitionTo(invalidStatus)` throws `IllegalStateException`, which the `GlobalExceptionHandler` maps to HTTP 409 Conflict.

#### `Order` Entity

Key design choices:
- **UUID primary key** — generated by PostgreSQL (`gen_random_uuid()`), not the JVM. This avoids ID collision risk in distributed inserts.
- **`@Version` (optimistic locking)** — prevents two concurrent transactions from modifying the same order row simultaneously. A stale write throws `ObjectOptimisticLockingFailureException`.
- **`@OneToMany(cascade=ALL, orphanRemoval=true)`** on items — items exist only within an order's lifecycle.
- **`open-in-view: false`** — disables Open Session In View. In microservices, lazy loading outside a transaction is a bug, not a feature.
- **Flyway manages schema** — `ddl-auto: validate` means Hibernate only checks the schema against entities at startup; it never modifies the database.

#### Database Schema

**V1 — orders table:**
```sql
CREATE TABLE orders (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    customer_id     VARCHAR(255) NOT NULL,
    status          VARCHAR(50)  NOT NULL DEFAULT 'PENDING',
    total_amount    NUMERIC(19,2),
    version         BIGINT NOT NULL DEFAULT 0,   -- optimistic lock column
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_orders_customer_id ON orders(customer_id);
CREATE INDEX idx_orders_status      ON orders(status);
```

**V2 — order_items table:**
```sql
CREATE TABLE order_items (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id    UUID NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    sku_code    VARCHAR(255) NOT NULL,
    quantity    INT NOT NULL CHECK (quantity > 0),
    unit_price  NUMERIC(19,2) NOT NULL
);
```

### 7.2 Hexagonal Architecture

```
api/                   ← Adapter IN  (HTTP → Application)
  OrderController
  GlobalExceptionHandler
  dto/                 ← Request/Response records
  mapper/OrderMapper

application/           ← Core (no framework dependencies except @Service)
  OrderService         ← Orchestrates domain + ports
  port/
    OrderRepository    ← Interface (port out — data)
    OrderEventPublisher← Interface (port out — events)

domain/model/          ← Pure Java — no Spring, no JPA
  Order, OrderItem, OrderStatus

infrastructure/        ← Adapter OUT (Application → External Systems)
  persistence/
    JpaOrderRepository  ← implements OrderRepository, extends JpaRepository
  kafka/
    KafkaOrderEventPublisher ← implements OrderEventPublisher
```

**Why this separation matters:** You can swap PostgreSQL for MongoDB by writing a new `MongoOrderRepository`. You can swap Kafka for RabbitMQ by writing a new `RabbitOrderEventPublisher`. The `OrderService` and all domain logic are untouched.

### 7.3 `OrderService` — Application Logic

Every method is `@Transactional`. The pattern is:
1. Load/validate domain object
2. Mutate via domain method (e.g., `order.transitionTo(status)`)
3. Persist
4. Publish Kafka event **within the same transaction boundary**

The Kafka publish happens **after** the DB persist but **inside** the transaction. If the publish fails, the transaction rolls back. This is the _transactional outbox pattern_ simplified — a future upgrade path is Debezium CDC to guarantee delivery without the in-transaction publish.

```java
@Transactional
public OrderResponse createOrder(CreateOrderRequest request) {
    var order = new Order(request.customerId(), List.of());
    // ... build items ...
    var saved = orderRepository.save(order);           // 1. persist

    var event = new OrderCreatedEvent(/* ... */);
    eventPublisher.publish(TOPIC_CREATED, saved.getId().toString(), event);  // 2. publish

    return orderMapper.toResponse(saved);
}
```

### 7.4 REST API

| Method | Path | Status | Description |
|---|---|---|---|
| POST | `/api/v1/orders` | 201 + Location header | Create order |
| GET | `/api/v1/orders/{id}` | 200 / 404 | Get order by ID |
| GET | `/api/v1/orders` | 200 (paginated) | List all orders |
| PUT | `/api/v1/orders/{id}` | 200 / 404 / 409 | Update order status |
| DELETE | `/api/v1/orders/{id}` | 204 / 404 / 409 | Cancel order |
| GET | `/api/v1/orders/customer/{customerId}` | 200 | Orders for a customer |

**Validation:** `CreateOrderRequest` uses Bean Validation annotations (`@NotBlank`, `@NotEmpty`). Validation failures return 400 with a structured error body from `GlobalExceptionHandler`.

**Swagger UI:** Available at `http://localhost:8081/swagger-ui.html` when running directly (not via gateway).

### 7.5 Kafka Publisher

```java
// KafkaOrderEventPublisher
kafkaTemplate.send(MessageBuilder
    .withPayload(event)
    .setHeader(KafkaHeaders.TOPIC, topic)
    .setHeader(KafkaHeaders.KEY, key)          // orderId — ensures ordering per order
    .setHeader("X-Correlation-Id", event.correlationId())
    .setHeader("X-Event-Type", event.getClass().getSimpleName())
    .build());
```

- **Key = orderId** — Kafka guarantees message ordering within a partition. Using orderId as the key means all events for the same order always go to the same partition, preserving the sequence `created → updated → cancelled`.
- **Dead-letter queue** — `KafkaConfig` wires a `DefaultErrorHandler` with `DeadLetterPublishingRecoverer`. After 3 failed delivery attempts (`FixedBackOff(1000L, 2)`), the message is moved to `{topic}.dlq`.

---

## 8. Inventory Service

**Base package:** `com.superchain.inventory`  
**Port:** 8082 (external), 8080 (inside Docker network)  
**Database:** `inventorydb` + Redis

### 8.1 Domain Model

#### `InventoryItem`

Tracks stock for a single SKU:
- `totalQuantity` — physical stock received
- `reservedQuantity` — held for pending orders
- `availableQuantity` = `totalQuantity - reservedQuantity`
- `@Version` — optimistic locking prevents oversell under concurrent reservation attempts

Domain methods enforce invariants:
```java
public void reserve(int quantity) {
    if (availableQuantity < quantity)
        throw new IllegalStateException("Insufficient stock: " + skuCode);
    reservedQuantity  += quantity;
    availableQuantity -= quantity;
}

public void release(int quantity) {
    reservedQuantity  -= quantity;
    availableQuantity += quantity;
}
```

These mutate in memory. The service layer calls `save()` to persist.

#### `StockReservation`

Links an orderId + skuCode to a quantity and tracks its lifecycle:
- `ACTIVE` — stock is held for the order
- `RELEASED` — order cancelled; stock returned
- `CONSUMED` — order fulfilled; stock shipped

**Partial unique index** (enforced in Flyway migration):
```sql
CREATE UNIQUE INDEX uq_active_reservation
    ON stock_reservations (order_id, sku_code)
    WHERE status = 'ACTIVE';
```

This means only one ACTIVE reservation per order+SKU can exist in the database. Combined with the idempotency check in `InventoryService.reserveStock`, duplicate `OrderCreatedEvent` deliveries are harmless.

### 8.2 Port Interfaces

```java
// InventoryRepository — data access port
public interface InventoryRepository {
    Optional<InventoryItem>    findBySkuCode(String skuCode);
    InventoryItem              save(InventoryItem item);
    Optional<StockReservation> findActiveReservation(String orderId, String skuCode);
    List<StockReservation>     findReservationsByOrderId(String orderId, ReservationStatus status);
    StockReservation           saveReservation(StockReservation reservation);
    // ...
}

// InventoryCachePort — cache abstraction port
public interface InventoryCachePort {
    Optional<Integer> getAvailableStock(String skuCode);
    void putAvailableStock(String skuCode, int quantity);
    void evict(String skuCode);
}
```

The `InventoryCachePort` interface means the cache technology (Redis today) can be swapped without touching `InventoryService`.

### 8.3 `InventoryService` — Key Patterns

#### Idempotent Stock Reservation

```java
@Retryable(retryFor = ObjectOptimisticLockingFailureException.class,
           maxAttempts = 3, backoff = @Backoff(delay = 100))
public void reserveStock(String orderId, String skuCode, int quantity) {
    // Guard: if already reserved, this is a duplicate Kafka delivery — skip
    if (inventoryRepository.findActiveReservation(orderId, skuCode).isPresent()) {
        return;
    }
    // ... reserve stock, save, evict cache, publish event ...
}
```

Kafka delivers messages **at-least-once**. If the consumer crashes after processing but before committing the offset, the message is redelivered. The idempotency check makes the second delivery a no-op.

#### Optimistic Locking Retry

The `@Retryable` annotation (Spring Retry) retries the entire method up to 3 times with 100ms backoff if concurrent updates cause an `ObjectOptimisticLockingFailureException`. This handles the race condition where two Kafka messages for the same inventory item arrive at nearly the same time.

**Alternative considered:** `SELECT FOR UPDATE` (pessimistic locking) — provides stronger guarantees but reduces throughput under contention. Optimistic locking is preferred here because conflicts are rare and throughput matters more than per-transaction latency.

#### Cache-Aside Pattern

```java
public StockLevelResponse getStockLevel(String skuCode) {
    var cached = cachePort.getAvailableStock(skuCode);
    if (cached.isPresent()) {
        cacheHits.incrementAndGet();   // tracked for inventory.cache.hit.ratio metric
        // ... return response with cached value ...
    }
    cacheMisses.incrementAndGet();
    var item = findItemOrThrow(skuCode);
    cachePort.putAvailableStock(skuCode, item.getAvailableQuantity()); // populate cache
    return /* response */;
}
```

Cache **eviction** (not update) happens on every write (`reserveStock`, `releaseStock`, `adjustStock`). This prevents stale reads at the cost of one extra DB read on the next GET. The Redis TTL (5 minutes) provides a safety net.

#### Custom Micrometer Metric

```java
meterRegistry.gauge("inventory.cache.hit.ratio", this, service -> {
    long hits   = service.cacheHits.get();
    long misses = service.cacheMisses.get();
    long total  = hits + misses;
    return total == 0 ? 0.0 : (double) hits / total;
});
```

This gauge is scraped by Prometheus and displayed on the Grafana inventory dashboard.

### 8.4 Redis Cache Implementation

```java
// Key: "inventory:stock:{skuCode}"
// TTL: 5 minutes
// Serializer: StringRedisTemplate (stores as plain integer string)
```

`RedisInventoryCache` wraps `StringRedisTemplate` and catches all `RedisConnectionException` silently — a Redis outage degrades to reading from the database rather than taking the service down. This is the correct tradeoff for a cache layer.

### 8.5 Kafka Consumer

`OrderEventConsumer` listens on two topics using separate `@KafkaListener` methods (same `groupId = "inventory-service-group"`). It deserializes the message payload from JSON String → event record using `ObjectMapper`, then delegates to `InventoryService`.

**Why String deserialization instead of typed `DomainEvent`?** The Kafka producer (order-service) uses `JsonSerializer` with `spring.json.add.type.headers: false` to avoid coupling consumers to Java class names. Each consumer explicitly deserializes to the expected type using `ObjectMapper`. This is cleaner in a polyglot environment.

---

## 9. Notification Service

**Base package:** `com.superchain.notification`  
**Port:** 8083 (external), 8080 (inside Docker network)  
**Database:** `notificationdb` (persists sent notification records)

### 9.1 Design

The notification service is the simplest service by design — it is a pure consumer with no upstream producers. It demonstrates:
- `@Async` dispatch using Java 21 virtual threads
- Multi-topic Kafka listener with MDC correlation tracking
- Log-based "channel" implementations (email/SMS are simulated)

### 9.2 Event Handling Flow

```
Kafka → NotificationEventConsumer.onEvent()
            ├── deserialize JSON → DomainEvent record
            ├── MDC.put("correlationId", event.correlationId())
            └── dispatch to handler based on event type:
                    OrderCreatedHandler   → EMAIL "Order Confirmed"
                    OrderUpdatedHandler   → EMAIL "Order Status Update"
                    OrderCancelledHandler → EMAIL + SMS "Order Cancelled"
                    InventoryReservedHandler → internal log only
```

Each handler builds a `Notification` entity and calls `NotificationService.sendNotification()`, which:
1. Persists the notification to the database
2. Routes to the appropriate channel implementation (`EmailNotificationChannel`, `SmsNotificationChannel`)
3. The channel implementations log with a structured format — in production, these would call an email provider (SendGrid) or SMS gateway (Twilio)

### 9.3 Virtual Thread Executor

```java
// AsyncConfig
@Bean(name = "virtualThreadExecutor")
public Executor virtualThreadExecutor() {
    return Executors.newVirtualThreadPerTaskExecutor();
}
```

Virtual threads (Java 21 Project Loom) allow `@Async` methods to block on I/O (e.g., HTTP calls to email providers) without consuming platform threads. For the notification service this eliminates the need for reactive programming while maintaining high concurrency.

### 9.4 REST API

```
GET /api/v1/notifications?correlationId={orderId}  → all notifications for an order
GET /api/v1/notifications/{id}                     → single notification
```

The `correlationId` maps to the `orderId` — you can retrieve all notifications generated by a specific order lifecycle.

---

## 10. API Gateway

**Base package:** `com.superchain.gateway`  
**Port:** 8080 (all external traffic enters here)  
**Framework:** Spring Cloud Gateway (WebFlux — fully reactive, no Tomcat)

### 10.1 Why WebFlux?

The gateway is I/O-bound: it validates a JWT, checks Redis for rate limits, and proxies the request. These are all blocking waits. With WebFlux (Reactor/Netty), a small number of event loop threads handle thousands of concurrent connections without blocking. Spring MVC + virtual threads would also work here, but WebFlux is the idiomatic choice for a gateway.

### 10.2 JWT Validation

The gateway is the **only** service that validates JWTs. Once validated, it injects trust headers that downstream services accept unconditionally (because they are only reachable within the Docker/Kubernetes network).

```java
// JwtTokenValidator validates:
// 1. Algorithm = RS256 (asymmetric — compromised services can't forge tokens)
// 2. Signature (RSA public key loaded from JWT_PUBLIC_KEY env var via standard KeyFactory)
// 3. exp > now (not expired)
// 4. iss == "superchain"
// 5. aud contains "superchain-api"
//
// PEM parsing uses standard Java KeyFactory + X509EncodedKeySpec — no BouncyCastle dependency.
// The .env file stores the key as a single line with literal "\n" separators;
// the validator replaces them with real newlines before stripping PEM headers.
```

**Why RS256 vs HS256?** With HS256, any service that knows the secret can forge tokens. With RS256, only the issuer (which holds the private key) can sign tokens. Downstream services only need the public key to verify — they cannot mint new tokens even if compromised.

### 10.3 Request Filter Chain

```
Incoming request
       │
       ▼
RequestLoggingFilter (GlobalFilter — runs first)
  ─ record start time in exchange attributes
       │
       ▼
JwtAuthFilter (per-route GatewayFilter)
  ─ bypass /actuator/** and /api/v1/auth/**
  ─ extract Bearer token
  ─ validate RS256 JWT
  ─ on success: mutate request with X-User-Id, X-User-Roles, X-User-Email
  ─ on failure: return 401 JSON immediately
       │
       ▼
RequestRateLimiter (per-route, backed by Redis)
  ─ replenishRate=20 rps, burstCapacity=40
  ─ key = JWT subject (per-user limiting, not per-IP)
  ─ on limit exceeded: return 429
       │
       ▼
Route to upstream service (load balanced by K8s DNS in prod)
       │
       ▼
RequestLoggingFilter post-filter
  ─ log: "POST /api/v1/orders 201 47ms"
```

### 10.4 Routes

```java
// RouteConfig.java
return builder.routes()
    .route("order-service", r -> r
        .path("/api/v1/orders/**")
        .filters(f -> f
            .filter(jwtAuthFilter)
            .requestRateLimiter(c -> c
                .setRateLimiter(redisRateLimiter)
                .setKeyResolver(userKeyResolver)))  // custom bean — see below
        .uri("http://order-service:8080"))   // Docker DNS name
    // inventory-service: /api/v1/inventory/**
    // notification-service: /api/v1/notifications/**
    .build();
```

The rate-limiter key is resolved by a custom `userKeyResolver` bean (not `PrincipalNameKeyResolver`):

```java
@Bean
public KeyResolver userKeyResolver() {
    // JwtAuthFilter injects X-User-Id before the rate limiter runs.
    // Fall back to remote IP for unauthenticated paths (actuator).
    return exchange -> {
        String userId = exchange.getRequest().getHeaders().getFirst("X-User-Id");
        if (userId != null && !userId.isBlank()) return Mono.just(userId);
        String ip = exchange.getRequest().getRemoteAddress() != null
            ? exchange.getRequest().getRemoteAddress().getAddress().getHostAddress()
            : "anonymous";
        return Mono.just(ip);
    };
}
```

**Why not `PrincipalNameKeyResolver`?** That resolver reads `Authentication` from the Spring Security context. Because SuperChain uses a custom `JwtAuthFilter` (not Spring Security's built-in auth flow), no `Authentication` object is ever placed in the context, causing the resolver to return an empty `Mono` — which the rate limiter maps to a 403 Forbidden on **every** request.

### 10.5 Auth Bypass Paths

- `/actuator/**` — health/metrics endpoints must be reachable without a token (by Prometheus scraper, K8s probes)
- `/api/v1/auth/**` — reserved for a future authentication endpoint (token issuance)

---

## 11. Event-Driven Choreography

### Kafka Topics

| Topic | Producer | Consumer(s) | Purpose |
|---|---|---|---|
| `superchain.orders.created` | order-service | inventory-service, notification-service | Reserve stock, email confirmation |
| `superchain.orders.updated` | order-service | notification-service | Email status update |
| `superchain.orders.cancelled` | order-service | inventory-service, notification-service | Release stock, email/SMS notification |
| `superchain.inventory.reserved` | inventory-service | notification-service | Log reservation confirmation |
| `superchain.inventory.released` | inventory-service | notification-service | Log release confirmation |

Every topic has a corresponding `.dlq` dead-letter topic (e.g., `superchain.orders.created.dlq`).

### Kafka Configuration (KRaft Mode)

SuperChain uses Kafka in KRaft mode (no ZooKeeper). The Docker configuration uses:
- `KAFKA_PROCESS_ROLES: broker,controller` — single node acts as both
- `KAFKA_AUTO_CREATE_TOPICS_ENABLE: true` — topics are created on first publish
- `KAFKA_NUM_PARTITIONS: 3` — three partitions per topic for parallelism
- Two listeners: `PLAINTEXT://kafka:9092` (internal Docker), `PLAINTEXT_HOST://localhost:29092` (host access)

### Message Format

All events are serialized as JSON using Jackson. The producer sets `spring.json.add.type.headers: false` to avoid embedding Java class names in Kafka headers — this makes the event format language-neutral and avoids tight coupling.

### Dead-Letter Queue Pattern

```java
// KafkaConfig in each service
@Bean
public DefaultErrorHandler errorHandler(KafkaTemplate<String, String> kafkaTemplate) {
    var recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate,
        (record, ex) -> new TopicPartition(record.topic() + ".dlq", record.partition()));
    return new DefaultErrorHandler(recoverer, new FixedBackOff(1000L, 2));
    // 2 retries with 1s delay, then route to .dlq
}
```

Messages that fail after 3 attempts (initial + 2 retries) are moved to the `.dlq` topic with the original headers plus `kafka_dlt-exception-stacktrace` and `kafka_dlt-original-topic` headers attached.

### Choreography vs Orchestration

This project uses **choreography** — each service reacts independently to events without a central coordinator. 

**Advantages:**
- Services are fully decoupled — inventory-service doesn't know notification-service exists
- No single point of failure
- New consumers (e.g., a billing service) can subscribe to existing topics without changing producers

**Disadvantages:**
- Business flows span multiple services — distributed tracing is required to follow them (Zipkin handles this)
- Compensating transactions (sagas) are harder to reason about than imperative orchestration

---

## 12. Testing Strategy

SuperChain implements a three-layer test pyramid:

```
              ┌───────────────┐
              │   E2E Tests   │  ← Playwright — full Docker Compose stack
              │   (5 files)   │    Tests real HTTP flows through the gateway
              ├───────────────┤
              │  Integration  │  ← Testcontainers — real PG + Kafka + Redis
              │   Tests       │    Tests full Spring context with real I/O
              ├───────────────┤
              │  Unit Tests   │  ← JUnit 5 + Mockito — no I/O
              │   (fast)      │    Tests logic in isolation
              └───────────────┘
```

### 12.1 Unit Tests

**Tools:** JUnit 5, Mockito, AssertJ  
**Scope:** Domain model, service layer, controller layer (slice tests)  
**Run time:** < 30 seconds total

#### `OrderStatusTest` — Parametrized State Machine

```java
@ParameterizedTest(name = "{0} → {1} should be {2}")
@CsvSource({
    "PENDING,   CONFIRMED, true",
    "PENDING,   SHIPPED,   false",
    "DELIVERED, PENDING,   false",
    // 21 combinations covering every possible transition
})
void canTransitionTo(OrderStatus from, OrderStatus to, boolean expected) {
    assertThat(from.canTransitionTo(to)).isEqualTo(expected);
}
```

Every transition in the state machine is verified with a separate test case.

#### `OrderServiceTest` — Mockito

```java
@ExtendWith(MockitoExtension.class)
class OrderServiceTest {
    @Mock OrderRepository orderRepository;
    @Mock OrderEventPublisher eventPublisher;
    @InjectMocks OrderService orderService;

    @Test
    void createOrder_savesOrderAndPublishesEvent() {
        // Given: repository returns saved order
        when(orderRepository.save(any())).thenReturn(savedOrder);

        // When
        var response = orderService.createOrder(request);

        // Then: saved and event published
        verify(orderRepository).save(any(Order.class));
        verify(eventPublisher).publish(eq(TOPIC_CREATED), any(), any(OrderCreatedEvent.class));
    }
}
```

Mocking the ports (`OrderRepository`, `OrderEventPublisher`) means the test is purely about `OrderService` logic — no database, no Kafka.

### 12.2 Integration Tests

**Tools:** Spring Boot Test, Testcontainers, JUnit 5  
**Scope:** Full Spring ApplicationContext with real PostgreSQL + Kafka (+ Redis for inventory)  
**Run time:** 2–4 minutes (container startup dominates)  
**Naming convention:** `*IntegrationTest.java` — picked up by Failsafe plugin, excluded from Surefire

#### `AbstractIntegrationTest` — Common Base

```java
@SpringBootTest(webEnvironment = RANDOM_PORT)
@Testcontainers
abstract class AbstractIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres =
        new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    static KafkaContainer kafka =
        new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.7.0"));

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
    }
}
```

Containers are `static` — they start once per test class, not once per test method. This keeps test runtime acceptable.

#### `OrderIntegrationTest` — Kafka Event Verification

```java
@Test
void createOrder_returns201_andPublishesOrderCreatedEvent() throws Exception {
    // Post via TestRestTemplate (full HTTP round-trip through the running server)
    var response = restTemplate.postForEntity("/api/v1/orders", request, OrderResponse.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);

    // Create an in-test Kafka consumer and poll until the event appears
    var records = pollUntilFound("superchain.orders.created", orderId, 10 /*seconds*/);
    assertThat(records).isNotEmpty();

    var event = objectMapper.readValue(records.get(0).value(), OrderCreatedEvent.class);
    assertThat(event.orderId()).isEqualTo(orderId);
}
```

The `pollUntilFound` helper loop-polls the Kafka topic with a deadline — it handles the asynchronous nature of Kafka without arbitrary `Thread.sleep()`.

### 12.3 E2E Tests (Playwright)

**Location:** [`e2e-tests/`](e2e-tests/)  
**Scope:** Full Docker Compose stack, testing through the API Gateway  
**Language:** TypeScript

#### JWT Setup (`global-setup.ts`)

Before any test runs, `global-setup.ts`:

1. Generates a valid RS256 JWT and places it in `process.env.TEST_JWT_TOKEN`:

```typescript
// Loads private key from TEST_JWT_PRIVATE_KEY env var or keys/dev-private.pem
const token = jwt.sign(
  { sub: "test-user-001", email: "test@superchain.com",
    roles: ["ROLE_USER", "ROLE_ADMIN"],
    iss: "superchain", aud: "superchain-api" },
  privateKey,
  { algorithm: "RS256", expiresIn: "1h" }
);
process.env.TEST_JWT_TOKEN = token;
```

2. Seeds shared inventory SKUs so the inventory Kafka consumer can process order-flow events without hitting 404 errors:

```typescript
// Ensures SKU-E2E-WIDGET, SKU-RATE-LIMIT, etc. exist in inventory DB.
// Without this, order-flow test events cause the consumer to retry 3× per message,
// building a backlog that delays subsequent inventory tests.
for (const item of sharedSkus) {
  await fetch(`${baseURL}/api/v1/inventory`, { method: 'POST', body: JSON.stringify(item), ... });
}
```

`playwright.config.ts` adds the token to every request's `Authorization` header via `extraHTTPHeaders`.

#### Test Files

| File | What it tests | Notes |
|---|---|---|
| `order-flow.spec.ts` | Full lifecycle (PENDING→CONFIRMED→SHIPPED→DELIVERED), cancel, 409 on bad transition | — |
| `inventory-flow.spec.ts` | Stock reserved after order (async poll), released after cancel, cache-aside | `test.describe.configure({ mode: 'serial' })` — prevents concurrent Kafka load |
| `notification-flow.spec.ts` | Notifications created for order lifecycle events | Also serial mode |
| `auth.spec.ts` | Missing/invalid/expired JWT → 401, valid JWT → 200/429, actuator without JWT → 200 | 429 = auth succeeded, rate limiter triggered |
| `rate-limit.spec.ts` | 50 parallel requests → at least one 429 | Uses a dedicated `rate-limit-test-user` JWT to avoid depleting the shared test user's rate-limiter bucket |

#### Async Assertions with `expect.poll`

Kafka consumers are asynchronous — events are not processed instantly. Playwright's `expect.poll` retries an assertion until it passes or times out:

```typescript
await expect.poll(async () => {
    const res = await request.get(`/api/v1/inventory/${sku}/reservations`);
    const body = await res.json();
    return body.length;
}, { timeout: 20_000 }).toBeGreaterThan(0);
```

This is far more robust than `await page.waitForTimeout(5000)`.

---

## 13. Docker & Local Infrastructure

### `docker-compose.infra.yml` — Infrastructure Stack

Starts 8 containers:
- `postgres-order` — Port 5432, `orderdb`
- `postgres-inventory` — Port 5433, `inventorydb`
- `postgres-notification` — Port 5434, `notificationdb`
- `redis` — Port 6379, `allkeys-lru` eviction, 256mb max memory
- `kafka` — Port 9092 (internal), 29092 (host), KRaft mode (no ZooKeeper), 3 partitions per topic
- `zipkin` — Port 9411
- `prometheus` — Port 9090, mounts `monitoring/prometheus/`
- `grafana` — Host port **3001** → container 3000 (mapped to avoid conflicts with other local services), mounts `monitoring/grafana/provisioning/` + dashboards

All containers share the `superchain-net` bridge network. Services reference each other by container name (e.g., `kafka:9092`).

All stateful containers (postgres, redis, kafka, prometheus, grafana) mount named volumes — data survives `docker compose restart`.

### `docker-compose.yml` — Full Stack

Adds the 4 Java services on top of the infra stack. Each service:
- Builds from its local `Dockerfile` (multi-stage: JDK builder → JRE runtime)
- Declares `depends_on` with `condition: service_healthy` — waits for infra health checks
- Passes env vars from the `.env` file
- Exposes the mapped port

### Dockerfile Pattern

Each service uses a **two-stage multi-module build** with the build context set to the **repo root** (not the service subdirectory). This is required because the parent `pom.xml` and `shared-lib` sources must be on the builder's classpath.

```dockerfile
# Stage 1: Build (repo root is the Docker build context)
FROM maven:3.9-eclipse-temurin-21-alpine AS builder
WORKDIR /build

# Copy all POMs first — allows Docker layer caching for dependency resolution
COPY pom.xml .
COPY shared-lib/pom.xml shared-lib/pom.xml
COPY api-gateway/pom.xml api-gateway/pom.xml
# ... other service POMs ...

# Download dependencies (cached layer — only re-runs when POMs change)
RUN --mount=type=cache,target=/root/.m2 \
    mvn -ntp dependency:go-offline -pl api-gateway -am -q

# Copy source and build
COPY shared-lib/src shared-lib/src
COPY api-gateway/src api-gateway/src
RUN --mount=type=cache,target=/root/.m2 \
    mvn -ntp package -DskipTests -pl api-gateway -am

# Stage 2: Runtime
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S appgroup && adduser -S appuser -G appgroup
WORKDIR /app
COPY --from=builder /build/api-gateway/target/*.jar app.jar
RUN chown appuser:appgroup app.jar
USER appuser
EXPOSE 8080

ENTRYPOINT ["java",
  "-XX:+UseZGC",
  "-XX:MaxRAMPercentage=75.0",
  "-Dspring.threads.virtual.enabled=true",
  "-jar", "app.jar"]
```

`docker-compose.yml` sets `context: .` (repo root) for all four services and passes the per-service `dockerfile:` path:
```yaml
api-gateway:
  build:
    context: .
    dockerfile: api-gateway/Dockerfile
```

**Why repo root as build context?** The parent `pom.xml` and `shared-lib` must be visible to Maven during the build. Per-service build contexts would exclude them, causing a "Non-resolvable parent POM" error.

**ZGC** is chosen over G1GC because it provides consistent sub-millisecond GC pause times regardless of heap size — critical for a gateway that needs predictable latency. `-XX:MaxRAMPercentage=75.0` sets the JVM heap to 75% of the container memory limit, leaving headroom for metaspace, thread stacks, and NIO buffers.

---

## 14. Kubernetes & Helm

### Raw Manifests (`k8s/`)

Used for direct `kubectl apply` in environments where Helm is not available. Each service has:
- `namespace.yaml` — `namespace: superchain`
- `deployment.yaml` — 2 replicas, RollingUpdate (maxSurge=1, maxUnavailable=0)
- `service.yaml` — ClusterIP, port 80 → 8080
- `configmap.yaml` — Kafka bootstrap servers, Zipkin endpoint, log level
- `secret.yaml` — Database URL/credentials, JWT public key (base64-encoded placeholders)

#### Deployment Health Probes

```yaml
livenessProbe:
  httpGet: { path: /actuator/health/liveness, port: 8080 }
  initialDelaySeconds: 60   # JVM startup + Spring context init
  periodSeconds: 10

readinessProbe:
  httpGet: { path: /actuator/health/readiness, port: 8080 }
  initialDelaySeconds: 30
  periodSeconds: 5
```

Spring Boot Actuator exposes separate `/liveness` and `/readiness` probes:
- **Liveness** — "Is the JVM alive?" Failing this restarts the container.
- **Readiness** — "Is the service ready to receive traffic?" Failing this removes it from load balancing without restarting.

**Why different delays?** The JVM takes 30–60s to start (JIT warmup, Spring context, Flyway migrations). The initial delay prevents Kubernetes from killing the pod before it's had a chance to start.

#### Resource Requests vs Limits

```yaml
resources:
  requests:
    cpu: 250m    # Guaranteed — used for scheduling
    memory: 512Mi
  limits:
    cpu: 500m    # Throttled if exceeded (CPU burst allowed)
    memory: 1Gi  # OOMKilled if exceeded (no swap in K8s)
```

**Requests** affect scheduling — Kubernetes places pods on nodes with sufficient available capacity.  
**Limits** affect runtime — CPU limits throttle, memory limits OOMKill.

For JVM workloads, set memory limit significantly above the JVM heap (`-Xmx`) because the JVM also uses native memory (metaspace, thread stacks, NIO buffers).

### Helm Chart (`helm/superchain/`)

The Helm chart parameterizes all Kubernetes resources with values from `values.yaml`.

```bash
# Install to dev
helm install superchain ./helm/superchain \
  --namespace superchain --create-namespace \
  --values helm/superchain/values-dev.yaml

# Upgrade with new image tag (CI/CD pattern)
helm upgrade --install superchain ./helm/superchain \
  --namespace superchain \
  --values helm/superchain/values-prod.yaml \
  --set image.tag=$GITHUB_SHA \
  --wait --timeout 5m --atomic
```

The `--atomic` flag rolls back automatically if any resource fails to become healthy within the timeout.

#### Values Hierarchy

```
values.yaml          ← base defaults (replicaCount=2, standard resources)
    ↓ override with
values-dev.yaml      ← replicaCount=1, halved resources, DEBUG logging
    ↓ or override with
values-prod.yaml     ← replicaCount=3, doubled resources, HPA enabled
```

#### Horizontal Pod Autoscaler

In prod values (`autoscaling.enabled: true`), a `HorizontalPodAutoscaler` is created for all 4 services with `targetCPUUtilizationPercentage: 70`. Kubernetes scales replicas between 2 and 10 to maintain CPU usage at 70%.

---

## 15. Observability

SuperChain implements the **Three Pillars of Observability**: metrics, logs, and traces.

### 15.1 Metrics (Prometheus + Grafana)

All services expose `GET /actuator/prometheus` which Prometheus scrapes every 15 seconds.

**Auto-configured metrics include:**
- `http_server_requests_seconds` — HTTP request rate, duration, status code histogram
- `jvm_memory_used_bytes` / `jvm_memory_max_bytes` — heap and non-heap
- `hikaricp_connections_active` — DB connection pool utilization
- `kafka_consumer_fetch_manager_records_lag` — consumer lag per topic/partition

**Custom metrics:**
- `inventory.cache.hit.ratio` (Gauge) — Redis cache effectiveness, computed from internal `AtomicLong` hit/miss counters

**Grafana Dashboards** (auto-provisioned from `monitoring/grafana/dashboards/`):
- `superchain-overview.json` — health status (stat), request rate (timeseries), 5xx error rate, Kafka consumer lag
- `order-service.json` — orders per minute, status distribution pie chart, P95/P50 latency, DB connections
- `inventory-service.json` — cache hit ratio gauge, reservation rate, available stock by SKU table, optimistic lock retries

### 15.2 Distributed Tracing (Zipkin)

Every service includes `micrometer-tracing-bridge-brave` and `zipkin-reporter-brave`. This auto-instruments all HTTP requests and Kafka messages with trace/span IDs.

The logging pattern includes trace context:
```
2024-01-15 10:23:45.123 [http-virtual-thread-1] [abc123def456,7890ab12cd34] INFO  OrderService - Creating order for customer-001
```

Format: `[traceId,spanId]` — the `traceId` is consistent across the entire request chain (gateway → order-service → Kafka → inventory-service → notification-service), allowing you to reconstruct the full distributed trace in Zipkin.

Zipkin UI at `http://localhost:9411` shows the complete call graph with timing.

### 15.3 Structured Logging

MDC (Mapped Diagnostic Context) enriches every log line with contextual fields:
- `traceId`, `spanId` — auto-injected by Micrometer Tracing
- `correlationId` — manually set in Kafka consumers (`MDC.put("correlationId", event.correlationId())`)
- `orderId` — set in Kafka consumers for business correlation

In production, logs would be shipped to an ELK stack or Grafana Loki. The structured JSON format allows filtering by `correlationId` to trace a business transaction across all services.

### 15.4 Alert Rules (`monitoring/prometheus/alerts.yml`)

| Alert | Condition | Severity | Action |
|---|---|---|---|
| `ServiceDown` | `up == 0` for 1m | critical | Pod restart / on-call page |
| `HighErrorRate` | 5xx rate > 5% for 2m | warning | Investigate logs/traces |
| `HighLatencyP95` | P95 > 2s for 5m | warning | Profile + scale |
| `KafkaConsumerLag` | Lag > 1000 for 5m | warning | Scale consumers / check DLQ |
| `KafkaConsumerLagCritical` | Lag > 10000 for 2m | critical | Consumers likely stuck |
| `InventoryCacheHitRatioLow` | Hit ratio < 10% for 5m | warning | Check Redis connectivity |
| `JvmMemoryPressure` | Heap > 85% for 5m | warning | Increase memory limit / check for leaks |

---

## 16. CI/CD Pipeline

### CI Workflow (`.github/workflows/ci.yml`)

**Triggers:** Push to `main`/`develop`, PR to `main`

```
Job: build-and-test
├── Checkout + Java 21 setup (Maven cache)
├── Build shared-lib (install to local repo)
├── Unit tests — all 4 modules
├── Integration tests — order/inventory/notification (Testcontainers)
├── Build Docker images
├── Start docker compose + wait 60s
├── Run Playwright E2E tests
├── Upload Playwright HTML report (artifact, 7 days)
└── Publish JUnit XML results (dorny/test-reporter)

Job: docker-push (only on main push, needs build-and-test)
├── Build Maven artifacts (skip tests)
├── Docker login to ghcr.io (GITHUB_TOKEN)
└── Tag and push: :latest + :{SHA}
    ├── superchain-api-gateway
    ├── superchain-order-service
    ├── superchain-inventory-service
    └── superchain-notification-service
```

### CD Workflow (`.github/workflows/cd.yml`)

**Trigger:** `workflow_run` event when CI completes successfully on `main`

```
Job: deploy-staging
├── Setup Helm + kubectl
├── Configure KUBECONFIG from secret
├── helm upgrade --install (values-dev.yaml, image.tag={CI SHA})
│   --wait --timeout 5m --atomic (rollback on failure)
├── Verify all 4 deployments rolled out
└── On failure: helm rollback
```

This pattern ensures only code that passed all tests is deployed to staging.

### Dependabot

Weekly automated PRs for:
- Maven dependencies (`/`)
- npm dependencies (`/e2e-tests`)
- Docker base images
- GitHub Actions versions

---

## 17. Key Architectural Patterns Explained

This section documents the architectural decisions made in SuperChain and the reasoning behind each — useful for architect-level interview discussions.

### Hexagonal Architecture (Ports and Adapters)

**What it is:** The core domain and application logic have zero dependencies on frameworks or infrastructure. Ports are Java interfaces. Adapters implement those ports.

**Why it matters:** You can test `OrderService` with `Mockito` mocks — no database, no Kafka. You can swap PostgreSQL for Cassandra by writing a `CassandraOrderRepository` that implements `OrderRepository`. The domain is stable; infrastructure is replaceable.

**In SuperChain:** Each service has `application/port/` interfaces and `infrastructure/` adapters. See `InventoryRepository` vs `InventoryRepositoryImpl`.

### Transactional Outbox Pattern (Partial)

**What it is:** Publishing a Kafka event inside the same database transaction as the state change. If the transaction rolls back, the event is not published.

**Current implementation:** `@Transactional` methods in `OrderService` and `InventoryService` call `eventPublisher.publish()` after `repository.save()`. If the Kafka publish throws, the Spring `@Transactional` rolls back the DB change.

**Known limitation:** If the publish succeeds but the JVM crashes before the transaction commits, the DB change is rolled back but the Kafka message was already sent — an inconsistency. The full solution is the **Debezium CDC (Change Data Capture)** pattern: write events to an `outbox` table, and Debezium tails the PostgreSQL WAL to publish them to Kafka.

### Optimistic Locking vs Pessimistic Locking

**Optimistic:** `@Version` column incremented on every update. If two transactions read the same row (same version) and both try to update, the second one fails with `ObjectOptimisticLockingFailureException`. Spring Retry retries up to 3 times.

**Pessimistic:** `SELECT ... FOR UPDATE` — database-level row lock held for the duration of the transaction. No exceptions; the second transaction blocks until the first completes.

**SuperChain uses optimistic locking because:** Inventory updates are infrequent per SKU in the expected workload. Optimistic locking has zero overhead when there are no conflicts, which is the common case. Pessimistic locking reduces throughput even when no conflict occurs.

### Idempotent Kafka Consumers

Kafka delivers messages **at-least-once**. A consumer can receive the same message twice (after a rebalance, after a crash before offset commit).

**SuperChain's approach:** Before reserving stock, check if an `ACTIVE` reservation already exists for `(orderId, skuCode)`. If yes, skip. Combined with the partial unique index on the database, duplicate reservations are impossible.

### Cache-Aside Pattern

**What it is:** Application code manages the cache manually. On read: check cache → if miss, read DB → populate cache. On write: update DB → evict cache (not update cache — avoids stale data from race conditions).

**Why evict instead of update?** If you update the cache on write, you risk a race: Thread A reads from DB (stale value), Thread B writes new value to DB and cache, Thread A overwrites the cache with the stale value. Eviction-on-write avoids this at the cost of one extra DB read after each write.

### RS256 JWT Authentication

**Token structure:** `header.payload.signature` — the signature is computed over `header.payload` using the private RSA key. Only the issuer can sign. Anyone with the public key can verify.

**Trust boundary:** The API Gateway is the trust boundary. It validates the JWT and injects `X-User-Id`/`X-User-Roles` headers. Downstream services trust these headers because in Kubernetes, only traffic that has passed through the gateway can set them (network policy enforcement).

**mTLS upgrade path:** For stronger internal trust, implement mutual TLS between the gateway and downstream services. With mTLS, downstream services can cryptographically verify that the caller is the gateway, not a rogue process inside the cluster.

### Virtual Threads (Java 21 Project Loom)

Traditional Spring MVC uses one platform thread per HTTP request. With `spring.threads.virtual.enabled=true`, Spring Boot 3.2+ maps each request to a virtual thread. Virtual threads are cheap — you can have millions of them. They park (not block platform threads) on I/O.

**Impact in SuperChain:**
- Order service, inventory service, notification service can handle many concurrent requests without a large platform thread pool
- HikariCP pool-size=20 becomes the bottleneck (DB connections), not threads — this is correct
- Async notification dispatch uses `Executors.newVirtualThreadPerTaskExecutor()` — each notification runs on its own virtual thread without a fixed-size executor pool

### Kafka Partitioning and Message Ordering

Kafka guarantees ordering within a partition, not across partitions. SuperChain uses `orderId` as the message key:

```java
kafkaTemplate.send(MessageBuilder
    .withPayload(event)
    .setHeader(KafkaHeaders.KEY, orderId)
    .build());
```

Kafka routes all messages with the same key to the same partition. This means all events for a given order are always processed in order by the consumer: `created` → `updated` → `cancelled`. Without this, a consumer might process `cancelled` before `created` and fail to find the reservation to release.

---

## 18. Common Development Workflows

### Adding a New Event Type

1. Add a new `record` in `shared-lib/src/main/java/com/superchain/shared/events/` that implements `DomainEvent`
2. Add it to the `permits` clause of `DomainEvent.java` — the sealed interface
3. Run `mvn install -pl shared-lib` — services that do `switch (event)` will now fail to compile until they handle the new type. This is intentional.
4. Update consumers in `NotificationEventConsumer` (and any other service consuming the event)
5. Update the producer service to publish the new event

### Adding a New API Endpoint

1. Add the method to the `OrderController` (or relevant controller)
2. Add corresponding service method to `OrderService`
3. If new data access is needed, add to the `OrderRepository` port interface and implement in `JpaOrderRepository`
4. Add unit test to `OrderServiceTest`
5. Add integration test to `OrderIntegrationTest`
6. Add E2E test to `e2e-tests/tests/order-flow.spec.ts`

### Running Integration Tests for a Single Service

```bash
# Only run inventory-service integration tests
mvn verify -pl inventory-service -P integration-tests

# With verbose Testcontainers logs (useful for debugging container startup)
mvn verify -pl order-service -P integration-tests -Dtestcontainers.logging.level=INFO
```

### Inspecting Kafka Topics Locally

```bash
# List topics
docker exec superchain-kafka kafka-topics --bootstrap-server localhost:9092 --list

# Consume from the beginning of a topic
docker exec superchain-kafka kafka-console-consumer \
  --bootstrap-server localhost:9092 \
  --topic superchain.orders.created \
  --from-beginning

# Check consumer group lag
docker exec superchain-kafka kafka-consumer-groups \
  --bootstrap-server localhost:9092 \
  --describe --group inventory-service-group
```

### Checking Redis Cache State

```bash
# Connect to Redis CLI
docker exec -it superchain-redis redis-cli

# Check all inventory cache keys
KEYS inventory:stock:*

# Get a specific key's value and TTL
GET inventory:stock:SKU-WIDGET
TTL inventory:stock:SKU-WIDGET
```

### Generating a Test JWT

```bash
# Using the dev private key (requires openssl and jq or similar)
cd e2e-tests
TEST_JWT_PRIVATE_KEY_FILE=../keys/dev-private.pem npx ts-node global-setup.ts
```

Or run the Playwright global setup standalone to print the generated token.

### Accessing Swagger UI

```bash
# Order service (run directly on :8081, bypasses gateway auth)
open http://localhost:8081/swagger-ui.html

# Inventory service
open http://localhost:8082/swagger-ui.html

# Via gateway (requires Authorization header — use browser extension or curl)
curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/v1/orders
```

---

## 19. Troubleshooting

### Service fails to start: "Flyway migration failed"

Flyway runs on startup and validates the schema. Common causes:
1. **PostgreSQL not ready** — health check depends on `pg_isready`. If the service started before the DB health check passed, wait and retry.
2. **Corrupted migration history** — if you modified an already-applied migration file, Flyway rejects it. Reset the DB: `docker compose rm -f -v postgres-order && docker compose up postgres-order`.
3. **Wrong database credentials** — check env vars match the PostgreSQL container's `POSTGRES_USER`/`POSTGRES_PASSWORD`.

### Kafka consumer is not receiving messages

```bash
# Check if the topic exists
docker exec superchain-kafka kafka-topics --bootstrap-server localhost:9092 --list | grep orders.created

# Check consumer group lag (should decrease over time)
docker exec superchain-kafka kafka-consumer-groups \
  --bootstrap-server localhost:9092 \
  --describe --group inventory-service-group

# Check if messages are on the DLQ (indicates repeated failures)
docker exec superchain-kafka kafka-console-consumer \
  --bootstrap-server localhost:9092 \
  --topic superchain.orders.created.dlq \
  --from-beginning
```

### 429 Rate Limit in E2E tests unexpectedly

The gateway rate limiter uses Redis. If Redis is down, the rate limiter may reject all traffic. Check:
```bash
docker logs superchain-redis
curl http://localhost:8080/actuator/health | jq '.components.redis'
```

### Integration tests fail with "Could not create container"

Testcontainers requires Docker. On CI, ensure `DOCKER_HOST=unix:///var/run/docker.sock` is set. On Windows WSL2, ensure Docker Desktop is running and the WSL integration is enabled.

### JWT validation fails (401 on all requests)

Common causes:
1. **Key mismatch** — the JWT was signed with a different private key than the public key loaded by the gateway. Re-run `scripts/generate-keys.sh` and restart the gateway with the new `JWT_PUBLIC_KEY`.
2. **Expired token** — E2E test JWT expires 1 hour after generation. Re-run `global-setup.ts`.
3. **Wrong issuer/audience** — JWT must have `iss: "superchain"` and `aud: "superchain-api"`.

### Grafana shows "No data" on dashboards

1. **Prometheus can't reach services** — check that services expose `/actuator/prometheus` and that `prometheus.yml` has the correct target addresses (use container names, not `localhost`).
2. **Metrics not yet scraped** — wait one scrape interval (15 seconds) after starting services.
3. **Time range** — ensure the Grafana time picker is set to "Last 1 hour" or similar, not a future date.

### `ObjectOptimisticLockingFailureException` in logs

This is expected under load — the `@Retryable` in `InventoryService` handles it. If you see it in logs repeatedly without recovery, increase `maxAttempts` or investigate why contention is so high (check if a Kafka consumer is replaying a large backlog rapidly).

### `GET /api/v1/orders` returns 500 — `StackOverflowError`

**Root cause:** `JpaOrderRepository` had a `default findAll(Pageable)` override that called `findAll(pageable)` — itself — causing infinite recursion. This is fixed: the override is removed and `JpaRepository`'s Spring Data implementation is used directly. If you see this error after a code change, check for any `default` method in a JPA repository interface that delegates to a method of the same name.

### Inventory consumer stuck — all messages going to DLQ

**Symptom:** `inventory-service` logs show `404 NOT_FOUND "Inventory item not found: SKU-XYZ"` for every Kafka message. Consumer lag grows. Reservations are never created.

**Root cause:** Order-flow operations (including E2E tests) create orders referencing SKUs that don't exist in the inventory database. The consumer throws 404 on each message, retries 3×, then sends to DLQ — but if many such messages are queued, the consumer group backlogs for tens of seconds.

**Fix in E2E tests:** `global-setup.ts` pre-seeds all SKUs used by order-flow tests (`SKU-E2E-WIDGET`, `SKU-RATE-LIMIT`, etc.) before any test runs. If you add a new SKU to order-flow tests, add it to the seed list in `global-setup.ts`.

**Fix in production:** Always ensure inventory items exist before orders referencing them are created. Consider adding a cross-service validation step or an `InventoryItemNotFoundEvent` that notifies order-service to cancel the order gracefully.

### `BouncyCastle` / `NoClassDefFoundError: JcaPEMKeyConverter` at startup

**Root cause:** Nimbus JOSE+JWT's `RSAKey.parseFromPEMEncodedObjects()` requires BouncyCastle at runtime, which is not on the classpath. This is fixed: `JwtTokenValidator` now uses the standard Java `KeyFactory` + `X509EncodedKeySpec` to load the RSA public key directly from the PEM base64 content. BouncyCastle is not needed because `openssl rsa -pubout` produces X.509/SubjectPublicKeyInfo format, which Java's built-in `RSA` `KeyFactory` natively understands.

### E2E tests: Playwright `expect.poll` times out on inventory/notification tests

**Root cause:** These tests wait for Kafka-driven side effects (reservations, notifications). If 5 Playwright workers all create orders simultaneously, the Kafka consumer group is flooded with events; individual messages can be delayed past the poll timeout.

**Fix applied:** `inventory-flow.spec.ts` and `notification-flow.spec.ts` use `test.describe.configure({ mode: 'serial' })` to run their tests one at a time within the describe block, preventing concurrent event storms. Timeouts for Kafka-dependent polls are set to 30 seconds.

### E2E rate-limit test depletes rate limiter for other tests

**Symptom:** Tests that run after `rate-limit.spec.ts` get 429 responses on their first API call, causing unexpected parse errors or assertion failures.

**Fix applied:** `rate-limit.spec.ts` signs a fresh JWT with `sub: "rate-limit-test-user"` at runtime. The rate limiter uses `X-User-Id` (injected from the JWT sub) as the bucket key, so this test's 50-request burst hits an isolated bucket that doesn't affect the `test-user-001` bucket used by all other tests.

---

## Summary — Architecture Decision Record (Quick Reference)

| Decision | Choice | Rationale |
|---|---|---|
| Service architecture | Hexagonal / Ports & Adapters | Testability, replaceability of infrastructure |
| Event delivery | Kafka choreography | Decoupling, independent scaling, no SPOF |
| Schema management | Flyway | Versioned, repeatable, safe for production |
| Concurrency control | Optimistic locking (`@Version`) | Better throughput than pessimistic when conflicts are rare |
| Cache strategy | Cache-aside + evict-on-write | Avoids stale cache race conditions |
| JWT algorithm | RS256 (asymmetric) | Downstream services can't forge tokens |
| Threading model | Java 21 virtual threads | High concurrency without reactive complexity |
| GC algorithm | ZGC | Sub-millisecond pauses at any heap size |
| Test infrastructure | Testcontainers | Real databases/brokers in tests, no mocking of I/O |
| E2E test tool | Playwright TypeScript | Async-first, `expect.poll` for Kafka latency |
| Deployment | Helm charts | Parameterized config across dev/prod environments |

---

*Generated for SuperChain v1.0.0-SNAPSHOT. Base package: `com.superchain`. Author: Chamikara Amila.*
