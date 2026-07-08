# Shoppy — Event-Driven Microservices E-Commerce Backend

A production-style e-commerce backend built with **Java 21, Spring Boot 3, and Apache Kafka**, demonstrating event-driven architecture, the saga pattern with compensating transactions, the transactional outbox pattern, and full observability.

> **Status:** Runnable local MVP — core services, Kafka checkout saga, Docker infrastructure, and gateway are implemented. Observability and automated test polish remain on the roadmap.

---

## Architecture

```mermaid
flowchart LR
    Client([Client]) --> GW[API Gateway :8080]

    GW --> USR[User Service :8081]
    GW --> PRD[Product Service :8082]
    GW --> CRT[Cart Service :8083]
    GW --> ORD[Order Service :8084]

    USR --- UDB[(PostgreSQL)]
    PRD --- PDB[(PostgreSQL)]
    CRT --- RDS[(Redis)]
    ORD --- ODB[(PostgreSQL)]
    INV[Inventory Service :8085] --- IDB[(PostgreSQL)]

    ORD <-->|events| K{{Kafka}}
    INV <-->|events| K
    PAY[Payment Service :8086] <-->|events| K
    K -->|events| NTF[Notification Service :8087]
```

**Communication styles**

- **Synchronous REST** through the API Gateway for reads and simple writes (browse products, manage cart, register/login).
- **Asynchronous events** over Kafka for the checkout flow, so no service blocks on another and failures are handled with compensating actions instead of cascading errors.

---

## Services

| Service | Port | Datastore | Responsibility |
|---|---|---|---|
| API Gateway | 8080 | — | Routing, JWT validation, rate limiting |
| User Service | 8081 | PostgreSQL | Registration, login, JWT issuance |
| Product Service | 8082 | PostgreSQL | Product catalog CRUD, search, pagination |
| Cart Service | 8083 | Redis | Per-user cart with TTL (polyglot persistence: Redis chosen for low-latency, ephemeral data) |
| Order Service | 8084 | PostgreSQL | Order lifecycle, saga coordination via events, transactional outbox |
| Inventory Service | 8085 | PostgreSQL | Stock levels, reservation & release |
| Payment Service | 8086 | PostgreSQL | Mock payment processing (deterministic success/failure for demos) |
| Notification Service | 8087 | — | Consumes order outcomome events, sends (mock) emails |

Each service owns its database exclusively — **no shared tables, no cross-service joins**. All cross-service data flow happens via REST or events.

---

## REST API (v1)

### User Service
| Method | Path | Description |
|---|---|---|
| POST | `/api/users/register` | Create account (bcrypt-hashed password) |
| POST | `/api/users/login` | Authenticate, returns JWT |
| GET | `/api/users/me` | Current user profile (JWT required) |

### Product Service
| Method | Path | Description |
|---|---|---|
| GET | `/api/products` | List products (pagination, sorting, search query param) |
| GET | `/api/products/{id}` | Product detail |
| POST | `/api/products` | Create product (admin) |
| PUT | `/api/products/{id}` | Update product (admin) |
| DELETE | `/api/products/{id}` | Delete product (admin) |

### Cart Service
| Method | Path | Description |
|---|---|---|
| GET | `/api/cart` | View current user's cart |
| POST | `/api/cart/items` | Add item `{productId, quantity}` |
| PUT | `/api/cart/items/{productId}` | Update quantity |
| DELETE | `/api/cart/items/{productId}` | Remove item |
| DELETE | `/api/cart` | Clear cart |

### Order Service
| Method | Path | Description |
|---|---|---|
| POST | `/api/orders` | Create order from current cart → starts checkout saga |
| GET | `/api/orders` | List current user's orders |
| GET | `/api/orders/{id}` | Order detail with status history |

Auth: all endpoints except register/login and product reads require a `Bearer` JWT. Services validate the token signature locally using a shared public key (stateless auth — no call to User Service on every request).

---

## Event Contracts

All events share a common envelope. Payloads are JSON. Topics are partitioned by `orderId` so events for one order are processed in order.

```json
{
  "eventId": "uuid — unique per event, used for idempotency",
  "eventType": "order.created",
  "occurredAt": "2026-07-06T12:00:00Z",
  "correlationId": "uuid — same across one checkout saga, used for tracing",
  "payload": { }
}
```

| Topic | Event Type | Producer | Consumers | Payload (key fields) |
|---|---|---|---|---|
| `order.events` | `order.created` | Order | Inventory | `orderId, userId, items[{productId, quantity, price}], totalAmount` |
| `inventory.events` | `inventory.reserved` | Inventory | Payment | `orderId, reservationId` |
| `inventory.events` | `inventory.rejected` | Inventory | Order | `orderId, reason` |
| `payment.events` | `payment.completed` | Payment | Order | `orderId, paymentId, amount` |
| `payment.events` | `payment.failed` | Payment | Order, Inventory | `orderId, reason` |
| `order.events` | `order.confirmed` | Order | Notification | `orderId, userId, totalAmount` |
| `order.events` | `order.cancelled` | Order | Notification | `orderId, userId, reason` |
| `inventory.events` | `stock.released` | Inventory | — (audit) | `orderId, reservationId` |

---

## Checkout Saga (choreography)

**Happy path**

```
POST /api/orders
  → Order Service: save order PENDING + outbox row (same DB transaction)
  → order.created
  → Inventory Service: reserve stock
  → inventory.reserved
  → Payment Service: charge (mock)
  → payment.completed
  → Order Service: order → CONFIRMED
  → order.confirmed
  → Notification Service: send confirmation email
```

**Compensation paths**

- `inventory.rejected` → Order Service marks order `CANCELLED (OUT_OF_STOCK)` → `order.cancelled`
- `payment.failed` → Inventory Service **releases the reservation** (`stock.released`), Order Service marks order `CANCELLED (PAYMENT_FAILED)` → `order.cancelled`

**Order states:** `PENDING → CONFIRMED | CANCELLED`

---

## Reliability Patterns

- **Transactional outbox** — order state changes and their events are written in one DB transaction; a background relay publishes outbox rows to Kafka. Eliminates the dual-write problem.
- **Idempotent consumers** — every consumer records processed `eventId`s and skips duplicates, making the system safe under Kafka's at-least-once delivery.
- **Retries + dead-letter topics** — transient failures retry with backoff; poison messages land in `<topic>.DLT` for inspection instead of blocking the partition.

---

## Observability

- **Distributed tracing** — OpenTelemetry across REST and Kafka hops, visualized in Jaeger (one trace = one checkout across 4 services).
- **Metrics** — Micrometer → Prometheus → Grafana dashboard (request rates, latencies, consumer lag).
- **Logging** — structured JSON logs with `correlationId` on every line.

---

## Tech Stack

Java 21 · Spring Boot 3 · Spring Cloud Gateway · Apache Kafka (KRaft) · PostgreSQL · Redis · Docker Compose · Testcontainers · OpenTelemetry / Jaeger · Prometheus / Grafana · GitHub Actions

---

## Repository Layout

```
shoppy/
├── docker-compose.yml          # Kafka, Postgres, Redis, Jaeger, Prometheus, Grafana
├── docs/
│   ├── architecture.md         # diagrams & design decisions
│   └── events.md               # canonical event contracts (this section, expanded)
├── gateway/
└── services/
    ├── user-service/
    ├── product-service/
    ├── cart-service/
    ├── order-service/
    ├── inventory-service/
    ├── payment-service/
    └── notification-service/
```

Each service is an independent Maven project with its own `Dockerfile` — built, tested, and deployed separately (independent deployability is the point of microservices).

---

## Running Locally

```bash
docker compose up -d      # infra: kafka, postgres, redis, jaeger, prometheus, grafana
mvn spring-boot:run       # inside each service directory
```

_(Full instructions will land here as services are built.)_

---

## Roadmap

- [x] Architecture & event contract design
- [x] Infra via Docker Compose (Kafka, Postgres, Redis)
- [x] Product Service — CRUD, pagination
- [x] User Service — JWT auth
- [x] Cart Service — Redis
- [x] Order Service — outbox pattern + `order.created`
- [x] Inventory Service — reservation + saga happy path
- [x] Payment Service (mock) + compensation paths
- [x] Notification Service
- [x] API Gateway — routing
- [ ] Gateway-level JWT validation + rate limiting
- [ ] Observability — tracing, metrics, dashboards
- [ ] Testcontainers integration tests + GitHub Actions CI
- [ ] k6 load test + published numbers

---

## Design Decisions

| Decision | Why |
|---|---|
| Choreography saga (not orchestration) | Fewer moving parts at this scale; each service reacts to events it cares about. Trade-off: flow is implicit — mitigated with tracing + this doc. |
| Transactional outbox | Publishing to Kafka and committing to Postgres can't be atomic; outbox makes the DB the source of truth. |
| Redis for cart | Carts are hot, ephemeral, and keyed by user — a TTL'd Redis hash beats a relational table here. |
| Database per service | Independent schemas and deployments; forces communication through contracts instead of shared tables. |
| Kafka partitioning by `orderId` | Guarantees per-order event ordering while still scaling consumers horizontally. |
