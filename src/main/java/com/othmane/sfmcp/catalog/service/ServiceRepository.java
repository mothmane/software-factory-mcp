package com.othmane.sfmcp.catalog.service;

import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class ServiceRepository {

    private static final List<Service> SERVICES = List.of(
            new Service("payment-service", "Payment Service", "alice.martin@acme.com", "payments",
                    List.of(new Technology("Java", "24"), new Technology("Spring Boot", "3.4.0"), new Technology("PostgreSQL", "16")),
                    "2.3.1", "stable"),
            new Service("order-service", "Order Service", "bob.dupont@acme.com", "commerce",
                    List.of(new Technology("Java", "24"), new Technology("Spring Boot", "3.4.0"), new Technology("Kafka", "3.7")),
                    "1.8.0", "stable"),
            new Service("inventory-service", "Inventory Service", "bob.dupont@acme.com", "commerce",
                    List.of(new Technology("Java", "21"), new Technology("Spring Boot", "3.1.0"), new Technology("MongoDB", "7.0")),
                    "1.2.0", "stable"),
            new Service("notification-service", "Notification Service", "carol.smith@acme.com", "platform",
                    List.of(new Technology("Node.js", "22"), new Technology("Express", "4.19")),
                    "3.1.0", "stable"),
            new Service("user-service", "User Service", "david.lee@acme.com", "identity",
                    List.of(new Technology("Java", "24"), new Technology("Spring Boot", "3.4.0"), new Technology("Keycloak", "24")),
                    "2.0.0", "stable"),
            new Service("api-gateway", "API Gateway", "carol.smith@acme.com", "platform",
                    List.of(new Technology("Java", "24"), new Technology("Spring Boot", "3.4.0"), new Technology("Spring Cloud Gateway", "4.1")),
                    "1.5.0", "stable"),
            new Service("front-office", "Front Office", "emma.chen@acme.com", "commerce",
                    List.of(new Technology("Angular", "19"), new Technology("TypeScript", "5.4"), new Technology("Node.js", "22")),
                    "4.2.0", "stable"),
            new Service("analytics-service", "Analytics Service", "emma.chen@acme.com", "data",
                    List.of(new Technology("Python", "3.12"), new Technology("FastAPI", "0.111"), new Technology("Pandas", "2.2")),
                    "0.9.0", "beta")
    );

    public List<Service> findAll() {
        return SERVICES;
    }

    public Optional<Service> findById(String id) {
        return SERVICES.stream().filter(s -> s.id().equalsIgnoreCase(id)).findFirst();
    }

    public Optional<Service> findByApiPath(String apiPath) {
        return SERVICES.stream()
                .filter(s -> apiPath.startsWith("/" + s.id()) || apiPath.startsWith("/" + s.team()))
                .findFirst();
    }
}
