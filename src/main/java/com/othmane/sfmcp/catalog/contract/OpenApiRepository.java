package com.othmane.sfmcp.catalog.contract;

import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Repository
public class OpenApiRepository {

    private static final List<OpenApiSpec> SPECS = List.of(
            new OpenApiSpec("payment-service", "2.3.1", """
                    openapi: "3.0.3"
                    info:
                      title: Payment Service API
                      version: "2.3.1"
                    paths:
                      /payments:
                        post:
                          summary: Initiate a payment
                          requestBody:
                            required: true
                            content:
                              application/json:
                                schema:
                                  $ref: '#/components/schemas/PaymentRequest'
                          responses:
                            "201":
                              description: Payment created
                              content:
                                application/json:
                                  schema:
                                    $ref: '#/components/schemas/Payment'
                      /payments/{id}:
                        get:
                          summary: Get payment by ID
                          parameters:
                            - name: id
                              in: path
                              required: true
                              schema:
                                type: string
                          responses:
                            "200":
                              description: Payment found
                            "404":
                              description: Payment not found
                      /payments/{id}/refund:
                        post:
                          summary: Refund a payment
                          parameters:
                            - name: id
                              in: path
                              required: true
                              schema:
                                type: string
                          responses:
                            "200":
                              description: Refund initiated
                    components:
                      schemas:
                        PaymentRequest:
                          type: object
                          required: [orderId, amount, currency]
                          properties:
                            orderId:
                              type: string
                            amount:
                              type: number
                            currency:
                              type: string
                        Payment:
                          type: object
                          properties:
                            id:
                              type: string
                            orderId:
                              type: string
                            amount:
                              type: number
                            currency:
                              type: string
                            status:
                              type: string
                              enum: [PENDING, COMPLETED, FAILED, REFUNDED]
                    """),
            new OpenApiSpec("order-service", "1.8.0", """
                    openapi: "3.0.3"
                    info:
                      title: Order Service API
                      version: "1.8.0"
                    paths:
                      /orders:
                        get:
                          summary: List orders
                          parameters:
                            - name: customerId
                              in: query
                              schema:
                                type: string
                            - name: status
                              in: query
                              schema:
                                type: string
                                enum: [PENDING, CONFIRMED, SHIPPED, DELIVERED, CANCELLED]
                          responses:
                            "200":
                              description: List of orders
                        post:
                          summary: Create an order
                          requestBody:
                            required: true
                            content:
                              application/json:
                                schema:
                                  $ref: '#/components/schemas/OrderRequest'
                          responses:
                            "201":
                              description: Order created
                      /orders/{id}:
                        get:
                          summary: Get order by ID
                          parameters:
                            - name: id
                              in: path
                              required: true
                              schema:
                                type: string
                          responses:
                            "200":
                              description: Order found
                            "404":
                              description: Order not found
                        delete:
                          summary: Cancel an order
                          parameters:
                            - name: id
                              in: path
                              required: true
                              schema:
                                type: string
                          responses:
                            "204":
                              description: Order cancelled
                    components:
                      schemas:
                        OrderRequest:
                          type: object
                          required: [customerId, items]
                          properties:
                            customerId:
                              type: string
                            items:
                              type: array
                              items:
                                type: object
                                properties:
                                  productId:
                                    type: string
                                  quantity:
                                    type: integer
                    """),
            new OpenApiSpec("user-service", "2.0.0", """
                    openapi: "3.0.3"
                    info:
                      title: User Service API
                      version: "2.0.0"
                    paths:
                      /users:
                        get:
                          summary: List users
                          responses:
                            "200":
                              description: List of users
                        post:
                          summary: Create a user
                          requestBody:
                            required: true
                            content:
                              application/json:
                                schema:
                                  $ref: '#/components/schemas/UserRequest'
                          responses:
                            "201":
                              description: User created
                      /users/{id}:
                        get:
                          summary: Get user by ID
                          parameters:
                            - name: id
                              in: path
                              required: true
                              schema:
                                type: string
                          responses:
                            "200":
                              description: User found
                            "404":
                              description: User not found
                        put:
                          summary: Update a user
                          parameters:
                            - name: id
                              in: path
                              required: true
                              schema:
                                type: string
                          responses:
                            "200":
                              description: User updated
                        delete:
                          summary: Delete a user
                          parameters:
                            - name: id
                              in: path
                              required: true
                              schema:
                                type: string
                          responses:
                            "204":
                              description: User deleted
                    components:
                      schemas:
                        UserRequest:
                          type: object
                          required: [email, firstName, lastName]
                          properties:
                            email:
                              type: string
                              format: email
                            firstName:
                              type: string
                            lastName:
                              type: string
                            role:
                              type: string
                              enum: [CUSTOMER, ADMIN]
                    """)
    );

    private static final Map<String, OpenApiSpec> BY_SERVICE_ID = SPECS.stream()
            .collect(Collectors.toMap(OpenApiSpec::serviceId, s -> s));

    public Optional<OpenApiSpec> findByServiceId(String serviceId) {
        return Optional.ofNullable(BY_SERVICE_ID.get(serviceId.toLowerCase()));
    }
}
