package client;

import domain.models.TelemetryPing;
import domain.models.VehicleType;
import domain.repository.AccessRole;
import domain.repository.InMemoryVehicleRepository;
import domain.repository.OperatorSession;
import domain.repository.ProtectedVehicleRepositoryProxy;
import domain.repository.VehicleRepository;
import domain.service.AlertDispatcherPort;
import domain.service.ConsoleAlertDispatcher;
import domain.service.FleetConfigManager;
import domain.service.FleetOperations;
import domain.service.FleetOperationsFacade;
import domain.service.FleetTrackingService;
import domain.service.GeoTagAlertDecorator;
import domain.service.SpeedLimitRule;
import domain.service.UrgentTagAlertDecorator;

import java.time.Instant;
import java.util.List;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) {
        var config = FleetConfigManager.getInstance();
        var session = new OperatorSession(AccessRole.ADMIN);

        var rawRepository = new InMemoryVehicleRepository();
        VehicleRepository protectedRepository = new ProtectedVehicleRepositoryProxy(rawRepository, session);

        AlertDispatcherPort alertDispatcher = new UrgentTagAlertDecorator(
                new GeoTagAlertDecorator(
                        new ConsoleAlertDispatcher()));

        var speedRule = new SpeedLimitRule(config.speedToleranceKmh());
        var trackingService = new FleetTrackingService(
                protectedRepository,
                alertDispatcher,
                List.of(speedRule));

        FleetOperations fleetFacade = new FleetOperationsFacade(
                protectedRepository,
                trackingService,
                session,
                config);

        var isDemo = args.length > 0 && (args[0].equals("--demo") || args[0].equals("-d"));
        if (isDemo) {
            runAutomatedDemonstration(fleetFacade);
            return;
        }

        populateInitialFleet(fleetFacade);

        var scanner = new Scanner(System.in);
        var tui = new FleetConsoleTui(fleetFacade);
        tui.run(scanner);
    }

    private static void populateInitialFleet(FleetOperations fleet) {
        fleet.registerCustomVehicle("MD-SC-001", VehicleType.SCOOTER, 25.0, 15.0, 2.8);
        fleet.registerCustomVehicle("MD-PC-550", VehicleType.PASSENGER_CAR, 130.0, 450.0, 0.0);
        fleet.registerCustomVehicle("MD-TR-102", VehicleType.CARGO_VAN, 90.0, 1800.0, 0.0);
    }

    private static void runAutomatedDemonstration(FleetOperations fleet) {
        System.out.println("ManaCar structural design patterns demonstration");

        System.out.println("%n1. Facade and Proxy authorized provisioning:".formatted());
        var van = fleet.registerCustomVehicle("MD-TR-900", VehicleType.CARGO_VAN, 90.0, 1800.0, 0.0);
        var clonedVan = fleet.cloneVehicleFromTemplate(van.id(), "MD-TR-901");
        System.out.println("Registered via facade: " + van);
        System.out.println("Cloned via facade: " + clonedVan);

        System.out.println("%n2. Proxy access control enforcement:".formatted());
        fleet.switchRole(AccessRole.VIEWER);
        System.out.println("Switched operator role to: " + fleet.currentRole());
        System.out.println("Read access allowed, fleet size: " + fleet.listVehicles().size());
        try {
            fleet.registerCustomVehicle("MD-UNAUTHORIZED", VehicleType.SCOOTER, 25.0, 15.0, 2.5);
        } catch (SecurityException e) {
            System.out.println("Write blocked by proxy: " + e.getMessage());
        }
        fleet.switchRole(AccessRole.ADMIN);

        System.out.println("%n3. Facade and Decorator telemetry alerting:".formatted());
        var timestamp = Instant.parse("2026-11-20T11:15:00Z");
        var normalPing = new TelemetryPing(clonedVan.id(), 47.0245, 28.8322, 85.0, timestamp);
        if (fleet.submitTelemetry(normalPing)) {
            System.out.println("Normal telemetry recorded for MD-TR-901 at 85.0 km/h.");
        }

        var violationPing = new TelemetryPing(van.id(), 47.0290, 28.8390, 99.5, timestamp);
        System.out.println("Overspeed telemetry submitted for MD-TR-900 at 99.5 km/h:");
        fleet.submitTelemetry(violationPing);
    }
}

