# Design note: parcel redirection across several instances

Describes a future version; nothing here is implemented. **[A]** marks an assumption to confirm.

## 1. Three instances and capacity ownership

All instances share one PostgreSQL database, which replaces the in-memory state and its lock. One transaction takes a slot (`... SET slots = slots - 1 WHERE id = ? AND slots > 0`), changes the parcel only if it is still `IN_TRANSIT`, and stores the receipt under a unique caller and request key. The database owns the capacity of our own points. **A partner owns the capacity of its points:** our number is an estimate, and a booking is final only when the partner accepts it.

## 2. Partner times out after accepting a booking

A timeout means "unknown", not "failed".

1. In one transaction, hold a slot, block the parcel and save a `PENDING` booking with its own ID.
2. Call the partner outside the transaction, with the booking ID as idempotency key **[A: supported]**.
3. After a timeout, a background job repeats the call with the same ID. The hold stays, because releasing it could lead to a second booking elsewhere.
4. Accepted: issue the receipt. Rejected: release the slot and the parcel. Still unknown after 15 minutes **[A]**: support settles it with the partner, and the parcel stays blocked until then.

**The customer sees** the current state of the booking, also on a retry with the same key and point:

- **Pending** (202): "We are confirming your pickup point". After 15 minutes: "This is taking longer than usual. Support is checking it, you do not need to do anything."
- **Accepted** (201): the receipt.
- **Rejected** (409): the reason and the best available point, without a new partner call. The key can then be used for another point, because failed attempts do not reserve it.

## 3. Second country with different rules

Suitability already lives in one place, `PickupPointSelectionService`. It becomes one rule set per country, chosen by the parcel's country. A country without rules is rejected, never given defaults. Each booking stores the rule version, so old decisions can be explained.

## 4. Rollout and rollback

Replace the in-memory version completely, never side by side, because both would sell the same slots. Then enable partner bookings by flag: test parcels, 5% of customers, everyone. The second country gets its own flag. Watch overbooked points (must be zero), the age of `PENDING` bookings and the error rate.

To roll back, turn the flag off: new partner bookings stop, while the background job settles pending ones. Schema changes only add, so the previous database version still works. Returning to the in-memory version would lose receipts and keys, so it is not an option.

## 5. Two approaches compared

| | A. Shared database | B. One owner instance per point |
|---|---|---|
| Parcel and slot | One transaction | Two owners, needs compensation |
| Instance failure | Others continue | Ownership must move safely |
| Busy point | Requests wait on one row | Handled in order, in memory |
| Effort | Low | High |

**Choice: A.** It keeps the guarantee simple, and state must survive a restart anyway. Reconsider B only if busy points prove to be a bottleneck.

## 6. First release: three instances, one country, one partner behind a flag

| Task | Depends on |
|---|---|
| 1. Schema, database repository, race tests with several instances | - |
| 2. Authentication instead of a trusted caller ID | - |
| 3. Partner client and a simulator with timeouts | Partner API contract |
| 4. `PENDING` bookings, background job, HTTP 202 and customer messages | 1, 3 |
| 5. Flag, metrics, alerts, support guide, rollback rehearsal | 1, 4 |

**Main risk:** if the partner cannot recognise a repeated booking ID, repeating the call is unsafe. Confirm this first.
