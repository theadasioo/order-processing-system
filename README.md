# Order Processing System

Backend for an e-commerce order flow, built with Java 21 and Spring Boot. The goal of the project is to practice patterns used in real distributed systems: reliable event publishing (Transactional Outbox), asynchronous processing with a message broker, and stateless authentication.

> **Status: work in progress.** Authentication, product catalog, orders and the transactional outbox are implemented and tested. Asynchronous stock reservation with RabbitMQ, the saga flow and Docker Compose are in development.

## Tech stack

- Java 21, Spring Boot 4.1, Maven
- Spring Web, Spring Data JPA (Hibernate), Bean Validation
- PostgreSQL 16, Flyway migrations
- Spring Security with JWT (stateless)
- JUnit 5, Testcontainers (real PostgreSQL in integration tests)
- Planned: RabbitMQ (Spring AMQP), Docker Compose, GitHub Actions

## Architecture

The code is organised by feature, one package per domain area:

```
pl.mateusz.orderprocessing
├── auth        registration and login
├── security    JWT generation/validation, security filter chain
├── user        User entity, roles (CUSTOMER, ADMIN)
├── product     product catalog (CRUD, pagination)
├── inventory   stock items with optimistic locking field
├── order       orders and order items
├── outbox      generic transactional outbox
└── common      global exception handling
```

### Order creation flow (implemented)

```mermaid
sequenceDiagram
    participant C as Client
    participant API as OrderController
    participant S as OrderService
    participant DB as PostgreSQL

    C->>API: POST /api/orders (JWT)
    API->>S: createOrder()
    Note over S,DB: single database transaction
    S->>DB: INSERT orders + order_items
    S->>DB: INSERT outbox_events (ORDER_CREATED, status NEW)
    S-->>API: OrderResponse
    API-->>C: 201 Created (status PENDING_PAYMENT)
```

The order and its `ORDER_CREATED` event are written in one transaction. If either write fails, both are rolled back, so an order can never exist without its event (and the other way round). A publisher that reads `NEW` events from `outbox_events` and sends them to RabbitMQ is the next step.

## Key design decisions

- **Transactional Outbox.** Writing to the database and publishing to a broker cannot be made atomic directly (dual write problem). The event is stored in the same transaction as the order and published afterwards.
- **UUID order ids generated in the application.** The id is known before the insert, so the same value goes into the order row and into the event payload.
- **Price snapshot.** `order_items.unit_price` stores the price at the time of the order, so later changes to a product price do not alter past orders.
- **`BigDecimal` / `NUMERIC(10,2)` for money**, never floating point.
- **Schema owned by Flyway.** Hibernate runs with `ddl-auto: validate`, so a mismatch between entities and migrations fails at startup.
- **Stateless JWT authentication.** No server-side sessions; the user's role is read from the database on every request.
- **DTOs at the API boundary.** Entities are never returned from controllers.
- **Ownership check.** A user can only read their own orders; requesting someone else's order returns 404.

## Data model

| Table | Purpose |
|---|---|
| `users` | accounts, BCrypt password hash, role |
| `products` | catalog, price `NUMERIC(10,2)` |
| `inventory_items` | stock per product: `quantity_available`, `quantity_reserved`, `version` (optimistic locking) |
| `orders` | order header, status, total amount |
| `order_items` | order lines with the price at order time |
| `outbox_events` | events waiting to be published (`JSONB` payload, status `NEW` / `SENT` / `FAILED`) |

Migrations: `src/main/resources/db/migration`.

## API

| Method | Endpoint | Access | Description |
|---|---|---|---|
| POST | `/api/auth/register` | public | Create a CUSTOMER account, returns JWT |
| POST | `/api/auth/login` | public | Returns JWT |
| GET | `/api/products` | public | Paginated product list |
| GET | `/api/products/{id}` | public | Single product |
| POST | `/api/products` | ADMIN | Create product |
| POST | `/api/orders` | authenticated | Create order (writes order + outbox event atomically) |
| GET | `/api/orders/{id}` | authenticated | Own order by id |
| GET | `/api/orders` | authenticated | Own orders, paginated |

Authenticated endpoints expect the header `Authorization: Bearer <token>`.

## Running locally

Requirements: JDK 21, Docker.

```bash
# 1. start PostgreSQL
docker run --name order-postgres \
  -e POSTGRES_DB=orderdb -e POSTGRES_USER=orderuser -e POSTGRES_PASSWORD=orderpass \
  -p 5432:5432 -d postgres:16

# 2. run the application (Flyway applies migrations on startup)
./mvnw spring-boot:run        # Windows: .\mvnw.cmd spring-boot:run
```

The API is available at `http://localhost:8080`. Registered users get the CUSTOMER role. To create an admin, promote a user in the database:

```sql
UPDATE users SET role = 'ADMIN' WHERE email = 'admin@test.com';
```

## Testing

```bash
./mvnw test
```

Integration tests run against a real PostgreSQL started by Testcontainers (Docker must be running). The current test verifies that order creation is atomic: when it fails, neither the order nor the outbox event is persisted.
