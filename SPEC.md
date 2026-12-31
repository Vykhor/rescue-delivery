# Parcel redirection: specification

Items marked **[A]** are our assumptions where the task is ambiguous. Requirement IDs (`FR`, `NFR`, `TL`) are stable: do not renumber them, add new ones at the end.

## 1. Goal and scope

A customer is leaving town while their parcel is in transit. They find a pickup point, secure a slot, retry safely after a lost response, and recover if the point fills up first.

- **NFR-9.** Out of scope: custom UI (Swagger UI is allowed), database, authentication, deployment, real integrations, state that survives a restart.

## 2. Data and demo

- Parcel: `id`, `owner`, `country`, `grams`, `status` (`IN_TRANSIT`, `DELIVERED`, `REDIRECTED`)
- Pickup point: `id`, `country`, `maxGrams`, `slots`, `meters`
- Receipt: `confirmationId`, `parcelId`, `pointId`

Requirements:

- **FR-22.** Initial data is loaded into memory from `src/main/resources/parcels.json` at startup. The file is never written to.
- **FR-23.** Restarting the application resets all state (slots, statuses, receipts, keys) to `parcels.json`. There is no reset endpoint.
- **FR-24.** A runnable demo, started with a documented command, reproduces the task example from section 6 on fresh data and shows the result of every step. Both U1 confirmations show the same receipt and B ends with one slot.

## 3. Functional requirements

### 3.1 Access
- **FR-1.** Every operation accepts a caller ID and a parcel ID. The caller ID is trusted.
- **FR-2.** Only the owner can view or redirect a parcel.
- **FR-3.** An unknown parcel and another person's parcel produce the same status, code and text.

### 3.2 Find options
- **FR-4.** Only `IN_TRANSIT` parcels qualify. Any other status is an error with a reason **[A]**.
- **FR-5.** A point is **suitable** when its country equals the parcel's country and `maxGrams >= grams`. A suitable point is **available** when `slots > 0`. Only available points are returned.
- **FR-6.** Sort by `meters` ascending, then by `id` ascending in string order **[A]**.
- **FR-7.** If no point matches, return an empty list.

### 3.3 Confirm
- **FR-8.** Input: caller, parcel, point and a nonempty request key. A key made only of whitespace counts as empty **[A]**.
- **FR-9.** Eligibility is checked again at confirmation.
- **FR-10.** Success takes one slot and sets the parcel to `REDIRECTED`.
- **FR-11.** Success returns a receipt with a stable confirmation ID, parcel and point.
- **FR-12.** A parcel can be redirected once. A new key for a redirected parcel is an error without the receipt **[A]**.
- **FR-13.** An unknown point and an unsuitable point are separate errors with a reason **[A]**.

Checks run in this order, as one atomic operation:

1. The parcel exists and belongs to the caller (FR-2, FR-3, FR-18).
2. If the caller already used the key successfully: same parcel and point return the original receipt (FR-15), anything else is a conflict (FR-16).
3. The parcel is `IN_TRANSIT` (FR-4, FR-12).
4. The point exists and is suitable (FR-5, FR-13).
5. The point has a free slot (FR-19, FR-20).
6. Take one slot, set the parcel to `REDIRECTED`, store the receipt under the key (FR-10, FR-11).

The key check comes before the status check because a successful request changes the status, and its retry must still return the receipt.

### 3.4 Retries
- **FR-14.** Keys are scoped to the caller: two callers may use the same key.
- **FR-15.** An identical retry of a successful request returns the original receipt, even after the parcel changes status.
- **FR-16.** Reusing a successful key with a different parcel or point is a conflict.
- **FR-17.** Failed attempts do not reserve the key.
- **FR-18.** Ownership is checked before any receipt is exposed.

### 3.5 Recovery
- **FR-19.** If a suitable point is full, return a clear reason. An unsuitable point is reported as unsuitable even if it is also full, without a suggestion **[A]**.
- **FR-20.** With the reason, return the best available point by the order in FR-6, or state that none remain.
- **FR-21.** Never switch the point automatically. The suggestion is not reserved **[A]**.

## 4. Non-functional requirements

### 4.1 Concurrency and integrity
- **NFR-1.** Concurrent calls in one running instance never overbook a point or redirect a parcel twice. One lock guards all mutable state: all six steps in 3.3 and the suggestion run inside it, and searches read under the same lock.
- **NFR-2.** Confirmation is atomic. A failed call changes nothing.
- **NFR-3.** Parallel requests with the same key and input produce one receipt and take one slot **[A]**.
- **NFR-4.** The limit of the guarantee is documented: it covers one process, does not hold across several instances, and all state is lost on restart.

### 4.2 Security
- **NFR-5.** Errors do not reveal that another person's parcel or receipt exists.
- **NFR-6.** The submission contains no private chat history, company code, personal data or credentials.

### 4.3 Technology and maintainability
- **NFR-7.** The stack is defined in `CLAUDE.md`.
- **NFR-8.** The service is a local HTTP API that keeps its state in memory for the session.
- **NFR-10.** Automated tests cover the scenarios in section 6, including races.
- **NFR-11.** The suitability rule (FR-5: country and weight) is defined in exactly one place in the code and reused by search, confirmation and suggestion. The same applies to availability and to the sort order in FR-6. A rule change must need an edit in one place only **[A]**.
- **NFR-12.** Errors have stable codes and clear text **[A]**.

### 4.4 Documentation
- **NFR-13.** The README lists prerequisites and exact commands for the tests and the demo, and explains how to reset state.
- **NFR-14.** The README explains one design trade-off, the first improvement before production, and unfinished work.
- **NFR-15.** The README includes two AI assistant examples (asked, suggested, kept or changed, how checked) and one investigated risk.

## 5. HTTP API

Implements NFR-8.

| Method and path | Headers | Success |
|---|---|---|
| `GET /api/v1/parcels/{parcelId}/pickup-points` | `X-Caller-Id` | 200, list of points |
| `POST /api/v1/parcels/{parcelId}/redirections` | `X-Caller-Id`, `Idempotency-Key` | 201, receipt |

An identical retry returns 201 with the same body (FR-15).

Points response:

```json
[
  {"id": "A", "meters": 800, "maxGrams": 5000, "slots": 1},
  {"id": "B", "meters": 800, "maxGrams": 8000, "slots": 2}
]
```

Redirection request and response:

```json
{"pointId": "B"}
```
```json
{"confirmationId": "0b0c6a52-6d0c-4c0e-9f0e-3f1f6f0f2a11", "parcelId": "P1", "pointId": "B"}
```

### Errors

`ProblemDetail` with a stable `code` (NFR-12):

| Code | Status | When | Requirement |
|---|---|---|---|
| `INVALID_REQUEST` | 400 | Missing or blank header or field, malformed JSON | FR-8 |
| `PARCEL_NOT_FOUND` | 404 | Unknown parcel or another person's parcel | FR-3 |
| `PARCEL_NOT_ELIGIBLE` | 409 | Parcel is not `IN_TRANSIT`, including already redirected | FR-4, FR-12 |
| `IDEMPOTENCY_KEY_CONFLICT` | 409 | Key already used with different input | FR-16 |
| `POINT_FULL` | 409 | Suitable point without free slots | FR-19, FR-20 |
| `POINT_NOT_FOUND` | 422 | Unknown `pointId` | FR-13 |
| `POINT_NOT_ELIGIBLE` | 422 | Wrong country or weight limit too low | FR-13 |
| `RESOURCE_NOT_FOUND` | 404 | Unknown URL | NFR-12 |
| `METHOD_NOT_ALLOWED` | 405 | HTTP method not supported by the URL | NFR-12 |
| `NOT_ACCEPTABLE` | 406 | `Accept` header does not allow JSON; nothing is changed | NFR-2, NFR-12 |
| `UNSUPPORTED_MEDIA_TYPE` | 415 | Request body is not JSON | NFR-12 |
| `INTERNAL_ERROR` | 500 | Unexpected failure, no internal details exposed | NFR-5 |

`POINT_FULL` always includes `suggestion`, which is `null` when none remain:

```json
{
  "title": "Conflict",
  "status": 409,
  "detail": "Pickup point A is full. The best remaining option is B.",
  "code": "POINT_FULL",
  "suggestion": {"id": "B", "meters": 800, "maxGrams": 8000, "slots": 2}
}
```

## 6. Mandatory test scenarios

**Task example, on fresh data** (FR-24)
1. U1 sees A, then B for P1.
2. U2 confirms A for P2.
3. U1 tries A and gets `POINT_FULL` with B suggested.
4. U1 confirms B, then retries with the same key.
5. Both receipts are identical and B has one slot left.

**Find options**
- Weight exactly at the limit is accepted; one gram over is not (FR-5).
- Points from another country and full points are excluded (FR-5).
- Equal distance is ordered by ID (FR-6).
- No matching point gives an empty list (FR-7).
- An unknown and a foreign parcel give the same error (FR-2, FR-3, NFR-5).
- A delivered parcel is rejected (FR-4).

**Confirm and retry**
- Success takes one slot, sets `REDIRECTED` and returns a receipt (FR-10, FR-11).
- A retry after success returns the original receipt (FR-15).
- Same key with different input is a conflict (FR-16).
- A key from a failed attempt can be used again (FR-17).
- Two callers can use the same key (FR-14).
- A caller cannot obtain another caller's receipt (FR-18, NFR-5).
- A new key for a redirected parcel is rejected (FR-12).
- An unknown point and an unsuitable point are rejected with different errors (FR-13).
- Every type of failure leaves slots, status and keys unchanged (NFR-2).
- A full point with no alternatives reports that none remain (FR-20).
- After `POINT_FULL` the suggested point keeps all its slots (FR-21).

**HTTP contract** (one `MockMvc` test class)
- Successful search returns 200, successful confirmation returns 201 (NFR-8).
- A missing or blank header or field returns 400 with `INVALID_REQUEST` (FR-8).
- Each business error returns its status and `code` from section 5 (NFR-12).
- `POINT_FULL` contains `suggestion`, including an explicit `null` (FR-20).
- An unknown URL, wrong method, unsupported `Accept` or content type returns its status and `code` without calling the service (NFR-2, NFR-12).

**Races** (threads start together, each test has a timeout and its own data)
- Many parcels compete for the last slot: exactly one succeeds (NFR-1).
- One parcel is sent to two points with different keys: exactly one succeeds (NFR-1, FR-12).
- The same request with the same key runs in parallel: all get one receipt and one slot is taken (NFR-3).

## 7. Deliverables

- [ ] Source code and automated tests (NFR-10)
- [ ] Runnable demo (FR-24)
- [ ] README: prerequisites, exact commands for tests and the demo, how to reset state (NFR-13, FR-23)
- [ ] README: limit of the concurrency guarantee (NFR-4)
- [ ] README: two AI assistant examples and one investigated risk (NFR-15)
- [ ] README: design trade-off, first improvement, unfinished work (NFR-14)
- [ ] No private or confidential content (NFR-6)
- [ ] `docs/design-note.md`, one page (TL-1 to TL-5)
- [ ] C1-C4 diagrams, to be added later (TL-6)

### Design note
Describes a future version and is not implemented in code:

- **TL-1.** Three service instances and who owns capacity.
- **TL-2.** A partner that sometimes times out after accepting a booking: how uncertain bookings are resolved and what customers see.
- **TL-3.** A second country with different eligibility rules.
- **TL-4.** Rollout and rollback.
- **TL-5.** Comparison of two approaches and the first release split into team tasks.
- **TL-6.** Draft C1-C4 diagrams.