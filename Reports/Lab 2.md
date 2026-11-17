# Technical University of Moldova
## Faculty of Computers, Informatics and Microelectronics
### Department of Software Engineering and Automatics

---

# Laboratory Work Nr. 2
## Topic: Structural Design Patterns
**Course:** Tehnici de Modelare și Programare Software (TMPS)  
**Author:** Tihon Aurelian-Mihai, FAF-241  

---

## 1. Objectives and theoretical background

### Objectives
1. Study and analyze the structural intent and trade-offs behind Structural Design Patterns.
2. Compose existing domain objects and services into larger, flexible structures while keeping client code coupled strictly to abstractions.
3. Implement three interacting structural design patterns inside the ManaCar fleet telemetry platform using pure Java 21 without third-party frameworks.
4. Prove key pattern properties through automated unit tests and clean open/closed extensibility.

### Theoretical background
Structural design patterns explain how to assemble objects and classes into larger structures while keeping those structures flexible, decoupled, and open to extension. Instead of relying on rigid inheritance hierarchies or exposing subsystem internals directly to callers, structural patterns compose behavior through interfaces, wrappers, and unified entrypoints.

Three complementary structural patterns were selected to fit the existing **ManaCar** architecture naturally:
* **Decorator:** Attaches additional responsibilities to an object dynamically by wrapping it inside objects sharing the same interface, avoiding subclass explosion when alert formatting options combine.
* **Proxy:** Controls access to a target object through a stand-in implementing the identical interface, enforcing authorization boundaries transparently without altering repository consumers.
* **Facade:** Provides a single simplified interface over a multi-component subsystem, shielding client interfaces from coordinating builders, proxies, tracking services, and configuration singletons directly.

---

## 2. Project description

Extending the creational foundation built in **Lab 1**, **ManaCar** is a fleet telemetry and compliance platform that registers scooters, passenger cars, and cargo vans, evaluates incoming speed telemetry against vehicle limits, and dispatches alerts on violations. In this laboratory work, the architecture introduces role-based repository access protection (**Proxy**), composable runtime alert enrichment (**Decorator**), and a unified subsystem entrypoint (**Facade**), while reusing `VehicleBuilder`, `Prototype`, and `FleetConfigManager` from Lab 1.

### Package organization
* `client`: Interactive console user interface (`FleetConsoleTui`), application wiring and demonstration runner (`Main`), and structural pattern test suite (`FleetStructuralTest`).
* `domain.models`: Immutable entities and creational helpers (`Vehicle`, `VehicleBuilder`, `VehicleType`, `TelemetryPing`, `Prototype`).
* `domain.repository`: Repository abstraction (`VehicleRepository`), in-memory storage (`InMemoryVehicleRepository`), access control context (`AccessRole`, `OperatorSession`), and protection proxy (`ProtectedVehicleRepositoryProxy`).
* `domain.service`: Unified facade (`FleetOperations`, `FleetOperationsFacade`), alert component and decorators (`AlertDispatcherPort`, `ConsoleAlertDispatcher`, `AlertDispatcherDecorator`, `UrgentTagAlertDecorator`, `GeoTagAlertDecorator`), tracking rules (`TrackingRule`, `SpeedLimitRule`), telemetry orchestrator (`FleetTrackingService`), and configuration singleton (`FleetConfigManager`).

---

## 3. Structural design patterns implementation

### A. Decorator pattern

#### Problem and rationale
In **Lab 1**, `ConsoleAlertDispatcher` formatted violation alerts in a fixed layout. Adding optional alert enrichments such as urgency markers or GPS coordinate tags through subclassing (`UrgentConsoleAlertDispatcher`, `GeoConsoleAlertDispatcher`, `UrgentGeoConsoleAlertDispatcher`) would cause combinatorial class explosion and prevent runtime composition.

#### Solution
`AlertDispatcherDecorator` implements `AlertDispatcherPort` and wraps another `AlertDispatcherPort` instance. Concrete decorators (`UrgentTagAlertDecorator` and `GeoTagAlertDecorator`) transform the alert message and delegate to `wrapped()`, allowing arbitrary stacking order at runtime; source: [AlertDispatcherDecorator.java](../Lab%202/src/domain/service/AlertDispatcherDecorator.java), [UrgentTagAlertDecorator.java](../Lab%202/src/domain/service/UrgentTagAlertDecorator.java), and [GeoTagAlertDecorator.java](../Lab%202/src/domain/service/GeoTagAlertDecorator.java).

```java
public abstract class AlertDispatcherDecorator implements AlertDispatcherPort {
    private final AlertDispatcherPort wrapped;

    protected AlertDispatcherDecorator(AlertDispatcherPort wrapped) {
        this.wrapped = Objects.requireNonNull(wrapped);
    }

    protected AlertDispatcherPort wrapped() {
        return wrapped;
    }
}

public final class UrgentTagAlertDecorator extends AlertDispatcherDecorator {
    public UrgentTagAlertDecorator(AlertDispatcherPort wrapped) {
        super(wrapped);
    }

    @Override
    public void dispatchAlert(TelemetryPing ping, String message) {
        wrapped().dispatchAlert(ping, "[URGENT] " + message);
    }
}

public final class GeoTagAlertDecorator extends AlertDispatcherDecorator {
    public GeoTagAlertDecorator(AlertDispatcherPort wrapped) {
        super(wrapped);
    }

    @Override
    public void dispatchAlert(TelemetryPing ping, String message) {
        var tagged = "%s | coords: %.4f, %.4f".formatted(message, ping.latitude(), ping.longitude());
        wrapped().dispatchAlert(ping, tagged);
    }
}
```

Each concrete decorator modifies only its own slice of the message and forwards the call to `wrapped()`, so `FleetTrackingService` interacts solely with `AlertDispatcherPort` while new decorators can be added as standalone classes.

#### UML diagram: Decorator
```mermaid
classDiagram
    direction TB

    class AlertDispatcherPort {
        <<interface>>
        +dispatchAlert(TelemetryPing ping, String message) void
    }

    class ConsoleAlertDispatcher {
        <<ConcreteComponent>>
        +dispatchAlert(TelemetryPing ping, String message) void
    }

    class AlertDispatcherDecorator {
        <<abstract, BaseDecorator>>
        -AlertDispatcherPort wrapped
        #wrapped() AlertDispatcherPort
    }

    class UrgentTagAlertDecorator {
        <<ConcreteDecorator>>
        +dispatchAlert(TelemetryPing ping, String message) void
    }

    class GeoTagAlertDecorator {
        <<ConcreteDecorator>>
        +dispatchAlert(TelemetryPing ping, String message) void
    }

    AlertDispatcherPort <|.. ConsoleAlertDispatcher
    AlertDispatcherPort <|.. AlertDispatcherDecorator
    AlertDispatcherDecorator o-- AlertDispatcherPort : wraps
    AlertDispatcherDecorator <|-- UrgentTagAlertDecorator
    AlertDispatcherDecorator <|-- GeoTagAlertDecorator
```

#### Unit tests
* `testDecoratorAddsResponsibilities`: verifies that wrapping a dispatcher with `UrgentTagAlertDecorator` and `GeoTagAlertDecorator` adds both the `[URGENT]` prefix and coordinate suffix while still delivering the alert.
* `testDecoratorsStackInAnyOrder`: verifies that `UrgentTagAlertDecorator(GeoTagAlertDecorator(sink))` and `GeoTagAlertDecorator(UrgentTagAlertDecorator(sink))` produce identical output.

---

### B. Proxy pattern

#### Problem and rationale
`InMemoryVehicleRepository` exposes unrestricted write operations (`registerVehicle` and `removeById`) to any caller holding a repository reference. Embedding role checks inside `InMemoryVehicleRepository` itself would mix storage mechanics with security policy, whereas exposing a separate secured interface would break existing callers expecting `VehicleRepository`.

#### Solution
`ProtectedVehicleRepositoryProxy` implements the exact `VehicleRepository` interface, forwarding read queries directly to the target repository while checking `OperatorSession.currentRole()` before permitting mutations; source: [ProtectedVehicleRepositoryProxy.java](../Lab%202/src/domain/repository/ProtectedVehicleRepositoryProxy.java).

```java
public final class ProtectedVehicleRepositoryProxy implements VehicleRepository {
    private final VehicleRepository target;
    private final OperatorSession session;

    public ProtectedVehicleRepositoryProxy(VehicleRepository target, OperatorSession session) {
        this.target = Objects.requireNonNull(target);
        this.session = Objects.requireNonNull(session);
    }

    @Override
    public void registerVehicle(Vehicle vehicle) {
        requireAdmin("register vehicle");
        target.registerVehicle(vehicle);
    }

    @Override
    public List<Vehicle> findAll() {
        return target.findAll();
    }

    @Override
    public boolean removeById(UUID id) {
        requireAdmin("remove vehicle");
        return target.removeById(id);
    }

    private void requireAdmin(String action) {
        if (session.currentRole() != AccessRole.ADMIN) {
            throw new SecurityException("Access denied for role %s: cannot %s".formatted(session.currentRole(), action));
        }
    }
}
```

Because the proxy exposes the identical `VehicleRepository` contract and enforces `requireAdmin(...)` prior to delegating, `FleetTrackingService` and `FleetOperationsFacade` remain unaware of whether they talk directly to storage or through an access-control stand-in.

#### UML diagram: Proxy
```mermaid
classDiagram
    direction TB

    class VehicleRepository {
        <<interface, Subject>>
        +registerVehicle(Vehicle vehicle) void
        +findById(UUID id) Optional~Vehicle~
        +findByLicensePlate(String licensePlate) Optional~Vehicle~
        +findAll() List~Vehicle~
        +removeById(UUID id) boolean
    }

    class InMemoryVehicleRepository {
        <<RealSubject>>
        -Map~UUID, Vehicle~ storage
        +registerVehicle(Vehicle vehicle) void
        +findById(UUID id) Optional~Vehicle~
        +findByLicensePlate(String licensePlate) Optional~Vehicle~
        +findAll() List~Vehicle~
        +removeById(UUID id) boolean
    }

    class ProtectedVehicleRepositoryProxy {
        <<Proxy>>
        -VehicleRepository target
        -OperatorSession session
        +registerVehicle(Vehicle vehicle) void
        +findAll() List~Vehicle~
        +removeById(UUID id) boolean
        -requireAdmin(String action) void
    }

    class OperatorSession {
        -AccessRole role
        +currentRole() AccessRole
        +setRole(AccessRole role) void
    }

    VehicleRepository <|.. InMemoryVehicleRepository
    VehicleRepository <|.. ProtectedVehicleRepositoryProxy
    ProtectedVehicleRepositoryProxy o-- VehicleRepository : delegates to target
    ProtectedVehicleRepositoryProxy --> OperatorSession : checks role
```

#### Unit tests
* `testProxyBlocksUnauthorizedWrites`: confirms that under `AccessRole.VIEWER`, read queries succeed while `registerVehicle` and `removeById` throw `SecurityException` without modifying the backing repository.
* `testProxyAllowsAuthorizedCalls`: confirms that under `AccessRole.ADMIN`, write and removal calls pass through to the target repository unchanged.

---

### C. Facade pattern

#### Problem and rationale
To onboard a vehicle, clone an archetype, switch access roles, inspect configuration, or submit telemetry, client code in **Lab 1** had to coordinate `VehicleBuilder`, `Prototype`, `VehicleRepository`, `FleetTrackingService`, and `FleetConfigManager` directly. Coupling the console UI to multiple internal subsystem components makes client code brittle whenever internal wiring changes.

#### Solution
The `FleetOperations` interface and `FleetOperationsFacade` consolidate fleet workflows behind one clean abstraction. `FleetOperationsFacade` contains no domain rules of its own; instead, it delegates object creation to `VehicleBuilder` and `Prototype`, persistence to `VehicleRepository` (backed by `ProtectedVehicleRepositoryProxy`), and telemetry evaluation to `FleetTrackingService` (backed by decorated `AlertDispatcherPort` instances); source: [FleetOperationsFacade.java](../Lab%202/src/domain/service/FleetOperationsFacade.java).

```java
public final class FleetOperationsFacade implements FleetOperations {
    private final VehicleRepository repository;
    private final FleetTrackingService trackingService;
    private final OperatorSession session;
    private final FleetConfigManager config;

    @Override
    public Vehicle registerCustomVehicle(
            String licensePlate, VehicleType type, double maxSpeedKmh,
            double payloadCapacityKg, double batteryCapacityKwh) {
        var vehicle = Vehicle.builder()
                .licensePlate(licensePlate)
                .type(type)
                .maxSpeedKmh(maxSpeedKmh)
                .payloadCapacityKg(payloadCapacityKg)
                .batteryCapacityKwh(batteryCapacityKwh)
                .build();
        repository.registerVehicle(vehicle);
        return vehicle;
    }

    @Override
    public boolean submitTelemetry(TelemetryPing ping) {
        return trackingService.processTelemetry(ping);
    }
}
```

Client layers (`Main` and `FleetConsoleTui`) interact strictly with the `FleetOperations` interface, while the facade routes each operation into the appropriate subsystem component in sequence.

#### UML diagram: Facade
```mermaid
classDiagram
    direction TB

    class FleetOperations {
        <<interface>>
        +registerCustomVehicle(...) Vehicle
        +cloneVehicleFromTemplate(UUID templateId, String newLicensePlate) Vehicle
        +removeVehicle(UUID vehicleId) boolean
        +listVehicles() List~Vehicle~
        +submitTelemetry(TelemetryPing ping) boolean
        +switchRole(AccessRole role) void
    }

    class FleetOperationsFacade {
        <<Facade>>
        -VehicleRepository repository
        -FleetTrackingService trackingService
        -OperatorSession session
        -FleetConfigManager config
        +registerCustomVehicle(...) Vehicle
        +cloneVehicleFromTemplate(UUID templateId, String newLicensePlate) Vehicle
        +submitTelemetry(TelemetryPing ping) boolean
    }

    class VehicleRepository {
        <<interface>>
    }

    class FleetTrackingService {
        +processTelemetry(TelemetryPing ping) boolean
    }

    class OperatorSession {
        +setRole(AccessRole role) void
    }

    class FleetConfigManager {
        +getInstance()$ FleetConfigManager
    }

    FleetOperations <|.. FleetOperationsFacade
    FleetOperationsFacade --> VehicleRepository
    FleetOperationsFacade --> FleetTrackingService
    FleetOperationsFacade --> OperatorSession
    FleetOperationsFacade --> FleetConfigManager
```

#### Unit tests
* `testFacadeDelegatesVehicleLifecycle`: uses a recording stub `VehicleRepository` to verify that registration, template cloning, and removal invoke `registerVehicle`, `findById`, `registerVehicle`, and `removeById` in exact order.
* `testFacadeDelegatesTelemetryAndAlerts`: verifies that `submitTelemetry` routes pings through `FleetOperationsFacade` -> `FleetTrackingService` -> `ProtectedVehicleRepositoryProxy` -> decorated `AlertDispatcherPort` chain.

---

## 4. Overall system architecture

The three structural patterns interact directly during normal operation: client requests flow through `FleetOperations` (`FleetOperationsFacade`), reach storage through `ProtectedVehicleRepositoryProxy`, and trigger alert dispatch through `UrgentTagAlertDecorator` and `GeoTagAlertDecorator`.

```mermaid
classDiagram
    direction TB

    namespace client {
        class FleetConsoleTui
    }

    namespace domain.models {
        class Vehicle
        class VehicleBuilder
        class TelemetryPing
        class Prototype~T~
    }

    namespace domain.repository {
        class VehicleRepository
        class InMemoryVehicleRepository
        class ProtectedVehicleRepositoryProxy
        class OperatorSession
    }

    namespace domain.service {
        class FleetOperations
        class FleetOperationsFacade
        class FleetTrackingService
        class FleetConfigManager
        class AlertDispatcherPort
        class ConsoleAlertDispatcher
        class AlertDispatcherDecorator
        class UrgentTagAlertDecorator
        class GeoTagAlertDecorator
    }

    FleetConsoleTui --> FleetOperations : uses abstraction
    FleetOperations <|.. FleetOperationsFacade

    FleetOperationsFacade --> VehicleRepository
    FleetOperationsFacade --> FleetTrackingService
    FleetOperationsFacade --> OperatorSession
    FleetOperationsFacade --> FleetConfigManager
    FleetOperationsFacade ..> VehicleBuilder : builds entities

    Prototype <|.. Vehicle
    VehicleBuilder ..> Vehicle
    VehicleRepository <|.. InMemoryVehicleRepository
    VehicleRepository <|.. ProtectedVehicleRepositoryProxy
    ProtectedVehicleRepositoryProxy o-- VehicleRepository
    ProtectedVehicleRepositoryProxy --> OperatorSession

    FleetTrackingService --> VehicleRepository
    FleetTrackingService --> AlertDispatcherPort
    FleetTrackingService ..> TelemetryPing

    AlertDispatcherPort <|.. ConsoleAlertDispatcher
    AlertDispatcherPort <|.. AlertDispatcherDecorator
    AlertDispatcherDecorator o-- AlertDispatcherPort
    AlertDispatcherDecorator <|-- UrgentTagAlertDecorator
    AlertDispatcherDecorator <|-- GeoTagAlertDecorator
```

---

## 5. Execution results

### Unit test execution log

Command executed from `Lab 2`: `java -cp target/classes client.FleetStructuralTest`

```text
PASS: testDecoratorAddsResponsibilities
PASS: testDecoratorsStackInAnyOrder
PASS: testProxyBlocksUnauthorizedWrites
PASS: testProxyAllowsAuthorizedCalls
PASS: testFacadeDelegatesVehicleLifecycle
PASS: testFacadeDelegatesTelemetryAndAlerts
All 6 structural pattern unit tests passed.
```

### Automated demonstration mode (`--demo`)

```text
ManaCar structural design patterns demonstration

1. Facade and Proxy authorized provisioning:
Registered via facade: CARGO_VAN [MD-TR-900] - maxSpeed: 90 km/h, payload: 1800 kg, battery: 0.0 kWh, id: 57d58742-7e51-4d02-9218-a6a716825aed
Cloned via facade: CARGO_VAN [MD-TR-901] - maxSpeed: 90 km/h, payload: 1800 kg, battery: 0.0 kWh, id: 3ab65fcf-0127-4e51-9ab7-a1ab9d09468d

2. Proxy access control enforcement:
Switched operator role to: VIEWER
Read access allowed, fleet size: 2
Write blocked by proxy: Access denied for role VIEWER: cannot register vehicle

3. Facade and Decorator telemetry alerting:
Normal telemetry recorded for MD-TR-901 at 85.0 km/h.
Overspeed telemetry submitted for MD-TR-900 at 99.5 km/h:
[alert] timestamp: 2026-11-20T11:15:00Z | speed: 99.5 km/h | reason: [URGENT] [CARGO_VAN - MD-TR-900] Speed limit exceeded (max allowed: 90.0 km/h) | coords: 47.0290, 28.8390
```

### Interactive TUI session trace

```text
ManaCar fleet telemetry management
Active role: ADMIN
1. Register custom vehicle
2. Clone vehicle from template
3. List registered fleet vehicles
4. Ingest telemetry ping
5. Remove vehicle
6. Switch operator access role
7. Inspect system configuration
0. Exit
Select option: 1
Enter license plate: MD-EV-404
Select vehicle type:
1. Scooter
2. Passenger car
3. Cargo van
Select type: 2
Enter max speed in km/h: 140
Enter payload capacity in kg: 420
Enter battery capacity in kWh: 75
Registered vehicle: PASSENGER_CAR [MD-EV-404] - maxSpeed: 140 km/h, payload: 420 kg, battery: 75.0 kWh, id: c6c42f77-1c5b-4503-b5ad-870f680f7bca

ManaCar fleet telemetry management
Active role: ADMIN
1. Register custom vehicle
2. Clone vehicle from template
3. List registered fleet vehicles
4. Ingest telemetry ping
5. Remove vehicle
6. Switch operator access role
7. Inspect system configuration
0. Exit
Select option: 6
Current role: ADMIN
1. ADMIN
2. VIEWER
Select role: 2
Operator role updated to: VIEWER

ManaCar fleet telemetry management
Active role: VIEWER
1. Register custom vehicle
2. Clone vehicle from template
3. List registered fleet vehicles
4. Ingest telemetry ping
5. Remove vehicle
6. Switch operator access role
7. Inspect system configuration
0. Exit
Select option: 5
Enter license plate to remove: MD-SC-001
Operation failed: Access denied for role VIEWER: cannot remove vehicle

ManaCar fleet telemetry management
Active role: VIEWER
1. Register custom vehicle
2. Clone vehicle from template
3. List registered fleet vehicles
4. Ingest telemetry ping
5. Remove vehicle
6. Switch operator access role
7. Inspect system configuration
0. Exit
Select option: 6
Current role: VIEWER
1. ADMIN
2. VIEWER
Select role: 1
Operator role updated to: ADMIN

ManaCar fleet telemetry management
Active role: ADMIN
1. Register custom vehicle
2. Clone vehicle from template
3. List registered fleet vehicles
4. Ingest telemetry ping
5. Remove vehicle
6. Switch operator access role
7. Inspect system configuration
0. Exit
Select option: 4
Enter vehicle license plate: MD-TR-102
Enter current speed in km/h: 99.5
[alert] timestamp: 2026-11-20T11:10:13.832094486Z | speed: 99.5 km/h | reason: [URGENT] [CARGO_VAN - MD-TR-102] Speed limit exceeded (max allowed: 90.0 km/h) | coords: 47.0245, 28.8322

ManaCar fleet telemetry management
Active role: ADMIN
1. Register custom vehicle
2. Clone vehicle from template
3. List registered fleet vehicles
4. Ingest telemetry ping
5. Remove vehicle
6. Switch operator access role
7. Inspect system configuration
0. Exit
Select option: 0

Exiting ManaCar console.
```

---

## 6. Conclusions

In this laboratory work, the ManaCar fleet telemetry platform was extended with three interacting structural design patterns: Decorator, Proxy, and Facade. Wrapping `AlertDispatcherPort` inside `UrgentTagAlertDecorator` and `GeoTagAlertDecorator` decoupled alert enrichment from console output and allowed responsibilities to be stacked in any order without modifying `FleetTrackingService`. Placing `ProtectedVehicleRepositoryProxy` in front of `InMemoryVehicleRepository` enforced role-based write protection while preserving the exact `VehicleRepository` contract for every consumer. Unifying subsystem operations under `FleetOperations` and `FleetOperationsFacade` eliminated direct coupling between the console interface and internal builders, proxies, and tracking rules.

Designing clean pattern boundaries proved harder than expected in two places. First, keeping `FleetOperationsFacade` strictly limited to delegation without absorbing validation or business rules required pushing creation invariants down into `VehicleBuilder` and access checks down into `ProtectedVehicleRepositoryProxy`. Second, ensuring decorator order independence required designing `UrgentTagAlertDecorator` and `GeoTagAlertDecorator` to modify disjoint parts of the alert message so that both stacking orders produce identical output; in a larger production system, passing a structured alert record through decorators rather than plain strings would make formatting order even safer to extend.
