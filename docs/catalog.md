# Catalog

The catalog is the core domain. All data lives in-memory — no database. Three repositories back the MCP layer.

---

## Domain model

```
Service
├── id          String          e.g. "payment-service"
├── name        String          e.g. "Payment Service"
├── owner       String          contact email
├── team        String          e.g. "payments"
├── stack       List<Technology>
│   ├── name    String          e.g. "Spring Boot"
│   └── version String          e.g. "3.4.0"
├── version     String          service version e.g. "2.3.1"
└── status      String          "stable" | "beta"
```

---

## Services

| ID | Name | Team | Owner | Version | Status |
|---|---|---|---|---|---|
| `payment-service` | Payment Service | payments | alice.martin@acme.com | 2.3.1 | stable |
| `order-service` | Order Service | commerce | bob.dupont@acme.com | 1.8.0 | stable |
| `inventory-service` | Inventory Service | commerce | bob.dupont@acme.com | 1.2.0 | stable |
| `notification-service` | Notification Service | platform | carol.smith@acme.com | 3.1.0 | stable |
| `user-service` | User Service | identity | david.lee@acme.com | 2.0.0 | stable |
| `api-gateway` | API Gateway | platform | carol.smith@acme.com | 1.5.0 | stable |
| `front-office` | Front Office | commerce | emma.chen@acme.com | 4.2.0 | stable |
| `analytics-service` | Analytics Service | data | emma.chen@acme.com | 0.9.0 | beta |

### Technology stacks

| Service | Stack |
|---|---|
| `payment-service` | Java 24, Spring Boot 3.4.0, PostgreSQL 16 |
| `order-service` | Java 24, Spring Boot 3.4.0, Kafka 3.7 |
| `inventory-service` | Java 21, Spring Boot 3.1.0, MongoDB 7.0 |
| `notification-service` | Node.js 22, Express 4.19 |
| `user-service` | Java 24, Spring Boot 3.4.0, Keycloak 24 |
| `api-gateway` | Java 24, Spring Boot 3.4.0, Spring Cloud Gateway 4.1 |
| `front-office` | Angular 19, TypeScript 5.4, Node.js 22 |
| `analytics-service` | Python 3.12, FastAPI 0.111, Pandas 2.2 |

---

## Repositories

### ServiceRepository

Source of truth for service metadata.

| Method | Description |
|---|---|
| `findAll()` | Returns all 8 services |
| `findById(id)` | Case-insensitive lookup by service ID |
| `findByApiPath(path)` | Matches path prefix against `/{serviceId}` or `/{team}` |

### OpenApiRepository

Holds OpenAPI YAML specs. Currently covers 3 services:

| Service | Version |
|---|---|
| `payment-service` | 2.3.1 |
| `order-service` | 1.8.0 |
| `user-service` | 2.0.0 |

| Method | Description |
|---|---|
| `findByServiceId(id)` | Returns the spec for the service, if one exists |

### ReadmeRepository

Holds Markdown documentation for all 8 services. Each README covers: responsibilities, endpoints, dependencies, and on-call contact.

| Method | Description |
|---|---|
| `findByServiceId(id)` | Returns the README for the service |
| `findAll()` | Returns all READMEs (used by the `onboarding` and `impact-analysis` prompts) |
