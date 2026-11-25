package client;

import domain.models.TelemetryPing;
import domain.models.Vehicle;
import domain.models.VehicleType;
import domain.repository.InMemoryVehicleRepository;
import domain.service.AdverseWeatherSpeedStrategy;
import domain.service.AuditLogObserver;
import domain.service.ConsoleAlertObserver;
import domain.service.FleetCommandInvoker;
import domain.service.FleetConfigManager;
import domain.service.FleetTrackingService;
import domain.service.RegisterVehicleCommand;
import domain.service.StandardSpeedStrategy;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) {
        var repository = new InMemoryVehicleRepository();
        var config = FleetConfigManager.getInstance();
        var trackingService = new FleetTrackingService(
                repository,
                config.speedToleranceKmh(),
                new StandardSpeedStrategy());

        var consoleObserver = new ConsoleAlertObserver();
        var auditObserver = new AuditLogObserver();
        trackingService.subscribe(consoleObserver);
        trackingService.subscribe(auditObserver);

        var invoker = new FleetCommandInvoker();

        var isDemo = args.length > 0 && (args[0].equals("--demo") || args[0].equals("-d"));
        if (isDemo) {
            runAutomatedDemonstration(repository, trackingService, invoker, auditObserver);
            return;
        }

        populateInitialFleet(repository);

        var scanner = new Scanner(System.in);
        var tui = new FleetConsoleTui(repository, trackingService, invoker, auditObserver);
        tui.run(scanner);
    }

    private static void populateInitialFleet(InMemoryVehicleRepository repository) {
        var scooter = Vehicle.builder()
                .licensePlate("MD-SC-001")
                .type(VehicleType.SCOOTER)
                .maxSpeedKmh(25.0)
                .payloadCapacityKg(15.0)
                .batteryCapacityKwh(2.8)
                .build();

        var car = Vehicle.builder()
                .licensePlate("MD-PC-550")
                .type(VehicleType.PASSENGER_CAR)
                .maxSpeedKmh(130.0)
                .payloadCapacityKg(450.0)
                .batteryCapacityKwh(0.0)
                .build();

        var van = Vehicle.builder()
                .licensePlate("MD-TR-102")
                .type(VehicleType.CARGO_VAN)
                .maxSpeedKmh(90.0)
                .payloadCapacityKg(1800.0)
                .batteryCapacityKwh(0.0)
                .build();

        repository.registerVehicle(scooter);
        repository.registerVehicle(car);
        repository.registerVehicle(van);
    }

    private static void runAutomatedDemonstration(
            InMemoryVehicleRepository repository,
            FleetTrackingService trackingService,
            FleetCommandInvoker invoker,
            AuditLogObserver auditObserver) {
        System.out.println("ManaCar behavioral design patterns demonstration");

        System.out.println("%n1. Command pattern execution and undo:".formatted());
        var van = Vehicle.builder()
                .licensePlate("MD-TR-900")
                .type(VehicleType.CARGO_VAN)
                .maxSpeedKmh(90.0)
                .payloadCapacityKg(1800.0)
                .batteryCapacityKwh(0.0)
                .build();
        var tempScooter = Vehicle.builder()
                .licensePlate("MD-SC-999")
                .type(VehicleType.SCOOTER)
                .maxSpeedKmh(25.0)
                .payloadCapacityKg(15.0)
                .batteryCapacityKwh(2.5)
                .build();

        invoker.executeCommand(new RegisterVehicleCommand(repository, van));
        invoker.executeCommand(new RegisterVehicleCommand(repository, tempScooter));
        System.out.println("Fleet size after two registrations: " + repository.findAll().size());

        invoker.undoLast().ifPresent(cmd -> System.out.println("Undid command: " + cmd.description()));
        System.out.println("Fleet size after undo: " + repository.findAll().size());

        System.out.println("%n2. Strategy pattern runtime policy switching:".formatted());
        var timestamp = Instant.parse("2026-11-18T14:00:00Z");
        var ping = new TelemetryPing(van.id(), 47.0245, 28.8322, 85.0, timestamp);

        System.out.printf("Active policy: %s, limit for %s: %.1f km/h%n",
                trackingService.speedStrategy().name(),
                van.licensePlate(),
                trackingService.allowedSpeedFor(van));
        if (trackingService.processTelemetry(ping)) {
            System.out.println("Telemetry at 85.0 km/h recorded as compliant.");
        }

        trackingService.setSpeedStrategy(new AdverseWeatherSpeedStrategy());
        System.out.printf("Switched policy: %s, limit for %s: %.1f km/h%n",
                trackingService.speedStrategy().name(),
                van.licensePlate(),
                trackingService.allowedSpeedFor(van));
        System.out.println("Re-evaluating 85.0 km/h telemetry under new policy:");
        trackingService.processTelemetry(ping);

        System.out.println("%n3. Observer pattern notifications and audit log:".formatted());
        var laterPing = new TelemetryPing(
                van.id(),
                47.0290,
                28.8390,
                78.5,
                timestamp.plus(30, ChronoUnit.SECONDS));
        trackingService.processTelemetry(laterPing);

        System.out.println("Audit log entries:");
        for (var entry : auditObserver.entries()) {
            System.out.println(" - " + entry);
        }
    }
}