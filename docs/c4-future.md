# C4 diagrams: future version (draft)

Shows the version described in the [design note](design-note.md). Nothing here is implemented; the
current version is in [c4-current.md](c4-current.md). **[A]** marks an assumption to confirm.
In C1 to C3, dark blue and light blue are ours, grey is external. In C3, dashed borders mark new components.

## C1. System context

```mermaid
flowchart TB
    customer(["<b>Customer</b><br/>[Person]<br/>Is leaving town while a parcel is in transit"])
    support(["<b>Support</b><br/>[Person]<br/>Settles bookings that stay unknown"])
    system["<b>Rescue delivery</b><br/>[Software system]<br/>Finds pickup points and redirects parcels"]
    partner["<b>Partner system</b><br/>[External system]<br/>Owns the capacity of partner points"]
    identity["<b>Identity provider [A]</b><br/>[External system]<br/>Authenticates customers"]

    customer -->|"Finds pickup points, redirects a parcel<br/>[HTTPS, JSON]"| system
    customer -->|"Signs in"| identity
    system -->|"Verifies identity"| identity
    system -->|"Books a slot, repeats with the same booking ID<br/>[HTTPS]"| partner
    system -->|"Alerts about old pending bookings"| support
    support -->|"Clarifies the booking"| partner

    classDef person fill:#08427b,stroke:#052e56,color:#ffffff
    classDef internal fill:#1168bd,stroke:#0b4884,color:#ffffff
    classDef external fill:#6b6b6b,stroke:#4a4a4a,color:#ffffff
    class customer,support person
    class system internal
    class partner,identity external
```

## C2. Containers

The service application runs as three identical instances that keep no state of their own. The database replaces the in-memory lock.

```mermaid
flowchart TB
    customer(["<b>Customer</b><br/>[Person]"])
    support(["<b>Support</b><br/>[Person]"])

    subgraph system["Rescue delivery"]
        balancer["<b>Load balancer</b><br/>[Container]"]
        app["<b>Service application, 3 instances</b><br/>[Container: Java, Spring Boot]<br/>REST API, business rules, booking recovery job"]
        db[("<b>Database</b><br/>[Container: PostgreSQL]<br/>Parcels, points, bookings, receipts, request keys")]
        monitoring["<b>Monitoring</b><br/>[Container]<br/>Metrics and alerts"]
    end

    identity["<b>Identity provider [A]</b><br/>[External system]"]
    partner["<b>Partner system</b><br/>[External system]"]

    customer -->|"HTTPS, JSON"| balancer
    balancer -->|"Any instance"| app
    app -->|"Transactions [SQL]"| db
    app -->|"Booking calls [HTTPS]"| partner
    app -->|"Verify identity"| identity
    app -.->|"Metrics"| monitoring
    monitoring -->|"Alerts"| support

    classDef person fill:#08427b,stroke:#052e56,color:#ffffff
    classDef internal fill:#1168bd,stroke:#0b4884,color:#ffffff
    classDef external fill:#6b6b6b,stroke:#4a4a4a,color:#ffffff
    class customer,support person
    class balancer,app,db,monitoring internal
    class identity,partner external
```

## C3. Components of a service instance

The mapper and the exception handler stay as in the current version and are left out here.

```mermaid
flowchart TB
    customer(["<b>Customer</b><br/>[Person]"])

    identity["<b>Identity provider [A]</b><br/>[External system]"]

    subgraph app["Service instance"]
        auth["<b>Authentication filter</b><br/>Replaces the trusted caller ID"]
        controller["<b>ParcelRedirectionController</b><br/>Returns 201 for a receipt, 202 for a pending booking"]
        service["<b>ParcelRedirectionService</b><br/>Finds options, confirms redirections, settles bookings"]
        flags["<b>Feature flags</b><br/>Partner bookings, second country"]
        selection["<b>PickupPointSelectionService</b><br/>Suitability, availability and sort order"]
        rules["<b>Country rule sets</b><br/>One per country, versioned"]
        job["<b>Booking recovery job</b><br/>Repeats partner calls for pending bookings"]
        client["<b>Partner client</b><br/>Sends the booking ID as idempotency key"]
        repository["<b>RedirectionRepository</b><br/>Transactions, conditional updates, unique keys"]
    end

    partner["<b>Partner system</b><br/>[External system]"]
    db[("<b>Database</b><br/>[PostgreSQL]")]

    customer --> auth
    identity -->|"Confirms who the caller is"| auth
    auth --> controller
    controller --> service
    service --> flags
    service --> selection
    selection --> rules
    service --> repository
    service --> client
    job -->|"Settles pending bookings"| service
    repository ---> db
    client --->|"Outside the transaction"| partner

    classDef person fill:#08427b,stroke:#052e56,color:#ffffff
    classDef internal fill:#1168bd,stroke:#0b4884,color:#ffffff
    classDef component fill:#85bbf0,stroke:#5d82a8,color:#000000
    classDef added fill:#85bbf0,stroke:#08427b,color:#000000,stroke-width:3px,stroke-dasharray:6 4
    classDef external fill:#6b6b6b,stroke:#4a4a4a,color:#ffffff
    class customer person
    class db internal
    class controller,service,selection,repository component
    class auth,flags,rules,job,client added
    class identity,partner external
```

## C4. Code: partner booking and country rules

A draft of the main new types. All names are proposals **[A]**.

```mermaid
classDiagram
    class ParcelRedirectionServiceImpl {
        +confirm(callerId, parcelId, pointId, requestKey)
        +settlePendingBookings()
    }
    class BookingRecoveryJob {
        +run()
    }
    class PartnerClient {
        <<interface>>
        +book(bookingId, pointId, parcelId) PartnerResult
    }
    class PartnerResult {
        <<enumeration>>
        ACCEPTED
        REJECTED
        UNKNOWN
    }
    class BookingEntity {
        <<record>>
        UUID id
        String callerId
        String requestKey
        String parcelId
        String pointId
        BookingStatus status
        String ruleVersion
        Instant createdAt
    }
    class BookingStatus {
        <<enumeration>>
        PENDING
        CONFIRMED
        REJECTED
    }
    class RedirectionRepository {
        +takeSlot(pointId) boolean
        +releaseSlot(pointId)
        +saveBooking(booking)
        +findPendingBookings() List~BookingEntity~
    }
    class PickupPointSelectionServiceImpl {
        +isSuitable(parcel, point) boolean
    }
    class CountryRuleSet {
        <<interface>>
        +country() String
        +version() String
        +isSuitable(parcel, point) boolean
    }
    class FirstCountryRuleSet
    class SecondCountryRuleSet

    BookingRecoveryJob --> ParcelRedirectionServiceImpl
    ParcelRedirectionServiceImpl --> PartnerClient
    ParcelRedirectionServiceImpl --> RedirectionRepository
    ParcelRedirectionServiceImpl --> PickupPointSelectionServiceImpl
    PartnerClient ..> PartnerResult
    RedirectionRepository o-- BookingEntity
    BookingEntity --> BookingStatus
    PickupPointSelectionServiceImpl --> CountryRuleSet
    CountryRuleSet <|.. FirstCountryRuleSet
    CountryRuleSet <|.. SecondCountryRuleSet
```

`UNKNOWN` (a timeout) keeps the booking `PENDING` and the slot held. Only `REJECTED` releases the slot.
