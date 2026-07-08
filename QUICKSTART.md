# Shoppy — Quickstart (run it in ~10 minutes)

## Prerequisites
- Java 21 (https://adoptium.net) — `java -version`
- Apache Maven (https://maven.apache.org/install.html or `brew install maven` / `choco install maven`) — `mvn -version`
- Docker Desktop, running — `docker compose version`
- (Windows: run the openssl step below in Git Bash)

## 1. Generate the JWT signing keys (once)
```bash
./gen-keys.sh
```

On Windows PowerShell:
```powershell
.\gen-keys.ps1
```

## 2. Start infrastructure
```bash
docker compose up -d
docker compose ps    # wait until kafka & postgres are healthy
```

Postgres is exposed on host port `55432` to avoid conflicts with any local Postgres already using `5432`.

## 3. Start the services (each in its own terminal, FROM ITS OWN DIRECTORY)
The key/DB paths in the configs are relative to each service directory, so `cd` in first.

```bash
cd services/product-service      && mvn spring-boot:run   # :8082
cd services/user-service         && mvn spring-boot:run   # :8081
cd services/cart-service         && mvn spring-boot:run   # :8083
cd services/inventory-service    && mvn spring-boot:run   # :8085
cd services/payment-service      && mvn spring-boot:run   # :8086
cd services/notification-service && mvn spring-boot:run   # :8087
cd services/order-service        && mvn spring-boot:run   # :8084
cd gateway                       && mvn spring-boot:run   # :8080
```
Tip: in IntelliJ, open the root folder and run each `*Application` class instead.

## 4. Demo the happy path (through the gateway, port 8080)
Seeded products (fixed IDs):
- `11111111-1111-1111-1111-111111111111` Mechanical Keyboard — 120.00
- `22222222-2222-2222-2222-222222222222` Wireless Mouse — 35.50
- `33333333-3333-3333-3333-333333333333` Laptop Sticker — 0.99  (payment ALWAYS fails → demos compensation)

```bash
# register (returns a JWT)
TOKEN=$(curl -s -X POST localhost:8080/api/users/register \
  -H "Content-Type: application/json" \
  -d '{"email":"demo@shoppy.dev","password":"secret123"}' | python3 -c "import sys,json;print(json.load(sys.stdin)['token'])")

# add a keyboard to the cart
curl -s -X POST localhost:8080/api/cart/items \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"productId":"11111111-1111-1111-1111-111111111111","quantity":1}'

# checkout -> order starts PENDING
curl -s -X POST localhost:8080/api/orders -H "Authorization: Bearer $TOKEN"

# ~2 seconds later: the saga has run (reserve -> pay -> confirm)
curl -s localhost:8080/api/orders -H "Authorization: Bearer $TOKEN"
# -> "status":"CONFIRMED"
```

## 5. Demo the failure path (compensating transaction)
```bash
curl -s -X POST localhost:8080/api/cart/items \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"productId":"33333333-3333-3333-3333-333333333333","quantity":1}'

curl -s -X POST localhost:8080/api/orders -H "Authorization: Bearer $TOKEN"
sleep 3
curl -s localhost:8080/api/orders -H "Authorization: Bearer $TOKEN"
# -> "status":"CANCELLED", "cancelReason":"PAYMENT_FAILED"
```
Watch the logs: payment-service logs `Payment FAILED`, inventory-service logs
`COMPENSATION: released stock`, notification-service logs the cancellation email.
Open **Kafka UI at http://localhost:8090** to see every event on
`order.events`, `inventory.events`, `payment.events`.

## What's deliberately left as next steps (also your interview talking points)
- Gateway-level JWT validation + rate limiting (services already validate tokens themselves)
- Outbox pattern in inventory/payment services too (currently direct publish after commit)
- Flyway migrations instead of `ddl-auto: update`
- OpenTelemetry tracing, Testcontainers tests, CI — see `docs/BUILD_GUIDE.md` phases 10–12
