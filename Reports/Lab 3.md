# Technical University of Moldova
## Faculty of Computers, Informatics and Microelectronics
### Department of Software Engineering and Automatics

---

# Laboratory Work Nr. 3
## Topic: Behavioral Design Patterns
**Course:** Tehnici de Modelare și Programare Software (TMPS)  
**Author:** Tihon Aurelian-Mihai, FAF-241  

---

## 1. Objectives and theoretical background

### Objectives
1. Study and analyze the architectural motivations and trade-offs behind Behavioral Design Patterns.
2. Design dynamic runtime collaboration, policy substitution, and reversible command execution within an object-oriented domain.
3. Implement three distinct behavioral patterns cleanly inside the ManaCar fleet telemetry platform using pure Java 21 without third-party frameworks.
4. Maintain strict encapsulation, layered package separation, and clean SOLID design across all modules.

### Theoretical background
Behavioral design patterns govern algorithms and the assignment of responsibilities between objects. While creational patterns organize how objects are constructed, behavioral patterns define how independent components communicate, delegate execution, and adapt runtime behavior without forming rigid compile-time dependencies.

To keep the telemetry architecture clear and maintainable without unnecessary abstraction layers, three complementary behavioral patterns were selected:
* **Strategy:** Defines a family of interchangeable algorithms, encapsulates each one behind a common contract, and enables switching policies dynamically at runtime without conditional branching in the host service.
* **Observer:** Establishes a one-to-many dependency between a subject and multiple subscribers so that whenever an event occurs, all registered observers are notified automatically without coupling the subject to concrete output targets.
* **Command:** Encapsulates domain operations as self-contained objects holding their receiver and parameters, enabling uniform execution, command history tracking, and reversible undo behavior.

---

## 2. Project description

Building upon the creational and structural foundations established in **Lab 1** and **Lab 2**, the **ManaCar** fleet telemetry platform now supports dynamic runtime behavior across compliance monitoring, alerting, and fleet administration. Instead of hardcoding static speed evaluation logic, fixed console printing, and irreversible repository mutations, the updated system introduces:
1. Runtime-switchable speed compliance policies depending on operating conditions such as dry roads or adverse weather (handled via **Strategy**).
2. Multi-channel violation notifications dispatched concurrently to terminal alerts and an in-memory audit trail (handled via **Observer**).
3. Reversible fleet registration and removal operations backed by an undo history stack (handled via **Command**).

### Package organization
Following the layered package structure from the previous laboratory work, the codebase is organized into:
* `client`: Interactive console interface (`FleetConsoleTui`), automated demonstration and application entrypoint (`Main`), and verification suite (`FleetBehavioralTest`).
* `domain.models`: Immutable entities and creational helpers (`Vehicle`, `VehicleBuilder`, `VehicleType`, `TelemetryPing`, `Prototype`).
* `domain.repository`: Persistence contract and thread-safe in-memory storage (`VehicleRepository`, `InMemoryVehicleRepository`).
* `domain.service`: Configuration singleton (`FleetConfigManager`), behavioral contracts and implementations (`SpeedPolicyStrategy`, `TelemetryObserver`, `FleetCommand`, `FleetCommandInvoker`), and telemetry orchestration (`FleetTrackingService`).

---

## 3. Behavioral design patterns implementation

### A. Strategy pattern

#### Problem and rationale
In **Lab 1**, speed compliance was fixed to a single static tolerance rule bound at service startup. Real-world fleet operations require adapting enforcement thresholds dynamically when road conditions change, such as switching from standard dry-road tolerances to stricter adverse-weather limits. Hardcoding conditional branches inside `FleetTrackingService` would violate the Open/Closed Principle and clutter telemetry processing with policy calculations.

#### Solution
The `SpeedPolicyStrategy` interface defines a uniform contract for computing maximum permitted vehicle speeds and checking violations. Two concrete strategies, `StandardSpeedStrategy` and `AdverseWeatherSpeedStrategy`, implement distinct formulas, while `FleetTrackingService` delegates evaluation to its active strategy and exposes `setSpeedStrategy(...)` for seamless runtime replacement:

```java
package domain.service;

import domain.models.TelemetryPing;
import domain.models.Vehicle;

public interface SpeedPolicyStrategy {
    String name();

    double maxAllowedSpeed(Vehicle vehicle, double baseToleranceKmh);

    default boolean isViolated(Vehicle vehicle, TelemetryPing ping, double baseToleranceKmh) {
        return ping.speedKmh() > maxAllowedSpeed(vehicle, baseToleranceKmh);
    }
}

public final class StandardSpeedStrategy implements SpeedPolicyStrategy {
    @Override
    public String name() {
        return "Standard dry-road policy";
    }

    @Override
    public double maxAllowedSpeed(Vehicle vehicle, double baseToleranceKmh) {
        return vehicle.maxSpeedKmh() + baseToleranceKmh;
    }
}

public final class AdverseWeatherSpeedStrategy implements SpeedPolicyStrategy {
    @Override
    public String name() {
        return "Adverse weather policy";
    }

    @Override
    public double maxAllowedSpeed(Vehicle vehicle, double baseToleranceKmh) {
        return vehicle.maxSpeedKmh() * 0.80;
    }
}
```

Switching strategies at runtime requires a single call on the tracking service:

```java
var trackingService = new FleetTrackingService(repository, 3.0, new StandardSpeedStrategy());
trackingService.setSpeedStrategy(new AdverseWeatherSpeedStrategy());
```

#### UML diagram: Strategy
```mermaid
classDiagram
    direction TB

    class FleetTrackingService {
        -VehicleRepository vehicleRepository
        -double baseToleranceKmh
        -SpeedPolicyStrategy speedStrategy
        +setSpeedStrategy(SpeedPolicyStrategy strategy) void
        +processTelemetry(TelemetryPing ping) boolean
    }

    class SpeedPolicyStrategy {
        <<interface>>
        +name() String
        +maxAllowedSpeed(Vehicle vehicle, double baseToleranceKmh) double
        +isViolated(Vehicle vehicle, TelemetryPing ping, double baseToleranceKmh) boolean
    }

    class StandardSpeedStrategy {
        +name() String
        +maxAllowedSpeed(Vehicle vehicle, double baseToleranceKmh) double
    }

    class AdverseWeatherSpeedStrategy {
        +name() String
        +maxAllowedSpeed(Vehicle vehicle, double baseToleranceKmh) double
    }

    FleetTrackingService o-- SpeedPolicyStrategy : delegates evaluation
    SpeedPolicyStrategy <|.. StandardSpeedStrategy
    SpeedPolicyStrategy <|.. AdverseWeatherSpeedStrategy
```

#### Unit tests
* `testStrategyComputesPolicyLimits`: verifies that `StandardSpeedStrategy` adds the base tolerance (`103.0 km/h`) while `AdverseWeatherSpeedStrategy` applies the 80% threshold (`80.0 km/h`).
* `testStrategySwapsAtRuntime`: verifies that `FleetTrackingService.setSpeedStrategy(...)` swaps the active policy at runtime and changes compliance evaluation for the same telemetry ping; source: [SpeedPolicyStrategy.java](../Lab%203/src/domain/service/SpeedPolicyStrategy.java).

---

### B. Observer pattern

#### Problem and rationale
Earlier iterations relied on a single `AlertDispatcherPort` instance, limiting telemetry violations to one output sink. Extending the platform to simultaneously trigger real-time console alerts and maintain an inspectable violation audit log without modifying `FleetTrackingService` requires decoupling event producers from downstream consumers.

#### Solution
The `TelemetryObserver` interface declares the `onSpeedViolation(...)` notification hook. `FleetTrackingService` maintains a subscriber list managed via `subscribe(...)` and `unsubscribe(...)`. Whenever a ping breaches the active strategy limit, every subscribed observer receives the event independently:

```java
package domain.service;

import domain.models.TelemetryPing;
import domain.models.Vehicle;

public interface TelemetryObserver {
    void onSpeedViolation(Vehicle vehicle, TelemetryPing ping, double allowedSpeedKmh, String policyName);
}

public final class ConsoleAlertObserver implements TelemetryObserver {
    @Override
    public void onSpeedViolation(Vehicle vehicle, TelemetryPing ping, double allowedSpeedKmh, String policyName) {
        System.out.printf(
                "[alert] timestamp: %s | plate: %s | speed: %.1f km/h | limit: %.1f km/h | policy: %s%n",
                ping.timestamp(),
                vehicle.licensePlate(),
                ping.speedKmh(),
                allowedSpeedKmh,
                policyName);
    }
}

public final class AuditLogObserver implements TelemetryObserver {
    private final List<String> logs = new ArrayList<>();

    @Override
    public void onSpeedViolation(Vehicle vehicle, TelemetryPing ping, double allowedSpeedKmh, String policyName) {
        var entry = "%s | %s | %s | speed: %.1f km/h | limit: %.1f km/h | policy: %s".formatted(
                ping.timestamp(),
                vehicle.type(),
                vehicle.licensePlate(),
                ping.speedKmh(),
                allowedSpeedKmh,
                policyName);
        logs.add(entry);
    }

    public List<String> entries() {
        return List.copyOf(logs);
    }
}
```

Subscription is wired in the client layer without coupling `FleetTrackingService` to concrete observer types:

```java
var consoleObserver = new ConsoleAlertObserver();
var auditObserver = new AuditLogObserver();
trackingService.subscribe(consoleObserver);
trackingService.subscribe(auditObserver);
```

#### UML diagram: Observer
```mermaid
classDiagram
    direction TB

    class FleetTrackingService {
        -List~TelemetryObserver~ observers
        +subscribe(TelemetryObserver observer) void
        +unsubscribe(TelemetryObserver observer) void
        +processTelemetry(TelemetryPing ping) boolean
    }

    class TelemetryObserver {
        <<interface>>
        +onSpeedViolation(Vehicle vehicle, TelemetryPing ping, double allowedSpeedKmh, String policyName) void
    }

    class ConsoleAlertObserver {
        +onSpeedViolation(Vehicle vehicle, TelemetryPing ping, double allowedSpeedKmh, String policyName) void
    }

    class AuditLogObserver {
        -List~String~ logs
        +onSpeedViolation(Vehicle vehicle, TelemetryPing ping, double allowedSpeedKmh, String policyName) void
        +entries() List~String~
    }

    FleetTrackingService o-- TelemetryObserver : notifies
    TelemetryObserver <|.. ConsoleAlertObserver
    TelemetryObserver <|.. AuditLogObserver
```

#### Unit tests
* `testObserverNotifiesSubscribedListeners`: verifies that compliant telemetry produces no notifications while a speed violation notifies all subscribed `TelemetryObserver` instances.
* `testObserverStopsAfterUnsubscribe`: verifies that calling `unsubscribe(...)` removes the observer from future violation broadcasts; source: [TelemetryObserver.java](../Lab%203/src/domain/service/TelemetryObserver.java).

---

### C. Command pattern

#### Problem and rationale
Interactive fleet management operations such as registering or removing vehicles previously mutated `VehicleRepository` directly inside console menu handlers. Direct calls leave no execution trail and make accidental deletions or mistaken registrations impossible to revert.

#### Solution
The `FleetCommand` contract standardizes `execute()`, `undo()`, and `description()` across state-modifying actions. `RegisterVehicleCommand` and `RemoveVehicleCommand` bind a target `Vehicle` and `VehicleRepository` receiver, implementing inverse rollback logic in `undo()`. `FleetCommandInvoker` records executed commands on a stack (`Deque<FleetCommand>`) and pops the latest action when reversal is requested:

```java
package domain.service;

public interface FleetCommand {
    void execute();

    void undo();

    String description();
}

public final class RegisterVehicleCommand implements FleetCommand {
    private final VehicleRepository repository;
    private final Vehicle vehicle;

    public RegisterVehicleCommand(VehicleRepository repository, Vehicle vehicle) {
        this.repository = Objects.requireNonNull(repository);
        this.vehicle = Objects.requireNonNull(vehicle);
    }

    @Override
    public void execute() {
        repository.registerVehicle(vehicle);
    }

    @Override
    public void undo() {
        repository.removeById(vehicle.id());
    }

    @Override
    public String description() {
        return "Register vehicle " + vehicle.licensePlate();
    }
}

public final class FleetCommandInvoker {
    private final Deque<FleetCommand> history = new ArrayDeque<>();

    public void executeCommand(FleetCommand command) {
        Objects.requireNonNull(command);
        command.execute();
        history.push(command);
    }

    public Optional<FleetCommand> undoLast() {
        if (history.isEmpty()) {
            return Optional.empty();
        }
        var command = history.pop();
        command.undo();
        return Optional.of(command);
    }
}
```

Client dispatchers execute and undo mutations uniformly through the invoker:

```java
var invoker = new FleetCommandInvoker();
invoker.executeCommand(new RegisterVehicleCommand(repository, van));
invoker.executeCommand(new RemoveVehicleCommand(repository, van));
invoker.undoLast();
```

#### UML diagram: Command
```mermaid
classDiagram
    direction TB

    class FleetCommandInvoker {
        -Deque~FleetCommand~ history
        +executeCommand(FleetCommand command) void
        +undoLast() Optional~FleetCommand~
    }

    class FleetCommand {
        <<interface>>
        +execute() void
        +undo() void
        +description() String
    }

    class RegisterVehicleCommand {
        -VehicleRepository repository
        -Vehicle vehicle
        +execute() void
        +undo() void
        +description() String
    }

    class RemoveVehicleCommand {
        -VehicleRepository repository
        -Vehicle vehicle
        +execute() void
        +undo() void
        +description() String
    }

    class VehicleRepository {
        <<interface>>
        +registerVehicle(Vehicle vehicle) void
        +removeById(UUID id) boolean
    }

    FleetCommandInvoker o-- FleetCommand : tracks history
    FleetCommand <|.. RegisterVehicleCommand
    FleetCommand <|.. RemoveVehicleCommand
    RegisterVehicleCommand --> VehicleRepository : modifies
    RemoveVehicleCommand --> VehicleRepository : modifies
```

#### Unit tests
* `testCommandExecutesAndUndoesRegistration`: verifies that `RegisterVehicleCommand` persists a vehicle and `undoLast()` removes it from the repository.
* `testCommandUndoesRemovalAndHandlesEmptyHistory`: verifies that `RemoveVehicleCommand` removes a vehicle, `undoLast()` restores it, and an empty history stack returns `Optional.empty()`; source: [FleetCommandInvoker.java](../Lab%203/src/domain/service/FleetCommandInvoker.java).

---

## 4. Overall system architecture

The integration of Strategy, Observer, and Command within the existing domain, repository, and creational foundations is illustrated below:

```mermaid
classDiagram
    direction TB

    namespace domain.models {
        class Vehicle
        class VehicleBuilder
        class VehicleType
        class TelemetryPing
        class Prototype~T~
    }

    namespace domain.repository {
        class VehicleRepository
        class InMemoryVehicleRepository
    }

    namespace domain.service {
        class FleetConfigManager
        class FleetTrackingService
        class SpeedPolicyStrategy
        class StandardSpeedStrategy
        class AdverseWeatherSpeedStrategy
        class TelemetryObserver
        class ConsoleAlertObserver
        class AuditLogObserver
        class FleetCommandInvoker
        class FleetCommand
        class RegisterVehicleCommand
        class RemoveVehicleCommand
    }

    VehicleBuilder ..> Vehicle : builds
    Prototype <|.. Vehicle : implements cloning
    VehicleRepository <|.. InMemoryVehicleRepository
    VehicleRepository o-- Vehicle

    FleetTrackingService --> VehicleRepository
    FleetTrackingService o-- SpeedPolicyStrategy
    FleetTrackingService o-- TelemetryObserver
    FleetTrackingService ..> TelemetryPing : evaluates
    FleetTrackingService ..> FleetConfigManager : reads tolerance

    SpeedPolicyStrategy <|.. StandardSpeedStrategy
    SpeedPolicyStrategy <|.. AdverseWeatherSpeedStrategy

    TelemetryObserver <|.. ConsoleAlertObserver
    TelemetryObserver <|.. AuditLogObserver

    FleetCommandInvoker o-- FleetCommand
    FleetCommand <|.. RegisterVehicleCommand
    FleetCommand <|.. RemoveVehicleCommand
    RegisterVehicleCommand --> VehicleRepository
    RemoveVehicleCommand --> VehicleRepository
```

---

## 5. Execution results

### Unit test execution log

Command executed from `Lab 3`: `java -cp target/classes client.FleetBehavioralTest`

```text
PASS: testStrategyComputesPolicyLimits
PASS: testStrategySwapsAtRuntime
PASS: testObserverNotifiesSubscribedListeners
PASS: testObserverStopsAfterUnsubscribe
PASS: testCommandExecutesAndUndoesRegistration
PASS: testCommandUndoesRemovalAndHandlesEmptyHistory
All 6 behavioral pattern unit tests passed.
```

### Automated demonstration mode (--demo)

```text
ManaCar behavioral design patterns demonstration

1. Command pattern execution and undo:
Fleet size after two registrations: 2
Undid command: Register vehicle MD-SC-999
Fleet size after undo: 1

2. Strategy pattern runtime policy switching:
Active policy: Standard dry-road policy, limit for MD-TR-900: 93.0 km/h
Telemetry at 85.0 km/h recorded as compliant.
Switched policy: Adverse weather policy, limit for MD-TR-900: 72.0 km/h
Re-evaluating 85.0 km/h telemetry under new policy:
[alert] timestamp: 2026-11-18T14:00:00Z | plate: MD-TR-900 | speed: 85.0 km/h | limit: 72.0 km/h | policy: Adverse weather policy

3. Observer pattern notifications and audit log:
[alert] timestamp: 2026-11-18T14:00:30Z | plate: MD-TR-900 | speed: 78.5 km/h | limit: 72.0 km/h | policy: Adverse weather policy
Audit log entries:
 - 2026-11-18T14:00:00Z | CARGO_VAN | MD-TR-900 | speed: 85.0 km/h | limit: 72.0 km/h | policy: Adverse weather policy
 - 2026-11-18T14:00:30Z | CARGO_VAN | MD-TR-900 | speed: 78.5 km/h | limit: 72.0 km/h | policy: Adverse weather policy
```

### Interactive TUI session trace

```text
ManaCar fleet telemetry management
1. Register custom vehicle
2. Clone vehicle from template
3. Remove vehicle
4. Undo last fleet command
5. List registered fleet vehicles
6. Switch speed policy strategy
7. Ingest telemetry ping
8. View violation audit log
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
Registered vehicle: PASSENGER_CAR [MD-EV-404] - maxSpeed: 140 km/h, payload: 420 kg, battery: 75.0 kWh, id: 66453846-1636-4b32-8959-006b51e6673e

ManaCar fleet telemetry management
1. Register custom vehicle
2. Clone vehicle from template
3. Remove vehicle
4. Undo last fleet command
5. List registered fleet vehicles
6. Switch speed policy strategy
7. Ingest telemetry ping
8. View violation audit log
0. Exit
Select option: 3
Enter license plate to remove: MD-SC-001
Removed vehicle: MD-SC-001

ManaCar fleet telemetry management
1. Register custom vehicle
2. Clone vehicle from template
3. Remove vehicle
4. Undo last fleet command
5. List registered fleet vehicles
6. Switch speed policy strategy
7. Ingest telemetry ping
8. View violation audit log
0. Exit
Select option: 4
Undid command: Remove vehicle MD-SC-001

ManaCar fleet telemetry management
1. Register custom vehicle
2. Clone vehicle from template
3. Remove vehicle
4. Undo last fleet command
5. List registered fleet vehicles
6. Switch speed policy strategy
7. Ingest telemetry ping
8. View violation audit log
0. Exit
Select option: 6
Current policy: Standard dry-road policy
1. Standard dry-road policy
2. Adverse weather policy
Select policy: 2
Speed policy updated to: Adverse weather policy

ManaCar fleet telemetry management
1. Register custom vehicle
2. Clone vehicle from template
3. Remove vehicle
4. Undo last fleet command
5. List registered fleet vehicles
6. Switch speed policy strategy
7. Ingest telemetry ping
8. View violation audit log
0. Exit
Select option: 7
Enter vehicle license plate: MD-TR-102
Enter current speed in km/h: 80
[alert] timestamp: 2026-11-18T13:45:28.340982846Z | plate: MD-TR-102 | speed: 80.0 km/h | limit: 72.0 km/h | policy: Adverse weather policy

ManaCar fleet telemetry management
1. Register custom vehicle
2. Clone vehicle from template
3. Remove vehicle
4. Undo last fleet command
5. List registered fleet vehicles
6. Switch speed policy strategy
7. Ingest telemetry ping
8. View violation audit log
0. Exit
Select option: 8
Violation audit log: 1 entries
 - 2026-11-18T13:45:28.340982846Z | CARGO_VAN | MD-TR-102 | speed: 80.0 km/h | limit: 72.0 km/h | policy: Adverse weather policy

ManaCar fleet telemetry management
1. Register custom vehicle
2. Clone vehicle from template
3. Remove vehicle
4. Undo last fleet command
5. List registered fleet vehicles
6. Switch speed policy strategy
7. Ingest telemetry ping
8. View violation audit log
0. Exit
Select option: 0

Exiting ManaCar console.
```

---

## 6. Conclusions

In this laboratory work, the ManaCar fleet telemetry platform was extended with three behavioral design patterns: Strategy, Observer, and Command. Applying the Strategy pattern separated compliance evaluation formulas from `FleetTrackingService`, allowing operators to switch between standard dry-road tolerances and stricter adverse-weather limits at runtime without altering core tracking logic. Introducing the Observer pattern replaced the single-destination alert port with an extensible publish-subscribe mechanism, enabling `ConsoleAlertObserver` and `AuditLogObserver` to react independently to telemetry violations while keeping the tracking service decoupled from concrete reporting targets. Encapsulating fleet modifications inside `FleetCommand` objects managed by `FleetCommandInvoker` introduced a clean execution history stack capable of reverting mistaken vehicle registrations and removals.

Keeping the design focused on these three complementary patterns avoided artificial over-abstraction while solving concrete runtime coordination requirements within the existing SOLID and creational codebase. Strict encapsulation of internal fields, minimal constructors restricted to state assignment, and modern Java idioms including records, unmodifiable collections, and local-variable type inference preserved code clarity across all modules. The resulting architecture separates algorithm selection, event notification, and reversible command execution into cohesive abstractions that remain straightforward to extend and maintain.
