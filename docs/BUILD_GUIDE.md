# Shoppy — Complete Build Guide (Start → Finish)

**What you're building:** an event-driven e-commerce backend with 7 Spring Boot microservices, Kafka, the saga pattern, the transactional outbox pattern, JWT auth, and full observability.

**How to use this guide:** work top to bottom. Every phase has (1) exact steps, (2) the code that matters, and (3) a **🎤 Interview** box — the explanation you give when asked about it. Commit at the end of every phase.

**Companion files:** `README.md` (project design doc), `docker-compose.yml`, `infra/postgres/init-db.sql` — you already have these.

---

# Phase 0 — Prerequisites (30 min)

Install:
- **Java 21** (Temurin): https://adoptium.net → verify `java -version`
- **Docker Desktop** → verify `docker compose version`
- **IntelliJ IDEA Community** (or VS Code + Java extensions)
- **Git** → verify `git --version`

Create the local project folder:

```bash
cd ~/Documents/projects        # your local projects folder
mkdir shoppy && cd shoppy
mkdir -p infra/postgres docs services gateway
# place README.md, docker-compose.yml, infra/postgres/init-db.sql here
git init                       # local only for now; GitHub comes later
git add . && git commit -m "docs: architecture, event contracts, local infra"
```

---

# Phase 1 — Design (done)

Your `README.md` defines: 7 services, database-per-service, REST for reads, Kafka events for the checkout saga, and every event contract.

> **🎤 Interview — "Why microservices for this?"**
> "Honestly, a monolith would serve an app this size — I built it as microservices deliberately to work through the real problems of distributed systems: data consistency without distributed transactions, partial failure, and observability across service boundaries. I designed the event contracts *before* writing code because in event-driven systems the events **are** the API — changing them later breaks consumers."

That answer (acknowledging the trade-off) impresses far more than pretending microservices are always right.

---

# Phase 2 — Infrastructure (done)

`docker compose up -d` gives you: **Kafka** (KRaft mode, no ZooKeeper), **Postgres** (5 databases, one per stateful service), **Redis**, **Jaeger**, **Kafka UI** (http://localhost:8090).

> **🎤 Interview — "Explain your Kafka setup."**
> "Single broker in KRaft mode — Kafka's built-in Raft consensus replaced ZooKeeper as of Kafka 3.x, so there's one less system to run. I use two listeners: one advertised as `localhost:29092` for apps running on my host, one as `kafka:9092` for container-to-container traffic — that dual-listener setup is the standard fix for Docker networking with Kafka. Topics are partitioned by `orderId`, which guarantees ordering per order while letting consumers scale horizontally."

> **🎤 Interview — "One Postgres container but you claim database-per-service?"**
> "The pattern is about *ownership*, not hardware: each service has its own database, its own schema, its own credentials in production, and no service ever queries another's tables. Locally I host the five databases on one container to keep dev lightweight — in production they'd be separate instances."

---

# Phase 3 — Product Service (your template)

Every other service is a copy of this structure, so build it carefully.

### 3.1 Generate the project

Go to https://start.spring.io →
- Maven, Java 21, Spring Boot 3.3.x
- Group `com.shoppy`, Artifact `product-service`
- Dependencies: **Spring Web, Spring Data JPA, Validation, PostgreSQL Driver, Spring Boot Actuator**

Unzip into `services/product-service`.

### 3.2 Configuration — `src/main/resources/application.yml`

```yaml
server:
  port: 8082

spring:
  application:
    name: product-service
  datasource:
    url: jdbc:postgresql://localhost:55432/products_db
    username: shoppy
    password: shoppy
  jpa:
    hibernate:
      ddl-auto: update      # dev only — see interview note on Flyway
    open-in-view: false

management:
  endpoints:
    web:
      exposure:
        include: health,info,prometheus
```

> **🎤 Interview — "ddl-auto: update in production?"**
> "No — that's a dev convenience. In production you use versioned migrations with Flyway or Liquibase so schema changes are reviewed, repeatable, and roll-forward-able. I'd list that as a known trade-off I made for iteration speed." *(Adding Flyway later is a great stretch goal — it's one dependency and a `db/migration` folder.)*

### 3.3 The layered structure

```
com.shoppy.product
├── controller/ProductController.java    # HTTP in/out, no business logic
├── service/ProductService.java          # business logic
├── repository/ProductRepository.java    # data access
├── model/Product.java                   # JPA entity (internal)
├── dto/ProductRequest.java, ProductResponse.java   # API contract (external)
└── exception/GlobalExceptionHandler.java, NotFoundException.java
```

**Entity — `model/Product.java`:**

```java
@Entity
@Table(name = "products")
public class Product {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Column(length = 2000)
    private String description;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal price;

    @CreationTimestamp
    private Instant createdAt;

    // getters/setters (or use Lombok @Getter @Setter @NoArgsConstructor)
}
```

**DTOs (Java records):**

```java
public record ProductRequest(
    @NotBlank String name,
    @Size(max = 2000) String description,
    @NotNull @Positive BigDecimal price) {}

public record ProductResponse(UUID id, String name, String description,
                              BigDecimal price, Instant createdAt) {
    public static ProductResponse from(Product p) {
        return new ProductResponse(p.getId(), p.getName(),
            p.getDescription(), p.getPrice(), p.getCreatedAt());
    }
}
```

> **🎤 Interview — "Why DTOs instead of returning entities?"**
> "The entity is my persistence model; the DTO is my API contract. If they're the same object, every internal schema change becomes a breaking API change, and you risk leaking fields you never meant to expose. Records make DTOs nearly free in modern Java."

**Repository:**

```java
public interface ProductRepository extends JpaRepository<Product, UUID> {
    Page<Product> findByNameContainingIgnoreCase(String name, Pageable pageable);
}
```

**Service:**

```java
@Service
public class ProductService {
    private final ProductRepository repo;
    public ProductService(ProductRepository repo) { this.repo = repo; }

    public Page<ProductResponse> list(String search, Pageable pageable) {
        Page<Product> page = (search == null || search.isBlank())
            ? repo.findAll(pageable)
            : repo.findByNameContainingIgnoreCase(search, pageable);
        return page.map(ProductResponse::from);
    }

    public ProductResponse get(UUID id) {
        return repo.findById(id).map(ProductResponse::from)
            .orElseThrow(() -> new NotFoundException("Product " + id + " not found"));
    }

    @Transactional
    public ProductResponse create(ProductRequest req) {
        Product p = new Product();
        p.setName(req.name());
        p.setDescription(req.description());
        p.setPrice(req.price());
        return ProductResponse.from(repo.save(p));
    }
    // update(id, req) and delete(id) follow the same shape
}
```

**Controller:**

```java
@RestController
@RequestMapping("/api/products")
public class ProductController {
    private final ProductService service;
    public ProductController(ProductService service) { this.service = service; }

    @GetMapping
    public Page<ProductResponse> list(@RequestParam(required = false) String search,
                                      @PageableDefault(size = 20) Pageable pageable) {
        return service.list(search, pageable);
    }

    @GetMapping("/{id}")
    public ProductResponse get(@PathVariable UUID id) { return service.get(id); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProductResponse create(@Valid @RequestBody ProductRequest req) {
        return service.create(req);
    }
}
```

**Exception handling:**

```java
@RestControllerAdvice
public class GlobalExceptionHandler {
    record ApiError(int status, String message, Instant timestamp) {}

    @ExceptionHandler(NotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ApiError notFound(NotFoundException e) {
        return new ApiError(404, e.getMessage(), Instant.now());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiError validation(MethodArgumentNotValidException e) {
        String msg = e.getBindingResult().getFieldErrors().stream()
            .map(f -> f.getField() + ": " + f.getDefaultMessage())
            .collect(Collectors.joining("; "));
        return new ApiError(400, msg, Instant.now());
    }
}
```

### 3.4 Dockerfile (multi-stage — same file works for every service)

```dockerfile
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn dependency:go-offline -q
COPY src ./src
RUN mvn package -DskipTests -q

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
ENTRYPOINT ["java", "-jar", "app.jar"]
```

> **🎤 Interview — "Why multi-stage?"**
> "The build stage needs Maven and a JDK (~700MB); the runtime needs only a JRE (~180MB). Multi-stage builds keep images small and keep build tools out of the attack surface. Copying `pom.xml` first lets Docker cache the dependency layer, so rebuilds after code changes take seconds."

### 3.5 Run and verify

```bash
cd services/product-service
mvn spring-boot:run
```

```bash
curl -X POST localhost:8082/api/products \
  -H "Content-Type: application/json" \
  -d '{"name":"Mechanical Keyboard","description":"87-key, hot-swappable","price":89.99}'

curl "localhost:8082/api/products?search=keyboard&page=0&size=10"
```

✅ **Commit:** `feat(product): catalog CRUD with pagination, validation, error handling`

---

# Phase 4 — User Service (JWT auth)

### 4.1 Generate

Spring Initializr → artifact `user-service`, dependencies: **Web, Data JPA, Validation, PostgreSQL, Security, OAuth2 Resource Server, Actuator**. Unzip into `services/user-service`. Port `8081`, database `users_db`.

### 4.2 Generate an RSA keypair (once, at repo root)

```bash
mkdir -p infra/keys
openssl genrsa -out infra/keys/private.pem 2048
openssl rsa -in infra/keys/private.pem -pubout -out infra/keys/public.pem
# add infra/keys/private.pem to .gitignore — never commit private keys
```

The **User Service signs** tokens with the private key. **Every other service verifies** them with the public key — no network call to User Service needed.

> **🎤 Interview — "How does auth work across services?"**
> "Stateless JWT with asymmetric keys. User Service signs tokens with an RSA private key; every other service validates the signature locally with the public key. That means authentication doesn't create a runtime dependency on the auth service — if User Service goes down, logged-in users keep working. The trade-off of stateless tokens is revocation: you can't instantly invalidate one, which is why I keep expiry short (15 min) — and I'd add refresh tokens as the next step."

### 4.3 Key code

**User entity:** `id (UUID), email (unique), passwordHash, role, createdAt`.

**Password hashing + token issuing:**

```java
@Configuration
public class SecurityBeans {
    @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }
}
```

```java
@Service
public class TokenService {
    private final JwtEncoder encoder;   // Spring's Nimbus JwtEncoder wired with the RSA private key
    public TokenService(JwtEncoder encoder) { this.encoder = encoder; }

    public String issue(User user) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
            .issuer("shoppy-user-service")
            .subject(user.getId().toString())
            .claim("email", user.getEmail())
            .claim("role", user.getRole())
            .issuedAt(now)
            .expiresAt(now.plus(15, ChronoUnit.MINUTES))
            .build();
        return encoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
    }
}
```

**Endpoints:** `POST /api/users/register` (validate email uniqueness → bcrypt-hash password → save), `POST /api/users/login` (find by email → `passwordEncoder.matches()` → return `{token}`), `GET /api/users/me` (read claims from the validated JWT).

**Security config (User Service):** permit `register`/`login`, require auth elsewhere:

```java
@Bean
SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
    return http
        .csrf(csrf -> csrf.disable())                       // stateless API, no cookies
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(auth -> auth
            .requestMatchers("/api/users/register", "/api/users/login").permitAll()
            .anyRequest().authenticated())
        .oauth2ResourceServer(o -> o.jwt(Customizer.withDefaults()))
        .build();
}
```

### 4.4 Making OTHER services validate tokens

In each downstream service (cart, order): add the `oauth2-resource-server` dependency and one line of config:

```yaml
spring:
  security:
    oauth2:
      resourceserver:
        jwt:
          public-key-location: file:../../infra/keys/public.pem
```

The authenticated user ID is then available in any controller as `@AuthenticationPrincipal Jwt jwt` → `jwt.getSubject()`.

> **🎤 Interview — "Why bcrypt?"**
> "It's deliberately slow and salted per-password, which makes brute-forcing leaked hashes impractical — unlike fast hashes like SHA-256, which are designed for speed. The work factor is tunable so it can keep pace with hardware."

✅ **Commit:** `feat(user): registration + login with bcrypt, RS256 JWT issuance`

---

# Phase 5 — Cart Service (Redis)

### 5.1 Generate

Initializr → `cart-service`, dependencies: **Web, Data Redis, Validation, OAuth2 Resource Server, Actuator**. Port `8083`. Config: `spring.data.redis.host: localhost`.

### 5.2 Key code

The cart is a Redis **hash**: key `cart:{userId}`, fields are `productId → quantity`, with a 7-day TTL.

```java
@Service
public class CartService {
    private static final Duration CART_TTL = Duration.ofDays(7);
    private final StringRedisTemplate redis;
    public CartService(StringRedisTemplate redis) { this.redis = redis; }

    private String key(String userId) { return "cart:" + userId; }

    public void addItem(String userId, String productId, int quantity) {
        redis.opsForHash().increment(key(userId), productId, quantity);
        redis.expire(key(userId), CART_TTL);   // refresh TTL on activity
    }

    public Map<Object, Object> getCart(String userId) {
        return redis.opsForHash().entries(key(userId));
    }

    public void removeItem(String userId, String productId) {
        redis.opsForHash().delete(key(userId), productId);
    }

    public void clear(String userId) { redis.delete(key(userId)); }
}
```

Controller pulls `userId` from the JWT: `@AuthenticationPrincipal Jwt jwt` → `jwt.getSubject()` — a user can only ever touch their own cart.

> **🎤 Interview — "Why Redis for the cart but Postgres for orders?"**
> "Polyglot persistence — pick the store per workload. Carts are hot, ephemeral, always accessed by a single key, and losing one is a minor annoyance: that's Redis's sweet spot, and TTL gives me abandoned-cart cleanup for free. Orders are the opposite — financial records needing ACID transactions, relational integrity, and durability — so Postgres. `HINCRBY` is also atomic, so concurrent add-to-cart requests can't race."

✅ **Commit:** `feat(cart): Redis-backed cart with TTL, JWT-scoped access`

---

# Phase 6 — Order Service + Transactional Outbox

This is the heart of the project.

### 6.1 Generate

Initializr → `order-service`, dependencies: **Web, Data JPA, Validation, PostgreSQL, OAuth2 Resource Server, Spring for Apache Kafka, Actuator**. Port `8084`, database `orders_db`, plus:

```yaml
spring:
  kafka:
    bootstrap-servers: localhost:29092
    producer:
      key-serializer: org.apache.kafka.common.serialization.StringSerializer
      value-serializer: org.springframework.kafka.support.serializer.JsonSerializer
```

### 6.2 The dual-write problem (know this cold)

Naive code does two writes: `db.save(order)` then `kafka.send(event)`. If the app crashes between them, you have an order with no event (inventory never reserves) — or if you send first and the DB commit fails, an event for an order that doesn't exist. **You cannot make a DB commit and a Kafka publish atomic.**

**The fix — transactional outbox:** write the event into an `outbox` table *in the same database transaction* as the order. A background relay then reads unpublished outbox rows and sends them to Kafka. The DB transaction is the single source of truth.

### 6.3 Entities

`Order`: `id, userId, status (PENDING|CONFIRMED|CANCELLED), cancelReason, totalAmount, createdAt` + `@OneToMany List<OrderItem> items` (`productId, quantity, price`).

```java
@Entity
@Table(name = "outbox")
public class OutboxEvent {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private String aggregateId;     // orderId → used as Kafka message key
    private String topic;           // "order.events"
    private String eventType;       // "order.created"
    @Column(columnDefinition = "text")
    private String payload;         // JSON envelope
    private Instant createdAt;
    private boolean published;
}
```

### 6.4 Creating an order — one transaction, two writes, zero Kafka

```java
@Service
public class OrderService {
    // constructor-injected: orderRepo, outboxRepo, objectMapper, cartClient

    @Transactional
    public OrderResponse createOrder(String userId) {
        Map<String, Integer> cart = cartClient.getCart(userId);   // REST call to Cart Service
        if (cart.isEmpty()) throw new BadRequestException("Cart is empty");

        Order order = Order.pending(userId, toItems(cart));       // status = PENDING
        orderRepo.save(order);

        EventEnvelope event = EventEnvelope.of(
            "order.created",
            order.getId().toString(),                              // correlationId = orderId
            new OrderCreatedPayload(order.getId(), userId,
                                    order.getItems(), order.getTotalAmount()));

        outboxRepo.save(OutboxEvent.forTopic("order.events", order.getId(), event, objectMapper));
        return OrderResponse.from(order);
        // @Transactional commits BOTH rows or NEITHER — that's the whole trick
    }
}
```

### 6.5 The relay — polling publisher

```java
@Component
public class OutboxRelay {
    // injected: outboxRepo, kafkaTemplate

    @Scheduled(fixedDelay = 500)
    @Transactional
    public void publishPending() {
        List<OutboxEvent> batch = outboxRepo.findTop50ByPublishedFalseOrderByCreatedAtAsc();
        for (OutboxEvent e : batch) {
            kafkaTemplate.send(e.getTopic(), e.getAggregateId(), e.getPayload())
                         .get();               // block for ack before marking published
            e.setPublished(true);
        }
    }
}
```

(Enable with `@EnableScheduling` on the application class.)

> **🎤 Interview — "Walk me through the outbox pattern."**
> "When I create an order, I insert the order row and an outbox row containing the serialized event in the *same* database transaction — so they're atomic. A scheduled relay polls unpublished outbox rows, publishes them to Kafka keyed by orderId, and marks them published only after the broker acks. If the relay crashes mid-batch, unmarked rows get re-sent — so delivery is *at-least-once*, and consumers handle duplicates with idempotency. In production I'd replace the poller with Debezium doing change-data-capture on the outbox table — same pattern, log-based instead of polling — but the poller keeps this project dependency-light."

> **🎤 Interview — "Why is the Kafka key the orderId?"**
> "Kafka only guarantees ordering within a partition, and messages with the same key always land on the same partition. Keying by orderId means all events for one order are strictly ordered, while different orders spread across partitions for parallelism."

✅ **Commit:** `feat(order): order creation with transactional outbox + Kafka relay`


---

# Phase 7 — Inventory + Payment: the Saga

### 7.1 Inventory Service

Initializr → `inventory-service`: **Web, Data JPA, PostgreSQL, Spring for Apache Kafka, Actuator**. Port `8085`, database `inventory_db`. Add both producer *and* consumer config:

```yaml
spring:
  kafka:
    bootstrap-servers: localhost:29092
    consumer:
      group-id: inventory-service
      auto-offset-reset: earliest
      key-deserializer: org.apache.kafka.common.serialization.StringDeserializer
      value-deserializer: org.apache.kafka.common.serialization.StringDeserializer
```

**Entities:**
- `StockItem`: `productId, available, reserved`
- `Reservation`: `id, orderId, items, status (RESERVED|RELEASED|COMMITTED)`
- `ProcessedEvent`: `eventId (PK), processedAt` ← **the idempotency ledger**

**The consumer — idempotent, transactional:**

```java
@Component
public class OrderEventsListener {
    // injected: processedRepo, stockService, outbox/kafka publisher, objectMapper

    @KafkaListener(topics = "order.events", groupId = "inventory-service")
    @Transactional
    public void onOrderEvent(ConsumerRecord<String, String> record) throws Exception {
        EventEnvelope env = objectMapper.readValue(record.value(), EventEnvelope.class);
        if (!"order.created".equals(env.eventType())) return;      // not for us

        // ---- idempotency gate ----
        if (processedRepo.existsById(env.eventId())) return;       // duplicate → skip
        processedRepo.save(new ProcessedEvent(env.eventId()));

        OrderCreatedPayload p = env.payloadAs(OrderCreatedPayload.class, objectMapper);
        boolean ok = stockService.tryReserve(p.orderId(), p.items());

        publisher.publish("inventory.events",
            p.orderId().toString(),
            ok ? EventEnvelope.of("inventory.reserved", env.correlationId(),
                                  new InventoryReservedPayload(p.orderId()))
               : EventEnvelope.of("inventory.rejected", env.correlationId(),
                                  new InventoryRejectedPayload(p.orderId(), "OUT_OF_STOCK")));
    }
}
```

**Reservation logic — atomic stock check:**

```java
@Transactional
public boolean tryReserve(UUID orderId, List<Item> items) {
    for (Item item : items) {
        // single UPDATE that both checks and decrements — no read-then-write race
        int updated = stockRepo.reserve(item.productId(), item.quantity());
        // @Query("UPDATE StockItem s SET s.available = s.available - :q, s.reserved = s.reserved + :q
        //         WHERE s.productId = :pid AND s.available >= :q")  @Modifying
        if (updated == 0) {
            TransactionInterceptor.currentTransactionStatus().setRollbackOnly();
            return false;   // rollback undoes any partial reservations
        }
    }
    reservationRepo.save(Reservation.reserved(orderId, items));
    return true;
}
```

> **🎤 Interview — "How do you prevent overselling under concurrency?"**
> "The reservation is a single conditional UPDATE — `SET available = available - ? WHERE available >= ?` — so the check and the decrement are one atomic statement executed under the row lock. Two concurrent orders for the last unit can't both succeed; one gets `updated = 0` and the whole reservation rolls back. No read-modify-write race, no need for application-level locking."

> **🎤 Interview — "Why the ProcessedEvent table?"**
> "Kafka plus the outbox relay gives me *at-least-once* delivery — duplicates are guaranteed to happen eventually (consumer crash after processing but before offset commit, relay retry, etc.). Exactly-once *processing* is achieved at the consumer: I record each eventId in the same DB transaction as the side effect. A redelivered event hits the ledger and is skipped. Idempotent consumers + at-least-once delivery is the standard recipe."

### 7.2 Payment Service (mock)

Initializr → `payment-service`: **Web, Data JPA, PostgreSQL, Kafka, Actuator**. Port `8086`, database `payments_db`.

Listens to `inventory.events`, reacts to `inventory.reserved`, applies the same idempotency gate, then a deterministic mock rule (great for demos):

```java
// mock rule: totals ending in .99 fail — lets you demo both saga paths on command
boolean success = p.totalAmount().remainder(BigDecimal.ONE)
                   .compareTo(new BigDecimal("0.99")) != 0;

publisher.publish("payment.events", p.orderId().toString(),
    success ? EventEnvelope.of("payment.completed", env.correlationId(), ...)
            : EventEnvelope.of("payment.failed", env.correlationId(), ...));
```

### 7.3 Closing the saga

**Order Service** adds a listener on `inventory.events` + `payment.events`:
- `inventory.rejected` → order `CANCELLED(OUT_OF_STOCK)` → outbox `order.cancelled`
- `payment.completed` → order `CONFIRMED` → outbox `order.confirmed`
- `payment.failed` → order `CANCELLED(PAYMENT_FAILED)` → outbox `order.cancelled`

**Inventory Service** also listens on `payment.events`:
- `payment.failed` → release the reservation (available += reserved amounts) → emit `stock.released` ← **the compensating transaction**
- (optionally `payment.completed` → mark reservation `COMMITTED`)

> **🎤 Interview — "Explain the saga pattern and your choice of choreography."**
> "A saga replaces a distributed transaction with a sequence of local transactions, each with a compensating action to undo it if a later step fails. In Shoppy: reserve stock → charge payment → confirm order; if payment fails, the compensation releases the reservation. I chose *choreography* — services react to each other's events with no central coordinator — because with three participants it's simpler and has no orchestrator as a single point of failure. The trade-off is that the flow is implicit; at 6+ saga steps I'd switch to an *orchestrator* (a state machine in the Order Service, or Temporal) because choreographed flows become hard to reason about. I mitigate the visibility problem with a correlationId on every event and distributed tracing."

### 7.4 Retries + dead-letter topics

In each consumer service:

```java
@Bean
DefaultErrorHandler errorHandler(KafkaTemplate<String, String> template) {
    var recoverer = new DeadLetterPublishingRecoverer(template);  // → "<topic>.DLT"
    return new DefaultErrorHandler(recoverer, new FixedBackOff(1000L, 3));
}
```

> **🎤 Interview:** "Transient failures (DB hiccup) retry 3 times with backoff. A poison message — one that will *never* process, like malformed JSON — would otherwise block its partition forever, so after the retries it's published to a dead-letter topic with failure headers, and the consumer moves on. DLTs get monitored and replayed after a fix."

### ✅ End-to-end saga test (the big moment)

Run all services, seed stock in `inventory_db`, then:

```bash
TOKEN=$(curl -s -X POST localhost:8081/api/users/login -H "Content-Type: application/json" \
  -d '{"email":"me@test.com","password":"secret123"}' | jq -r .token)

curl -X POST localhost:8083/api/cart/items -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" -d '{"productId":"<uuid>","quantity":2}'

curl -X POST localhost:8084/api/orders -H "Authorization: Bearer $TOKEN"
# → {"status":"PENDING"} ... then within ~2s:
curl localhost:8084/api/orders -H "Authorization: Bearer $TOKEN"
# → {"status":"CONFIRMED"}
```

Watch the events flow in Kafka UI (localhost:8090). Then make a cart totaling `x.99` and watch it cancel + release stock. **Record a terminal GIF of this — it goes in the README.**

✅ **Commit:** `feat(saga): choreographed checkout with compensation, idempotent consumers, DLT`

---

# Phase 8 — Notification Service

Initializr → `notification-service`: **Kafka, Web, Actuator** (no DB needed — but add the idempotency gate with Redis or accept duplicate emails as low-stakes; mention this trade-off). Port `8087`.

```java
@KafkaListener(topics = "order.events", groupId = "notification-service")
public void onOrderEvent(ConsumerRecord<String, String> record) throws Exception {
    EventEnvelope env = objectMapper.readValue(record.value(), EventEnvelope.class);
    switch (env.eventType()) {
        case "order.confirmed" -> emailSender.send(/* mock: log "✉ Order confirmed" */);
        case "order.cancelled" -> emailSender.send(/* mock: log "✉ Order cancelled" */);
        default -> { }
    }
}
```

> **🎤 Interview:** "Notification demonstrates event fan-out: the Order Service publishes `order.confirmed` once, and both nothing and everything can subscribe — I added notifications without touching Order Service code. That's the loose coupling payoff of event-driven design. Note that two consumer groups (`inventory-service`, `notification-service`) each get every message — consumer groups are independent cursors over the log."

✅ **Commit:** `feat(notification): consume order outcomes, mock email fan-out`

---

# Phase 9 — API Gateway

Initializr → artifact `gateway` (place in `gateway/`): **Reactive Gateway (spring-cloud-starter-gateway), OAuth2 Resource Server, Redis Reactive** (for rate limiting). Port `8080`.

```yaml
spring:
  cloud:
    gateway:
      routes:
        - id: users
          uri: http://localhost:8081
          predicates: [ Path=/api/users/** ]
        - id: products
          uri: http://localhost:8082
          predicates: [ Path=/api/products/** ]
        - id: cart
          uri: http://localhost:8083
          predicates: [ Path=/api/cart/** ]
          filters:
            - name: RequestRateLimiter
              args:
                redis-rate-limiter.replenishRate: 10
                redis-rate-limiter.burstCapacity: 20
        - id: orders
          uri: http://localhost:8084
          predicates: [ Path=/api/orders/** ]
  security:
    oauth2:
      resourceserver:
        jwt:
          public-key-location: file:../infra/keys/public.pem
  data:
    redis:
      host: localhost
```

Security config: permit `/api/users/register|login` and `GET /api/products/**`, authenticate everything else.

> **🎤 Interview — "What's the gateway for?"**
> "Single entry point: clients see one host, not seven. It handles cross-cutting concerns at the edge — JWT validation (reject garbage before it touches a service), rate limiting (token-bucket in Redis, keyed per user/IP), and routing. Services still validate JWTs themselves too — defense in depth, since in a real network something could bypass the gateway."

✅ **Commit:** `feat(gateway): routing, edge JWT validation, Redis rate limiting`


---

# Phase 10 — Observability

### 10.1 Tracing (the showpiece)

Add to **every** service's `pom.xml`:

```xml
<dependency>
  <groupId>io.micrometer</groupId>
  <artifactId>micrometer-tracing-bridge-otel</artifactId>
</dependency>
<dependency>
  <groupId>io.opentelemetry</groupId>
  <artifactId>opentelemetry-exporter-otlp</artifactId>
</dependency>
```

And to every `application.yml`:

```yaml
management:
  tracing:
    sampling:
      probability: 1.0            # trace everything in dev; sample in prod
  otlp:
    tracing:
      endpoint: http://localhost:4318/v1/traces
logging:
  pattern:
    level: "%5p [${spring.application.name},%X{traceId:-},%X{spanId:-}]"
```

Spring auto-instruments HTTP **and Kafka**, propagating the trace context in Kafka headers. Run one checkout, open Jaeger (http://localhost:16686), and you'll see a single trace spanning gateway → order → kafka → inventory → payment → order. **Screenshot it for the README.**

### 10.2 Metrics

Every service already exposes `/actuator/prometheus` (add `micrometer-registry-prometheus` dependency). Add to `docker-compose.yml`:

```yaml
  prometheus:
    image: prom/prometheus:latest
    ports: ["9090:9090"]
    volumes: ["./infra/prometheus/prometheus.yml:/etc/prometheus/prometheus.yml:ro"]
    extra_hosts: ["host.docker.internal:host-gateway"]

  grafana:
    image: grafana/grafana:latest
    ports: ["3000:3000"]
```

`infra/prometheus/prometheus.yml` — scrape all services via `host.docker.internal:<port>`:

```yaml
global: { scrape_interval: 5s }
scrape_configs:
  - job_name: shoppy
    metrics_path: /actuator/prometheus
    static_configs:
      - targets:
          - host.docker.internal:8080
          - host.docker.internal:8081
          - host.docker.internal:8082
          - host.docker.internal:8083
          - host.docker.internal:8084
          - host.docker.internal:8085
          - host.docker.internal:8086
          - host.docker.internal:8087
```

In Grafana (localhost:3000, admin/admin): add Prometheus data source (`http://prometheus:9090`), build one dashboard: request rate, p95 latency (`http_server_requests_seconds` histogram), JVM memory, and Kafka consumer lag.

> **🎤 Interview — "How do you debug a request across 4 services and a message broker?"**
> "Three pillars. *Tracing*: OpenTelemetry propagates a trace context over HTTP headers and Kafka message headers, so Jaeger shows one waterfall for the whole checkout — I can see exactly which hop added latency. *Metrics*: Micrometer → Prometheus → Grafana for rates, p95/p99 latencies, and consumer lag — lag is the key health signal for event-driven systems, because a growing lag means consumers are falling behind. *Logs*: structured, with traceId and correlationId on every line, so I can grep one order's entire story across all services."

✅ **Commit:** `feat(observability): OTel tracing to Jaeger, Prometheus metrics, Grafana dashboard`

---

# Phase 11 — Testing + CI

### 11.1 Testcontainers integration test (do this at least for order-service and inventory-service)

Dependencies: `spring-boot-testcontainers`, `testcontainers-postgresql`, `testcontainers-kafka` (test scope).

```java
@SpringBootTest
@Testcontainers
class OrderSagaIntegrationTest {

    @Container @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer(DockerImageName.parse("apache/kafka:3.7.0"));

    @Autowired OrderService orderService;
    @Autowired OutboxRepository outboxRepo;

    @Test
    void createOrder_writesOrderAndOutboxAtomically() {
        var response = orderService.createOrder("user-1" /* with stubbed cart */);
        assertThat(response.status()).isEqualTo("PENDING");
        assertThat(outboxRepo.findAll())
            .singleElement()
            .satisfies(e -> assertThat(e.getEventType()).isEqualTo("order.created"));
    }
}
```

> **🎤 Interview — "How do you test this?"**
> "Unit tests for pure logic, and Testcontainers for integration: the test spins up *real* Postgres and *real* Kafka in throwaway Docker containers, so I'm testing actual SQL, actual serialization, actual broker behavior — not an H2 in-memory database that lies to you about Postgres semantics. `@ServiceConnection` wires the container URLs into Spring automatically. The saga test asserts the atomicity claim of the outbox: order row and outbox row appear together or not at all."

### 11.2 GitHub Actions — `.github/workflows/ci.yml`

```yaml
name: CI
on: [push, pull_request]

jobs:
  build:
    runs-on: ubuntu-latest
    strategy:
      matrix:
        service: [user-service, product-service, cart-service, order-service,
                  inventory-service, payment-service, notification-service]
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with: { distribution: temurin, java-version: 21, cache: maven }
      - name: Build & test
        run: mvn -B verify
        working-directory: services/${{ matrix.service }}
      - name: Build image
        run: docker build -t shoppy/${{ matrix.service }}:${{ github.sha }} services/${{ matrix.service }}
```

> **🎤 Interview:** "The matrix builds each service independently and in parallel — that's the microservices deployment story showing up in CI: one service's failure doesn't block another's pipeline. Testcontainers works in Actions because the runner has Docker."

✅ **Commit:** `ci: per-service build/test matrix with Testcontainers`

---

# Phase 12 — Load Test, Publish, Polish

### 12.1 k6 load test — `load/checkout.js`

```javascript
import http from 'k6/http';
import { check, sleep } from 'k6';

export const options = {
  stages: [
    { duration: '30s', target: 50 },   // ramp to 50 virtual users
    { duration: '2m',  target: 50 },   // hold
    { duration: '30s', target: 0 },
  ],
  thresholds: { http_req_duration: ['p(95)<300'] },   // fail if p95 > 300ms
};

const BASE = 'http://localhost:8080';

export function setup() {
  const res = http.post(`${BASE}/api/users/login`,
    JSON.stringify({ email: 'load@test.com', password: 'secret123' }),
    { headers: { 'Content-Type': 'application/json' } });
  return { token: res.json('token') };
}

export default function (data) {
  const auth = { headers: { Authorization: `Bearer ${data.token}`,
                            'Content-Type': 'application/json' } };
  const products = http.get(`${BASE}/api/products?size=5`);
  check(products, { 'browse 200': r => r.status === 200 });

  http.post(`${BASE}/api/cart/items`,
    JSON.stringify({ productId: __ENV.PRODUCT_ID, quantity: 1 }), auth);

  const order = http.post(`${BASE}/api/orders`, null, auth);
  check(order, { 'order 201': r => r.status === 201 });
  sleep(1);
}
```

Run: `k6 run -e PRODUCT_ID=<uuid> load/checkout.js` — record throughput and p95/p99, put the numbers in the README, and use them in your resume bullet.

### 12.2 Publish to GitHub (now the repo tells a full story)

```bash
# create an empty repo "shoppy" on github.com first, then:
git remote add origin git@github.com:<you>/shoppy.git
git push -u origin main
```

Your commit history reads: design → infra → services one by one → saga → observability → CI → load test. Recruiters who click through see deliberate engineering.

### 12.3 README final polish checklist

- [ ] Architecture diagram (already there via Mermaid)
- [ ] Jaeger screenshot of one checkout trace
- [ ] Grafana dashboard screenshot
- [ ] Terminal GIF of the saga (happy path + payment failure) — use `vhs` or LICEcap
- [ ] Load test numbers table
- [ ] "Design Decisions" table (already drafted)
- [ ] "What I'd do next" section: Flyway migrations, refresh tokens, Debezium outbox relay, Kubernetes/Helm, CQRS read model — shows you know the gaps

### 12.4 Resume bullets (fill in your real numbers)

- Built an event-driven e-commerce backend of 7 Spring Boot microservices communicating via Kafka; implemented a choreographed saga with compensating transactions for distributed checkout across order, inventory, and payment services.
- Guaranteed reliable event delivery using the transactional outbox pattern and idempotent consumers (exactly-once processing over at-least-once delivery); isolated poison messages with retry policies and dead-letter topics.
- Instrumented distributed tracing (OpenTelemetry → Jaeger) across HTTP and Kafka hops plus Prometheus/Grafana dashboards; sustained X req/s with p95 latency of Y ms in k6 load tests.
- Enforced stateless RS256 JWT auth validated independently by each service, and per-service CI pipelines with Testcontainers-based integration tests (real Postgres/Kafka).

---

# Interview Rapid-Fire Cheat Sheet

**Q: Why Kafka and not RabbitMQ?**
A: Kafka is a replayable log, not a queue — events persist, multiple consumer groups read independently, and I can add a new consumer later and replay history. Partition-key ordering gives me per-order sequencing. RabbitMQ is great for task queues; for event-driven state propagation, the log model fits better.

**Q: What consistency model does Shoppy have?**
A: Eventual consistency across services, strong consistency within each service's database. An order is `PENDING` until the saga completes — the API is honest about that, returning the state and letting clients poll or subscribe. Cross-service ACID would require 2PC, which doesn't scale and creates coupling.

**Q: What happens if the Order Service crashes mid-checkout?**
A: Nothing is lost. If it crashed before commit, no order exists. If after commit, the outbox row is durable, and the relay publishes it on restart. Consumers are idempotent, so even a duplicate publish is harmless.

**Q: What happens if Kafka is down?**
A: Order creation still succeeds — events queue up in the outbox table and the relay drains them when Kafka returns. That's an underrated benefit of the outbox: it doubles as a buffer decoupling my write path from broker availability.

**Q: How would you scale this?**
A: Horizontally — each service is stateless (state lives in its DB), so run N replicas behind the gateway. Kafka consumers scale up to the partition count per topic. Hot spots: Product reads → add a Redis cache; Postgres → read replicas. And I'd measure first — the k6 setup tells me where the actual bottleneck is.

**Q: Biggest thing you'd change?**
A: Replace the polling outbox relay with Debezium CDC, add Flyway migrations, add refresh-token rotation, and if the saga grew past ~4 steps, move to an orchestrator. I kept scope deliberate — a working, observable, tested system beats a half-finished feature list.

---

*End of guide. Build order = phase order. Commit every phase. Good luck — you'll be able to whiteboard this entire system from memory by the time you finish building it, and that's the real interview prep.*

