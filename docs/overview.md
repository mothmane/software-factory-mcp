# Software Factory MCP — Overview

## What it is

Software Factory MCP is a [Model Context Protocol](https://modelcontextprotocol.io) server that exposes an internal microservices catalog to AI assistants (Claude Code, MCP Inspector, etc.). It lets an AI agent query service ownership, technology stacks, OpenAPI contracts, and README documentation — and use that knowledge to answer engineering questions, plan migrations, onboard new engineers, or analyse blast radius.

## Stack

| Layer | Technology |
|---|---|
| Runtime | Java 25 |
| Framework | Spring Boot 4.2.0 (WebFlux / reactive) |
| MCP | Spring AI 2.1.0 — `spring-ai-starter-mcp-server-webflux` |
| Security | Spring Security OAuth2 Resource Server + Keycloak 26 |
| Transport | Streamable HTTP (`/mcp`) |

## High-level architecture

```
┌─────────────────────────────────────────────────────┐
│  MCP Client (Claude Code / Inspector)               │
└────────────────────┬────────────────────────────────┘
                     │  HTTP  Bearer <JWT>
                     ▼
┌─────────────────────────────────────────────────────┐
│  Software Factory MCP Server  :8080                 │
│                                                     │
│  ┌─────────────┐  ┌──────────────┐  ┌───────────┐  │
│  │   Tools     │  │  Resources   │  │  Prompts  │  │
│  │ list_serv.  │  │ service://   │  │ overview  │  │
│  │ get_service │  │ {id}/readme  │  │ migration │  │
│  │ find_owner  │  └──────────────┘  │ onboarding│  │
│  │ get_openapi │                    │ impact    │  │
│  └──────┬──────┘                    └───────────┘  │
│         │                                           │
│  ┌──────▼──────────────────────────────────────┐   │
│  │  Catalog  (in-memory)                        │   │
│  │  ServiceRepository  │  OpenApiRepository     │   │
│  │  ReadmeRepository   │  (8 services)          │   │
│  └──────────────────────────────────────────────┘   │
└─────────────────────────────────────────────────────┘
                     │  JWT validation (JWKS)
                     ▼
┌─────────────────────────────────────────────────────┐
│  Keycloak  :8180   realm: software-factory          │
└─────────────────────────────────────────────────────┘
```

## Project layout

```
src/main/java/com/othmane/sfmcp/
├── SoftwareFactoryMcpApplication.java   Entry point
├── config/
│   ├── McpConfig.java                   Registers MCP tools
│   ├── SecurityConfig.java              OAuth2 WebFlux security chain
│   └── OAuthMetadataController.java     RFC 8414 / RFC 9728 discovery endpoints
├── catalog/
│   ├── service/
│   │   ├── Service.java                 Record: id, name, owner, team, stack, version, status
│   │   ├── Technology.java              Record: name, version
│   │   └── ServiceRepository.java       In-memory store of 8 services
│   ├── ownership/
│   │   └── Owner.java                   Record: serviceId, serviceName, team, contact
│   ├── contract/
│   │   ├── OpenApiSpec.java             Record: serviceId, version, content (YAML)
│   │   └── OpenApiRepository.java       OpenAPI specs for 3 services
│   └── readme/
│       ├── Readme.java                  Record: serviceId, content (Markdown)
│       └── ReadmeRepository.java        READMEs for all 8 services
└── mcp/
    ├── tools/
    │   ├── ServiceTools.java            list_services, get_service
    │   ├── OwnershipTools.java          find_owner
    │   └── ContractTools.java           get_openapi
    ├── resources/
    │   └── ReadmeResource.java          service://{id}/readme
    └── prompts/
        └── CatalogPrompts.java          service-overview, migration-plan, onboarding, impact-analysis
```
