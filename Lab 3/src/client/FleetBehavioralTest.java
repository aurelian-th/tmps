package client;

import domain.models.TelemetryPing;
import domain.models.Vehicle;
import domain.models.VehicleType;
import domain.repository.InMemoryVehicleRepository;
import domain.service.AdverseWeatherSpeedStrategy;
import domain.service.AuditLogObserver;
import domain.service.FleetCommandInvoker;
import domain.service.FleetTrackingService;
import domain.service.RegisterVehicleCommand;
import domain.service.RemoveVehicleCommand;
import domain.service.StandardSpeedStrategy;

import java.time.Instant;

public class FleetBehavioralTest {
    public static void main(String[] args) {
        testStrategyComputesPolicyLimits();
        testStrategySwapsAtRuntime();
        testObserverNotifiesSubscribedListeners();
        testObserverStopsAfterUnsubscribe();
        testCommandExecutesAndUndoesRegistration();
        testCommandUndoesRemovalAndHandlesEmptyHistory();
        System.out.println("All 6 behavioral pattern unit tests passed.");
    }

    private static void testStrategyComputesPolicyLimits() {
        var van = Vehicle.builder()
                .licensePlate("MD-TR-01")
                .type(VehicleType.CARGO_VAN)
                .maxSpeedKmh(100.0)
                .build();

        var standard = new StandardSpeedStrategy();
        var weather = new AdverseWeatherSpeedStrategy();

        if (standard.maxAllowedSpeed(van, 3.0) != 103.0) {
            throw new AssertionError("Standard policy should add base tolerance to max speed");
        }
        if (weather.maxAllowedSpeed(van, 3.0) != 80.0) {
            throw new AssertionError("Adverse weather policy should enforce 80% of max speed");
        }
        System.out.println("PASS: testStrategyComputesPolicyLimits");
    }

    private static void testStrategySwapsAtRuntime() {
        var repository = new InMemoryVehicleRepository();
        var service = new FleetTrackingService(repository, 3.0, new StandardSpeedStrategy());
        var van = Vehicle.builder()
                .licensePlate("MD-TR-01")
                .type(VehicleType.CARGO_VAN)
                .maxSpeedKmh(100.0)
                .build();
        repository.registerVehicle(van);

        var ping = new TelemetryPing(van.id(), 47.0, 28.8, 90.0, Instant.now());
        if (!service.processTelemetry(ping)) {
            throw new AssertionError("Standard policy should allow 90 km/h for 100 km/h van");
        }

        service.setSpeedStrategy(new AdverseWeatherSpeedStrategy());
        if (service.processTelemetry(ping)) {
            throw new AssertionError("Adverse weather policy should reject 90 km/h (limit 80 km/h)");
        }
        System.out.println("PASS: testStrategySwapsAtRuntime");
    }

    private static void testObserverNotifiesSubscribedListeners() {
        var repository = new InMemoryVehicleRepository();
        var service = new FleetTrackingService(repository, 0.0, new StandardSpeedStrategy());
        var firstLog = new AuditLogObserver();
        var secondLog = new AuditLogObserver();
        service.subscribe(firstLog);
        service.subscribe(secondLog);

        var scooter = Vehicle.builder()
                .licensePlate("MD-SC-10")
                .type(VehicleType.SCOOTER)
                .maxSpeedKmh(25.0)
                .build();
        repository.registerVehicle(scooter);

        service.processTelemetry(new TelemetryPing(scooter.id(), 47.0, 28.8, 20.0, Instant.now()));
        if (!firstLog.entries().isEmpty() || !secondLog.entries().isEmpty()) {
            throw new AssertionError("Compliant ping must not notify violation observers");
        }

        service.processTelemetry(new TelemetryPing(scooter.id(), 47.0, 28.8, 32.0, Instant.now()));
        if (firstLog.entries().size() != 1 || secondLog.entries().size() != 1) {
            throw new AssertionError("Violation ping must notify all subscribed observers");
        }
        System.out.println("PASS: testObserverNotifiesSubscribedListeners");
    }

    private static void testObserverStopsAfterUnsubscribe() {
        var repository = new InMemoryVehicleRepository();
        var service = new FleetTrackingService(repository, 0.0, new StandardSpeedStrategy());
        var auditLog = new AuditLogObserver();
        service.subscribe(auditLog);

        var scooter = Vehicle.builder()
                .licensePlate("MD-SC-10")
                .type(VehicleType.SCOOTER)
                .maxSpeedKmh(25.0)
                .build();
        repository.registerVehicle(scooter);

        service.processTelemetry(new TelemetryPing(scooter.id(), 47.0, 28.8, 32.0, Instant.now()));
        service.unsubscribe(auditLog);
        service.processTelemetry(new TelemetryPing(scooter.id(), 47.0, 28.8, 35.0, Instant.now()));

        if (auditLog.entries().size() != 1) {
            throw new AssertionError("Unsubscribed observer must no longer receive alerts");
        }
        System.out.println("PASS: testObserverStopsAfterUnsubscribe");
    }

    private static void testCommandExecutesAndUndoesRegistration() {
        var repository = new InMemoryVehicleRepository();
        var invoker = new FleetCommandInvoker();
        var car = Vehicle.builder()
                .licensePlate("MD-PC-55")
                .type(VehicleType.PASSENGER_CAR)
                .maxSpeedKmh(130.0)
                .build();

        invoker.executeCommand(new RegisterVehicleCommand(repository, car));
        if (repository.findByLicensePlate("MD-PC-55").isEmpty()) {
            throw new AssertionError("RegisterVehicleCommand failed to persist vehicle");
        }

        invoker.undoLast();
        if (repository.findByLicensePlate("MD-PC-55").isPresent()) {
            throw new AssertionError("Undoing RegisterVehicleCommand should remove vehicle");
        }
        System.out.println("PASS: testCommandExecutesAndUndoesRegistration");
    }

    private static void testCommandUndoesRemovalAndHandlesEmptyHistory() {
        var repository = new InMemoryVehicleRepository();
        var invoker = new FleetCommandInvoker();
        var car = Vehicle.builder()
                .licensePlate("MD-PC-55")
                .type(VehicleType.PASSENGER_CAR)
                .maxSpeedKmh(130.0)
                .build();
        repository.registerVehicle(car);

        invoker.executeCommand(new RemoveVehicleCommand(repository, car));
        if (repository.findByLicensePlate("MD-PC-55").isPresent()) {
            throw new AssertionError("RemoveVehicleCommand failed to remove vehicle");
        }

        invoker.undoLast();
        if (repository.findByLicensePlate("MD-PC-55").isEmpty()) {
            throw new AssertionError("Undoing RemoveVehicleCommand should restore vehicle");
        }

        if (invoker.undoLast().isPresent()) {
            throw new AssertionError("Empty command history must return empty Optional");
        }
        System.out.println("PASS: testCommandUndoesRemovalAndHandlesEmptyHistory");
    }
}
