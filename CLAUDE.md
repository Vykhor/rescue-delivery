# CLAUDE.md

## Project

Backend service that lets a customer redirect an in-transit parcel to another pickup point.

`SPEC.md` is the source of truth for behaviour: endpoints, business rules, error codes, test scenarios. Read it before changing any behaviour.

## Commands

```bash
./mvnw clean verify                    # required check before a task is done
./mvnw test -Dtest=ClassName#method    # run one test
./mvnw spring-boot:run                 # start the application
```

Always use the Maven Wrapper, not a locally installed `mvn`.

## Stack

- Java 17, Spring Boot 3, Maven
- JUnit, Mockito and AssertJ for tests
- MapStruct for mapping
- Jackson for serialization
- `spring-boot-starter-validation` for request validation
- Swagger (OpenAPI) through springdoc 2.x; the 3.x line targets Spring Boot 4
- Do not use Lombok

## Structure

Base package `com.redirect`, organised by layer:

```
config/        Spring and OpenAPI configuration
controller/    HTTP only: read the request, call a service, return a ResponseEntity
dto/           request and response records
entity/        in-memory state records and enums
exceptions/    custom exceptions and ServletGlobalExceptionHandler
mapper/        MapStruct mappers, entity <-> DTO, called only by services
repository/    in-memory state, loading of initial data
service/       service interfaces
service/impl/  service implementations
```

## Naming and design

- DTO class names end with `Dto`, entity class names end with `Entity`. Both are records.
- Every service has an interface `XxxService` in `service` and an implementation `XxxServiceImpl` in `service.impl`.
- Controllers and other services inject the interface, never the implementation.
- Controllers depend on services only. They never use mappers, repositories or entities.
- Service methods called by controllers return DTOs, never entities. The service implementation calls the mapper.
- Controller methods return `ResponseEntity<T>`, where `T` is the type returned by the service method.
- Services that are used only by other services, such as `PickupPointSelectionService`, may work with entities.
- Repositories do not need interfaces.
- Constructor injection only.

## Code style

- Always prefer the Stream API to loops where possible.
- Streams have no side effects: never change state in `map`, `peek` or `forEach`. Do not use `parallelStream()`.
- Code, comments and documentation are in English. `README_UK.md` is a Ukrainian translation of `README.md`; keep both in sync.

## HTTP API

- Endpoints follow RESTful conventions and are versioned: `/api/v1/...`
- Errors are handled in one dedicated class in `exceptions`:
  `public class ServletGlobalExceptionHandler extends ResponseEntityExceptionHandler`
- Error responses use `ProblemDetail` with a stable `code` property.

## State

- State is in memory. Restarting the application resets it; do not add a reset endpoint.
- Confirmation must stay atomic. Follow the check order and locking rules in `SPEC.md`.

## Tests

- Test services as plain JUnit, without a Spring context.
- One small `MockMvc` test class covers the HTTP contract: status codes, headers and the error format. Business rules stay in service tests.
- There is no coverage threshold. The scenarios listed in `SPEC.md` are mandatory.

## Working rules

- If a requirement is ambiguous, ask. Do not guess.
- Ask for permission before adding any dependency.
- Do not commit. The user makes all commits.
- Never weaken or delete a test to make the build pass.
- Do not go beyond the scope defined in `SPEC.md`.