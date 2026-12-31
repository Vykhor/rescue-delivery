# Rescue delivery

English | [Українська](README_uk.md)

Backend service that lets a customer redirect an in-transit parcel to another pickup point.
The customer finds a suitable point, takes a slot, can safely repeat the request if the response
was lost, and gets a suggestion if the chosen point is already full.

Behaviour is defined in [SPEC.md](SPEC.md). A possible future version is described in the
[design note](docs/design-note.md). C1-C4 diagrams:
[current version](docs/c4-current.md), [future version](docs/c4-future.md).

## Prerequisites

- JDK 17 or later, with `JAVA_HOME` set
- Internet access for the first build, to download Maven and the dependencies

Maven itself does not need to be installed: the project includes the Maven Wrapper.
On Windows, use `.\mvnw.cmd` instead of `./mvnw` in all commands below.

## Tests

```bash
./mvnw clean verify
```

This builds the project and runs all tests: business rules, races between parallel requests, and
the HTTP contract.

## Demo

```bash
./mvnw spring-boot:test-run
```

The demo starts the application on a free port with fresh data, runs the task example over HTTP
and prints the result of every step. It then stops the application. The command fails if a step
gives an unexpected result.

## Run the application

```bash
./mvnw spring-boot:run
```

The service listens on port 8080. Swagger UI: <http://localhost:8080/swagger-ui/index.html>

| Operation | Request | Headers |
|---|---|---|
| Find pickup points | `GET /api/v1/parcels/{parcelId}/pickup-points` | `X-Caller-Id` |
| Redirect a parcel | `POST /api/v1/parcels/{parcelId}/redirections` | `X-Caller-Id`, `Idempotency-Key` |

Example (Bash):

```bash
curl http://localhost:8080/api/v1/parcels/P1/pickup-points -H "X-Caller-Id: U1"

curl -X POST http://localhost:8080/api/v1/parcels/P1/redirections \
  -H "X-Caller-Id: U1" -H "Idempotency-Key: key-1" \
  -H "Content-Type: application/json" -d '{"pointId": "B"}'
```

Errors are returned as `ProblemDetail` with a stable `code`. All codes are listed in
[SPEC.md](SPEC.md), section 5.

## Reset the state

Stop the application with `Ctrl+C` and start it again. All slots, statuses, receipts and request
keys return to the initial data in `src/main/resources/parcels.json`. The application never writes
to this file, and there is no reset endpoint.

## Limit of the concurrency guarantee

Parallel requests never overbook a point or redirect a parcel twice, because one lock guards all
state and the whole confirmation runs inside it.

**This holds only within one running process.** Several instances would each have their own state and
lock, so together they could overbook a point. All state, including receipts and request keys, is
lost on restart, so a retry sent after a restart is treated as a new request.

## Design trade-off

**One lock for all state, instead of a lock per parcel and pickup point.**

- **Gain:** the code is simple and easy to check. There is no lock order to get wrong and no
  deadlock, and a suggestion for a full point is based on a consistent view of all points.
- **Cost:** all requests wait for each other, even when they concern different parcels and points.

This is acceptable here because the work under the lock is short and only touches memory. It would
not be acceptable if a call to a database or a partner had to run under the lock.

## First improvement before production

Move the state to a shared transactional database. A conditional update would take a slot only when
one is free, and a unique constraint on caller and request key would protect retries. This removes
both limits described above: state would survive a restart, and the guarantee would hold across
several instances.

Authentication must also be in place before real use: the service currently trusts `X-Caller-Id`.

## Unfinished work

- Errors outside the specification, such as an unknown URL (404), a wrong method (405) or a wrong
  content type (415), are returned without a `code`.
- Receipts and request keys are never removed, so memory use grows until a restart.
- The build targets Java 17 but has only been run on JDK 22 so far.

## Use of an AI assistant

The code was written with Claude Code, following the rules in [CLAUDE.md](CLAUDE.md).

### Example 1: one repository with one lock (kept)

- **Asked:** generate the entities and the repository layer according to `SPEC.md`.
- **Suggested:** a single repository for parcels, points and receipts, instead of one per entity. It
  owns the only lock and offers `executeAtomically(...)` for operations with several steps.
- **Decision:** kept, because the specification requires one lock for all mutable state.
- **Checked:** three race tests, each repeated 50 times, and tests that a failed call changes nothing.

### Example 2: boundary between controller and service (changed)

- **Asked:** create the controller.
- **Suggested:** the service returned entities, and the controller converted them to DTOs with the
  mapper.
- **Decision:** changed. The controller now depends only on the service, the service calls the mapper
  and returns DTOs, and controller methods return `ResponseEntity`. The rule was added to `CLAUDE.md`.
- **Checked:** the full build, with the same test scenarios, and the task example on the running
  application.

### Investigated risk: race tests that prove nothing

A race test can pass by luck, or because the threads never really compete. In that case it would not
notice a missing lock.

To check this, the lock around the confirmation was removed in a temporary copy of the project and the
race tests were run again. 137 of 150 runs failed, with failures in all three tests. With the lock in
place, all 150 pass. A single run can still pass without the lock, which is why each test is repeated.
