# ADR 0001: One modular monolith with a contract-only API module

- **Status:** Accepted
- **Date:** 2026-12-18
- **Decision owner:** Project owner

## Context

Citewise is a portfolio project built and operated by one developer. It must
demonstrate production-minded backend engineering without introducing
distributed-system overhead. The API contract also needs to be reusable without
leaking Spring, persistence, or domain implementation into request and response
types.

## Decision

1. Build a single deployable Spring Boot application in the `server` Gradle
   subproject. There are no microservices.
2. Keep request and response DTOs in the `api-contract` Gradle subproject. It
   contains DTOs and Jakarta Validation annotations only. It must not depend on
   Spring, a persistence framework, or server implementation packages.
3. Inside `server`, separate business boundaries as packages when those
   capabilities arrive: `intake`, `rules`, `catalog`, `findings`,
   `notifications`, and `operations`. ArchUnit rules guard the module
   boundaries. The first rule, in Stage 1, guards the independence of
   `api-contract`.
4. Prefer explicit, one-way dependencies. Cross-module orchestration belongs in
   the composition layer, not in a rule or a DTO.

## Consequences

- One process, one database, one build, and one container image are enough for
  local development and for the Stage 7 delivery.
- DTOs can be serialized and validated without starting Spring.
- A boundary violation fails a test rather than depending on code review.
- Package boundaries are not compile-time Gradle boundaries inside `server`;
  ArchUnit enforcement is what makes them real. If a boundary proves difficult
  to enforce, the alternative is a Gradle subproject, not a microservice.
- Any future extraction into a service must be driven by a concrete scaling or
  ownership need, not by an anticipated one.
