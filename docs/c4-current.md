# C4 diagrams: current version

Shows the service as it is implemented now. The planned version is in [c4-future.md](c4-future.md).

## C1. System context

The service has no external integrations.

```mermaid
flowchart TB
    customer(["<b>Customer</b><br/>[Person]<br/>Is leaving town while a parcel is in transit"])
    system["<b>Rescue delivery</b><br/>[Software system]<br/>Finds pickup points and redirects parcels"]

    customer -->|"Finds pickup points, redirects a parcel<br/>[HTTP, JSON]"| system

    classDef person fill:#08427b,stroke:#052e56,color:#ffffff
    classDef internal fill:#1168bd,stroke:#0b4884,color:#ffffff
    class customer person
    class system internal
```

## C2. Containers

One process holds all state in memory. A restart resets it to the initial data.

```mermaid
flowchart TB
    customer(["<b>Customer</b><br/>[Person]"])

    subgraph system["Rescue delivery"]
        app["<b>Service application</b><br/>[Container: Java 17, Spring Boot 3]<br/>REST API, business rules, in-memory state, Swagger UI"]
        data[("<b>parcels.json</b><br/>[File inside the application]<br/>Initial parcels and pickup points")]
    end

    customer -->|"Calls /api/v1<br/>[HTTP, JSON]"| app
    app -->|"Reads once at startup, never writes"| data

    classDef person fill:#08427b,stroke:#052e56,color:#ffffff
    classDef internal fill:#1168bd,stroke:#0b4884,color:#ffffff
    class customer person
    class app,data internal
```

## C3. Components of the service application

```mermaid
flowchart TB
    customer(["<b>Customer</b><br/>[Person]"])

    subgraph app["Service application"]
        controller["<b>ParcelRedirectionController</b><br/>[REST controller]<br/>Validates the request, returns the response"]
        handler["<b>ServletGlobalExceptionHandler</b><br/>[Controller advice]<br/>Turns exceptions into ProblemDetail with a code"]
        service["<b>ParcelRedirectionService</b><br/>[Service]<br/>Finds options and confirms redirections"]
        selection["<b>PickupPointSelectionService</b><br/>[Service]<br/>Suitability, availability and sort order"]
        mapper["<b>RedirectionMapper</b><br/>[MapStruct mapper]<br/>Entities to DTOs"]
        repository["<b>RedirectionRepository</b><br/>[Repository]<br/>All mutable state and the only lock"]
    end

    data[("<b>parcels.json</b><br/>[File]")]

    customer -->|"HTTP, JSON"| controller
    controller -->|"Calls"| service
    controller -.->|"Exceptions"| handler
    service -->|"Applies rules"| selection
    service -->|"Maps results"| mapper
    service -->|"Reads and saves under the lock"| repository
    repository -->|"Loads at startup"| data

    classDef person fill:#08427b,stroke:#052e56,color:#ffffff
    classDef internal fill:#1168bd,stroke:#0b4884,color:#ffffff
    classDef component fill:#85bbf0,stroke:#5d82a8,color:#000000
    class customer person
    class data internal
    class controller,handler,service,selection,mapper,repository component
```

## C4. Code: confirming a redirection

`confirm` runs entirely inside `executeAtomically`, so its checks and changes form one atomic operation.

```mermaid
classDiagram
    class ParcelRedirectionService {
        <<interface>>
        +findOptions(callerId, parcelId) List~PickupPointDto~
        +confirm(callerId, parcelId, pointId, requestKey) ReceiptDto
    }
    class ParcelRedirectionServiceImpl
    class PickupPointSelectionService {
        <<interface>>
        +isSuitable(parcel, point) boolean
        +isAvailable(point) boolean
        +selectAvailable(parcel, points) List~PickupPointEntity~
    }
    class PickupPointSelectionServiceImpl
    class RedirectionMapper {
        <<interface>>
        +toPickupPointDto(point) PickupPointDto
        +toPickupPointDtos(points) List~PickupPointDto~
        +toReceiptDto(receipt) ReceiptDto
    }
    class RedirectionRepository {
        -Map parcels
        -Map points
        -Map receipts
        +executeAtomically(action) T
        +findParcel(parcelId) Optional~ParcelEntity~
        +findPoint(pointId) Optional~PickupPointEntity~
        +findAllPoints() List~PickupPointEntity~
        +findReceipt(callerId, requestKey) Optional~ReceiptEntity~
        +saveParcel(parcel)
        +savePoint(point)
        +saveReceipt(callerId, requestKey, receipt)
    }
    class ParcelEntity {
        <<record>>
        String id
        String owner
        String country
        int grams
        ParcelStatus status
    }
    class PickupPointEntity {
        <<record>>
        String id
        String country
        int maxGrams
        int slots
        int meters
    }
    class ReceiptEntity {
        <<record>>
        UUID confirmationId
        String parcelId
        String pointId
    }
    class ParcelStatus {
        <<enumeration>>
        IN_TRANSIT
        DELIVERED
        REDIRECTED
    }

    ParcelRedirectionService <|.. ParcelRedirectionServiceImpl
    PickupPointSelectionService <|.. PickupPointSelectionServiceImpl
    ParcelRedirectionServiceImpl --> PickupPointSelectionService
    ParcelRedirectionServiceImpl --> RedirectionMapper
    ParcelRedirectionServiceImpl --> RedirectionRepository
    RedirectionRepository o-- ParcelEntity
    RedirectionRepository o-- PickupPointEntity
    RedirectionRepository o-- ReceiptEntity
    ParcelEntity --> ParcelStatus
```
