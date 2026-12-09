package com.othmane.sfmcp.catalog.readme;

import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Repository
public class ReadmeRepository {

    private static final List<Readme> READMES = List.of(
            new Readme("payment-service", """
                    # Payment Service

                    Handles payment processing, refunds, and transaction history for the platform.

                    ## Responsibilities
                    - Initiate and confirm payments via external PSP (Stripe)
                    - Process refunds
                    - Expose transaction history

                    ## Endpoints
                    - `POST /payments` — initiate a payment
                    - `GET  /payments/{id}` — get payment details
                    - `POST /payments/{id}/refund` — refund a payment

                    ## Dependencies
                    - **order-service** — to validate the order before payment
                    - **notification-service** — to send payment confirmation emails

                    ## On-call
                    Contact: alice.martin@acme.com
                    Team: payments
                    """),
            new Readme("order-service", """
                    # Order Service

                    Manages the full lifecycle of customer orders.

                    ## Responsibilities
                    - Create, update, and cancel orders
                    - Coordinate with inventory and payment services
                    - Publish order events to Kafka

                    ## Endpoints
                    - `GET  /orders` — list orders (filterable by customer and status)
                    - `POST /orders` — create an order
                    - `GET  /orders/{id}` — get order details
                    - `DELETE /orders/{id}` — cancel an order

                    ## Events published
                    - `order.created` → topic: `orders`
                    - `order.cancelled` → topic: `orders`

                    ## Dependencies
                    - **inventory-service** — stock reservation
                    - **payment-service** — payment initiation

                    ## On-call
                    Contact: bob.dupont@acme.com
                    Team: commerce
                    """),
            new Readme("inventory-service", """
                    # Inventory Service

                    Tracks product stock levels and handles reservation logic.

                    ## Responsibilities
                    - Maintain real-time stock counts per product
                    - Reserve stock on order creation
                    - Release stock on order cancellation

                    ## Endpoints
                    - `GET  /inventory/{productId}` — get stock level
                    - `POST /inventory/{productId}/reserve` — reserve units
                    - `POST /inventory/{productId}/release` — release units

                    ## Dependencies
                    - Consumes `order.created` and `order.cancelled` events from Kafka

                    ## On-call
                    Contact: bob.dupont@acme.com
                    Team: commerce
                    """),
            new Readme("notification-service", """
                    # Notification Service

                    Sends transactional emails and push notifications to customers.

                    ## Responsibilities
                    - Email delivery via SendGrid
                    - Push notifications via Firebase
                    - Consumes domain events and maps them to notification templates

                    ## Events consumed
                    - `order.created` → sends order confirmation email
                    - `payment.completed` → sends payment receipt
                    - `payment.refunded` → sends refund confirmation

                    ## Dependencies
                    - SendGrid (external)
                    - Firebase Cloud Messaging (external)

                    ## On-call
                    Contact: carol.smith@acme.com
                    Team: platform
                    """),
            new Readme("user-service", """
                    # User Service

                    Central identity and profile store for all platform users.

                    ## Responsibilities
                    - User registration and profile management
                    - Role management (CUSTOMER, ADMIN)
                    - Delegates authentication to Keycloak

                    ## Endpoints
                    - `GET  /users` — list users (admin only)
                    - `POST /users` — create a user
                    - `GET  /users/{id}` — get user profile
                    - `PUT  /users/{id}` — update profile
                    - `DELETE /users/{id}` — delete user

                    ## Dependencies
                    - **Keycloak** — authentication and token issuance

                    ## On-call
                    Contact: david.lee@acme.com
                    Team: identity
                    """),
            new Readme("api-gateway", """
                    # API Gateway

                    Single entry point for all external traffic. Routes requests to downstream services.

                    ## Responsibilities
                    - Request routing and load balancing
                    - JWT validation (delegated to Keycloak)
                    - Rate limiting and circuit breaking
                    - Request/response logging

                    ## Routes
                    - `/payments/**` → payment-service
                    - `/orders/**` → order-service
                    - `/inventory/**` → inventory-service
                    - `/users/**` → user-service

                    ## Dependencies
                    - All downstream services
                    - **Keycloak** — JWT public key

                    ## On-call
                    Contact: carol.smith@acme.com
                    Team: platform
                    """),
            new Readme("analytics-service", """
                    # Analytics Service

                    Provides business intelligence dashboards and reporting APIs.

                    ## Responsibilities
                    - Aggregate order and payment data
                    - Expose metrics for the BI dashboard
                    - Nightly batch jobs via scheduled tasks

                    ## Endpoints
                    - `GET /analytics/revenue` — daily/monthly revenue breakdown
                    - `GET /analytics/orders` — order volume metrics

                    ## Dependencies
                    - Reads from a read replica of the orders and payments databases

                    ## On-call
                    Contact: emma.chen@acme.com
                    Team: data
                    """),
            new Readme("front-office", """
                    # Front Office

                    Customer-facing web application built with Angular 19.

                    ## Responsibilities
                    - Product catalogue browsing
                    - Shopping cart and checkout flow
                    - Order history and tracking

                    ## Key modules
                    - `CatalogModule` — product listing and search
                    - `CartModule` — cart management
                    - `CheckoutModule` — payment and address flow
                    - `AccountModule` — profile and order history

                    ## Dependencies
                    - **api-gateway** — all API calls go through the gateway
                    - Keycloak JS adapter — authentication

                    ## On-call
                    Contact: emma.chen@acme.com
                    Team: commerce
                    """)
    );

    private static final Map<String, Readme> BY_SERVICE_ID = READMES.stream()
            .collect(Collectors.toMap(Readme::serviceId, r -> r));

    public List<Readme> findAll() {
        return READMES;
    }

    public Optional<Readme> findByServiceId(String serviceId) {
        return Optional.ofNullable(BY_SERVICE_ID.get(serviceId.toLowerCase()));
    }
}
