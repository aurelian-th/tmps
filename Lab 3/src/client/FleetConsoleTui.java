package client;

import domain.models.TelemetryPing;
import domain.models.Vehicle;
import domain.models.VehicleType;
import domain.repository.VehicleRepository;
import domain.service.AdverseWeatherSpeedStrategy;
import domain.service.AuditLogObserver;
import domain.service.FleetCommandInvoker;
import domain.service.FleetTrackingService;
import domain.service.RegisterVehicleCommand;
import domain.service.RemoveVehicleCommand;
import domain.service.StandardSpeedStrategy;

import java.time.Instant;
import java.util.Scanner;
import java.util.UUID;

public final class FleetConsoleTui {
    private final VehicleRepository repository;
    private final FleetTrackingService trackingService;
    private final FleetCommandInvoker invoker;
    private final AuditLogObserver auditLog;

    public FleetConsoleTui(
            VehicleRepository repository,
            FleetTrackingService trackingService,
            FleetCommandInvoker invoker,
            AuditLogObserver auditLog) {
        this.repository = repository;
        this.trackingService = trackingService;
        this.invoker = invoker;
        this.auditLog = auditLog;
    }

    public void run(Scanner scanner) {
        var running = true;
        while (running) {
            printMenu();
            System.out.print("Select option: ");
            if (!scanner.hasNextLine()) {
                break;
            }
            var choice = scanner.nextLine().strip();
            switch (choice) {
                case "1" -> handleRegisterVehicle(scanner);
                case "2" -> handleCloneVehicle(scanner);
                case "3" -> handleRemoveVehicle(scanner);
                case "4" -> handleUndo();
                case "5" -> handleListVehicles();
                case "6" -> handleSwitchStrategy(scanner);
                case "7" -> handleTelemetryPing(scanner);
                case "8" -> handleViewAuditLog();
                case "0", "exit", "quit" -> running = false;
                default -> System.out.println("Invalid option. Enter a number between 0 and 8.");
            }
            System.out.println();
        }
        System.out.println("Exiting ManaCar console.");
    }

    private void printMenu() {
        System.out.println("ManaCar fleet telemetry management");
        System.out.println("1. Register custom vehicle");
        System.out.println("2. Clone vehicle from template");
        System.out.println("3. Remove vehicle");
        System.out.println("4. Undo last fleet command");
        System.out.println("5. List registered fleet vehicles");
        System.out.println("6. Switch speed policy strategy");
        System.out.println("7. Ingest telemetry ping");
        System.out.println("8. View violation audit log");
        System.out.println("0. Exit");
    }

    private void handleRegisterVehicle(Scanner scanner) {
        System.out.print("Enter license plate: ");
        if (!scanner.hasNextLine()) {
            return;
        }
        var plate = scanner.nextLine().strip();
        if (plate.isBlank()) {
            System.out.println("License plate cannot be blank.");
            return;
        }
        if (repository.findByLicensePlate(plate).isPresent()) {
            System.out.printf("Vehicle with license plate %s is already registered.%n", plate);
            return;
        }

        System.out.println("Select vehicle type:");
        System.out.println("1. Scooter");
        System.out.println("2. Passenger car");
        System.out.println("3. Cargo van");
        System.out.print("Select type: ");
        if (!scanner.hasNextLine()) {
            return;
        }
        var type = parseVehicleType(scanner.nextLine().strip());

        System.out.print("Enter max speed in km/h: ");
        var speed = parseDoubleOrDefault(scanner, 110.0);
        if (speed <= 0) {
            System.out.println("Max speed must be strictly positive.");
            return;
        }

        System.out.print("Enter payload capacity in kg: ");
        var payload = parseDoubleOrDefault(scanner, 350.0);
        if (payload < 0) {
            System.out.println("Payload capacity cannot be negative.");
            return;
        }

        System.out.print("Enter battery capacity in kWh: ");
        var battery = parseDoubleOrDefault(scanner, 0.0);
        if (battery < 0) {
            System.out.println("Battery capacity cannot be negative.");
            return;
        }

        try {
            var vehicle = Vehicle.builder()
                    .licensePlate(plate)
                    .type(type)
                    .maxSpeedKmh(speed)
                    .payloadCapacityKg(payload)
                    .batteryCapacityKwh(battery)
                    .build();

            invoker.executeCommand(new RegisterVehicleCommand(repository, vehicle));
            System.out.println("Registered vehicle: " + vehicle);
        } catch (IllegalArgumentException | IllegalStateException e) {
            System.out.println("Failed to register vehicle: " + e.getMessage());
        }
    }

    private void handleCloneVehicle(Scanner scanner) {
        var vehicles = repository.findAll();
        if (vehicles.isEmpty()) {
            System.out.println("No vehicles registered to clone from.");
            return;
        }

        System.out.println("Available template vehicles:");
        for (var i = 0; i < vehicles.size(); i++) {
            System.out.printf("%d. %s%n", i + 1, vehicles.get(i));
        }
        System.out.print("Select vehicle index: ");
        if (!scanner.hasNextLine()) {
            return;
        }
        var indexStr = scanner.nextLine().strip();

        try {
            var index = Integer.parseInt(indexStr) - 1;
            if (index < 0 || index >= vehicles.size()) {
                System.out.println("Index out of range.");
                return;
            }
            var template = vehicles.get(index);
            System.out.print("Enter new license plate: ");
            if (!scanner.hasNextLine()) {
                return;
            }
            var newPlate = scanner.nextLine().strip();
            if (newPlate.isBlank()) {
                System.out.println("License plate cannot be blank.");
                return;
            }
            if (repository.findByLicensePlate(newPlate).isPresent()) {
                System.out.printf("Vehicle with license plate %s is already registered.%n", newPlate);
                return;
            }

            var clone = template.cloneWithNewPlate(UUID.randomUUID(), newPlate);
            invoker.executeCommand(new RegisterVehicleCommand(repository, clone));
            System.out.println("Cloned and registered vehicle: " + clone);
        } catch (NumberFormatException e) {
            System.out.println("Invalid number format.");
        }
    }

    private void handleRemoveVehicle(Scanner scanner) {
        System.out.print("Enter license plate to remove: ");
        if (!scanner.hasNextLine()) {
            return;
        }
        var plate = scanner.nextLine().strip();
        if (plate.isBlank()) {
            System.out.println("License plate cannot be blank.");
            return;
        }

        var vehicleOpt = repository.findByLicensePlate(plate);
        if (vehicleOpt.isEmpty()) {
            System.out.println("No vehicle found with license plate: " + plate);
            return;
        }

        invoker.executeCommand(new RemoveVehicleCommand(repository, vehicleOpt.get()));
        System.out.println("Removed vehicle: " + plate);
    }

    private void handleUndo() {
        var undone = invoker.undoLast();
        if (undone.isPresent()) {
            System.out.println("Undid command: " + undone.get().description());
        } else {
            System.out.println("No commands in history to undo.");
        }
    }

    private void handleListVehicles() {
        var vehicles = repository.findAll();
        if (vehicles.isEmpty()) {
            System.out.println("Fleet is empty.");
            return;
        }
        System.out.printf("Registered fleet vehicles: %d units%n", vehicles.size());
        for (var vehicle : vehicles) {
            System.out.println(" - " + vehicle);
        }
    }

    private void handleSwitchStrategy(Scanner scanner) {
        System.out.println("Current policy: " + trackingService.speedStrategy().name());
        System.out.println("1. Standard dry-road policy");
        System.out.println("2. Adverse weather policy");
        System.out.print("Select policy: ");
        if (!scanner.hasNextLine()) {
            return;
        }
        var choice = scanner.nextLine().strip();
        switch (choice) {
            case "1" -> trackingService.setSpeedStrategy(new StandardSpeedStrategy());
            case "2" -> trackingService.setSpeedStrategy(new AdverseWeatherSpeedStrategy());
            default -> {
                System.out.println("Invalid policy selection. Keeping current policy.");
                return;
            }
        }
        System.out.println("Speed policy updated to: " + trackingService.speedStrategy().name());
    }

    private void handleTelemetryPing(Scanner scanner) {
        System.out.print("Enter vehicle license plate: ");
        if (!scanner.hasNextLine()) {
            return;
        }
        var plate = scanner.nextLine().strip();
        if (plate.isBlank()) {
            System.out.println("License plate cannot be blank.");
            return;
        }

        var vehicleOpt = repository.findByLicensePlate(plate);
        if (vehicleOpt.isEmpty()) {
            System.out.println("No vehicle found with license plate: " + plate);
            return;
        }

        var vehicle = vehicleOpt.get();
        System.out.print("Enter current speed in km/h: ");
        var speed = parseDoubleOrDefault(scanner, 50.0);
        if (speed < 0) {
            System.out.println("Speed cannot be negative.");
            return;
        }

        var ping = new TelemetryPing(vehicle.id(), 47.0245, 28.8322, speed, Instant.now());
        var compliant = trackingService.processTelemetry(ping);
        if (compliant) {
            System.out.printf("Telemetry compliant: %.1f km/h within limit %.1f km/h.%n",
                    speed, trackingService.allowedSpeedFor(vehicle));
        }
    }

    private void handleViewAuditLog() {
        var entries = auditLog.entries();
        if (entries.isEmpty()) {
            System.out.println("No violations recorded.");
            return;
        }
        System.out.printf("Violation audit log: %d entries%n", entries.size());
        for (var entry : entries) {
            System.out.println(" - " + entry);
        }
    }

    private VehicleType parseVehicleType(String input) {
        var normalized = input.strip().toUpperCase();
        return switch (normalized) {
            case "1", "SCOOTER" -> VehicleType.SCOOTER;
            case "2", "CAR", "PASSENGER_CAR", "PASSENGER CAR" -> VehicleType.PASSENGER_CAR;
            case "3", "VAN", "CARGO_VAN", "CARGO VAN" -> VehicleType.CARGO_VAN;
            default -> VehicleType.PASSENGER_CAR;
        };
    }

    private double parseDoubleOrDefault(Scanner scanner, double defaultValue) {
        if (!scanner.hasNextLine()) {
            return defaultValue;
        }
        var input = scanner.nextLine().strip();
        if (input.isBlank()) {
            return defaultValue;
        }
        try {
            return Double.parseDouble(input);
        } catch (NumberFormatException e) {
            System.out.println("Invalid numeric input. Using default: " + defaultValue);
            return defaultValue;
        }
    }
}

