# Requirements Specification — Multi-Warehouse Inventory Control & Stock Reconciliation System

## 1. Problem Statement

Retail and distribution teams operating across multiple stockrooms or warehouses often rely on disconnected spreadsheets, manual shelf counts, and unlinked order logs. This causes three core operational failures:
1. **Fragmented Stock Visibility**: Without a centralized inventory ledger partitioned by warehouse/location, managers cannot view accurate per-site quantities or coordinate replenishments.
2. **Overselling & Order-to-Stock Disconnect**: When order placement is decoupled from atomic stock deduction, orders can be accepted for items that are already depleted.
3. **Lack of Stock Reconciliation & Adjustment Auditability**: Physical cycle counts frequently diverge from system records due to shrinkage, damage, or manual entry errors, with no structured reconciliation workflow or adjustment audit trail.

**OmniStock** is designed as a Service-Oriented Architecture (SOA) microservices platform addressing authentication, product catalog, inventory control, and order orchestration, with multi-warehouse partitioning and stock reconciliation defined on the system roadmap.

---

## 2. User Personas

### Persona 1: Warehouse Manager — Ravi Kumar
- **Background**: 38 years old, 10+ years managing grocery/retail stockrooms and fulfillment operations; moderate tech comfort (familiar with spreadsheets, prefers simple web workflows).
- **Goals**:
  - Maintain accurate real-time stock quantities across storage locations.
  - Identify low-stock SKUs before stockouts disrupt order fulfillment.
  - Reconcile physical shelf counts against system records and review stock variances with an audit trail.
- **Pain Points**:
  - Manual stock counting and mismatched notebook/spreadsheet records.
  - Discovering stockouts only after customer orders fail.
  - No structured way to record damage, shrinkage, or inter-warehouse stock movements.

### Persona 2: Store Ops Clerk — Priya Nair
- **Background**: Frontline retail and dispatch associate responsible for day-to-day product updates, incoming restocks, and placing/tracking fulfillment orders.
- **Goals**:
  - Quickly look up product catalog details and current stock availability.
  - Place orders with immediate confirmation or clear rejection if stock is insufficient.
  - Log incoming supplier deliveries (restocks) and flag physical count discrepancies to the Warehouse Manager.
- **Pain Points**:
  - Juggling separate tools for catalog prices, stock counts, and order statuses.
  - Accidentally overselling items when stock levels are stale.
  - Unclear error handling when inventory updates conflict concurrently.

---

## 3. Functional Requirements

| ID | Requirement | Status | Code Evidence / Gap |
| :--- | :--- | :--- | :--- |
| **FR-1** | **User Registration & Login with Password Hashing**: Users can register with username/password/role and authenticate to obtain a signed JWT token (`BCrypt` hashed passwords). | **IMPLEMENTED** | `auth-service`: `AuthController` (`POST /auth/register`, `POST /auth/login`), `AuthServiceApplication` (`BCryptPasswordEncoder`), `JwtUtil`. |
| **FR-2** | **Token Validation**: Clients and services can validate issued JWT tokens and inspect claims. | **IMPLEMENTED** | `auth-service`: `AuthController.validateToken` (`GET /auth/validate`); `api-gateway`: `JwtAuthenticationFilter`. |
| **FR-3** | **Product Catalog CRUD**: Authenticated users can create, update, and delete products; anyone can browse products. | **IMPLEMENTED** | `product-service`: `ProductController` (`GET/POST/PUT/DELETE /products`), `Product` entity, `DataLoader`. |
| **FR-4** | **Single-Pool Inventory Tracking**: Track stock quantity and low-stock threshold per unique `productId`, with upsert and lookup endpoints. | **IMPLEMENTED** | `inventory-service`: `Inventory` (`productId` unique), `InventoryController` (`GET /inventory`, `GET /inventory/{id}`, `GET /inventory/product/{productId}`, `POST /inventory`). |
| **FR-5** | **Atomic Stock Deduction & Restock**: Deduct stock atomically when `stockQuantity >= quantity` (preventing negative stock under concurrent requests) and add stock on restock. | **IMPLEMENTED** | `inventory-service`: `InventoryRepository.deductStockByProductId` & `addStockByProductId`, `InventoryController` (`PUT .../deduct`, `PUT .../restock`). |
| **FR-6** | **Low-Stock Threshold Query**: Retrieve inventory records where `stockQuantity <= lowStockThreshold`. | **IMPLEMENTED** | `inventory-service`: `Inventory.isLowStock()`, `InventoryController.getLowStockItems` (`GET /inventory/low-stock`). |
| **FR-7** | **Order Placement with Synchronous Stock Verification**: Orders invoke inventory deduction via service discovery and record `CONFIRMED`, `REJECTED - Insufficient stock`, `REJECTED - Product not found in inventory`, or `FAILED` status. | **IMPLEMENTED** | `order-service`: `OrderController.placeOrder` (`POST /orders`), `InventoryClient` (`@FeignClient(name = "inventory-service")`). |
| **FR-8** | **Multi-Warehouse / Multi-Location Inventory Partitioning**: Model warehouses/locations (`Warehouse` entity or `warehouseId` key) and track independent stock levels per `(productId, warehouseId)`. | **PLANNED** | Missing from codebase. `Inventory.java` enforces `@Column(name = "product_id", unique = true)` allowing only one global record per product. |
| **FR-9** | **Stock Reconciliation & Variance Reporting**: Submit physical cycle counts per warehouse/product, compute `variance = physicalQty - systemQty`, and generate reconciliation reports. | **PLANNED** | Missing from codebase. No reconciliation entity, service, or endpoint exists. |
| **FR-10** | **Stock Adjustment & Immutable Audit Ledger**: Record manual stock adjustments with reason codes (`DAMAGE`, `SHRINKAGE`, `COUNT_CORRECTION`), operator identity (`X-User-Name`), and timestamp. | **PLANNED** | Missing from codebase. `PUT .../deduct` and `PUT .../restock` overwrite `stockQuantity` without an audit log or reason field. |
| **FR-11** | **Inter-Warehouse Stock Transfers**: Transfer stock quantities between source and destination warehouses atomically. | **PLANNED** | Missing from codebase. |
| **FR-12** | **Automated Low-Stock Alerts / Notifications**: Proactively notify managers via scheduled checks, webhooks, or events when stock drops below threshold. | **PLANNED** | Missing from codebase. Currently only on-demand polling via `GET /inventory/low-stock` exists. |
| **FR-13** | **Role-Based Access Control (RBAC) Enforcement**: Restrict catalog mutations, stock adjustments, and reconciliations to authorized roles (e.g., `ROLE_MANAGER` / `ROLE_ADMIN`) downstream. | **PLANNED** | `JwtAuthenticationFilter` forwards `X-User-Role`, but downstream controllers do not inspect or enforce roles. |

---

## 4. Non-Functional Requirements

| ID | Requirement | Status | Code Evidence / Gap |
| :--- | :--- | :--- | :--- |
| **NFR-1** | **Service Discovery & Zero Hardcoded Internal URLs**: Services register dynamically with Eureka and resolve peers via logical service names (`lb://...`, `@FeignClient`). | **IMPLEMENTED** | `eureka-server` (`8761`), `@EnableDiscoveryClient` / Eureka client configs across services, `lb://` routes in `api-gateway/application.yml`, `InventoryClient`. |
| **NFR-2** | **Database-Per-Service Schema Isolation**: Each domain microservice connects to its own isolated database (`auth_db`, `product_db`, `inventory_db`, `order_db`) with no cross-DB joins. | **IMPLEMENTED** | `postgres-init/init.sql` creates 4 databases; each service configures its own `spring.datasource.url` (note: all 4 currently share one `postgres` container in `docker-compose.yml`). |
| **NFR-3** | **Stateless Edge Authentication**: API Gateway enforces HMAC-SHA256 JWT validation with 24-hour expiration (`86400000` ms) on protected routes before routing downstream. | **IMPLEMENTED** | `api-gateway`: `JwtAuthenticationFilter`; `auth-service`: `JwtUtil` (`HS256`, `86400000` ms). |
| **NFR-4** | **Concurrency-Safe Stock Updates**: Prevent race conditions and negative stock during simultaneous order deductions. | **IMPLEMENTED** | `InventoryRepository.deductStockByProductId` executes atomic `UPDATE ... WHERE i.stockQuantity >= :quantity`. |
| **NFR-5** | **Containerized Independent Packaging & CI Tests**: Each backend service has its own `pom.xml`, `Dockerfile`, unit/integration tests (using H2), and GitHub Actions CI workflow. | **IMPLEMENTED** | Per-service `pom.xml` & `Dockerfile`; `.github/workflows/ci.yml` (`mvn clean test -B`). Note: `frontend/Dockerfile` & `frontend/src` are missing for the Compose `frontend` entry. |
| **NFR-6** | **API Gateway Rate Limiting & Resilience Filters**: Protect gateway endpoints with rate limiting (`RequestRateLimiter`) and downstream circuit breakers/retries. | **PLANNED** | Absent from `api-gateway/pom.xml` and `api-gateway/application.yml`. |
| **NFR-7** | **Production Secret Management & Schema Migrations**: Require externalized `JWT_SECRET`/DB credentials (no hardcoded fallbacks) and versioned migrations (Flyway/Liquibase) instead of `ddl-auto=update`. | **PLANNED** | Configs currently define default fallback values (`JWT_SECRET`, `12345`) and `spring.jpa.hibernate.ddl-auto=update`. |
| **NFR-8** | **Observability & Centralized Metrics**: Expose health checks, metrics, and distributed trace IDs across services (`spring-boot-starter-actuator`, Micrometer/OpenTelemetry). | **PLANNED** | No Actuator, metrics, or tracing dependencies exist in any service `pom.xml`. |

---

## 5. Use-Case Flows

### UC-1: User Authentication (`IMPLEMENTED`)
- **Actor**: Warehouse Manager or Store Ops Clerk
- **Flow**:
  1. Actor submits `POST /auth/register` or `POST /auth/login` via API Gateway (`8080`) -> routed to `auth-service` (`8084`).
  2. `AuthController` verifies credentials against `auth_db` using `BCryptPasswordEncoder` and returns a signed JWT (`24h` expiry).
  3. Actor includes `Authorization: Bearer <token>` on subsequent protected requests.

### UC-2: Product Catalog & Initial Stock Setup (`IMPLEMENTED`)
- **Actor**: Store Ops Clerk / Warehouse Manager (authenticated)
- **Flow**:
  1. Actor sends `POST /products` with JWT -> `JwtAuthenticationFilter` validates token and routes to `product-service` (`8081`), persisting to `product_db` (`201 Created`).
  2. Actor sends `POST /inventory` with JWT -> routed to `inventory-service` (`8082`), creating or updating the single-pool stock record and `lowStockThreshold` in `inventory_db`.

### UC-3: Order Placement & Atomic Stock Deduction (`IMPLEMENTED`)
- **Actor**: Store Ops Clerk (authenticated)
- **Flow**:
  1. Actor sends `POST /orders` with JWT (`productId`, `quantity`) -> `JwtAuthenticationFilter` validates token and forwards `X-User-Name` and `X-User-Role` to `order-service` (`8083`).
  2. `OrderController.placeOrder` invokes `InventoryClient.deductStock(productId, quantity)` over OpenFeign + Eureka.
  3. `inventory-service` executes `InventoryRepository.deductStockByProductId`:
     - If sufficient stock exists, quantity is atomically decremented and `order-service` saves the order with status `CONFIRMED` (`201 Created`).
     - If stock is insufficient (`400`) or missing (`404`), `order-service` catches `FeignException` and saves the order with `REJECTED - Insufficient stock` or `REJECTED - Product not found in inventory`.

### UC-4: Low-Stock Inspection (`IMPLEMENTED`)
- **Actor**: Warehouse Manager
- **Flow**:
  1. Actor sends `GET /inventory/low-stock` (public read route) -> routed to `inventory-service`.
  2. Service filters inventory items where `stockQuantity <= lowStockThreshold` and returns the matching list.

### UC-5: Multi-Warehouse Stock Reconciliation & Adjustment (`PLANNED`)
- **Actor**: Warehouse Manager
- **Flow**:
  1. Manager selects a specific `warehouseCode` and initiates a cycle count.
  2. Manager submits physical shelf counts per SKU to a reconciliation endpoint.
  3. System compares `physicalQty` vs. `systemQty` in that warehouse, flags variances, applies approved stock adjustments with a reason code, and writes an immutable audit entry recording the operator and timestamp.
