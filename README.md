# OmniStock — Multi-Warehouse Inventory Control & Stock Reconciliation System

A Spring Boot & Spring Cloud microservices platform implementing Service-Oriented Architecture (SOA) for product catalog management, inventory stock tracking, order orchestration, and JWT-secured API gateway routing.

**GitHub Repository:** https://github.com/Wicky5061/Omnistock-SOA

---

## Problem Statement

Small-to-medium retail and distribution operations frequently suffer from fragmented inventory management:
1. **Disconnected Stock Records**: Stock tracked across isolated spreadsheets or paper logs leads to inventory drift and mismatches.
2. **Delayed Stockout Visibility**: Low-stock conditions are often discovered only after an order fails rather than proactively via configurable thresholds.
3. **Order-to-Stock Disconnect**: Order placement decoupled from real-time stock deduction risks overselling and inconsistent fulfillment.
4. **Monolithic Single Point of Failure**: Tightly coupled applications make independent deployment and isolation across catalog, inventory, orders, and auth difficult.

OmniStock addresses these gaps with 6 independently deployable Spring Boot microservices backed by dedicated logical PostgreSQL databases, Eureka service discovery, OpenFeign inter-service communication, and centralized JWT enforcement at the API Gateway.

*(See [docs/requirements.md](docs/requirements.md) for formal functional/non-functional requirements, personas, and implementation status, and [docs/OmniStock_DTI_Updated.pptx](docs/OmniStock_DTI_Updated.pptx) / [docs/OmniStock_Overview_Updated.pptx](docs/OmniStock_Overview_Updated.pptx) for Design Thinking and architecture slides.)*

---

## Microservices Architecture (6 Services)

| Service | Port | Responsibility | Database |
| :--- | :--- | :--- | :--- |
| `eureka-server` | `8761` | Netflix Eureka service registry and discovery | None |
| `product-service` | `8081` | Product catalog CRUD (`/products`) and sample seeding | PostgreSQL (`product_db`) |
| `inventory-service` | `8082` | Stock tracking, low-stock threshold query, atomic deduct/restock (`/inventory`) | PostgreSQL (`inventory_db`) |
| `order-service` | `8083` | Order placement & retrieval (`/orders`), calls `inventory-service` via OpenFeign | PostgreSQL (`order_db`) |
| `api-gateway` | `8080` | Spring Cloud Gateway routing, CORS, and `JwtAuthenticationFilter` | None |
| `auth-service` | `8084` | User registration, login (BCrypt), JWT issuance & validation (`/auth`) | PostgreSQL (`auth_db`) |

> **Note:** At runtime all data services connect to PostgreSQL (`product_db`, `inventory_db`, `order_db`, `auth_db` initialized via `postgres-init/init.sql`). Automated unit/integration tests use in-memory H2 via `application-test.properties`.

---

## How to Start the Services

### Prerequisites
- Java 17+
- PostgreSQL running on `localhost:5432` (with databases `product_db`, `inventory_db`, `order_db`, `auth_db` created from `postgres-init/init.sql`; default credentials in configs are `postgres` / `12345` or configured via environment variables)
- Copy `.env.example` to `.env` if overriding defaults

### Recommended Startup Order
Start each service in its own terminal from the repository root (`SOAPROJECTW`) using the included Maven wrapper (`mvnw.cmd` on Windows, `./mvnw` on Linux/macOS):

1. **Eureka Server (`8761`)** — start first so all services can register:
   ```bash
   cd eureka-server && ./mvnw spring-boot:run
   ```
2. **Product Service (`8081`)**:
   ```bash
   cd product-service && ./mvnw spring-boot:run
   ```
3. **Inventory Service (`8082`)**:
   ```bash
   cd inventory-service && ./mvnw spring-boot:run
   ```
4. **Order Service (`8083`)**:
   ```bash
   cd order-service && ./mvnw spring-boot:run
   ```
5. **API Gateway (`8080`)**:
   ```bash
   cd api-gateway && ./mvnw spring-boot:run
   ```
6. **Auth Service (`8084`)**:
   ```bash
   cd auth-service && ./mvnw spring-boot:run
   ```

*(A `docker-compose.yml` is also provided for containerized backend services and PostgreSQL; note that the `frontend` service entry in `docker-compose.yml` requires a `frontend/Dockerfile` which is not currently present alongside `frontend/dist`.)*

---

## API Routes (via API Gateway `http://localhost:8080`)

| Gateway Route ID | Path Predicate | Target Service | Auth Requirement | Key Endpoints |
| :--- | :--- | :--- | :--- | :--- |
| `auth-service` | `/auth/**` | `lb://auth-service` | Public | `POST /auth/register`, `POST /auth/login`, `GET /auth/validate` |
| `product-service` | `/products/**` | `lb://product-service` | `GET` public; `POST`/`PUT`/`DELETE` JWT required | `GET /products`, `GET /products/{id}`, `POST /products`, `PUT /products/{id}`, `DELETE /products/{id}` |
| `inventory-service` | `/inventory/**` | `lb://inventory-service` | `GET` public; `POST`/`PUT`/`DELETE` JWT required | `GET /inventory`, `GET /inventory/{id}`, `GET /inventory/product/{productId}`, `GET /inventory/low-stock`, `POST /inventory`, `PUT /inventory/product/{productId}/deduct?quantity=`, `PUT /inventory/product/{productId}/restock?quantity=` |
| `order-service` | `/orders/**` | `lb://order-service` | JWT required (all methods) | `GET /orders`, `GET /orders/{id}`, `POST /orders` |

Protected requests require `Authorization: Bearer <token>`. On valid tokens, `JwtAuthenticationFilter` forwards `X-User-Name` and `X-User-Role` headers to downstream services.
